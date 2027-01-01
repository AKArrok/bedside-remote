"""Match the playing track only. Never accept a file path from the remote."""
import ctypes
import json
import os
from pathlib import Path, PureWindowsPath
import re
import sys
import unicodedata

try:
    import mutagen
except ImportError:
    mutagen = None

FORMATS = {'.mp3', '.m4a', '.mp4', '.flac', '.aac', '.ogg', '.opus', '.wav', '.aiff', '.ape', '.wv'}


def storage_directory(env):
    if env.get('BEDSIDE_ROON_DIR'):
        app = Path(env['BEDSIDE_ROON_DIR'])
        root = app.parent if app.name.lower() == 'application' else app
    else:
        root = Path(env.get('LOCALAPPDATA', '')) / 'Roon'
    storage = root / 'Database' / 'Registry' / 'Storage'
    return storage if root.is_absolute() and storage.is_dir() else None


def attached_folder(record):
    # Roon 1.8 build 795 stores the mount and the volume-relative path separately.
    if not isinstance(record, dict) or record.get('disabled') or record.get('version') != 2:
        return None
    location = record.get('location')
    if not isinstance(location, dict) or location.get('isdir') is not True:
        return None
    drive = location.get('drive')
    if not isinstance(drive, dict) or drive.get('type') != 'Attached':
        return None
    volume, path = drive.get('volume'), location.get('path')
    if not isinstance(volume, dict) or not isinstance(path, str):
        return None
    mount = re.fullmatch(r'mounted:([A-Za-z]:)[\\/]', str(volume.get('id')))
    relative = PureWindowsPath(path)
    if (not mount or relative.drive or not relative.root or '..' in relative.parts
            or ':' in path or '\0' in path or path.startswith(('\\\\', '//'))):
        return None
    return PureWindowsPath(mount[1] + '\\') / relative


def local_drive(path):
    if not path.is_absolute() or '..' in path.parts:
        return False
    if os.name != 'nt':
        return True
    return (bool(re.fullmatch('[a-zA-Z]:', path.drive)) and ':' not in str(path)[2:]
            and ctypes.windll.kernel32.GetDriveTypeW(path.anchor) in (2, 3))


def music_directories(env):
    """Only called before starting Roon, after checking that its processes are absent."""
    storage = storage_directory(env)
    if storage is None:
        # Legacy source installations may have an explicit directory but no local registry.
        folder = Path(env.get('BEDSIDE_MUSIC_DIR', ''))
        if local_drive(folder) and folder.is_dir():
            yield folder
        return
    seen = set()
    for entry in sorted(storage.glob('loc_*')):
        try:
            if entry.is_symlink() or entry.stat().st_size > 65536:
                continue
            folder = attached_folder(json.loads(entry.read_bytes()))
            if folder and folder not in seen and local_drive(Path(folder)) and Path(folder).is_dir():
                seen.add(folder)
                yield Path(folder)
        except (OSError, ValueError):
            continue


def playing_file(log, zone, roots=None):
    if not log or not zone or any(c in zone for c in '\r\n[]'):
        return None
    try:
        with open(log, 'rb') as stream:
            size = stream.seek(0, 2)
            stream.seek(max(0, size - 8 * 1024 * 1024))
            tail = stream.read(8 * 1024 * 1024).decode('utf8', 'replace')
        marker = re.compile(r'^\d\d/\d\d \d\d:\d\d:\d\d Info: \[' + re.escape(zone) + r'\] \[zoneplayer\] Playing: (.+)$')
        for line in reversed(tail.splitlines()):
            if '[broker/distributed] HTTP server listening on port ' in line:
                break
            match = marker.match(line)
            if not match:
                continue
            path = Path(match[1])
            if roots is not None and not any(root in path.parents for root in roots):
                return None
            if (path.suffix.lower() in FORMATS and local_drive(path) and path.is_file()
                    and not path.is_symlink() and path.resolve() == path):
                return path
            break
    except (OSError, ValueError, RuntimeError):
        pass
    return None


