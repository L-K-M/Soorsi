# Soorsi

Soorsi is an offline Android keyboard for typing Swiss German, Swiss Standard German and English in the same message. All three share one Swiss QWERTZ layout with **ä**, **ö**, **ü** and a permanent number row. The dialect vocabulary focuses on the area around Sursee.

| Word completion · Memphis | Autocorrection · Sunset Drive |
| --- | --- |
| ![Keyboard suggesting Update after Ech ha grad s Up](docs/completion.png) | ![Keyboard suggesting what after Guess wvag](docs/autocorrection.png) |

## Try it

1. [Download the APK](https://github.com/L-K-M/Soorsi/releases/latest) for Android 8.1 or later and install it.
2. Open Soorsi, tap **Open keyboard settings** and enable Soorsi.
3. Return to the app, tap **Choose keyboard** and select Soorsi.

Type `Ech ha grad s Up` in **Try typing here** and tap **Update**. Soorsi ranks suggestions using your taps, the previous one or two words, word frequency and your saved spellings. After a space, it suggests the next word.

Tap inside an earlier word to see replacements. On wide screens the [keyboard splits for thumb typing](docs/guide.md#keyboard-height-and-spacing), with a spacebar on each side. Tap the faint keys with the other thumb or drag in the middle to move the cursor. Hold first to select text.

## How autocorrection works

If you type `wvag` with **v** close to **h** and **g** close to **t**, Soorsi can suggest **what**. Press Space or type punctuation and it makes the correction if **what** is the clear winner.

Only neighbouring keys can substitute for each other. In words of four letters or more, Soorsi can correct two near misses. Shorter words need closer taps. It also checks for swapped letters and repeated taps, and leaves known words alone.

Press **Backspace** immediately to undo. Turn off **Fix common typos** to keep suggestions without automatic changes.

## Your vocabulary

Hold a suggestion to save it. With **Learn as I type** on, Soorsi remembers unfamiliar words after three uses. Prefer `esch` to `isch`? Save that pair to get a suggestion without an automatic replacement.

Soorsi requests no internet permission. It saves words and counts locally, never messages or tap locations. It skips suggestions, corrections and learning in fields marked for passwords or private typing.

[Typing guide, themes and privacy](docs/guide.md) · [Dialect notes](DIALECT.md) · [Build and release](docs/development.md) · [License](LICENSE) · [Dictionary credits](docs/development.md#data-and-licensing)
