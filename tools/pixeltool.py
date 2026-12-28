"""Render small text-defined pixel images as deterministic PNG files with Python 3."""
import argparse
import binascii
import hashlib
import os
from pathlib import Path
import re
import struct
import tempfile
import zlib

PALETTE = re.compile(r"^(\S)\s*=\s*(#[0-9a-fA-F]{6})\s*$")


def parse(text):
    palette = {}
    rows = []
    for number, line in enumerate(text.splitlines(), 1):
        if not line or line.startswith('#'):
            continue
        color = PALETTE.match(line)
        if color:
            key, value = color.groups()
            if key == '.':
                raise ValueError(f'line {number}: dot is reserved for transparency')
            if key in palette:
                raise ValueError(f'line {number}: duplicate palette key {key}')
            palette[key] = bytes((int(value[1:3], 16), int(value[3:5], 16), int(value[5:7], 16), 255))
            continue
        if line.strip() != line or ' ' in line or '\t' in line:
            raise ValueError(f'line {number}: unexpected whitespace')
        rows.append(line)
    if not palette:
        raise ValueError('missing palette')
    if not rows:
        raise ValueError('missing pixels')
    width = len(rows[0])
    if width == 0 or any(len(row) != width for row in rows):
        raise ValueError('pixel rows must be rectangular')
    for y, row in enumerate(rows, 1):
        for x, key in enumerate(row, 1):
            if key != '.' and key not in palette:
                raise ValueError(f'pixel {x},{y}: missing palette key {key}')
    return rows, palette


def png(rows, palette):
    width, height = len(rows[0]), len(rows)
    transparent = b'\0\0\0\0'
    raw = b''.join(b'\0' + b''.join(transparent if key == '.' else palette[key] for key in row)
                   for row in rows)

    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack(
                '>I', binascii.crc32(kind + data) & 0xffffffff)

    header = struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0)
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', header)
            + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def render(source):
    return png(*parse(source.read_text(encoding='utf-8')))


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


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    formats = parser.add_subparsers(dest='format', required=True)
    text = formats.add_parser('text', help='text-defined pixel art')
    actions = text.add_subparsers(dest='action', required=True)
    render_command = actions.add_parser('render', help='render SOURCE as OUTPUT')
    render_command.add_argument('source', type=Path)
    render_command.add_argument('output', type=Path)
    render_command.add_argument('--check', action='store_true', help='compare without replacing OUTPUT')
    args = parser.parse_args(argv)

    data = render(args.source)
    digest = hashlib.sha256(data).hexdigest()
    rows, _ = parse(args.source.read_text(encoding='utf-8'))
    size = f'{len(rows[0])}x{len(rows)}'
    if args.check:
        match = args.output.is_file() and args.output.read_bytes() == data
        print(args.output.name, 'matches' if match else 'differs', size, digest)
        return 0 if match else 1
    replace(args.output, data)
    print(args.output.name, size, digest)
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
