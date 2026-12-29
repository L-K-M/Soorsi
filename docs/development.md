# Building Soorsi

[Back to the README](../README.md)

## Build and test

Run the commands below from the repository root. Use JDK 17 or 21, Android SDK 36 and an SDK path in `local.properties` or `ANDROID_HOME`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`. Robolectric tests exercise the input service and generate layout previews in `app/build/previews/`. When testing a new Android version or device, also check typing in a system text editor, a messaging app and a browser. Check selections, the enter key, switching keyboards, and rotating or unfolding the device.

The completion and autocorrection screenshots come from the app’s sample field and
the real keyboard rendered together by Robolectric. The split keyboard and
the clipboard are two of the layout previews. To refresh them, run the tests above, check
the suggestions and copy the previews into place.

```sh
cp app/build/previews/{completion,autocorrection}.png docs/
cp app/build/previews/pad-MEMPHIS.png docs/split.png
cp app/build/previews/clipboard-MEMPHIS.png docs/clipboard.png
```

## Latency

`tools/latency.py` measures the typing engine without Android, Gradle or network access. It
compiles the engine classes together with `tools/latency/Bench.java` and replays synthetic
messages one character at a time, printing time and allocation for model construction, one
keystroke, short prefixes, replacement suggestions, corrections, dictionary lookups and context
parsing.

```sh
python3 tools/latency.py
```

It uses `JAVA_HOME` or the newest JDK 17 on the machine. Allocation comes from
`ThreadMXBean.getCurrentThreadAllocatedBytes`, which is deterministic where wall clock is not, so
compare allocation between runs and treat the microseconds as belonging to the machine that
measured them. Add `--out build/latency.txt` to keep a report.

Editor round trips and drawing are outside the engine. `EditorReadTest` counts the
`InputConnection` queries one keystroke, one spacebar drag step and a held Backspace make, and
`KeyboardTest` counts the key views and renders the previews.

## Data and licensing

The original project code and example phrases use the [Unlicense](../LICENSE). Third-party components retain their own terms. The German and English dictionary index is adapted from [AOSP LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/127336e9f29d69607eab55982324b210279ae8c5/dictionaries/). The APK includes [the upstream license and notices](../app/src/main/assets/NOTICE.txt). The Gradle wrapper is distributed under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

The binary index is checked in. To reproduce it, run `python3 tools/dictionaries.py` with network access. The script fetches pinned Android word lists, checks their Git blob IDs, filters and merges Latin-script entries, converts ß to ss, and writes the sorted index and notices. Use `python3 tools/dictionaries.py --check` to regenerate and compare both outputs without changing the checkout. Editing the example phrases only requires rebuilding the app.

The 16×16 Skull Club PNG is also checked in. Its text source is [`tools/skull.txt`](../tools/skull.txt). Use `python3 tools/pixeltool.py text render --check tools/skull.txt app/src/main/res/drawable-nodpi/skull.png` to compare it without changing the checkout, or omit `--check` to rewrite the PNG. The renderer uses only the Python standard library; `python3 -m unittest tools.test_pixeltool` runs its offline tests.

## Release builds

Pull requests and manual runs build and test the release variant. They also
check that the APK stays out of backups and asks for no permission beyond
Internet access and the one AndroidX adds for its own receivers. Push a
`vX.Y.Z` tag on main matching the APK version to stage an unsigned APK and
SHA-256 checksums in a new draft release. To retry, select that tag when
running **Release packages**. Existing releases are never overwritten.

The APK needs signing before installation. Sign with the existing app key,
verify with `apksigner verify --verbose`, and replace the unsigned file and
checksums with the verified package and its checksum before publishing.

The first published version, v0.8.0, uses the following SHA-256 signing
certificate fingerprint. Check it with `apksigner verify --print-certs` on the
APK. The package checksum changes with every build.

```text
C2:3A:2A:0B:CE:C2:94:49:FE:F7:44:5B:FB:38:CF:56:E9:7D:DA:0D:21:91:34:59:4F:52:08:E6:77:FF:50:6F
```
