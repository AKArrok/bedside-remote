import json
import os
import tempfile
import unittest
from pathlib import Path, PureWindowsPath
from unittest.mock import patch
from server.local_lyrics import attached_folder, companions, local_lyrics, music_directories, storage_directory, playing_file


def location(mount, path, disabled=False):
    drive = {'type': 'Attached', 'volume': {'id': 'mounted:' + mount}}
    return {'version': 2, 'disabled': disabled, 'location': {'isdir': True, 'drive': drive, 'path': path}}


class StorageTest(unittest.TestCase):
    def test_volume_and_path(self):
        record = location('P:\\', r'\唱片\现场')
        del record['disabled']
        self.assertEqual(attached_folder(record), PureWindowsPath(r'P:\唱片\现场'))
        record['disabled'] = True
        self.assertIsNone(attached_folder(record))

    def test_invalid_or_network_records(self):
        for path in ('', 'relative', '..', r'\..\other', r'\\host\share', r'N:\other', None):
            self.assertIsNone(attached_folder(location('P:\\', path)))
        record = location('P:\\', r'\Songs')
        record['location']['drive']['type'] = 'Network'
        for bad in (record, {}, None, {'version': 2, 'location': None}, location('unknown', r'\Songs')):
            self.assertIsNone(attached_folder(bad))

    def test_missing_storage_never_walks_default_folders(self):
        with patch.dict(os.environ, {}, clear=True), patch('server.local_lyrics.os.walk') as walk:
            self.assertEqual(local_lyrics({'title': 'test', 'artist': 'demo'}), {})
            walk.assert_not_called()
        self.assertEqual(list(music_directories({'BEDSIDE_MUSIC_DIR': '.'})), [])

    def test_custom_install_and_legacy_fallback(self):
        with tempfile.TemporaryDirectory() as temp:
            env = {'BEDSIDE_ROON_DIR': str(Path(temp, 'Custom', 'Application')),
                   'LOCALAPPDATA': temp, 'BEDSIDE_MUSIC_DIR': temp}
            self.assertEqual(list(music_directories(env)), [Path(temp)])
            for name in ('Roon', 'Custom'):
                folder = Path(temp, name, 'Database', 'Registry', 'Storage')
                folder.mkdir(parents=True)
                self.assertEqual(storage_directory(env), folder if name == 'Custom' else None)
            self.assertEqual(list(music_directories(env)), [])

    @unittest.skipUnless(os.name == 'nt', 'Windows drive mounts')
    def test_multiple_folders_and_offline_refresh(self):
        with tempfile.TemporaryDirectory() as temp, patch.dict(os.environ, {'LOCALAPPDATA': temp,
                'BEDSIDE_ROON_DIR': '', 'BEDSIDE_MUSIC_DIR': temp}):
            storage = Path(temp, 'Roon', 'Database', 'Registry', 'Storage')
            storage.mkdir(parents=True)
            (storage / 'loc_0').write_bytes(b'{')
            first, second, disabled, missing = [Path(temp, x) for x in ('First', '中文 目录', 'Off', 'Gone')]
            for folder in (first, second, disabled):
                folder.mkdir()
            def write(i, folder, off=False):
                record = location(folder.anchor, str(folder)[2:], off)
                (storage / f'loc_{i}').write_text(json.dumps(record), 'utf8')
            for i, folder in enumerate([first, first, second, disabled, missing], 1):
                write(i, folder, folder == disabled)
            song = second / 'Demo' / 'Song.mp3'
            song.parent.mkdir()
            song.touch()
            song.with_suffix('.lrc').write_text('[00:01]demo', 'utf8')
            self.assertEqual(list(music_directories(os.environ)), [first, second])
            with patch('server.local_lyrics.mutagen', None):
                info = {'title': 'Song', 'artist': 'Demo'}
                def refresh():
                    os.environ['BEDSIDE_MUSIC_ROOTS'] = json.dumps(list(map(str, music_directories(os.environ))))
                refresh()
                self.assertEqual(local_lyrics(info).get('source'), 'lrc')
                write(3, second, True)
                refresh()
                self.assertEqual(local_lyrics(info), {})

    def test_log_is_scoped_to_current_output_and_does_not_read_storage(self):
        with tempfile.TemporaryDirectory() as temp, patch.dict(os.environ, {}, clear=True):
            folder = Path(temp) / '歌手 名'
            folder.mkdir()
            song = folder / 'Song.flac'
            song.touch()
            song.with_suffix('.lrc').write_text('[00:01]demo', 'utf8')
            log = folder / 'Roon_log.txt'
            os.environ['BEDSIDE_ROON_LOG'] = str(log)
            info = {'title':'Song','artist':'歌手','zone':'房间 A'}
            marker = '01/02 21:30:44 Info: [房间 A] [zoneplayer] Playing: '
            lines = marker + str(song) + '\n' + marker.replace('Playing','Queueing') + 'missing\n'
            lines += marker.replace('房间 A','房间 B') + 'missing\n'
            log.write_text(lines, 'utf8')
            with patch('server.local_lyrics.storage_directory', side_effect=AssertionError), \
                    patch('server.local_lyrics.mutagen', None), patch('server.local_lyrics.os.walk', side_effect=AssertionError):
                self.assertEqual(local_lyrics(info)['source'], 'lrc')
                self.assertEqual(local_lyrics(dict(info, title='Wrong')), {})
                os.environ['BEDSIDE_MUSIC_ROOTS'] = '[]'
                with patch('server.local_lyrics.playing_file', side_effect=AssertionError):
                    self.assertEqual(local_lyrics(info), {})
                with patch('server.local_lyrics.local_drive', side_effect=AssertionError):
                    self.assertIsNone(playing_file(log, info['zone'], [folder / 'other']))
            for extra in [marker + r'\\host\share\Song.flac', marker + 'missing',
                          '[broker/distributed] HTTP server listening on port 9111']:
                log.write_text(lines + extra, 'utf8')
                self.assertIsNone(playing_file(log, info['zone']))


class CompanionTest(unittest.TestCase):
    def test_rip_and_artist_formats(self):
        path = Path("02. Example [L].m4a")
        for name in ["02. 02. Example.m4a.lrc", "02 - Example [E].lrc", "Singer - Example.lrc"]:
            self.assertIn(Path(name), list(companions(path, [name], 'example', 'singer')))

    def test_do_not_guess_a_version(self):
        path = Path("01. Example.flac")
        files = ["Example (Live).lrc", "Example.lrc", "Singer - Example.lrc"]
        self.assertEqual(list(companions(path, files, 'example', 'singer')),
                         [Path("01. Example.lrc"), Path("01. Example.flac.lrc")])
