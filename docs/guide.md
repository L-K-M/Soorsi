# Typing with Soorsi

[Back to the README](../README.md)

## Try it

1. Install Soorsi on Android 8.1 or later.
2. Open **Soorsi** and tap **Open keyboard settings**. Enable Soorsi in Android.
3. Return to the app and tap **Choose keyboard**. Select Soorsi.
4. Try typing `Ech ha grad s Up`, `Can you send me the Rech` or `die Stras` in the test field.

Tap a suggestion to complete a word. Soorsi adds a space at the end of a message and keeps existing spaces and punctuation in place. If the suggestion replaces what you typed, for example `h3llo` → `hello`, Backspace takes your spelling back. Hold a suggestion to save it under **My words**. The spacebar confirms it.

You can leave out an umlaut while typing. For example, type `Lozarn` to see **Lozärn** or `gruezi` to see **grüezi**. Tap the suggestion to use it. When both spellings are words, typing `schon` keeps **schon** ahead of **schön**.

To change an earlier word, tap inside it or select the whole word. The suggestion bar offers alternatives, even for words Soorsi already recognizes. Tap one to replace the word and keep the surrounding spaces and punctuation. Selecting part of a word or several words brings up the [editing buttons](#clipboard-and-editing) instead.

When you tap near the edge of a letter, Soorsi also considers nearby keys. On the regular layout, if you type `wvag` with **v** just below **h** and **g** just below **t**, Soorsi can correct it to `what` when you press Space. You can still tap the suggestion with **Fix common typos** and **Learn as I type** turned off. Enter also corrects the last word when it starts a new line. When it sends or searches, the word stays as you typed it.

- Slide sideways to another letter or digit before lifting your finger to change the key. Press Backspace or Enter directly to use it.
- Hold Backspace to delete faster. Double-tap or hold Shift for Caps Lock. Press Shift and slide sideways to a letter in the same row for a single capital.
- Drag the spacebar sideways to move the cursor. On the letter layout in ordinary text fields, tap Space twice quickly after a word to insert a period and a space.
- In email fields, `@` takes the place of the comma. In web address fields, `/` takes its place. The comma moves to the symbol page. The globe opens Android’s keyboard picker.

With TalkBack or Switch Access, the same gestures are available as actions. Backspace offers **Delete word** in fields that offer suggestions, the spacebar offers **Move cursor left** and **Move cursor right**, Shift offers **Caps lock**, and the clipboard button offers **Paste**. Press Backspace right after **Delete word** to bring the word back.

## Typing settings

All five switches are on by default. You can change them independently in Soorsi.

- **Space after punctuation** adds a space after a period, comma, question mark, exclamation mark, colon or semicolon at the end of a message. Pressing space yourself won’t double it. Punctuation stays together in `?!` and `...`, as do digits in `3.14`, `4,50` and `12:30`. The English abbreviations `e.g.` and `i.e.` close up when you type the second dot, while German `z. B.` keeps its space. Enter takes an automatic space back out before the line break.
- **Fix common typos** checks the word when you type a space or punctuation, or start a new line with Enter. For example, `vool!` becomes `cool!`. Press Backspace immediately to undo the correction. You can then press space or punctuation again to keep your spelling this time.
- **Key vibration** controls feedback when tapping, holding or sliding across keys.
- **Clipboard history** lists what you copy for an hour, as described under [What Soorsi keeps](#what-soorsi-keeps).
- **Learn as I type** remembers unfamiliar words you finish three times. You can turn learning off and still use the words you saved.

Soorsi recognizes addresses starting with `https://` or `www.` and words containing `@`. In a chat, typing `@` in `first.last@example.com` removes spaces Soorsi added after the dots. An explicit space separates sentences. Press Backspace immediately to undo the join. In a chat, if you type `soorsi.ch` you may see `soorsi. Ch` until you press Space, Enter, `/`, `?` or a closing mark such as `,`, `.`, `!`, `;`, `…` or `)`. Soorsi then joins the address and keeps the capitalization you typed. This works for `.ch`, `.com`, `.net` and `.org` if you didn't press Space after the dot. For other endings, tap Backspace once just after the dot to remove the automatic space.

### How Soorsi decides

If a word appears in the English or German dictionary, any of the three phrase collections, **My words**, either side of a spelling preference or your learned words, Soorsi leaves it alone. The dialect vocabulary covers only a sample of local spellings. You can save a missing word to protect it in future.

The suggestion bar weighs how close your finger was to each letter on the current layout. For words of four letters or more it can combine two near misses. When there’s no good match, it also checks the example phrases for words with neighbouring letters. If the spelling is still unfamiliar, you can hold your typed word in the bar to save it.

Automatic correction can replace two letters in a word of four or more letters when both taps landed near the intended keys. Short words need especially close taps. Longer words allow more leeway because more letters match. Each replacement must still be a neighbouring key on the Swiss QWERTZ layout. Soorsi also checks for a single slip, adjacent letters typed in reverse order and repeated taps. If those checks are inconclusive, it looks for a missing or extra letter. Examples include `chunsh → chunsch`, `Rechung → Rechnung` and `updte → update`.

Soorsi considers word frequency and the previous one or two words. A capital `I` counts as the English pronoun, so `I ` continues with English words, while the dialect `i` is written with a small letter. An automatic change needs a strong match and a clear lead over the next candidate. For example, `trst` could mean `test` or `trat`. A tap on **r** very close to **e**, or the preceding words `das ist ein`, can give `test` enough support to win.

A single digit, comma, full stop or apostrophe can also be a slip. Soorsi checks the neighbouring letters and can correct `h3llo` to `hello` or `ti.e` to `time` at the next space or punctuation mark. It can remove a space it added itself. Pressing Space yourself keeps the words separate.

## Clipboard and editing

Tap the clipboard button at the left above the keys. The list opens in place of the letters, with your latest copy first, then pinned clips, then older copies. Tap one to insert it at the cursor or over the selection. Soorsi then returns to the keys. **ABC**, Space and the clipboard button also take you back.

![Clipboard panel with recent copies, two pinned clips and the editing buttons](clipboard.png)

- **Paste quickly.** Hold the clipboard button to paste without opening the list.
- **Pin a clip** to keep it. Tap the pin again to let it go. It then stays for another hour, so you can pin it again if that was a slip.
- **Remove a copy** with the ×. If it’s still on Android’s clipboard, it is removed there too. **Clear recent copies** at the end of the list does this for all of them and keeps your pins.

The row above the list has undo, redo, select all, cut, copy and paste. Cut and copy need a selection. The same row replaces the suggestions wherever Soorsi has none to offer: in password, number, web and email address fields, on the symbol pages and when you select more than one word. If you select a single word, the bar offers other spellings. Open the clipboard to cut or copy it.

Soorsi asks the app to do the editing. Most text fields support all six actions, but an app can ignore some of them. In a terminal only paste is available, because a terminal could take undo as a command to pause the running program.

### What Soorsi keeps

- **Recent copies** stay in memory for an hour, 20 at most. They are never saved and are gone when Android restarts the keyboard. The current clipboard then shows up again if you copied it within the hour.
- **Pinned clips** are saved in private app storage until you unpin them. They are not backed up.
- **Not listed:** text that an app marks as sensitive, as password managers do, text you copy while typing in a password or incognito field, pictures, and text over 100 000 characters. You can still paste these with the paste button.
- If an app empties the clipboard, the copy it held leaves the list as well.
- While the phone is locked, the list is empty, paste is off and new copies aren’t listed.

Not every app marks passwords as sensitive. To keep no copies at all, turn off **Clipboard history** in Soorsi. Your pinned clips and the paste button still work.

### Copies from your other devices

[Copywraith](https://github.com/L-K-M/Copywraith) keeps a clipboard history on your own server. Connect Soorsi to it, and what you copy on your computer shows up in the list on your phone, and the other way round. You don’t need the Copywraith app on your phone.

1. In Soorsi, tap **Connect to Copywraith** below **Clipboard history**.
2. Enter the server’s address, for example `192.168.1.20:3742`, and its password.
3. Tap **Connect**. Soorsi saves the connection once the server has accepted the password.

From then on, Soorsi sends each new copy that it lists to the server. The list shows the latest texts from all your devices, newest first, with your pinned clips after the first one. While it is open, it checks for new copies every five seconds.

- **What is sent:** only text you copy and that Soorsi lists. Text that is [not listed](#what-soorsi-keeps) is never sent, and neither is what you type. Pinning is not shared, but pinned text was usually copied before and was sent then.
- **How long it stays:** until you delete it. Copywraith has no one-hour limit. A password from an app that doesn’t mark it as sensitive stays on the server too.
- **Remove a copy** with the × to delete it from the server as well. Devices that already have it keep it until you delete it there. Text you starred in Copywraith has no ×.
- **Not shown:** pictures, files and text that Copywraith takes for a secret, such as a card number or an access key.
- **Without a connection,** new copies wait in memory for up to an hour. The list says when it can’t reach the server.

An address that starts with `http://`, or with nothing, sends the password and your copies unencrypted. Use it only in a network you trust or over a VPN. If your phone also uses other networks, prefer the server’s VPN or `https://` address: a home address such as `192.168.1.20` can belong to a stranger’s device elsewhere.

**Disconnect from Copywraith** ends the connection and forgets the password. What is on the server stays there.

## Split keyboard

At a keyboard width of 600 dp or more, the keys split into two groups for thumb typing. The spacebar runs across both, so you can tap, double-tap or drag it with either thumb. The suggestion bar also stays together. Folding the phone or narrowing the app window brings the keys back together below 600 dp. Wide left or right spacing counts against the split: if it would leave less than about 40 dp per key in a half, the keys stay together until there is room again.

The faint keys let you use either thumb. Tap just to the left of **H** to type **G**, or just to the right of **G** to type **H**. The same works for **T/Z**, **V/B**, the digits and symbols. The middle stays clear, so a tap there types nothing.

![Memphis keyboard with faint copies of the opposite keys, a cursor between the halves and one wide spacebar](split.png)

- Drag anywhere in the gap above the spacebar to move the cursor, even if you start on a faint key. You can keep dragging over the regular keys.
- In multiline fields with suggestions, drag up or down to move by line. The arrows show which directions are available. In a narrow gap they appear when you start dragging.
- Hold until the cursor icon shows a selection, then drag to select text. Drag back to shrink the selection. Lift to keep it. Movement and selection use the app’s arrow-key support.
- With TalkBack, open the actions on **Cursor trackpad** to move or select in each available direction.

## Keyboard height and spacing

Open Soorsi and tap **Try typing here** to see the keyboard while you adjust it. Each slider saves your choice automatically. The reset arrow beside it restores just that setting.

- **Keyboard height** changes the key height from 80% to 130% in 5% steps. The default is 100%.
- **Left spacing** and **Right spacing** move the keys and suggestions away from the edges. Each side starts at 2 dp.
- **Bottom spacing** lifts the keyboard above the bottom edge. It starts at 4 dp.

Each spacing slider runs from 0 to 64 dp in steps of 1 dp. Android uses dp (density-independent pixels) to keep distances similar across displays. In a narrow or short window, Soorsi can temporarily reduce the gaps to keep the keys usable. Your saved spacing returns when there’s room.

The keyboard stays the same height when you switch fields. The number pad uses the space of its missing row for taller keys. On short screens, Soorsi limits the maximum height to leave room for the text field.

## Keyboard themes

Tap **Keyboard theme** in Soorsi to switch designs. The change takes effect immediately and carries across apps. All five layouts have the same tap targets and keep the digits in place on both symbol pages. Key labels follow the system font size and stay inside their keys, and a long suggestion is shortened in the middle so its ending stays visible. Number and phone fields still open a dedicated keypad, which also carries the globe for Android’s keyboard picker.

| Memphis (default) | Skull Club |
| --- | --- |
| ![Memphis keyboard with bold geometric keys](memphis.png) | ![Skull Club keyboard with pixel skulls and lime numbers](skull.png) |
| **Sunset Drive** | **Bubblegum** |
| ![Sunset Drive keyboard with twin striped suns](sunset.png) | ![Bubblegum keyboard with candy colours](bubblegum.png) |

**Classic** follows the system light or dark appearance. The theme images above are generated by the Android layout tests using sample suggestions. The original 16×16 [skull artwork](../tools/skull.txt) uses five colours and is drawn at integer scale. Its PNG is checked in, so no art tools are required to build the app.

## Teach Soorsi your spellings

Use **Prefer a spelling** to pair a form you see with the version you use, for example `isch → esch`. Type `isch` to get `esch` as a suggestion. The preference also influences next-word suggestions. It never changes your text automatically. Remove the pair with the × beside it.

### Learn as I type

Finish a new word with Space, punctuation or Enter. After three uses, the spacebar briefly says **Learned** and the word. From then on Soorsi offers it as a completion and protects it from autocorrection. The first two uses count only in memory while the keyboard service is running. Deleting the space you just typed takes back a pending use. Turning learning off clears pending counts. Accepted autocorrections and suggestions do not teach the keyboard a new word. Undo a correction and finish the word again to count your own spelling.

Soorsi learns individual words of 3–32 Latin letters, including mixed-case names such as `iPhone` and `eBay`. It combines upper- and lowercase variants. Paste, existing text and words containing numbers are excluded. Use **My words** for a spelling you want to save immediately.

Open **Review learned words** to see use counts. Uncheck any words to forget and tap **Save**. To forget them all, clear the selection, save and confirm. Words approved in earlier versions also appear here.

### Optional WhatsApp import

You can also add words manually from an export, even with **Learn as I type** off.

1. Export a single WhatsApp chat **without media** and save the .txt or .zip on your phone.
2. In **Soorsi → Import from WhatsApp**, pick the file, then select your own sender label. If two people use the same label, cancel and use a different chat.
3. Check the words you want to use. Numbers indicate how many of your messages contained each word. Choose **Learn**.
4. Use **Review learned words** to manage imported words alongside words learned by typing.

The reader supports common Android and iOS UTF-8 WhatsApp timestamp formats. It uses only the first line of each recognized message with the chosen label. Quoted or forwarded content can appear under your label, so review the list. It looks for Latin words of 3–32 letters, including ß and the apostrophe in `don't`, in at least three separate messages. Media, call and deleted-message notices are ignored. It folds case and offers the 300 most frequent matches. Repeated imports keep the greater count for each chosen word. Counts boost matching completions and existing phrase predictions. They cannot trigger an automatic correction.

Choose a file up to 16 MiB. A ZIP export must contain one text file of up to 16 MiB unpacked. Soorsi skips other entries, up to 128 MiB unpacked in total. A very large chat keeps its first 50 000 different words and its first 2 048 sender labels instead of failing.

## Local vocabulary

The [dialect examples](../app/src/main/assets/soorsi.txt) are original, illustrative phrases for Sursee and the surrounding area. They include alternative spellings and mixed-language messages. The [dialect notes](../DIALECT.md) identify the five speaker-confirmed spellings and the regional sources used to check individual words. The sentences are illustrative and welcome further local feedback.

Soorsi ranks completions from all three vocabularies. It checks the preceding one or two words against [German](../app/src/main/assets/german.txt), [English](../app/src/main/assets/english.txt) and dialect phrases. After a space, phrase matches come first. Soorsi fills spare slots with common words in the likely language, or offers sentence starters when the language is unclear.

## Privacy

The keyboard runs on the device. It has Android’s internet permission for one purpose: to share copied text with a Copywraith server that you [connect yourself](#copies-from-your-other-devices). Without one it never goes online. In supported text fields it reads up to 96 characters before the cursor and up to 41 after it. To replace a word it checks the selection and the text on both sides again. Nearby letter choices are kept in memory only for the current word. Tap positions are never saved. Soorsi skips predictions, automatic spacing and corrections in password, number, URL, email address and other restricted fields, including those marked for no suggestions or no personalized learning. It relies on apps to identify those fields.

Learning also skips fields marked for search or filtering. Soorsi saves your theme, keyboard height and spacing, typing settings, manual spellings, preference pairs, pinned clips, learned words with counts and the address and password of your Copywraith server in private app storage. It stores no messages, timestamps, app names or typing history. Android lets the active keyboard read text you copy in any app. Soorsi keeps recent copies in memory for an hour, as described under [What Soorsi keeps](#what-soorsi-keeps), and sends them nowhere unless you connect a server. Optional import reads only the export you choose. Soorsi saves no sender names or copy of the file.
