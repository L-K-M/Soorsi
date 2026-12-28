"""Regenerate the compact sorted de-CH / en-US word index with Python 3."""
import base64
import gzip
import hashlib
import os
from pathlib import Path
import re
import struct
import sys
import tempfile
import unicodedata
from urllib.request import urlopen

base = "https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/127336e9f29d69607eab55982324b210279ae8c5/"
assets = Path(__file__).resolve().parents[1] / 'app/src/main/assets'


def fetch(path):
    with urlopen(base + path + '?format=TEXT', timeout=40) as response:
        return base64.b64decode(response.read())


def latin_word(word):
    for letter in word:
        if letter == "'":
            continue
        if not letter.isalpha() or not unicodedata.name(letter, '').startswith('LATIN'):
            return False
    return bool(word)


def build():
    entries = {}
    for language, blob in [('de', '0559b9cda4c3a936c6d20e9255a0b4011de351fb'),
                           ('en_US', '8aed9c5e0b94d0f3e9654f66104d7af1e84c454f')]:
        data = fetch('dictionaries/' + language + '_wordlist.combined.gz')
        if hashlib.sha1(b'blob %d\0' % len(data) + data).hexdigest() != blob:
            raise ValueError(language)
        for line in gzip.decompress(data).decode().splitlines():
            match = re.match(r' word=([^,]+),f=(\d+),flags=([^,]*),', line)
            if not match:
                continue
            word, freq, flags = match.groups()
            if int(freq) < 65 or 'offensive' in flags or 'nonword' in flags or not latin_word(word):
                continue
            word = word.replace('ß', 'ss')
            key = word.lower()
            record = entries.setdefault(key, [word, 0, 0])
            if int(freq) > max(record[1:]):
                record[0] = word
            idx = 1 if language == 'de' else 2
            record[idx] = max(int(freq), record[idx])

    index = bytearray(struct.pack('>I', len(entries)))
    for key, (word, de, en) in sorted(entries.items()):
        encoded = word.encode('utf-8')
        index += struct.pack('>BBH', de, en, len(encoded))
        index += encoded
    notice = (b'words.bin adapts the de and en_US word lists from AOSP LatinIME.\n'
              b'Filtered and merged by frequency, with Swiss spelling and binary encoding.\n'
              + (base + 'dictionaries/\n').encode() + fetch('NOTICE'))
    return bytes(index), notice, len(entries)


def replace(path, data):
    fd, temporary = tempfile.mkstemp(prefix=path.name + '.', dir=path.parent)
    try:
        with os.fdopen(fd, 'wb') as out:
            out.write(data)
        os.chmod(temporary, 0o644)
        os.replace(temporary, path)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)


def main():
    if len(sys.argv) > 2 or (len(sys.argv) == 2 and sys.argv[1] != '--check'):
        raise SystemExit('usage: python3 tools/dictionaries.py [--check]')
    index, notice, count = build()
    digest = hashlib.sha256(index).hexdigest()
    if len(sys.argv) == 2:
        checks = [(assets / 'words.bin', index), (assets / 'NOTICE.txt', notice)]
        failed = False
        for path, expected in checks:
            match = path.is_file() and path.read_bytes() == expected
            print(path.name, 'matches' if match else 'differs')
            failed |= not match
        print(count, 'words', digest)
        return 1 if failed else 0
    replace(assets / 'words.bin', index)
    replace(assets / 'NOTICE.txt', notice)
    print(count, 'words', digest)
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
