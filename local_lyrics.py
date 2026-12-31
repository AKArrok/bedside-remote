"""Match the playing track only. Never accept a file path from the remote."""
import json
import os
from pathlib import Path
import re
import sys
import unicodedata

try:
    import mutagen
except ImportError:
    mutagen = None

FORMATS = {'.mp3', '.m4a', '.mp4', '.flac', '.aac', '.ogg', '.opus', '.wav', '.aiff', '.ape', '.wv'}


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


def lookup(root, info):
    title, artist, album = [normal(info.get(k, '')) for k in ('title','artist','album')]
    if not title or not artist or not root.is_dir():
        return {}
    for parent, folders, files in os.walk(root):
        folders[:] = [d for d in folders if not Path(parent,d).is_symlink() and
                      not getattr(os.path, 'isjunction', lambda _: False)(os.path.join(parent,d))]
        for name in files:
            path = Path(parent, name)
            if path.suffix.lower() not in FORMATS or title not in normal(path.stem) or path.is_symlink():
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
    result = lookup(Path(os.environ.get('BEDSIDE_MUSIC_DIR', r'E:\MUSIC')),
                    json.loads(sys.stdin.buffer.read().decode('utf-8')))
    sys.stdout.buffer.write(json.dumps(result, ensure_ascii=False).encode('utf-8'))
