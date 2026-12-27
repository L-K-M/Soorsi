# Soorsi

*Eifach schriibe.*

Soorsi is an offline Android keyboard for people who mix Swiss German, Swiss Standard German and English in the same conversation. It uses a single Swiss QWERTZ layout with dedicated ä, ö and ü keys.

## Try it

1. Install Soorsi on Android 8.1 or later.
2. Open **Soorsi** and tap **Open keyboard settings**. Enable Soorsi in Android.
3. Return to the app and tap **Choose keyboard**. Select Soorsi.
4. Try typing `Ech ha grad s Up`, `Can you send me the Rech` or `die Stras` in the test field.

Tap a suggestion to complete a word and add a space. A following punctuation mark takes the space’s place. Hold backspace to delete repeatedly, double-tap shift for caps lock, or drag sideways on the spacebar to move the cursor. The globe opens Android’s keyboard picker.

**My words** lets you save your own spellings and remove them later. A short list of common typos can be corrected when you press space. Backspace immediately restores the original spelling. You can disable automatic corrections in the app.

## What the first version knows

The [dialect examples](app/src/main/assets/soorsi.txt) are original, illustrative phrases for Sursee and the surrounding area. They include alternative spellings and mixed-language messages. They need local speaker feedback. They are not a verified corpus or a spelling standard.

Soorsi ranks completions from all three vocabularies. It checks the preceding one or two words against [German](app/src/main/assets/german.txt), [English](app/src/main/assets/english.txt) and dialect phrases. Next-word suggestions are limited to these examples. You may see empty slots when there is no match. Tap typing only.

## Privacy

The keyboard runs on the device and requests no internet permission. It reads up to 96 characters before the cursor for context in supported text fields. It checks the selection and following character before replacing text. It skips predictions and corrections in password, number, URL, email address and other restricted fields, including those marked for no suggestions or no personalized learning. It relies on apps to identify those fields.

Soorsi saves the correction setting and words you explicitly add. It does not keep a typing history, import messages or train on conversations.

## Build and test

Use JDK 17 or 21, Android SDK 36 and an SDK path in `local.properties` or `ANDROID_HOME`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`. Robolectric tests exercise the input service and generate layout previews in `app/build/previews/`. When testing a new Android version or device, also check typing in a system text editor, a messaging app and a browser. Check selections, the enter key, switching keyboards, and rotating or unfolding the device.

## Data and licensing

The original project code and example phrases use the [Unlicense](LICENSE). Third-party components retain their own terms. The German and English dictionary index is adapted from [AOSP LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/127336e9f29d69607eab55982324b210279ae8c5/dictionaries/). The APK includes [the upstream license and notices](app/src/main/assets/NOTICE.txt). The Gradle wrapper is distributed under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

The binary index is checked in. To reproduce it, run `python3 tools/dictionaries.py` with network access. The script fetches pinned Android word lists, checks their Git blob IDs, filters and merges entries, converts ß to ss, and writes the sorted index and notices. Editing the example phrases only requires rebuilding the app.
