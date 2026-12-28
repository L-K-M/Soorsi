import contextlib
import hashlib
import io
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pixeltool

ROOT = Path(__file__).resolve().parents[1]
SKULL_SHA256 = '904b308f1fa9e0c4297d474d56eab7b7d1ee0133e91f71b32fcc48f5b1e224f3'


class PixeltoolTest(unittest.TestCase):
    def test_checked_in_skull_reproduces_byte_for_byte(self):
        generated = pixeltool.render(ROOT / 'tools/skull.txt')
        self.assertEqual((ROOT / 'app/src/main/res/drawable-nodpi/skull.png').read_bytes(), generated)
        self.assertEqual(SKULL_SHA256, hashlib.sha256(generated).hexdigest())
        self.assertEqual(generated, pixeltool.render(ROOT / 'tools/skull.txt'))

    def test_check_mode_compares_without_replacing(self):
        source = ROOT / 'tools/skull.txt'
        expected = pixeltool.render(source)
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / 'skull.png'
            output.write_bytes(expected)
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(0, pixeltool.main(['text', 'render', '--check', str(source), str(output)]))
            output.write_bytes(b'damaged')
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(1, pixeltool.main(['text', 'render', '--check', str(source), str(output)]))
            self.assertEqual(b'damaged', output.read_bytes())

    def test_render_replaces_output(self):
        source = ROOT / 'tools/skull.txt'
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / 'skull.png'
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(0, pixeltool.main(['text', 'render', str(source), str(output)]))
            self.assertEqual(pixeltool.render(source), output.read_bytes())

    def test_rejects_inconsistent_text_art(self):
        examples = [
            'k = #000000\nk = #111111\nk\n',
            'k = #000000\nkk\nk\n',
            'k = #000000\nx\n',
            'k = #000000\n',
            'kk\n',
            '. = #000000\n.\n',
        ]
        for text in examples:
            with self.subTest(text=text), self.assertRaises(ValueError):
                pixeltool.parse(text)


if __name__ == '__main__':
    unittest.main()
