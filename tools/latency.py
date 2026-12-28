"""
Measure the typing engine offline: model startup, per-keystroke latency and allocation,
replacement suggestions, corrections, dictionary lookups and context parsing.

Compiles the pure-Java engine classes from app/src/main/java together with
tools/latency/Bench.java into a temporary folder and runs them on the checked-in assets.
No Gradle, no Android SDK and no network, so the numbers can be reproduced on any machine
with JDK 17.

    python3 tools/latency.py
    python3 tools/latency.py --assets app/src/main/assets --out build/latency.txt

Wall-clock numbers belong to the machine that ran them; allocation sizes follow object and
call counts, so they are the part that carries over to a phone. Editor round trips and
keyboard drawing are not engine work and are counted by EditorReadTest and KeyboardTest.
"""
import argparse
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile

root = pathlib.Path(__file__).resolve().parents[1]
engine = ['Prediction', 'Words', 'SwissKeys', 'Vocabulary', 'WordTaps', 'AutoSpace', 'WordLearner']


def java_home():
    """A JDK 17 or newer, preferring JAVA_HOME and falling back to the platform lookup."""
    candidates = [os.environ.get('JAVA_HOME')]
    if sys.platform == 'darwin':
        try:
            candidates.append(subprocess.check_output(
                ['/usr/libexec/java_home', '-v', '17'], text=True, stderr=subprocess.DEVNULL).strip())
        except (OSError, subprocess.CalledProcessError):
            pass
    candidates.append(shutil.which('javac') and str(pathlib.Path(shutil.which('javac')).parents[1]))
    for candidate in candidates:
        if candidate and (pathlib.Path(candidate) / 'bin' / 'javac').is_file():
            return pathlib.Path(candidate)
    sys.exit('No JDK found. Set JAVA_HOME to a JDK 17 or newer and try again.')


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[1])
    parser.add_argument('--assets', default=str(root / 'app/src/main/assets'),
                        help='folder holding words.bin and the three phrase lists')
    parser.add_argument('--out', help='also write the report to this file')
    args = parser.parse_args()

    assets = pathlib.Path(args.assets)
    for name in ['words.bin', 'german.txt', 'english.txt', 'soorsi.txt']:
        if not (assets / name).is_file():
            sys.exit(f'Missing {assets / name}.')
    java = java_home()
    sources = [root / 'app/src/main/java/ch/lkm/soorsi' / f'{name}.java' for name in engine]
    sources.append(root / 'tools/latency/Bench.java')

    with tempfile.TemporaryDirectory(prefix='soorsi-latency-') as build:
        compiled = subprocess.run([str(java / 'bin/javac'), '-d', build, *map(str, sources)],
                                  capture_output=True, text=True)
        if compiled.returncode:
            sys.exit(compiled.stderr.strip())
        run = subprocess.run([str(java / 'bin/java'), '-cp', build, 'ch.lkm.soorsi.Bench', str(assets)],
                             capture_output=True, text=True)
        if run.returncode:
            sys.exit(run.stderr.strip())
        print(run.stdout, end='')
        if args.out:
            pathlib.Path(args.out).parent.mkdir(parents=True, exist_ok=True)
            pathlib.Path(args.out).write_text(run.stdout)


if __name__ == '__main__':
    main()
