import unittest
from pathlib import Path
from local_lyrics import companions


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