def local_lyrics(info):
    if not info.get('title') or not info.get('artist'):
        return {}
    # The snapshot belongs to this launch only. Never open Database from a lyric request.
    snapshot = os.environ.get('BEDSIDE_MUSIC_ROOTS')
    roots = [Path(value) for value in json.loads(snapshot)] if snapshot else None
    if roots == []:
        return {}
    path = playing_file(os.environ.get('BEDSIDE_ROON_LOG'), info.get('zone'), roots)
    if path:
        try:
            found = lookup(path.parent, info, path)
            if found:
                return found
        except OSError:
            pass
    for root in roots or []:
        found = lookup(root, info)
        if found:
            return found
    return {}


def normal(value):
    return ''.join(c for c in unicodedata.normalize('NFKC', value).casefold() if c.isalnum())


def sidecar(path):
    if not path.is_file() or path.is_symlink() or path.stat().st_size > 131072:
        return ''
    raw = path.read_bytes()
    for encoding in ('utf-8-sig', 'utf-16' if raw.startswith((b'\xff\xfe', b'\xfe\xff')) else 'gb18030'):
        try:
            return raw.decode(encoding).strip()
        except UnicodeError:
            pass
    return ''


def embedded(path):
    tags = mutagen.File(path).tags or {}
    for key in tags:
        if key.lower() in ('©lyr','lyrics','syncedlyrics','unsyncedlyrics','unsynced lyrics') or key.startswith('USLT'):
            value = tags[key]
            if isinstance(value, list):
                value = value[0] if value else ''
            if str(value).strip():
                return str(value).strip()
    return ''


def track_name(stem):
    stem = re.sub(r'\.(?:m4a|mp3|flac|wav|ogg|opus)$', '', stem, flags=re.I)
    stem = re.sub(r'^(?:\d{1,3}\s*[.-]\s*)+', '', stem)
    stem = re.sub(r'\s*\[(?:L|E)\]\s*$', '', stem, flags=re.I)
    return normal(stem)


def companions(path, files, title, artist):
    direct = (path.with_suffix('.lrc'), Path(str(path)+'.lrc'))
    yield from direct
    # Ripped collections sometimes use "02. 02. Title.m4a.lrc" beside "02. Title [L].m4a".
    candidates = {track_name(path.stem), title, artist+title, title+artist}
    matches = [path.parent/name for name in files if name.lower().endswith('.lrc')
               and track_name(Path(name).stem) in candidates]
    if len(matches) == 1 and matches[0] not in direct:
        yield matches[0]


def lookup(root, info, exact=None):
    title, artist, album = [normal(info.get(k, '')) for k in ('title','artist','album')]
    if not title or not artist or not root.is_dir():
        return {}
    entries = [(root, [], os.listdir(root))] if exact else os.walk(root)
    for parent, folders, files in entries:
        folders[:] = [d for d in folders if not Path(parent,d).is_symlink() and
                      not getattr(os.path, 'isjunction', lambda _: False)(os.path.join(parent,d))]
        for name in ([exact.name] if exact else files):
            path = Path(parent, name)
            if path.suffix.lower() not in FORMATS or (not exact and title not in normal(path.stem)) or path.is_symlink():
                continue
            try:
                if mutagen:
                    track = mutagen.File(path, easy=True)
                    if not track or normal(track.get('title',[''])[0]) != title:
                        continue
                    if artist not in [normal(v) for v in track.get('artist',[])]:
                        continue
                    if album and track.get('album') and normal(track['album'][0]) != album:
                        continue
                    if info.get('length') and abs(track.info.length-info['length']) > 3:
                        continue
                elif artist not in normal(str(path)) or normal(re.sub(r'^(?:\d+[. -]+)+','',path.stem)) != title:
                    continue
                for sibling in companions(path, files, title, artist):
                    text = sidecar(sibling)
                    if text:
                        return {'source':'lrc','text':text}
                if mutagen:
                    text = embedded(path)
                    if text and len(text.encode()) <= 131072:
                        return {'source':'tags','text':text}
            except Exception:
                # A damaged tag in one candidate must not stop the rest of the lookup.
                continue
    return {}


if __name__ == '__main__':
    result = local_lyrics(json.loads(sys.stdin.buffer.read().decode('utf-8')))
    sys.stdout.buffer.write(json.dumps(result, ensure_ascii=False).encode('utf-8'))
