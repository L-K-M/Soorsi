"""Regenerate the compact sorted de-CH / en-US word index with Python 3."""
import base64
import gzip
import hashlib
from pathlib import Path
import re
import struct
from urllib.request import urlopen

base = "https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/127336e9f29d69607eab55982324b210279ae8c5/"
assets = Path(__file__).resolve().parents[1] / 'app/src/main/assets'


def fetch(path):
    with urlopen(base + path + '?format=TEXT', timeout=40) as response:
        return base64.b64decode(response.read())


entries = {}
for language, blob in [('de', '0559b9cda4c3a936c6d20e9255a0b4011de351fb'),
                       ('en_US', '8aed9c5e0b94d0f3e9654f66104d7af1e84c454f')]:
    data = fetch('dictionaries/' + language + '_wordlist.combined.gz')
    if hashlib.sha1(b'blob %d\0' % len(data) + data).hexdigest() != blob:
        raise ValueError(language)
    for line in gzip.decompress(data).decode().splitlines():
        match = re.match(r' word=([A-Za-zÄÖÜäöüßéèàÉ\x27]+),f=(\d+),flags=([^,]*),', line)
        if not match:
            continue
        word, freq, flags = match.groups()
        if int(freq) < 65 or 'offensive' in flags or 'nonword' in flags:
            continue
        word = word.replace('ß', 'ss')
        key = word.lower()
        record = entries.setdefault(key, [word, 0, 0])
        if int(freq) > max(record[1:]):
            record[0] = word
        idx = 1 if language == 'de' else 2
        record[idx] = max(int(freq), record[idx])

with (assets / 'words.bin').open('wb') as out:
    out.write(struct.pack('>I', len(entries)))
    for key, (word, de, en) in sorted(entries.items()):
        encoded = word.encode()
        out.write(struct.pack('>BBH', de, en, len(encoded)))
        out.write(encoded)
print(len(entries), 'words')
(assets / 'NOTICE.txt').write_bytes(
    b'words.bin adapts the de and en_US word lists from AOSP LatinIME.\n'
    b'Filtered and merged by frequency, with Swiss spelling and binary encoding.\n'
    + (base + 'dictionaries/\n').encode() + fetch('NOTICE'))
