import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from desktop.launcher import offline_roots, accepts, remember, saved_pair, start_roon, newer_release


class ReleaseTest(unittest.TestCase):
    @patch('desktop.launcher.VERSION', '0.11.9')
    @patch('desktop.launcher.subprocess.check_output')
    def test_stable_upgrade(self, check):
        for response in [b'0.11.9', b'0.10.11']:
            check.return_value = response
            self.assertIsNone(newer_release())
        check.return_value = b'0.11.10\n'
        self.assertEqual(newer_release(), '0.11.10')
        check.return_value = b'https://example.org'
        with self.assertRaises(ValueError):
            newer_release()


class StartupTest(unittest.TestCase):
    @patch('server.local_lyrics.music_directories')
    @patch('desktop.launcher.subprocess.check_output')
    def test_running_or_uncertain_never_reads_storage(self, probe, directories):
        for result in [b'', b'unknown']:
            probe.return_value = result
            self.assertIsNone(offline_roots())
        probe.side_effect = PermissionError()
        self.assertIsNone(offline_roots())
        directories.assert_not_called()
        probe.side_effect = None
        probe.return_value = b'offline\r\n'
        directories.return_value = []
        self.assertEqual(offline_roots(), '[]')
        directories.assert_called_once()

    @patch('desktop.launcher.subprocess.Popen')
    def test_vanished_install_stops_before_startup(self, launch):
        with patch.dict('os.environ', BEDSIDE_ROON_DIR=str(self.path.parent / 'missing')):
            with self.assertRaises(FileNotFoundError):
                start_roon()
        launch.assert_not_called()

    @patch('desktop.launcher.offline_roots', return_value='[]')
    def test_custom_launcher(self, snapshot):
        folder = self.path.parent / '音乐 软件' / 'Application'
        folder.mkdir(parents=True)
        app = folder / 'Roon.exe'
        app.touch()
        with patch.dict('os.environ', BEDSIDE_ROON_DIR=str(folder)), patch('desktop.launcher.subprocess.Popen') as launch:
            self.assertEqual(start_roon(), "[]")
            snapshot.assert_called_once()
            launch.assert_called_once_with([str(app)], cwd=folder)

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.path = Path(temp.name) / 'startup.json'
        self.card = dict(profile='home', address='192.168.9.12', prefix=24)
        self.phone = '192.168.9.25'
        remember(self.card, self.phone, self.path)

    def test_address_restriction(self):
        for ip in ('192.168.9.0','192.168.9.255','192.168.9.12','192.168.8.25','127.0.0.1','*','::1',''):
            self.assertFalse(accepts(self.card, ip), ip)
        self.assertTrue(accepts(self.card, self.phone))

    def test_network_switch(self):
        other = dict(self.card, profile='other')
        self.assertIsNone(saved_pair([other], self.path))
        self.assertEqual(saved_pair([other, self.card], self.path), (self.card, self.phone))

    def test_dhcp_and_ambiguity(self):
        changed = dict(self.card, address='192.168.9.15')
        self.assertEqual(saved_pair([changed], self.path), (changed, self.phone))
        self.assertIsNone(saved_pair([changed, dict(changed,address='192.168.9.16')], self.path))
        self.assertEqual(saved_pair([changed, self.card], self.path), (self.card, self.phone))

    def test_bad_settings(self):
        self.path.write_text('{', encoding='utf8')
        self.assertIsNone(saved_pair([self.card], self.path))
        self.assertIsNone(saved_pair([], self.path))
        with self.assertRaises(ValueError):
            remember(self.card, '0.0.0.0', self.path)
