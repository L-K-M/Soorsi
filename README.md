# Soorsi

Soorsi is an Android keyboard for typing Swiss German, Swiss Standard German and English in the same message. It works offline. All three share one Swiss QWERTZ layout with **ä**, **ö**, **ü** and a permanent number row. The dialect vocabulary focuses on the area around Sursee.

| Word completion · Memphis | Autocorrection · Sunset Drive |
| --- | --- |
| ![Keyboard suggesting Update after Ech ha grad s Up](docs/completion.png) | ![Keyboard suggesting what after Guess wvag](docs/autocorrection.png) |

## Try it

1. [Download the APK](https://github.com/L-K-M/Soorsi/releases/latest) for Android 8.1 or later and install it.
2. Open Soorsi, tap **Open keyboard settings** and enable Soorsi.
3. Return to the app, tap **Choose keyboard** and select Soorsi.

Type `Ech ha grad s Up` in **Try typing here** and tap **Update**. Soorsi ranks suggestions using your taps, the previous one or two words, word frequency and your saved spellings. After a space, it suggests the next word.

You can leave out umlauts. Type `gruezi` and tap **grüezi**. To change an earlier word, tap inside it and pick a replacement.

## Copy, paste and undo

Tap the clipboard button above the keys to see what you copied, in any app. Tap a copy to insert it, or hold the button to paste straight away.

![Clipboard panel with recent copies, two pinned clips and buttons for undo, redo, select all, cut, copy and paste](docs/clipboard.png)

- **Pin what you use often**, such as an address. Pinned text stays. Other copies are kept in memory only and disappear after an hour.
- **Edit without the pop-up menu.** Undo, redo, select all, cut, copy and paste sit above the list. Password, number and address fields show them right above the keys.
- **Private stays private.** Soorsi doesn’t list text that a password manager marks as sensitive, and it shows no copies on a locked phone.
- **Share it with your computer.** Connect your own [Copywraith](https://github.com/L-K-M/Copywraith) server to paste on your phone what you copied on your computer, and the other way round. This is off until you set it up.

See [the clipboard](docs/guide.md#clipboard-and-editing) in the typing guide for details, including how to turn the history off and how to [connect Copywraith](docs/guide.md#copies-from-your-other-devices).

## Typing with two thumbs

On a wide screen, such as an unfolded phone or a tablet, the keys split into two halves so your thumbs can reach them. The spacebar runs across both.

![Split keyboard with faint copies of the opposite keys, a cursor trackpad in the middle and one wide spacebar](docs/split.png)

- **Reach across.** Each half continues with a few faint keys from the other side. Type **G** with your right thumb or **H** with your left.
- **Move the cursor.** Drag in the gap. In text with several lines, you can also drag up and down.
- **Select text.** Hold in the gap until the cursor icon changes, then drag. Drag back to select less.

Fold the phone and the keys come back together. You can also adjust the keyboard’s height and the space on its left, right and bottom edges. See [the split keyboard](docs/guide.md#split-keyboard) in the typing guide for details.

## How autocorrection works

If you type `wvag` with **v** close to **h** and **g** close to **t**, Soorsi can suggest **what**. Press Space, type punctuation or start a new line with Enter, and it makes the correction if **what** is the clear winner.

Only neighbouring keys can substitute for each other. In words of four letters or more, Soorsi can correct two near misses. Shorter words need closer taps. It also checks for swapped letters, repeated taps and a single missing or extra letter, and leaves known words alone.

Press **Backspace** immediately to undo. This also works when you tapped a suggestion that replaced your spelling. Turn off **Fix common typos** to keep suggestions without automatic changes.

## Your vocabulary

Hold a suggestion to save it. With **Learn as I type** on, Soorsi remembers unfamiliar words after three uses. The spacebar tells you when it does. Prefer `esch` to `isch`? Save that pair to get a suggestion without an automatic replacement.

Suggestions, corrections and learning run on your device. Soorsi goes online only if you connect a Copywraith server, and then only to share copied text with it. It saves words, counts, the text you pin and the address and password of that server locally, never messages or tap locations. It skips suggestions, corrections and learning in fields marked for passwords or private typing.

[Typing guide, themes and privacy](docs/guide.md) · [Dialect notes](DIALECT.md) · [Build and release](docs/development.md) · [License](LICENSE) · [Dictionary credits](docs/development.md#data-and-licensing)
