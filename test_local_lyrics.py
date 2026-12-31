import json
import os
import tempfile
import unittest
from pathlib import Path, PureWindowsPath
from unittest.mock import patch
from local_lyrics import attached_folder, companions, local_lyrics, music_directories, storage_directory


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
        with patch.dict(os.environ, {}, clear=True), patch('local_lyrics.os.walk') as walk:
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
                self.assertEqual(storage_directory(env), folder)
                self.assertEqual(list(music_directories(env)), [])

    @unittest.skipUnless(os.name == 'nt', 'Windows drive mounts')
    def test_multiple_folders_and_live_changes(self):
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
            with patch('local_lyrics.mutagen', None):
                info = {'title': 'Song', 'artist': 'Demo'}
                self.assertEqual(local_lyrics(info).get('source'), 'lrc')
                write(3, second, True)
                self.assertEqual(local_lyrics(info), {})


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
