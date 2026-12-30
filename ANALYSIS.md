# Soorsi review backlog

The December review notes below describe the original proposals. The integration
includes #2–22, #25–28, #30–41 and #43–56. The duplicate proposals #23, #24
and #42 were closed. #29 was left out at first to keep automatic learning quiet. Its message
came back later, on the spacebar (see below).
Use the remaining ideas as a backlog and the tests as the record of current behaviour.

## Messages on the spacebar

`Keyboard.notice()` shows a short message in place of the name on the spacebar, for 2.5 seconds or
longer if the accessibility settings ask for it. It says which word was just learned (#29) or
saved, and it covers no key and no suggestion. It moves on to the next field with the keyboard, but
ends at once in a password or private field.

Do not use a toast in the keyboard. Tried in the emulator with another app in front:

- **Android 13 and 16** never show it. The log says `Suppressing toast from package
  ch.lkm.soorsi`. Since Android 13 an app without the notification permission can show toasts only
  while it is in front itself, and a keyboard is not. The toast for a saved suggestion was lost
  this way too.
- **Android 12** shows it over the keys `x c v b n m`, for two seconds, while you type on.

Robolectric shows every toast, so the tests could not notice either.

## The system bar below the keys

Since Android 15 the window of a keyboard with this target SDK reaches down behind the system bar.
Up to 0.14.1 the bar therefore lay on the bottom row. With gesture navigation its icon for switching
keyboards covered the middle of Enter. With three buttons the whole row was covered, with Home on
the spacebar.

`Keyboard` now keeps that room free below the keys and counts it out of the screen height, so rows
and text field get the same space as on Android 14. The bar shows the background of the theme, and
its icons turn dark on light themes. Measured in the emulator on Android 14, 15 and 16:

- With gestures the bar is a `captionBar()` of 48 dp. `navigationBars()` says 24 dp. Use `systemBars()`.
- With three buttons it is a `navigationBars()` of 48 dp. In landscape on a phone the window ends
  beside the buttons, and nothing is covered.
- Up to Android 14 the window keeps the view above the bar by itself, and the view hears nothing of it.
- In landscape the window also starts beside the camera cutout, on all three.

## Review of 29 December 2026

0.14.0 contains #92–95, #98, #99, #102 and #104–112, next to clipboard sharing through
Copywraith. The duplicates #96, #97, #100, #101 and #103 were closed. Tests that
only they had moved into the versions we kept.

0.14.0 was tagged but not published. A last check found that the settings page ran off while a
finger dragged the keyboard height, if a field further down had the focus. 0.14.1 fixes that and
is otherwise the same.

### Decisions when combining them

- **`e.g.` and `i.e.`** (#98) keep the automatic space after the first dot, because a lone `i.`
  or `e.` also ends dialect sentences. The gap closes when the second letter is followed by a
  dot, like the gap in `soorsi. Ch`.
- **Enter** (#95, #103) corrects only when it writes a line break. Send, Go and Search deliver
  the word as typed, with exactly one editor action.
- **Undo for Delete word** (#104, #100) compares the text on both sides and stays within the
  documented 96 characters before and 41 after the cursor.
- **The limit of 512 per learned word** (#107, #96, #101) is checked where the count is written.
  `canRemember()` may still use an older snapshot.
- **A capital `I`** (#108) puts English followers first. A dialect sentence that starts with
  `I de` now shows `de` in second place. Automatic correction is not affected.
- **The typing sample** (#105) sits above the size sliders. The settings page scrolls a focused
  field above the keyboard when it opens. The sliders are then behind the keyboard until you
  scroll. After that the page stays put, even if the keyboard changes its height.
- **Held Backspace and the Shift slide** (#112, #110) both finish work when a key is released.
  `EditorReadTest` slides from Shift right after a held deletion, also with a second thumb.

- **Slides stay in one row.** From Shift that reaches `Y` to `M`. A finger that moves up to `K`
  cancels the slide and types nothing, like every slide to another row. Letting a Shift slide
  reach every letter would need a hit test across the rows in `slideOrHold`.

Still to try on hardware: the themed icon in a launcher, #102 on a foldable of about 600 dp, and
the theme dialog with a D-pad.

### Additional work

- **Reads during a held Backspace.** #112 leaves only Delete keys in a burst, except while new
  words wait to be learned: `undoBoundaryLearning()` then still reads the selection and the text
  before the cursor for every repeat. Collect the deleted boundaries and settle them once.
- **Spacing when replacing a selection.** Select `wor` at the end of
  `hello wor` and tap a period. Decide when to add a following space based
  on the resulting text. Cover text on the right, existing whitespace,
  a second Space, Backspace, sentence capitals, disabled spacing and
  restricted inputs. Keep the selection guard on automatic corrections.
- **Clipboard expiry.** In the existing startup test for `Clips.read`, add
  missing and future timestamps and clock changes in both directions.
  The system timestamp estimates the age once. Elapsed time then governs
  pruning. Decide how to handle unknown age without extending the promised
  retention period. Test across service recreation and an expired copy.
- **Removing clipboard entries.** Check whether a removal announcement and
  a more explicit label for Clear prevent accidental loss. Undo would keep deleted
  content in memory longer. Decide that retention policy before prototyping
  undo. Never overwrite a later copy or revive a sensitive or expired item.
- **Sender picker.** If labels alone are ambiguous, count accepted messages
  per label in the bounded discovery pass. Keep the exact sender key separate
  from the translated count and preserve the selection on rotation. Use
  synthetic names, group notices, tied counts and the sender limit. Keep word
  extraction in the second pass for the selected sender only. Retest the
  different failure messages from #94.
- **Wide screens.** #102 checks the space available for the narrower keys.
  Separately measure thumb reach and the centre trackpad at 600, 780 and
  1200 dp with zero and maximum margins. Compare the current fixed-width
  halves with a bounded gap. Check projection at the inner edge and the
  numeric layout before changing the split rule.
- **Reproducible tests.** Record which runtime artifacts the Robolectric
  SDK matrix downloads on a clean runner. Test a warm cache with the same
  sources and SDKs. Keep dependency fetch failures distinguishable from
  assertion failures in the report.

## Soorsi 0.11.0 integration

The second review contributed #58–77 and #79–91. The domain fix from #90
uses the existing cursor check to avoid duplicate spaces and keeps the casing
from #59. It also covers the ellipsis and undo cases from the alternative #78.

The combined tests cover interactions between the changes.

- Cancel held keys and slides before reusing a keyboard in another field.
  A password field must lose the Delete word action, even if it has the same
  Enter key. Respect the app’s request for a newline over a custom action.
- Refresh a tapped word when a selection collapses at its start. Checking
  only the text before the cursor can leave the replacement target stale.
- Skip the learning checks on Backspace when there are no pending words.
- Check that all three actions in the saved words dialog fit at 320 and 780 dp
  in English and German. A slide should give one tick at the new key.

## Integration checks from the first review

The following checks matter even where Git combines the files cleanly.

- **Suggestions.** #28 handles existing spaces, punctuation and unusable cursor positions.
  Carry over the typed-input test from #4 and the cursor-move test from #6. Preserve the
  checks on both sides of a replacement when applying the editor-read changes in #32.
- **Undo and addresses.** Test #7 with a different field and #37 with a restart of the same
  field. Try two web fields with identical metadata before relying on that distinction.
  #8 constructs a two-field `AutoSpace` that #49 replaces. Shorten the tracked address as
  well as the suffix on Backspace. Check sentence breaks, capitalized names and cursor moves.
- **Typing and gestures.** Combine the overlapping touches in #33 with the gesture changes
  in #43–#46. Test a second finger during a held key and a slide towards Send. #53 gives
  keypad punctuation the control style. Check that #33 and #46 still treat these keys as
  characters when two touches overlap or a finger slides onto punctuation.
- **Accessibility.** Keep the actions from #50 and the Shift state from #52 in one
  `onInitializeAccessibilityNodeInfo` override. Check for duplicate speech with #20 and
  #45. Preserve the bitmap cache in #20. For #32, refresh after an accessible cursor move
  as well as after a drag. Keep the field boundary checks in #34. Update every test listener
  for the callbacks in #15, #22, #32 and #50.
- **Dictionary and import.** Use the reader from #26 with the generator, assets and
  dictionary tests from #48. Combine the three changes to `WhatsApp.accept` in #39–#41
  using the tested resolution on those PRs. Recheck accents, skipped notices and the
  count of a known word after the import limit.

## Mistral-5-nano review

Changes implemented in open pull requests, not merged by this review:

- [#5](https://github.com/L-K-M/Soorsi/pull/5) uses “Löschtaste”, “Eingabe” and “Vorheriges”
  for Backspace, Return and the previous field. The length limit now says “40 characters”
  in English and “40 Zeichen” in German. The 0.7.0 privacy text and “Tastaturdesign” stay.
- [#17](https://github.com/L-K-M/Soorsi/pull/17) cancels a key press when a finger slides
  off sideways. A separate test explicitly reapplies the saved height at two screen sizes.
- [#18](https://github.com/L-K-M/Soorsi/pull/18): Setup screen — real bold typeface for the
  app title (replacing fake bold), removed redundant `updateSetup()` call from
  `onWindowFocusChanged`, and added a gesture hint below the test field explaining spacebar
  drag and backspace hold (EN/DE).
- [#19](https://github.com/L-K-M/Soorsi/pull/19): Haptic controls — added a "Key vibration"
  toggle switch (EN/DE) backed by a new `Preferences.haptic()` setting, and a light haptic
  tick per step when dragging the spacebar to move the cursor.
- [#20](https://github.com/L-K-M/Soorsi/pull/20): Accessibility and performance — announce
  "Shift on" / "Shift off" / "Caps lock on" via `announceForAccessibility()` on user-initiated
  shift toggles, and cache the SKULL theme skull bitmap in a static field so it is decoded
  only once.
- [#60](https://github.com/L-K-M/Soorsi/pull/60): Split-mode spacebars — the two spacebars
  shown side by side at widths ≥ 600 dp now carry distinct TalkBack labels ("Left space" /
  "Right space", "Linke Leertaste" / "Rechte Leertaste" in German) instead of both reading
  "Space". Labels update in `onMeasure()` when the split state changes; cursor actions are
  retained on each. Robolectric tests cover English and German at split and phone widths.
  Superseded in 0.12.1, where a single spacebar crosses the split.
- [#61](https://github.com/L-K-M/Soorsi/pull/61): Focus ring vs pressed face — `Key.onDraw()`
  no longer passes `isPressed() || isFocused()` as the pressed-state flag, so a D-pad- or
  TalkBack-focused key no longer renders with the pressed face. A distinct focus ring (rounded
  outline in the theme's ink color) is drawn when a key is focused but not pressed, across all
  five themes.
- [#64](https://github.com/L-K-M/Soorsi/pull/64): Haptic on accessibility activation —
  `Key.performClick()` (the TalkBack / Switch Access / D-pad path) now emits a `KEYBOARD_TAP`
  haptic tick when haptic feedback is enabled and the key is not already pressed, matching the
  feedback a physical touch press gets.
- [#71](https://github.com/L-K-M/Soorsi/pull/71): Suggestion keys announce as suggestions —
  suggestion strip keys now set their content description to "Suggestion: [word]"
  ("Vorschlag: [word]" in German) when they have text, so TalkBack users understand the key's
  purpose. Empty slots stay INVISIBLE as before.

Remaining future work from this review:

### Localization

- Non-CLASSIC themes (Memphis, Skull Club, Sunset Drive, Bubblegum) use fixed colors and do
  not adapt to dark mode. Only Classic follows the system day/night appearance. A MEMPHIS or
  Bubblegum keyboard in dark mode is glaring. Add night variants for each theme's background
  and ink colors, selected via `uiMode` configuration.
- German `languages` label mixes Swiss German ("Soorsidütsch") with standard German
  ("Deutsch") and English. This is intentional branding but worth confirming with native
  speakers.

### Performance

- Key cap vector art (`KeyArt.cap()`) is redrawn on every `invalidate()`, including press
  state changes. Measured later (see "Typing latency, measured from one script" above): a
  pressed letter key is 4 Canvas calls and typing invalidates only that key, so caching bitmaps
  per theme, face, digit, pressed state and size would cost memory for a change nobody can feel.
  Keep this only if a profiler on a low-end phone shows drawing time in a full redraw (theme
  change or height change), which is the only path that redraws all 59 views.
- `Prediction.suggest()` iterates all seed entries and probes the sorted index on the main
  thread per keystroke. Measured at 11.6-14.1 us and ~2 KB per keystroke in a warm JVM
  ("Typing latency, measured from one script" above), with one-letter prefixes at 33-55 us.
  Answer the low-end question with a phone trace before adding a background computation with a
  generation counter.
- The `Prediction` model (~1.6 MB `words.bin` loaded into memory) is never released.
  Override `onTrimMemory()` to drop the model under memory pressure and reload lazily.
- `SoorsiService.refresh()` called `ic.getTextBeforeCursor(96, 0)` on every keystroke — an
  IPC round-trip to the input connection — and a word ending asked for the text up to three
  times. Done in [#32](https://github.com/L-K-M/Soorsi/pull/32), which measures the counts.
- `Prediction.Context.parse()` ran a regex split (`[^\p{L}'’]+`) on every prediction request,
  allocating a new array each time. Done in [#16](https://github.com/L-K-M/Soorsi/pull/16):
  a backward scan instead, 1368 → 168 bytes per call.
- [#20](https://github.com/L-K-M/Soorsi/pull/20) caches the skull bitmap across theme changes.
  Check memory use before extending the cache to whole `KeyArt` instances.

### Features

- Done in 0.13.0. No clipboard access (long-press or dedicated key to paste). Standard keyboard feature.
- No gesture/swipe typing. Complex to implement well; nice-to-have.
- No emoji key or panel. The symbol layers have punctuation and math symbols but no emoji.
- No bulk "clear all" for manually added "My words" — chips can only be removed individually.
  WhatsApp imports have a forget-all flow; manual words do not.
- No custom delimiter after suggestion tap — suggestions always insert a trailing space.
- No export/import of personal vocabulary (My words, spelling preferences, WhatsApp counts).
  Users lose custom vocabulary when switching devices. Add JSON export/import.
- No per-app or per-input-type keyboard settings. Height, theme and typing toggles are global.
  Consider per-app overrides for height (e.g. taller in messaging, shorter in browsers).

### Visual and layout

- Layer switch labels are cryptic: "?123" (ABC→symbols), "=<" (symbols→more), "123"
  (more→symbols). Content descriptions are proper but the visual labels could be clearer.
- The space bar displays "Soorsi" as visual branding. Content description is "Space" so
  accessibility is correct, but some users may find the branding distracting.
- Minimum keyboard row height is 28dp at 80% on short screens, below the 48dp touch-target
  guideline. Acceptable tradeoff for a keyboard; users can increase height via the slider.
- Memphis zigzag/checker and Bubblegum heart decorations crowded the "Soorsi" label on narrow
  screens and at large font scales. Done for all five themes in
  [#85](https://github.com/L-K-M/Soorsi/pull/85) (`KeyArt.roomForStickers`).
- Done in 0.14.0 (#99). Theme picker swatches use a generic semi-transparent blue pressed overlay (`0x22007881`)
  that doesn't match any theme's pressed color. Use a theme-appropriate pressed tint.
- No visual indicator of the current input layer (ABC vs symbols vs more). Consider a subtle
  background tint on the active layer's mode key.
- Spacebar drag-to-move-cursor uses a fixed 14dp step, which feels inconsistent across
  screen densities. Make the step proportional to key width or use velocity-based movement.
- In split mode, keys are visually redistributed to left and right halves via margin and
  weight changes, but the view hierarchy order (and thus TalkBack focus order) remains the
  original left-to-right addition order. Verify that focus traversal matches visual layout
  in split mode; may need explicit `nextFocusLeft`/`nextFocusRight`/`nextFocusUp`/
  `nextFocusDown` settings or view reordering.

### Code quality

- `startActivityForResult` / `onActivityResult` are deprecated; the Activity Result API is
  preferred. Low-priority refactor.
- The settings screen is built programmatically in Java rather than XML, preventing Android
  Studio layout preview. A rewrite to XML would be a large refactor.
- Scoring constants in `Prediction.java` (255, 350, 520, 410, etc.) are undocumented. A
  comment block explaining the scoring tiers would help future maintainers.
- `KeyArt.java` is a god class (299 lines) with large switch statements for all five themes.
  Extract each theme into its own renderer class implementing a common interface.
- No ProGuard/R8 rules. The binary dictionary format and reflection usage in tests may break
  with minification. Add rules for release builds.
- `SoorsiService.java` (334 lines) tightly couples input connection handling, predictions,
  auto-space, undo and keyboard events. Extract auto-space and undo logic into separate classes.
- `Keyboard.java` (1576 lines) holds the view, every key layer, the clipboard panel, the split
  layout and the touch handling of `Key`. Consider moving the panel and `Key` into their own files.
- Many magic numbers throughout the codebase (14dp cursor step, 400ms double-tap, 64ms repeat,
  96 context chars, various scoring values). Extract named constants.

## Delight and polish

These are optional enhancements to make the keyboard feel more premium and delightful:

- **Theme transition animation**: cross-fade or slide between themes (0.2–0.3s) instead of
  instant switching. Feels more polished.
- **Key press ripple/particle effects**: subtle theme-appropriate feedback on key press
  (e.g. confetti for Bubblegum, sparks for Sunset Drive). Respect reduced motion settings.
- **Suggestion bar slide-in animation**: slide suggestions in from bottom or fade in when
  they change, instead of appearing instantly.
- **Custom key sounds**: optional audio feedback (typewriter clicks for Classic, pops for
  Bubblegum). Complements the existing haptic feedback.
- **Animated spacebar**: subtle idle animation (breathing gradient, scrolling pattern) when
  the keyboard is idle. Respect reduced motion.
- **Long-press period key for punctuation menu**: popup with `!`, `?`, `...`, `…` for fast
  access without switching layers.
- **Swipe down on suggestion bar to dismiss**: temporarily collapse the suggestion bar to
  reclaim vertical space. Tap or type to restore.
- **Quick settings from keyboard**: long-press the globe key to show a quick settings bottom
  sheet (theme, height, toggles) without leaving the keyboard.
- **Loading state for suggestions**: show subtle skeleton dots in suggestion slots while the
  prediction model loads on first keyboard open.
- **Easter eggs**: small surprises for power users (e.g. typing "soorsi" five times triggers
  confetti; rare dialect words get a special highlight).
- **Drag the suggestion bar to move the cursor**, with the same 14 dp step the spacebar uses.
  The strip is the other wide, dead area of the keyboard, and thumbs already rest there.
- **A narrower fourth slot for the typed word**, so a strip with one or two alternatives does not
  look unfinished (`gschribe` currently fills one slot of three).
- **A first-run undo hint** where the correction happens: a short "Space corrected wvag to what ·
  Backspace undoes it" the first three times, instead of leaving the gesture to the README.
  `Keyboard.notice()` can say it on the spacebar, if the text is short enough.
- **A haptic tick when a spacebar drag reaches the start or end of the text**, so a drag that
  stops moving says why instead of feeling broken. It is cheap: the drag already knows the
  boundary from the editor read it makes per step.
- **Customizable accent color**: let users pick an accent color that overrides each theme's
  primary color for personalization.

## Speed and allocation review

The numbers below come from the four pure-Java engine classes (`Prediction`, `SwissKeys`,
`Vocabulary`, `AutoSpace`) compiled with `javac` (JDK 17) and driven with the checked-in assets,
replaying synthetic messages one keystroke at a time: `System.nanoTime` for time and
`com.sun.management.ThreadMXBean.getThreadAllocatedBytes` for allocation, which is deterministic
where wall clock is not. They are JVM numbers. A phone is slower, but the sizes follow object and
call counts, so the direction and the rough proportion carry over.

Baseline on `82985d0`: building the model allocated 10.65 MB and retained about 10 MB, load took
7.8 ms warm (104 ms on a cold JVM), a parse-plus-suggest keystroke cost 23-29 us and 1554 bytes of
which `Context.parse` was 1368, one-letter prefixes cost 35 us (`a`), 69 us (`s`), 42 us (`e`) and
72 us for `s` with 300 learned words, and a space or punctuation keystroke asked the editor for its
text up to three times and parsed it twice.

Open pull requests from this review, not merged by it:

- [#16](https://github.com/L-K-M/Soorsi/pull/16): `Context.parse` reads the last two words with a
  backward scan instead of splitting the whole 96-character window. 1368 → 168 bytes and
  0.98 → 0.61 us per keystroke, with a 411 336-input differential run proving identical output.
- [#32](https://github.com/L-K-M/Soorsi/pull/32): one editor read per keystroke instead of up to
  three, and a spacebar drag without a caps query per 14 dp step. A counting `InputConnection`
  test: a correcting punctuation keystroke went from 5 queries to 3, a plain space from 2 to 1.
- [#26](https://github.com/L-K-M/Soorsi/pull/26): the word index stays one character blob instead
  of 240 744 strings. 10.65 → 6.98 MB allocated, 9.96 → 4.07 MB retained, load 7.8 → 3.4 ms, at
  about 140 bytes more per keystroke because a winning spelling is decoded on demand. Of the
  remaining allocation one 1.6 MB buffer copy is transient, forced by `minSdk 27` having no
  `readAllBytes`.

Each of the three ran `testDebugUnitTest lintDebug assembleDebug` green on its head commit
([#16](https://github.com/L-K-M/Soorsi/pull/16) 58 tests, [#32](https://github.com/L-K-M/Soorsi/pull/32)
58, [#26](https://github.com/L-K-M/Soorsi/pull/26) 64) with the same eight pre-existing lint
warnings as `main`. These are local Gradle runs. The revised reader closes the index stream
and rejects malformed records and impossible entry counts. A separate JDK 17 run combined
the reader at `3f9caaa` with the assets and tests from #48 at `c0f5315`. All 23 tests passed.

Remaining work, each with the measurement that justifies it:

- Measure cold and warm prediction latency and allocations on a low-end Android device.
  Use the prefixes `a`, `s` and `e` with 300 synthetic learned words. Compare the top three
  results across all three languages before changing the ranking or caching predictions.
- The largest remaining per-keystroke allocation is `corrections()`, which builds a `String` for
  every slip it probes: about 1400 bytes for a three-letter prefix, and most of the ~1500 bytes a
  keystroke allocates. Probing the sorted index with a `char[]` key would remove it; after
  [#26](https://github.com/L-K-M/Soorsi/pull/26) the comparison already walks characters, so the
  change is smaller there. Measured later at 1756-2223 B per keystroke, and 22-47 KB for a
  replacement tap, which is the same `String`-per-probe pattern; see "Typing latency, measured
  from one script" for the seed-index obstacle that keeps this from being a small change.
- `Keyboard.start()` rebuilt all 59 views on every `onStartInputView`, so moving between two text
  fields paid for a full rebuild. Done in [#75](https://github.com/L-K-M/Soorsi/pull/75): the rows
  are kept when the layer, the editor action and the address key are unchanged, and three tests
  assert view identity, the rebuild on a new action or address key, and the kept keyboard's
  capitalisation and cleared suggestions. A device check that the keyboard window no longer
  flickers on a field switch is still worth having.
- `applyTheme()` re-styles every key with `setTypeface`, `setPadding`, `setTextColor` and
  `invalidate`, each of which can request a layout pass. Batch it into one pass.
- The height slider writes SharedPreferences on every 5 % step, so one drag rewrites the XML
  eleven times on the main thread. Keep the live preview and persist when the drag ends.
- Check rotation and unfolding on a device. Compare the resulting row heights with a keyboard
  opened in the new orientation, including the 70 % cap. The explicit `applyHeight` test in
  #17 covers the calculation only.
- The unit-test allocation meter is HotSpot-specific and has to be reached by reflection, because
  unit tests compile against `android.jar`, which has no `java.lang.management`. Reuse the pattern
  in `ParsePerformanceTest` for further allocation work.

Other findings from this pass that the sections above do not cover:

- Combine the dialog surfaces in #35 with the slider colours in #51. Check contrast in
  light and dark mode after applying the new height layout in #56.
- Done in 0.14.0 (#111). The launcher icon is the raw vector `@drawable/soorsi`: no adaptive icon and no monochrome layer,
  so Android 8+ letterboxes it inside a white circle and themed icons cannot use it.
- On the symbol pages the rows hold 11, then 10, then 7 keys plus two 1.6-weight controls, so key
  columns drift between rows. The letter pages (11/11/8 + 2) look settled by comparison.
- At unfolded widths (780 dp) keys stretch with no maximum width; a centred block of phone width
  would read better on the Mate XT.
- Check Bubblegum and Sunset ornaments against three long suggestions. The Memphis check
  below found no overlap at 38 and 50 dp.
- Empty suggestion slots are `INVISIBLE`, so the bar reads as decoration until a word appears and
  nothing marks where a tap completes a word. The slots also carry no role or hint for TalkBack.
  A subtle divider or persistent pressed affordance could show the three targets without flattening
  the themes.
- Check the number pad globe from #11 with the punctuation styling in #53. Verify that
  the smaller bottom-row keys remain easy to tap.
- `ChatImport.pickFile()` sends `*/*` together with `EXTRA_MIME_TYPES`; providers that ignore the
  extra show every file, and picking a PDF ends in "Couldn't read this chat".

## Typing latency, measured from one script (deepseek-4-1-flash-speed review)

Baseline: `main` at `745c895`, 225 unit tests green and 78 Robolectric previews. The engine
numbers come from `python3 tools/latency.py`, added in
[#69](https://github.com/L-K-M/Soorsi/pull/69): it compiles `Prediction`, `Words`, `SwissKeys`,
`Vocabulary`, `WordTaps`, `AutoSpace` and `WordLearner` with JDK 17 together with
`tools/latency/Bench.java`, replays four synthetic dialect, German, English and mixed messages
one character at a time on the checked-in assets, and needs no Gradle slot, Android SDK or
network. Allocation comes from `ThreadMXBean.getCurrentThreadAllocatedBytes`, which is
deterministic where wall clock is not.

| Measurement | Result |
| --- | --- |
| Model construction | cold 20.9 ms, warm 3.9-5.3 ms, 7.3 MB allocated, 3.66 MB held after GC |
| One keystroke (`Context.parse` + `suggest`) | 11.6-14.1 us, 1756-2223 B |
| One-letter prefixes, 300 learned words, two preference pairs | `a` 46.7 us, `s` 55.3 us, `e` 33.2 us, 920-968 B |
| Two-letter prefixes | 6.6-11.5 us, ~1 KB |
| Replacement tap (`replacements`) | 55-151 us, 22-47 KB |
| Automatic correction on Space | 2-9 us, 1.6-4.6 KB |
| Dictionary `find`, 120 462 entries | 0.09 us, 0 B |
| Prefix scan (`a`, `s`, `e`) | 17-32 us, 16 B, 6 852-12 203 matches |
| `Context.parse` of a 96-character window | 0.05 us, 184 B |

View, drawing and editor-query counts come from a temporary Robolectric test in the same
checkout (built the real IME, counted views, counted Canvas calls with a `Canvas` subclass and
`InputConnection` queries with an `InputConnectionWrapper`, dispatched real `MotionEvent`s at a
real spacebar). It is not committed because its millisecond timings describe Robolectric's
software rasterizer rather than a phone, so treat those as upper bounds and the counts as the
portable part:

| Measurement | Result |
| --- | --- |
| Views in the input view | 59 (bar, 3 suggestions, digit row and four key rows) |
| Full keyboard draw | 95 Canvas calls (Classic) to 252 (Skull Club); 2.2-4.1 ms in software |
| One pressed letter key | 4 Canvas calls, 62 us in software |
| Editor queries per keystroke | 3 (text before, selection, text after) |
| Editor queries per spacebar drag step | 2-3; 21 for the six-step drag measured |
| Editor queries per drag release | 3 |
| Field switch between two ordinary text fields | 59 views rebuilt before [#75](https://github.com/L-K-M/Soorsi/pull/75), 0 after |

What these settle, so nobody re-derives them:

- **The ranking engine is not a bottleneck.** 13-16 us and ~2 KB per keystroke, 0.05 us to
  parse the window, 0.09 us and zero allocation per dictionary lookup, and 7.3 MB built in
  4-21 ms on the loader thread. Moving `suggest()` to a background thread or caching its
  results needs a phone measurement first, not a redesign.
- **Caching key cap bitmaps is not worth doing.** A pressed letter key costs 4 Canvas calls and
  typing invalidates only the pressed key, so the "largest remaining drawing-performance win"
  in the Mistral-5-nano section below is really a full redraw only on a theme or height change.
  Drop that item rather than spending memory on bitmaps per theme, face, digit, pressed state
  and size.
- **Replacement taps are the allocation outlier**, not the keystroke path: 22-47 KB per call,
  because `replacements()` and `corrections()` build one `String` per one-edit probe. The
  dictionary search is already about half of the 55-151 us, so a `char[]` probe path through
  `Words.find` plus a string-free seed check would remove the allocation but barely move the
  time. The seed check is the hard part: `seeds` is a `LinkedHashMap<String, Seed>` and its
  iteration order decides ties, so keeping the map and adding an allocation-free char[] index
  next to it (open addressing with char comparison) is the shape of that change.
- **The number-pad and symbol-page column drift, and the 5/6 split of the letter rows, are
  already recorded in the Mistral-5-flash-split section above.** Measured here only as
  confirmation: the split halves keep their own key width (`wide.png`), and the number pad's
  bottom row (4 x 2/3 + 2/3 + 1 + 1 = 4.67 key units against 5) widens `0` against the `2`
  above it.
- **Spacebar drag steps are the worst interactive path in the editor contract.** Each 14 dp
  step asks the editor 2-3 questions (`atEdge`: selection plus the text in the direction of
  travel, and the text behind when nothing is ahead), so a ten-step drag is up to thirty
  cross-process round trips on the thread that must answer the next key. A cached window of
  text read once per drag was implemented and abandoned in this review: it needs
  `onUpdateSelection` to confirm the cursor landed where the step predicted, and Robolectric
  (and any app that does not deliver selection updates) leaves
  `KeyboardTest.draggingSpaceNeverLeavesTheField` sending an arrow key at the text boundary,
  which would move the focus out of the field. Any future attempt must keep that safety property and be checked on a device.

Bugs and qualities found in this pass that the sections above do not cover:

- **A replacement could be a case-only change.** `Ech ha grad gschribe`, tap the word, and the
  single suggestion was `Gschribe`, from a fallback that fills the first free slot with the word
  recased. Fixed in [#84](https://github.com/L-K-M/Soorsi/pull/84): the twin is kept next to a
  real alternative (`Update` -> `Updates, Updated, update`) and for words Soorsi does not know
  (`flürrixhüüsli` -> `Flürrixhüüsli`), and a known word with nothing else now leaves the strip
  empty instead of offering itself.
- **The third replacement slot is often empty**: `gschribe` -> `[Gschribe, , ]`, `Laptop` ->
  `[Laptops, laptop, ]`. Two filled slots out of three makes the strip look unfinished.
- **`Soorsi` -> `[Door, Soot, soorsi]`.** A one-edit dictionary probe outranks the keyboard's own
  name, and the two suggestions are unrelated words rather than spellings of the same word.
  Confirmations (`CONFIRMED`) and personal spellings could keep the typed spelling first.
- **`getSelectedText` is queried on every keystroke** even while the last selection callback said
  there is no selection. Dropping that query would take a keystroke from 3 editor round trips to
  2, but only if the app delivers `onUpdateSelection` reliably — the same dependency that made
  the drag window unsafe, so it needs a device check rather than a test here.

Open pull requests from this pass:

- [#69](https://github.com/L-K-M/Soorsi/pull/69) adds `tools/latency.py`, `tools/latency/Bench.java`
  and the "Latency" section of `docs/development.md`, so the table above can be reproduced with
  one command. No app code changes.
- [#75](https://github.com/L-K-M/Soorsi/pull/75) keeps the 59 key views when `onStartInputView`
  moves between two fields with the same layer, return action and address key, refreshing only
  the bar, the field's capitalisation and the cleared suggestions. A different action or address
  key still rebuilds. Three tests pin the reuse, the rebuild and the kept keyboard's caps.
- [#84](https://github.com/L-K-M/Soorsi/pull/84) stops a tapped word that Soorsi knows, with no
  alternative spelling, from answering with itself in another case. Two `PredictionTest` cases
  cover both directions, and restoring the old fallback makes one of them fail.

Verified with the shared Gradle wrapper: 228 tests green for #75 and #69's branch needs no test
run, 227 for #84 (225 on `main` plus its two), and `lintDebug` green with the same six
pre-existing warnings. Not verified on a device; all input
is synthetic and the bundled example phrases.

## Step 5 review changes

These changes are implemented in open pull requests, not merged by this review:

- [#4](https://github.com/L-K-M/Soorsi/pull/4): accepting a completion before existing whitespace no longer inserts a second space.
- [#10](https://github.com/L-K-M/Soorsi/pull/10) refreshes sentence case after punctuation even when automatic spacing is off.
- [#6](https://github.com/L-K-M/Soorsi/pull/6): suggestions are hidden at mid-word cursors and over selections where replacement is not allowed.
- [#8](https://github.com/L-K-M/Soorsi/pull/8): Backspace can retry a partially typed recognized domain ending without deleting the original automatic space.
- [#7](https://github.com/L-K-M/Soorsi/pull/7): regression coverage for editor actions, rejected actions, no-enter-action fallback, numeric/phone/date opt-outs and restart cleanup.
- [#9](https://github.com/L-K-M/Soorsi/pull/9) tests the 0.7.0 handling of malformed learned and legacy word counts alongside valid entries.

All six changes together passed 64 tests, lint with eight warnings and debug assembly on a
temporary integration branch. The reviewer also generated 32 previews.

## Mistral 5 Flash typing review

- [#14](https://github.com/L-K-M/Soorsi/pull/14) drops a partial emoji at the start of the
  96-unit UTF-16 window from both the expected and editor text. Undo and automatic spacing
  then agree on the cursor context.
- [#15](https://github.com/L-K-M/Soorsi/pull/15) turns two spacebar taps within 400 ms on
  the letter layer into a period and a space. The shortcut skips restricted fields and falls
  back to an ordinary space when the selection or text changes or the editor refuses deletion.

## IME editing and field behavior

- Number, phone and date/time fields currently share `123+*`, `456-#`, `789,/`, `.0:`. Add a
  phone-specific variation only after checking platform expectations: convenient `+ 0 * #`,
  parentheses and pause/wait without taking space from decimal or signed-number entry. Keep
  predictions, corrections, automatic spacing and personal vocabulary disabled in every variant.
  Cover narrow and landscape layouts with Robolectric.
- Done in 0.13.0. The keyboard has no select-all, cut, copy or paste actions. Add a compact keyboard-tools surface
  using `InputConnection.performContextMenuAction`, with correct enabled states and no action when
  the connection is unavailable. Test selection/cursor behavior and keep the main layout uncluttered.
- `joinDomain` lowercases the typed suffix, so `Example.Ch ` becomes `example.ch `. Preserve the
  user's casing while keeping recognized endings case-insensitive. Open as
  [#59](https://github.com/L-K-M/Soorsi/pull/59); two tests currently pin the lower-cased result
  (`backspaceCanRetryAPartialDomainEnding`, `onlyJoinCompletedDomainEndingsAfterAnAutomaticSpace`)
  and have to change with it. [#59](https://github.com/L-K-M/Soorsi/pull/59) and
  [#78](https://github.com/L-K-M/Soorsi/pull/78) edit the same `joinDomain` line: keep both, i.e.
  `pending.suffix() + text + (space ? " " : "")`.
- Globe intentionally opens Android's input-method picker. If adding a long-press direct-next-IME
  shortcut, retain an accessible picker action and test `supportsSwitchingToNextInputMethod`.

## Settings, import and privacy

- [#25](https://github.com/L-K-M/Soorsi/pull/25) covers rotation and unfolding in memory.
  Decide whether the import should restart after process death. Test a missing URI grant,
  cancellation and a failed read. Keep sender names, message bodies and unapproved words
  out of persistent state.
- My words and spelling preferences are removed immediately by a chip's close icon with no Undo.
  Add a short Undo that restores the exact word or pair. Keep the existing explicit confirmation
  for forgetting all imported words, and do not retain message context.
- Clipboard history arrived in 0.13.0: in memory for an hour, pins saved on request, sensitive and
  locked-device copies left out. Since 0.14.0 it can share copies through the user's own Copywraith server,
  which is the only reason for the Internet permission. Text expansion and one-handed layouts are possible
  future conveniences, but each needs an explicit local-storage, expiry and discoverability design. Do not add
  cloud suggestions, other network use or automatic learning to implement them.

## Prediction, spelling and typing comfort

- [#2](https://github.com/L-K-M/Soorsi/pull/2) keeps an exact spelling preference visible
  among competing completions. [#3](https://github.com/L-K-M/Soorsi/pull/3) preserves
  phrase capitalization in tappable typo suggestions. All 11 prediction tests passed with
  both Astra 6.3 changes together.

- The keyboard has no emoji input method — no emoji key, panel, or long-press variants. Users must
  switch to another keyboard to type emoji, breaking flow in multilingual conversations. Any emoji
  solution must remain offline and avoid network permissions.
- `AutoSpace.shouldAdd` adds a transient space after a bare digit token before `.`, `,` or `:`
  (e.g. typing `12:` produces `12: ` until the next digit triggers `joinsNumber` to remove it).
  The final result is correct, but the intermediate state is visible if the user stops mid-number.
  A fix could skip the space when the token is all digits and the mark is a numeric separator,
  but must preserve sentence-ending periods after numbers (e.g. "I have 3. Next").
- JVM measurements of the ranking engine are in the "Speed and allocation" section: a warm
  keystroke costs 23-29 us and 1554 bytes, and one-letter prefixes stay under 75 us even with
  300 learned words. What is still missing is the same measurement on a low-end Android target,
  where ART and its string overheads decide whether a frame is missed. Retain the bounded
  design until that shows otherwise.
- Suggestions shorten in the middle below an 11 sp floor once #55 merges; the accessible name and the committed word stay whole. Still to check on a device: 780 dp, German and English at large font scale, and three saved compounds with the same first 15 letters.
- #39 covers precomposed Latin letters and internal apostrophes. Check decomposed umlauts
  with local speakers and compare them with precomposed forms across three synthetic
  messages. Keep exclusions for identifiers, links and attachments.
- Empty context always returns Ech, Ich, I. Explore applying explicit preferences to those slots without duplicates or changing defaults. Test shift state, preference removal, and absence of personal suggestions in restricted fields.
- A reversible way to keep a spelling after undo could save repeated visits to My words. Prototype an explicit save action after undo only, with no automatic learning, no retained message context and no action in restricted fields. Verify normal Backspace and separator retry remain one tap.
- Check long spelling pairs in MainActivity chip removal with TalkBack and large fonts. Keep the close action reachable and announce both forms. Avoid adding permanent controls to the compact typing surface.

## Visual and accessibility verification

- The five themes share stable tap targets and a permanent digit row. Preserve that consistency.
  Render 320 dp, ordinary phone, landscape/split-screen and unfolded widths in light/dark themes,
  English/German and large font scale after any keyboard or settings change.
- Checked-in theme previews were visually coherent at phone width. Programmatic checks of the
  settings/Classic palette found text contrast from 6.18:1 (light) and 6.41:1 (dark) for the tested
  pairs. Recheck after palette changes; screenshots alone do not prove contrast.
- Real-device validation is still needed for IME insets, touch comfort, TalkBack focus order,
  hardware keyboard behavior, rotation/unfolding and editor-specific actions. Robolectric previews
  cannot establish those qualities.

## Glm-5-3-flash review

Changes implemented in open pull requests, not merged by this review:

- [#11](https://github.com/L-K-M/Soorsi/pull/11): the number pad gains the globe key, so number,
  phone and datetime fields can open Android's keyboard picker without leaving the field; the
  keypad's punctuation keys give up a little width to keep erase and enter comfortable.
- [#12](https://github.com/L-K-M/Soorsi/pull/12): the distinct saved-pair validation. Damaged
  learned-word counts in `learned()` are handled on main (`5ab7a7f`) and covered by the
  count-parsing review; this PR closes the pair side: entries with empty halves are skipped, and
  `split(" ", 2)` artefacts (a second space after the key leaves a leading space in the saved
  spelling) are repaired by trimming both halves and skipping blank values, using `trim()` only
  for Android 8.1 compatibility. Covered by the uniquely named `PreferredSpellingPairsTest`, so
  it cannot clash with the count-parsing coverage; the whitespace cases were reproduced with an
  independent key (failing before the fix, green after).
- [#22](https://github.com/L-K-M/Soorsi/pull/22): holding a suggestion for half a second saves it
  under My words with a short message; a tap still completes. Standard long-click action for
  accessibility; unreachable in restricted fields.
- [#25](https://github.com/L-K-M/Soorsi/pull/25): the import survives a configuration change.
  `ChatImport` snapshots the pending stage (file URI, sender, parsed words, editing mode,
  checkbox states) through `onRetainNonConfigurationInstance`; the recreated activity reopens the
  review with the same selections or re-reads the same file if the first read was interrupted.
  The snapshot lives only in memory. A failed read, an empty result or a dismissed review
  releases the pending import. Tests cover the open sender picker and ensure that rotating
  after a failed read cannot cause a retry.
- [#13](https://github.com/L-K-M/Soorsi/pull/13): the listener this branch proposed landed on
  main as `reloadVocabulary()` (`5ab7a7f`). The branch was merged with current main and now adds
  only the distinct regression test `vocabularyEditsReachTheRunningKeyboard` (a word saved in the
  settings reaches the running keyboard's suggestion bar without restarting input). Its original
  compile error at e9b8595 (a forward reference to `predict` in the listener initializer) is gone
  with the duplicated listener removed. Kept open for the user to decide.

Verification: `testDebugUnitTest lintDebug assembleDebug` on the merged state of #11, #12, #13,
#22 and #25 on top of main at a5c456d was green with 61 tests, 0 failures, no lint errors. The
#12 whitespace fix was verified with targeted
`testDebugUnitTest --tests ch.lkm.soorsi.PreferredSpellingPairsTest` runs: 1 of 3 failed before
the fix, all green after. Environment: Gradle wrapper 8.14.3 through the shared review wrapper
(SDK 36, JDK per wrapper), AGP 8.13.2, minSdk 27, Robolectric 4.17 at sdk 31. Not verified on a
device or emulator; no real user data used.

New ideas from this review (settings/vocabulary scope; 0.7.0 keeps the manual WhatsApp import as
an optional flow, so import findings stay applicable):

- Long-press accents on letter keys: a small popup per key offering the regional alternates that
  make sense on a Swiss QWERTZ (for example `a` → `à â`, `s` → `ß`, `u` → `û ù`). Include uppercase
  forms such as `É`, `À` and `Ç`: the accent row is lowercase-only today and has no shift state.
  Needs popup infrastructure and a reduced-motion-safe animation; keep the popup keys at the same
  tap height as the row below.
- Word-wise backspace deletion: after a hold threshold (about 1.5 s), repeat deletes whole words
  via `deleteSurroundingTextInCodePoints` instead of characters, with the same undo record shape
  the correction undo uses so Backspace can restore. Must stay disabled in restricted fields.
- Theme thumbnails in the picker: draw a miniature three-key motif with `KeyArt.cap` inside each
  swatch so the dialog previews actual keycaps instead of only the banner art and name. Reuse the
  existing preview rendering so tests can assert it.
- Search or filter in the manual import review list (up to 300 rows), and the WhatsApp HEADER
  regex truncating sender names that contain `:`.

## Deepseek-4-1-flash review

Changes implemented in open pull requests, not merged by this review:

- [#21](https://github.com/L-K-M/Soorsi/pull/21): next-word suggestions now follow the language of the
  sentence. `Prediction.addFollowers` scores a follower with the same `+28`/`+12` language match the
  completions already used, so `Ich habe das ` continues with `ist` instead of dialect `goht` and
  `chunsch du ` stays dialect instead of offering `heute`. Four contexts pin the intent in
  `PredictionTest.nextWordsKeepTheLanguageOfTheSentence`.
- [#29](https://github.com/L-K-M/Soorsi/pull/29): a word that graduates into the vocabulary after its
  third use shows one short confirmation (`Learned “wort”` / `„wort“ gelernt`). Later count bumps stay
  quiet. `remember()` reads the stored counts instead of the field snapshot for the known/unknown
  decision.
- [#35](https://github.com/L-K-M/Soorsi/pull/35): alert dialogs use Soorsi's paper instead of
  Material 3's lavender `colorSurfaceContainerHigh` (`#ECE6F0` measured in the generated previews against
  `#FAFCFD` for the settings surface). A small `ThemeOverlay.Soorsi.Dialog` fixes every dialog — sender
  picker, word review, theme picker, spelling pair — with light `#F1F6F8` and night `#1B262A`.
- [#39](https://github.com/L-K-M/Soorsi/pull/39): the import reads Latin words instead of `a-z` plus five
  accents. `WhatsApp.WORD` becomes `[\p{IsLatin}'’]{3,32}` and the edge strip becomes a `String`, so a new
  `word()` helper trims quotes in one character pass instead of running two regular expressions per token.
  `Grüße`, `Straße`, `heißt`, `don't` and `I'm` were dropped before, although the bundled dictionary folds
  `ß` to `ss` and holds 1 704 apostrophe words. `WhatsAppTest.latinLettersAndApostrophes` keeps Cyrillic,
  Greek, digits, hyphens, addresses and the 3–32 letter rule out.
- [#40](https://github.com/L-K-M/Soorsi/pull/40): WhatsApp's own placeholders are no longer learned. A
  synthetic chat of six repeated placeholders used to yield `image`, `video`, `omitted`, `deleted`, `diese`,
  `gelöscht`, `was` and `you` with counts up to 6, and `Alex added Bob: +41 79 4…` was offered as a sender
  label. `notice()` drops media, deletion and call text in English and German, `groupNotice()` drops labels
  that name an action; `chatNoticesAreNotLearned` and `groupNoticesAreNotSenders` cover both.
- [#41](https://github.com/L-K-M/Soorsi/pull/41): a chat that crosses 50 000 distinct words or 2 048 sender
  labels used to abort the whole import with "Couldn't read this chat". Both caps now truncate instead: the
  first 50 000 words and the first 2 048 labels are kept, and a word already counted keeps counting. The
  synthetic cases measure `{alpha=4}` across 50 100 filler words and `senders=2048` with 2 100 labels.
- [#47](https://github.com/L-K-M/Soorsi/pull/47): a test for the optional import while **Learn as I type** is
  off. Typing an unknown word three times stores nothing, a manual import still stores its word, and that
  word then completes from the suggestion bar. Checked against a mutation that drops the learned-word
  completion loop in `Prediction.suggest`: the test then fails at the suggestion tap.

Verified with the shared Gradle wrapper, each branch against `main` at 54 tests: 55 green on #21, 55 on
#29, 54 on #35 (it adds no test), 56 on #41, 55 on #47; `lintDebug` green on #35 with the same eight
pre-existing warnings. The shared Gradle slots were saturated for long stretches, so runs waited 10–25
minutes for one. Not verified on a device; only synthetic words, synthetic chats and the bundled phrases
were used.

The three importer branches (#39, #40, #41) each merge cleanly into `main` alone. Merged together they need
a small hand resolution in `WhatsApp.accept`, because all three rewrite the same token loop; the exact
resolution is a comment on each pull request, and the merged result is 59 tests green.

Remaining importer ideas, all still on `main`:

- **The export is read twice.** Once to discover sender labels, once to count the chosen sender's words. A
  15 MiB synthetic export takes roughly 1 s per pass per 12 MiB of text in a warm JVM, so the writer waits
  for both passes. Keeping the first pass's counts per sender in the `ChatImport` instance, or scanning once
  and counting every label the picker offers, would halve it; the 50 000-word cap bounds the memory.
- Done in 0.14.0 (#94). **Every failure reads the same.** "Export too large", "Ambiguous archive", "Too many entries" and "No
  matching chat" all surface as `R.string.no_chat` ("Couldn't read this chat"), so a writer whose export is
  20 MiB is told to check the sender. Distinct strings for too large, more than one text file and no
  messages would answer it. Keep provider names out of the text: the existing catch-all is deliberate.
- **The sender picker shows no sizes.** One label per row, with no hint which of six participants holds the
  messages. A count per label, from what the discovery pass already sees, would make the choice one glance.

Numbers and behaviours worth keeping:

- `Prediction.suggest` costs about 10 µs warm for a full call on this Mac (1 000 calls in 10 ms); the
  dictionary loads in 11–21 ms warm (0.8 s cold JIT) off the main thread. That answers the "benchmark
  cold and warm a, s and e" item above for the ranking path: the scan is not the bottleneck, so caching
  or moving the engine off the main thread needs a phone measurement first, not a redesign.
- Suggestions only offer personal words and preference pairs while a prefix is being typed
  (`if (!prefix.isEmpty())`), so they cannot hijack next-word slots. Verified by probe.
- A word in **My words**, either side of a preference pair or a learned count never triggers an automatic
  correction (`Vocabulary.protectedSpelling`). Verified by probe.
- The confirmed dialect spellings get a floor of 218 once two characters are typed, even in clear English
  (`The ec` → `ech, economic, EC`). Limiting that floor to German, dialect or unknown contexts is an open
  question, not a settled fix.
- A word that exists in both German and dialect cannot disambiguate its follower: `Ich weiss ` gives
  `es, ned, no`, with dialect `ned` ahead of German `nicht`, because both get the same language bonus.
  Weighting the older word higher, or dropping the `+12` when the two words disagree, would decide it.
- Dialect numerals are missing from the examples: `zwöi`, `föif`, `nüün`, `zäh`, `ölf` produce unrelated
  suggestions (`ölf` → `öle, Ölfelder, Ölförderung`). Adding them needs a source for the spellings, per
  DIALECT.md.
- Learned words keep their typed case through `matchCase`, but the store and the review ledger use the
  lower-case key, so a writer who always types `Soorsisch` sees `soorsisch` in **Review learned words**.
- `WordLearner.eligible` requires every letter after the first to be lower case, so `iPhone`, `eBay` and
  `MacBook` can never be learned by typing; only **My words** accepts them.
- A completion the writer immediately undoes still counts toward the pending three, so typing a word,
  pressing Space and then Backspace three times graduates a word that was never kept.
- The learned set has no size cap and is rewritten whole on every completion of any learned word
  (`remember` → `saveLearned`); measure it at 1 000 learned words before shipping more learning paths.
- The third letter row is still 1.8 % wider than the two above it: `SwissKeys.BOTTOM` holds eight letters
  flanked by shift and backspace at `SIDE = 1.6`, so the row sums to 11.2 key units against 11 for
  `qwertzuiopü` and `asdfghjklöä`. `SIDE = 1.5` makes the drawing and `SwissKeys.centre` exact; any change
  moves the bottom-row diagonal slip cost by one point, so run `PredictionTest` after it.
- Dialog buttons stack vertically at 320 dp (`Learn (0)` above `Cancel` above `Select all`), and a
  review with few matching words leaves a large empty vertical area. Material's column order puts
  the newest action lowest; if that reads oddly, shorten the primary label or move select-all into
  the title row.

## Opus-5-6 review: input connection and cursor

Changes implemented in open pull requests, not merged by this review:

- [#27](https://github.com/L-K-M/Soorsi/pull/27): finish text another keyboard left composing, so the first key doesn't delete it.
- [#28](https://github.com/L-K-M/Soorsi/pull/28): complete words inside a message without a second space, before punctuation, and with no
  dead suggestions inside a word. Overlaps with #4 and #6.
- [#30](https://github.com/L-K-M/Soorsi/pull/30): Shift follows cursor moves, and name fields get the capitals they ask for. May overlap with #10.
- [#31](https://github.com/L-K-M/Soorsi/pull/31): Enter writes a line break as text in multi-line fields and runs a field's own labelled action.
- [#33](https://github.com/L-K-M/Soorsi/pull/33): overlapping touches in fast typing keep their order.
- [#34](https://github.com/L-K-M/Soorsi/pull/34): dragging the spacebar never moves the focus out of the field.
- [#36](https://github.com/L-K-M/Soorsi/pull/36): `@` or `/` on the letter page in email and web address fields.
- [#37](https://github.com/L-K-M/Soorsi/pull/37): symbols, Caps Lock and undo survive when an app restarts the same field.
- [#38](https://github.com/L-K-M/Soorsi/pull/38): no suggestions in capitals after `I'`.

All nine also pass the unit tests together. The merge conflicts between them are small: imports in
`KeyboardTest`, two field declarations in `Keyboard`, a README line and `SoorsiService.onStartInputView`.
There, keep one `if (same) board.autoShift(...) else board.start(..., addressKey(info))` and clear undo
only when the field isn't the same.

Remaining ideas from this review:

- **Domains followed by punctuation.** Done in
  [#78](https://github.com/L-K-M/Soorsi/pull/78) for `, . ! ; )`, with the usual space after the
  mark. `:` and `?` stay excluded on purpose: they can still continue a port or a query, so a bare
  `soorsi.ch:8080` and `soorsi.ch/a?b=1` still split (see the Deepseek correction section).
- Done in 0.14.0 (#98). **English abbreviations.** `e.g.` and `i.e.` become `e. g. ` and `i. e. `. In German `z. B.` is right. Try a short
  list for the English forms in `AutoSpace.shouldAdd`, not a rule for every single letter.
- **Undo a tapped suggestion.** Done in
  [#83](https://github.com/L-K-M/Soorsi/pull/83): a tap that replaces the typed letters is undone by
  Backspace, while a completion still only gives up its space.
- **Restarts in browsers.** Android reports a move between two web fields as a restart. With #37, symbols or Caps Lock can carry over between similar fields. Check on a phone
  whether Chrome sets anything in `EditorInfo` that tells them apart.
- **Unfolded width.** At 780 dp letter keys are about 70 dp wide and the thumbs have to stretch. Prototype
  a split layout with the same key order, and compare it with the current one at 600, 780 and 900 dp.
- **Before the first unlock.** The service isn't `directBootAware`, so Soorsi can't be used for a password
  right after a restart. Supporting it needs device-protected storage for theme and height only. Never put
  words there.
- **Seasonal theme details.** Confetti in Memphis on Schmutziger Donnerstag, or a skull that blinks when
  tapped. Compute dates on the device, keep key targets unchanged and respect reduced motion.

This review ruled out padding for the navigation bar below the bottom row, because `InputMethodService`
fits its window to the bars. That holds only up to Android 14. See [The system bar below the
keys](#the-system-bar-below-the-keys).

## Glm-5-3-flash-gestures review

Focus: touch handling, spacebar dragging, repeat deletion, caps lock, symbol layers and
interruptions during gestures. Implemented in open pull requests, each with focused Robolectric
regression tests; the full `testDebugUnitTest lintDebug assembleDebug` run was green on the
stacked tip at review time.

- [#43](https://github.com/L-K-M/Soorsi/pull/43): the held-backspace repeat accelerates
  (one delete after the 380 ms initial delay, then repeats from 64 ms towards 28 ms), every
  repeated delete ticks haptically (`CLOCK_TICK`), and gesture interruptions are handled: the
  press cancels when the finger leaves the key in any direction and re-arms when it comes back.
  The tests count Delete events through a recording `InputConnection` proxy because an
  unattached Robolectric editor drops key events — a reusable trick for future IME tests.
- [#44](https://github.com/L-K-M/Soorsi/pull/44): the spacebar cursor drag engages only past
  the touch slop, so sub-slop wiggles still type a space and an aborted drag types nothing;
  each cursor step ticks haptically.
- [#45](https://github.com/L-K-M/Soorsi/pull/45): a long press on shift (500 ms) engages caps
  lock in addition to double-tap; both routes give a `LONG_PRESS` haptic and the key announces
  "Caps lock" while locked.
- [#46](https://github.com/L-K-M/Soorsi/pull/46) transfers a slide to another typing key.
  Enter, Send and Backspace require a deliberate press. A consumed long press cannot
  become a letter on release. Tests cover these cases and the multi-touch Shift chord.

#44 builds on #43, #45 builds on #44 and #46 contains all four changes. All four tips passed
the tests, lint and debug assembly individually. Keep the extra tests from #17 when taking
#43, and use the vibration setting in #19 for a single tick per cursor step in #44.

Remaining ideas from this review:

- **Key-press popup bubble**, themed per design (Memphis pink, Skull slime, Sunset ice,
  Bubblegum candy). The same popup infrastructure should later host long-press alternate
  characters (accents on vowels, `.` → `: ; ! ?`, `$` → `€ £`, `'` → `’`). Verify at 320 dp and
  780 dp in all five themes with the Robolectric previews, and keep the shift chord working.
- **Symbol layer gaps**: `,` and `.` are done in
  [#81](https://github.com/L-K-M/Soorsi/pull/81), which also moved `_` to the MORE layer with the
  same weights. Still open: replace `•` on MORE with `…` (`AutoSpace.punctuation` already treats
  `…` as a word mark but no key types it).
- **Space drag drops a pending auto-space**: `SoorsiService.moveCursor` clears `automaticSpace`,
  so Backspace after a space-drag no longer undoes an auto-space from immediately before.
  Decide whether to preserve the pending state or document the behaviour.
- **Focus looks pressed**: `Key.onDraw` renders the pressed face for `isPressed() || isFocused()`,
  so a D-pad-focused key looks held. Separate the focus ring from the pressed face.
- **Sliding onto shift** does not arm the caps long-press (deliberate). Re-check once long-press
  alternates land.

Checked and ruled out: multi-touch shift chords already work because keys are separate views
(now test-protected in #46); suggestion keys already receive the same down-haptic as other keys
through the shared touch handler.

Second pass, on top of the merged gesture work: a key still held when the input restarts kept
its `held` reference and pressed state, so the next tap rolled it over and committed its stale
character into the new field before the newly tapped key. [#67](https://github.com/L-K-M/Soorsi/pull/67)
cancels the in-flight gesture in `start()` and adds a failing-before regression test
(`KeyboardTest.fieldRestartCancelsTheHeldKey`, mutation-checked). The rest of the gesture focus
areas re-verified clean: rollover commits fire once per press, ACTION_CANCEL unwinds the repeat,
caps-lock and drag state, and the split gap re-derives per measure pass without stale key state.

## Glm-5.4 review: accessibility, focus, foldables and font scales

Focus first: accessibility of the keyboard and the suggestion strip, focus navigation, TalkBack
actions, foldable resizing and unusual font scales; then the whole project. Baseline on `main` at
`3089740`: 54 tests green through the shared wrapper, eight pre-existing lint warnings, APK builds.

Changes implemented in open pull requests, not merged by this review:

- [#50](https://github.com/L-K-M/Soorsi/pull/50): Backspace, the spacebar and Shift offer named
  accessibility actions for the gestures that touch exploration cannot perform: **Delete word**
  (removes the whitespace before the cursor with the chunk of text before it in one
  `deleteSurroundingText`, and replaces the correction undo), **Move cursor left / right** and
  **Caps lock** (toggles). German labels `Wort löschen`, `Cursor nach links/rechts`, existing
  `Feststelltaste`. After review (247741f): **Delete word** is offered only in fields that show
  suggestions, never on the number pad or in restricted fields, where a stale node gets ordinary
  Backspace with zero context reads; it reads one 96-unit window (the documented limit) after one
  selection check, deletes a selection alone without the preceding word, and never starts
  deleting inside a surrogate pair when a token is longer than the window. The tests count editor
  reads and Delete key events through a recording `InputConnection` proxy.
- [#52](https://github.com/L-K-M/Soorsi/pull/52): Shift reads "Shift, on" / "Shift, off" /
  "Caps lock, on" (`setStateDescription` on Android 11+, checkable + checked below), and user
  initiated layer switches announce "Numbers and symbols", "More symbols" or "Letters"; `start()`
  on field focus stays silent. Complements #20 (announces the toggle) and #45 (long-press caps
  lock); whichever of #50 and #52 merges second resolves a one-line conflict in
  `Key.onInitializeAccessibilityNodeInfo` by keeping both bodies.
- [#55](https://github.com/L-K-M/Soorsi/pull/55): `TextView` auto-sizing only shrinks text that
  can wrap, so a single glyph never shrank below its key. Measured at 320 dp: `m` was 38 px in a
  24 px content box at 2.0x and touched both neighbouring outlines; 1.3x already overflowed.
  Single-glyph keys now cap their auto-size maximum at the key's content width in `onMeasure`
  (all letters keep one size; nothing changes at 1.0x). Suggestions get an 11 sp floor instead of
  11 dp and middle ellipsis, so a 13-letter dialect word at 2.0x stays 22 px instead of 11 px.
- [#56](https://github.com/L-K-M/Soorsi/pull/56): settings section titles are accessibility
  headings (the typing switches get a **Typing** / **Tippen** heading); the height heading carries
  the percentage and wraps between words while **Reset** becomes a 48 dp icon button beside the
  slider, because at 1.3x on 320 dp the German heading broke as `Tastaturhö/he` and at 2.0x the
  English one as `Keybo/ard`; import-review rows describe "soorsisch, 3 messages".

Each branch ran `testDebugUnitTest lintDebug assembleDebug` green through the shared wrapper
with the same eight pre-existing lint warnings (re-run on every final tip): 67 tests on #50, 59
on #52 (one on SDK 28), 59 on #55, 59 on #56. Two slips caught on the way, for the next IME test:
`CharSequence.isEmpty()` is API 35 (`NewApi` error on minSdk 27; use `length() > 0`), and
"%d messages" is a `PluralsCandidate` warning (use `<plurals>`). Previews under `build/previews/` (`font-*.png`, `settings-2.0-de-320.png`) were
rendered and inspected at 320 and 780 dp, 1.0x, 1.3x and 2.0x, all five themes, English and
German. Not verified: a device, the real TalkBack service, Switch Access, hardware key events.

Robolectric limits met on the way, for the next IME test: key events sent through an unattached
editor are dropped (so cursor moves are asserted at the `Keyboard` listener), there is no font-scale
qualifier (set `fontScale` and `scaledDensity` on the application resources before the view is
built), `announceForAccessibility` needs the view attached to a window and
`ShadowAccessibilityManager.setEnabled(true)`, and standard actions added through
`addAction(int)` do not appear in `getActionList()`, only actions added as `AccessibilityAction`.

Remaining ideas from this review:

- **Optional "Read top suggestion" setting.** Suggestions change silently after every key, so a
  TalkBack user has to re-explore the strip per letter. A live region on the strip would read all
  three words per key. Announce only the first slot when it changes and the typed prefix has at
  least two letters; off by default; never in restricted fields. Needs a TalkBack trial first.
- **Haptic on accessibility activation.** `performClick()` skips the pressed face and the
  `KEYBOARD_TAP` haptic that `onTouchEvent` applies, so a TalkBack or D-pad activation gives no
  touch feedback. Vibrate in `performClick()` when the key is not pressed. Coordinate with #19
  and #43, which add a vibration setting and repeat ticks.
- Settled. **Side cutouts in landscape.** The keyboard pads 2 dp horizontally, so `q`, `ü`, Shift and
  Enter seemed to sit under a side cutout. The window already avoids the cutout. See [The system bar
  below the keys](#the-system-bar-below-the-keys).
- **Split-screen height cap.** `applyHeight` caps the height at 70 % of `screenHeightDp`, which is
  the whole display for the IME process while the app may own half of it. Check on a device and
  base the cap on the window configuration bounds (API 30+) if the keyboard starves the editor.
- Done in 0.14.0 (#112). **Caps and predictions during a held Backspace.** Every repeat (64 ms, faster with #43) calls
  `changed(true)`, which queries `getCursorCapsMode` and posts a `refresh` that reads 96
  characters: up to 30 synchronous editor calls per second. Run both only when the last deletion
  is more than 150 ms old, and the same for the caps query after a plain space, which only matters
  after a sentence ender. Extends #32.
- Done in 0.14.0 (#110). **Shift + slide for one capital.** Press Shift and slide to a letter for a single capital, as
  Gboard and SwiftKey do. Pairs with the state work in #52; keep the #46 shift chord working.
- **Language tag on the spacebar.** Soorsi is trilingual on one layout; a small CH / DE / EN tag
  on the spacebar showing which vocabulary leads the current suggestions would make that visible.
  `Prediction.suggest` already computes the leading language (`last`, `prior`).
- **Word delete as a touch long-press.** The accessible action is in #50; the touch route above
  (hold past the repeat delay, first repeat deletes the word) is still open.
- **Filter for the learned-word review.** 300 words in one dialog with no search. A filter field
  and an alphabetical toggle; counts stay visible.
- **German setup button and Add row at 2.0x on 320 dp.** "Tastatureinstellungen öffnen" breaks
  mid-word inside the button and the word field next to **Hinzufügen** shrinks to a stub. Shorten
  the label or stack the Add button below the field when the row would overflow.
- **Header levels in settings.** "Keyboard theme" and "Keyboard height" are 16 sp muted, "Typing",
  "My words" and "Import from WhatsApp" 20 sp ink. Decide on one level for section titles.
- **Suggestion strip alignment (taste call).** Each word is centred in a third of the width, which
  reads as three buttons. Left-aligned text inside each slot scans faster and leaves more room for
  compounds. Compare in the previews before changing.
- **Landscape default height.** 214 of 360 dp (59 %) at 100 %. The `h < 400` base sizes 35/32/38
  could drop to 32/30/34 so the default is nearer 50 %; the slider still goes up.
- **Local word of the week.** A small card in the app with one Sursee word and an original example
  sentence from `soorsi.txt`; tapping inserts it into the test field. Offline, no new sources.
- **Pause learning quick toggle.** Long-press the globe for a "Pause learning" pill for the next
  field. Nothing is ever written; pairs with the quick-settings idea above.

Checked and ruled out: the Memphis banner ornaments do not overlap suggestion text (the checker
sits at the top edge, the zigzag at the bottom, confirmed at 38 and 50 dp); the IME view is rebuilt
on every configuration change (`InputMethodService.resetStateForNewConfiguration` calls
`initViews()`, verified with javap on the Android 12 framework jar), so font scale, density and
unfold size are picked up without extra code on that version. A
`setStateDescription` on the Material `Slider` host node never reaches TalkBack because it
focuses the thumb, whose description Material composes from the label formatter, so #56 relies on
that instead.

## Swe-2-1 review: dictionary, addresses and visual consistency

Focus: dictionary reproducibility and Unicode coverage, the shipped index and phrase assets,
automatic spacing in addresses, and narrow/wide English/German visual review. The baseline at the
start of this pass was 42 tests green; `main` gained the learning and importer work while the
review ran, so each branch was rebased immediately before publication.

Changes implemented in open pull requests, not merged by this review:

- [#48](https://github.com/L-K-M/Soorsi/pull/48): dictionary generation is Latin-Unicode-aware
  instead of limited to a small accent list, regenerating the pinned index from 120 372 to
  120 462 entries. Swiss and loan words such as `Neuchâtel`, `français`, `façade`, `château`,
  `naïve`, `Côte` and `Rhône` are now indexed. The generator has a `--check` mode, builds both
  outputs before replacing them atomically and prints the artifact hash; `Prediction` decodes the
  explicit length-prefixed bytes as standard UTF-8 instead of relying on Java modified UTF-8.
  `DictionaryTest` pins the count/hash, ordering, representative Unicode entries, supplementary
  UTF-8 decoding and phrase-file hygiene.
- [#49](https://github.com/L-K-M/Soorsi/pull/49): dotted email local parts in ordinary chat
  fields. Typing `first.last@example.com` no longer leaves `first. last`. The revised
  implementation tracks the exact automatic gaps in the uninterrupted live candidate instead of
  scanning the whole 96-character editor context at `@`; pre-populated text, sentence whitespace
  and cursor moves are covered. A capitalized opening fragment is treated conservatively as a
  possible sentence start. Restricted email/URL/number fields remain unchanged.
- [#51](https://github.com/L-K-M/Soorsi/pull/51): the height slider's inactive track uses muted
  lake tones in light and dark instead of Material's unrelated lavender, with the tint pinned in
  a Robolectric assertion.
- [#53](https://github.com/L-K-M/Soorsi/pull/53): punctuation on the compact numeric keypad uses
  the control face while digits stay prominent. Geometry, labels and tap targets are unchanged.
- [#54](https://github.com/L-K-M/Soorsi/pull/54): the night preview now renders Classic as well
  as Memphis and asserts Classic's resolved dark background and letter ink, so the only
  system-following theme has real light/dark regression coverage.

Verification: every branch ran `testDebugUnitTest lintDebug assembleDebug` through the shared
wrapper green — 58 tests on #48, 56 on #49, 54 on #51, 55 on #53 and 54 on #54. Robolectric
previews were inspected at narrow, ordinary, landscape and unfolded widths in English/German and
light/dark where relevant. At publication the five pull requests were open, mergeable and clean,
with no configured GitHub checks and no review comments. Not verified on a device or emulator;
only synthetic text was used.

Remaining ideas from this review, after removing duplicates already covered above:

- Done in 0.14.0 (#95). **Correction on a final newline.** Automatic correction promises space/punctuation, but writers
  often finish with Enter. Newline Enter is a safer first experiment than Send/Go because it does
  not submit one-way text; make any Send-time correction explicit and never rewrite in restricted
  fields.
- **Missing/extra single-letter corrections.** The current model handles neighbour slips,
  transpositions and one half of a repeated pair. Add only high-confidence one-letter insertion or
  deletion corrections (`helo`/`helllo` → `hello`) with strong frequency/context thresholds so
  dialect spellings are not flattened. Settled by
  [#80](https://github.com/L-K-M/Soorsi/pull/80): gated insertion/deletion probes at word end,
  doubled letters excluded; see the Mistral-large-4 section below.
- **Hyphenated vocabulary.** The pinned English source contains forms such as `full-time`,
  `e-mail` and `t-shirts`, and mixed-language chats use them, but the word-boundary model is
  letters/apostrophes only. Decide whether hyphens join words, split them into independent parts,
  or remain unsupported; test correction, learning and cursor positioning before expanding the
  format.
- **Theme-picker grouping.** At narrow width the radio/state is visually far from the swatch that
  acts as the row's main target. Group or hide the redundant control while preserving a 48 dp row,
  a clear checked state and the theme thumbnail work proposed elsewhere.
- **Settings readiness and grouping.** Once Soorsi is active the setup instruction disappears but
  the chooser button remains, leaving a slightly unresolved top section. Add a quiet ready state
  and consider compact section grouping without decorative card soup; verify German at 320 dp and
  large font scale with the newer accessibility work.
- **Dialect strength.** A restrained ↔ local ranking control could personalize dialect suggestions
  without changing protected spellings. Keep the model offline, expose the effect in the test
  field, and do not let it alter the confirmed spellings required by `DIALECT.md`.
- **Phrase coverage.** 96 German, 88 English and 391 dialect phrase lines give limited next-word
  coverage. More synthetic, locally reviewed examples would help, especially dialect numerals and
  common service/chat phrases; dialect additions need the sourcing discipline in `DIALECT.md`.
- **Opt-in personal phrases.** Some writers expect next-word learning beyond imported frequency
  boosts. Any personal phrase model must be explicitly opt-in, visibly separate from the current
  no-typing-history promise, capped, reviewable/erasable and never enabled in restricted fields.
- **Import privacy invariants.** #86 and #88 now pin the offline/backup boundary and the
  binary/notice pair. The remaining piece is behavioral proof that sender names and message
  bodies are not persisted beyond the selected word counts.
- **Golden layout checks and CI.** The generated previews are still write-only artifacts unless a
  human inspects them. Add either structured pixel/geometry assertions or small-permutation golden
  comparisons, then wire the documented offline Gradle verification into CI when release automation
  settles. Do not make network services part of the application itself.

## Mistral-5-flash-split review: split layout, fold/unfold, margins, key layers

Focus: split layout near 600 dp, fold/unfold transitions, bottom row clipping, custom margins
and all key layers. Baseline: `main` at `745c895`, all tests green through the shared wrapper.

Changes implemented in open pull requests, not merged by this review:

- [#58](https://github.com/L-K-M/Soorsi/pull/58): cache the last applied split geometry
  (gap, layer) so `onMeasure` skips the `splitRow` loop and `secondSpace.setVisibility()`
  when neither has changed. Previously these ran on every measure pass — including those
  triggered by suggestion text changes, theme switches and height slider drags. The cache
  is reset in `show(Layer)` since it rebuilds all rows with default layout params.
- [#62](https://github.com/L-K-M/Soorsi/pull/62): two new Robolectric tests.
  `numberPadSplitBottomRowKeepsDigitsAndControlsReachable` pins the NUMBER layer bottom
  row split at `cut=3` ([., 0, :] left, [globe, erase, enter] right), the gap, and row
  alignment with the digit rows above. `foldUnfoldDuringHeldKeyStillTypesTheKey` verifies
  that a key press spanning a fold or unfold across the 600 dp threshold still types the
  correct character — the `held` reference and `delegate` mechanism survive the
  `splitRow` parameter rewrite.

Both PRs ran `testDebugUnitTest lintDebug` green through the shared wrapper.

Remaining ideas from this review, not implemented:

### Split layout geometry

- Done in 0.14.0 (#102). **Split threshold ignores custom spacing.** `split = width >= dp(600)` does not account
  for left/right spacing. At 600 dp with maximum spacing (64+64 dp), each half gets
  ~212 dp; with 6 keys on the right half of the top row, keys are ~35 dp wide — below
  the 48 dp touch-target guideline. Consider factoring post-spacing available width into
  the split decision, or enforcing a minimum key width before committing to split.
- **11-key rows split 5/6, making left-half keys 20% wider.** The top and home letter
  rows have 11 keys; `cut=5` splits 5/6. Each half gets equal width after normalization,
  so `q`–`t` are visibly wider than `z`–`ü` (see `docs/split.png`). The code comment calls
  this intentional, but the visual imbalance is noticeable. Alternatives: split 6/5
  (wider half on the right), or allow unequal half widths to keep key widths uniform.
  Any change affects `SwissKeys.centre` and the diagonal slip cost — run
  `PredictionTest` after.
- **SYMBOLS/MORE third row splits 5/4 on 9 children with weights 5.6 vs 4.6.** After
  normalization each half gets 50% width, but right-half keys are ~22% wider than
  left-half keys within that row, and the row's key widths don't align with the rows
  above. A per-row cut that balances both key count and weight would even this out.
- **NUMBER layer uses `cut=3` for all rows.** Digit rows (5 keys) split 3/2, making
  left-half keys narrower than right-half keys. On the number pad where digits are the
  primary input, uneven key widths are more noticeable. The bottom row (6 children)
  splits 3/3 cleanly. Consider whether `cut=2` or `cut=3` gives more balanced widths
  per row.

### Fold/unfold transitions

- **No visual transition when crossing the 600 dp threshold.** Folding snaps the layout
  instantly and all key widths jump. A short
  cross-fade or width animation (respecting reduced motion) would make the transition
  feel intentional. Low priority; the instant snap is functional.
- **Held-key state across fold/unfold is now tested** (PR #62). The behavior is correct;
  no code change needed.

### Bottom row and short windows

- **Extreme short windows compress rows below minimum heights.** When the IME window
  height is less than `minRows` (174 dp), `bottom` padding becomes 0 and weighted rows
  share less space than their minimums. Keys become small but remain visible and
  tappable. The fix in `4d3a9d0` handles the common case (host offers less height during
  editor switches). A hard floor at `minRows` would prevent compression entirely, but
  the scenario is unlikely in practice — the IME window is rarely shorter than 174 dp.

### Custom margins

- **Left/right spacing limit hardcodes 24 dp minimum key width.**
  `room = width - dp(SwissKeys.TOP.length() * 24)` assumes 24 dp per key on the widest
  row. The bottom row has fewer, wider keys; a per-row minimum would be more accurate
  but adds complexity for marginal benefit. The proportional scaling preserves the
  user's left/right ratio, which is the important behavior.
- **Spacing slider changes don't animate.** Dragging a spacing slider snaps keys to new
  positions instantly. A 100–150 ms animation would feel more polished. Low priority.

### Key layers and projection

- **`nearbyLetters` projection doesn't account for the split gap.** In split mode,
  `splitRow` normalizes key weights per half; `nearbyLetters` reads these normalized
  weights to compute key centres. The gap between halves is not represented in the
  normalized coordinate space. Within each half, relative positions are preserved, so
  same-half projections are accurate. The split check `(x < .5f) != (mid < .5f)`
  prevents cross-half projections. Net effect: projections near the inner edges of
  each half may be slightly off, but the same-half guard prevents egregious errors.
  Low severity.
- **Second spacebar label redundancy.** Resolved in 0.12.1. One spacebar crosses the
  gap, so the label appears once.

### Test coverage gaps (remaining)

- **SYMBOLS/MORE third row split balance** — no test asserts the 5/4 split positions
  or key width ratios on 9-child rows.
- Done in 0.14.0 (#102). **Split at exactly 600 dp with maximum spacing** — no test documents the key width
  at the threshold with 64+64 dp spacing.

## Step 5 lifecycle review

- [#65](https://github.com/L-K-M/Soorsi/pull/65) shows and announces a field's custom
  `EditorInfo.actionLabel` in the existing action key. Labels wrap to two lines and
  use an end ellipsis when still too long; the complete label remains the accessible
  name. The key refreshes on every input start, including a same-field restart, and
  retains the label across letter/symbol layer changes without rebuilding rows or
  losing Caps Lock. Standard actions keep their icons. Four regressions cover the
  initial label, changed/removed labels, layer switches, custom action IDs and
  restart-state retention. `testDebugUnitTest lintDebug` passed with 229 tests and
  six existing lint warnings. Robolectric previews were inspected at 320 dp English
  and 780 dp German; no device validation was performed.
- Add a synthetic field-transition regression for a normal field with pending tap
  hints and learner counts, then a password/no-personalized-learning field, then a
  different normal field. Deliver delayed selection/prediction callbacks around the
  transitions and assert that restricted typing reads no text context, stores no
  counts, and cannot restore the first field's undo or pending auto-space. Keep the
  existing conservative `WEB_EDIT_TEXT` restart rule until real browser metadata is
  measured.
- On a device, exercise the editor-action matrix with custom labels that change
  during a same-field restart, `IME_FLAG_NO_ENTER_ACTION`, rejected actions,
  multi-line newline fallback and focus moves between fields. Verify the visible
  label, TalkBack announcement, invoked action and final focus together; Robolectric
  cannot establish the host app's focus behavior.

## Glm-5-3-flash-import review: chat import media budget

- [#70](https://github.com/L-K-M/Soorsi/pull/70) gives skipped media entries their own
  decompression budget. Before, an archive whose photos or videos together decompressed past
  16 MiB threw "Export too large" before `_chat.txt` was reached, even when the chat text was
  tiny. Media now drains through a separate budget carried across entries, so the text scan
  keeps its full limit. Tests: `mediaBesideTheChatStillImports`, `mediaBeyondItsBudgetFailsTheImport`.

## Mistral 5 Nano review

Changes implemented in open pull requests, not merged by this review:

- [#59](https://github.com/L-K-M/Soorsi/pull/59): `joinDomain` preserves the user's typed
  casing instead of lowercasing the suffix. `Example.Ch ` stays `Example.Ch ` rather than
  becoming `example.ch `. The domain-ending match remains case-insensitive.
- [#63](https://github.com/L-K-M/Soorsi/pull/63): `AutoSpace.shouldAdd` skips the automatic
  space after a bare digit token before `,` and `:`, removing the transient `12: ` intermediate
  state. `.` is unchanged because it is needed for sentence-ending periods after numbers.
- [#66](https://github.com/L-K-M/Soorsi/pull/66): `WordLearner.eligible` admits camelCase
  brand names (`iPhone`, `eBay`, `MacBook`) by allowing an uppercase letter after the first
  only when a lowercase letter follows it. All-caps and trailing-caps words stay ineligible.
- [#73](https://github.com/L-K-M/Soorsi/pull/73): `SwissKeys.SIDE` becomes 1.5 so the third
  letter row (8 letters plus shift and backspace) sums to exactly 11 key units, matching the
  top and home rows. Key columns align and bottom-row keys are no longer narrower.

Remaining findings from this review, not yet implemented:

### Bugs and correctness

- Done in 0.14.0 (#98). English abbreviations (`e.g.`, `i.e.`) become `e. g. ` and `i. e. ` because
  `AutoSpace.shouldAdd` treats each period as a sentence end. Add a short list of English
  abbreviation patterns, not a rule for every single letter.
- Domains followed by punctuation (`soorsi.ch,`, `soorsi.ch.`) stayed split because `followSpace`
  joined only on space, `/` and `?`. Done in
  [#78](https://github.com/L-K-M/Soorsi/pull/78) for `, . ! ; )`; `:` and `?` remain a URL
  continuation on purpose.
- A completion the writer immediately undoes still counts toward the pending three uses.
  Typing a word, pressing Space and then Backspace three times graduates a word that was
  never kept. Do not count a word when its completion was undone.
- Learned words keep their typed case through `matchCase`, but the store and the review
  ledger use the lowercase key, so a writer who always types `Soorsisch` sees `soorsisch`
  in **Review learned words**. Store the display casing alongside the lowercase key.
- `ChatImport.pickFile()` sends `*/*` together with `EXTRA_MIME_TYPES`; providers that ignore
  the extra show every file, and picking a PDF ends in "Couldn't read this chat". Use a more
  specific primary MIME type or improve the error handling.

### Performance

- `KeyArt.cap()` is called from `Key.onDraw()` on every `invalidate()`, redrawing the full
  vector artwork. Cache each key cap as a Bitmap per theme, face, and pressed state. This is
  the largest remaining drawing-performance win.
- `Prediction.suggest()` iterates all seed entries on the main thread per keystroke. Profile
  on a low-end device first; consider a background computation with a generation counter.
- The `Prediction` model (~1.6 MB `words.bin`) is never released. Override `onTrimMemory()`
  to drop the model under memory pressure and reload lazily.
- `Keyboard.start()` rebuilds all 50-55 key views on every `onStartInputView`. Reuse the rows
  when the layer and editor action are unchanged and rebind only case, bar visibility and the
  action icon.
- `applyTheme()` re-styles every key with `setTypeface`, `setPadding`, `setTextColor` and
  `invalidate`, each requesting a layout pass. Batch it into one pass.
- The height slider writes SharedPreferences on every 5 % step. Keep the live preview and
  persist when the drag ends.
- `corrections()` builds a `String` for every slip it probes (~1400 bytes for a three-letter
  prefix). Probe the sorted index with a `char[]` key instead.
- `changed()` posts `refresh()` and the editor's `onUpdateSelection` posts it again. Skip the
  second run when context, shift, vocabulary and model are unchanged.

### Visual and layout

- Only Classic follows the system day/night appearance. Memphis, Skull Club, Sunset Drive and
  Bubblegum use fixed colors and are glaring in dark mode. Add night variants for each theme's
  background and ink colors via `uiMode` configuration.
- Layer switch labels are cryptic: "?123", "=<", "123". Consider clearer labels like "ABC",
  "123", "+#".
- The spacebar displays "Soorsi" as branding. Some users may find it distracting during fast
  typing. Consider a subtler alternative.
- Minimum keyboard row height is 28dp at 80% on short screens, below the 48dp touch-target
  guideline. Acceptable tradeoff; users can increase height via the slider.
- Memphis and Bubblegum spacebar decorations may overlap the "Soorsi" text on narrow screens
  (320dp). Hide decorations when key width is below a threshold.
- Done in 0.14.0 (#99). Theme picker swatches use a generic semi-transparent blue pressed overlay (`0x22007881`)
  that doesn't match any theme's pressed color. Use a theme-appropriate pressed tint.
- No visual indicator of the current input layer (ABC vs symbols vs more). Consider a subtle
  background tint on the active layer's mode key.
- Spacebar drag-to-move-cursor uses a fixed 14dp step, inconsistent across screen densities.
  Make the step proportional to key width or use velocity-based movement.
- On symbol pages the rows hold 11, then 10, then 7 keys plus two 1.6-weight controls, so key
  columns drift between rows. The letter pages (11/11/8 + 2) look settled by comparison.
- At unfolded widths (780 dp) keys stretch with no maximum width; a centred block of phone
  width would read better on the Mate XT.
- Empty suggestion slots are `INVISIBLE`, so the bar reads as decoration until a word appears.
  A subtle divider or persistent pressed affordance could show the three targets.
- Done in 0.14.0 (#111). The launcher icon is the raw vector `@drawable/soorsi`: no adaptive icon and no monochrome
  layer, so Android 8+ letterboxes it inside a white circle.
- Dialog buttons stack vertically at 320 dp, and a review with few matching words leaves a
  large empty vertical area.
- Settings header levels are inconsistent: "Keyboard theme" and "Keyboard height" are 16 sp
  muted, "Typing", "My words" and "Import from WhatsApp" are 20 sp ink.
- Each suggestion word is centred in a third of the width, which reads as three buttons.
  Left-aligned text scans faster and leaves more room for compounds.
- German "Tastatureinstellungen öffnen" breaks mid-word at 2.0x on 320 dp. Shorten the label
  or stack the Add button below the field when the row would overflow.

### Missing features

- Done in 0.13.0. No clipboard access (long-press or dedicated key to paste). Standard keyboard feature.
- No gesture/swipe typing. Complex to implement well; nice-to-have.
- No emoji key or panel. Any solution must remain offline and avoid network permissions.
- No bulk "clear all" for manually added "My words". WhatsApp imports have a forget-all flow.
- No custom delimiter after suggestion tap — suggestions always insert a trailing space.
- No export/import of personal vocabulary. Users lose custom vocabulary when switching devices.
- No per-app or per-input-type keyboard settings. Consider per-app overrides for height.
- Done in 0.13.0. No select-all, cut, copy or paste actions. Add a compact keyboard-tools surface using
  `InputConnection.performContextMenuAction`.
- No long-press accent popup on letter keys. Needs popup infrastructure.
- No word-wise backspace deletion via touch. The accessible action exists (#50); the touch
  route is open.
- No theme thumbnails in the picker. Draw a miniature three-key motif with `KeyArt.cap`.
- No search/filter in the import review list (up to 300 rows) or learned-words review.
- No "Read top suggestion" for TalkBack. A live region on the strip would read the first
  slot when it changes and the typed prefix has at least two letters; off by default.
- No haptic on accessibility activation. `performClick()` skips the `KEYBOARD_TAP` haptic.
- Split-screen height cap uses the whole display. Base it on the window configuration bounds
  (API 30+) if the keyboard starves the editor.
- No quick settings from keyboard. Long-press the globe for a bottom sheet.
- No pause-learning quick toggle. Long-press the globe for a "Pause learning" pill.

### Delight and polish

- Theme transition animation (cross-fade or slide, 0.2–0.3s). Respect reduced motion.
- Key press ripple/particle effects (confetti for Bubblegum, sparks for Sunset Drive).
  Respect reduced motion settings.
- Suggestion bar slide-in animation. Slide suggestions in when they change.
- Custom key sounds (typewriter clicks for Classic, pops for Bubblegum). Must remain offline.
- Animated spacebar idle animation. Respect reduced motion.
- Long-press period key for punctuation menu (`!`, `?`, `...`, `…`).
- Swipe down on suggestion bar to dismiss. Temporarily collapse to reclaim vertical space.
- Loading state for suggestions: skeleton dots while the model loads on first open.
- Easter eggs for power users (typing "soorsi" five times triggers confetti).
- Customizable accent color that overrides each theme's primary color.
- Language tag on the spacebar (CH / DE / EN) showing which vocabulary leads suggestions.
- Seasonal theme details (confetti on Schmutziger Donnerstag). Compute dates on device.
- Local word of the week card in the app with one Sursee word from `soorsi.txt`.
- Key-press popup bubble, themed per design. Could later host long-press alternates.

### Code quality

- `KeyArt.java` is a god class (299 lines) with large switch statements for all five themes.
  Extract each theme into its own renderer class implementing a common interface.
- `SoorsiService.java` (334 lines) tightly couples input connection handling, predictions,
  auto-space, undo and keyboard events. Extract auto-space and undo logic into separate classes.
- Many magic numbers throughout the codebase (14dp cursor step, 400ms double-tap, 64ms repeat,
  96 context chars, various scoring values). Extract named constants.
- Scoring constants in `Prediction.java` (255, 350, 520, 410, etc.) are undocumented. Add a
  comment block explaining the scoring tiers.
- No ProGuard/R8 rules. The binary dictionary format and reflection usage in tests may break
  with minification. Add rules for release builds.
- The settings screen is built programmatically in Java rather than XML, preventing Android
  Studio layout preview. A rewrite to XML would be a large refactor.
- `startActivityForResult` / `onActivityResult` are deprecated; the Activity Result API is
  preferred. Low-priority refactor.

### Prediction and spelling

- The confirmed dialect spellings get a floor of 218 once two characters are typed, even in
  clear English (`The ec` → `ech, economic, EC`). Limiting that floor to German, dialect or
  unknown contexts is an open question.
- A word that exists in both German and dialect cannot disambiguate its follower: `Ich weiss `
  gives `es, ned, no`, with dialect `ned` ahead of German `nicht`, because both get the same
  language bonus. Weighting the older word higher or dropping the `+12` when words disagree
  would decide it.
- Dialect numerals are missing from the examples: `zwöi`, `föif`, `nüün`, `zäh`, `ölf` produce
  unrelated suggestions. Adding them needs a source for the spellings, per DIALECT.md.
- Empty context always returns Ech, Ich, I. Explore applying explicit preferences to those
  slots without duplicates or changing defaults.
- A reversible way to keep a spelling after undo could save repeated visits to My words.
  Prototype an explicit save action after undo only, with no automatic learning.

## Mistral 5 Flash learning review

Focus: learning from everyday typing, undo, preferred spelling pairs, local persistence and
clearing learned words. Baseline: 226 tests green, lintDebug clean.

Changes implemented in open pull requests, not merged by this review:

- [#68](https://github.com/L-K-M/Soorsi/pull/68): `remember()` read `personal.learned()` to
  decide whether a word was already learned, but that snapshot is only refreshed
  asynchronously when the preference listener fires. On a device, typing a learned word
  again within the same session could see a stale snapshot, conclude the word was new,
  call `learner.record()` (which returns false for an already graduated word), and return
  early without incrementing the count. The fix reads fresh from `prefs.learned()`.
  A white-box test sets the personal snapshot to EMPTY via reflection to simulate the
  real-device timing, since Robolectric fires the listener synchronously.
- [#76](https://github.com/L-K-M/Soorsi/pull/76): two settings UX fixes. (1) The
  saved-words review (`ChatImport.review` in editing mode) hid word counts; counts are
  now always visible in both the label and the accessibility description. (2) The
  spelling preference dialog lost both input fields on rotation; `onSaveInstanceState`
  now captures the dialog state and `onCreate` restores it. Two existing tests updated,
  one new rotation test added.
- [#79](https://github.com/L-K-M/Soorsi/pull/79): when a word boundary (space or
  punctuation) triggers learning, `learner.record()` increments the pending count. If
  the user then presses Backspace to remove that boundary, the count was never
  decremented — typing a word, Space, Backspace, repeated three times, would graduate
  a word the user rejected every time. `backspace()` now checks whether the deleted
  character is a word boundary and whether the preceding word has a pending count,
  calling `learner.unrecord()` to reverse it. `WordLearner` gains `unrecord()` and
  `hasPending()` with unit tests.

Verified: each branch ran `testDebugUnitTest lintDebug` green through the shared wrapper
(226–230 tests). The #68 and #79 regression tests were confirmed to fail without the fix.
Not verified on a device; only synthetic words used.

Remaining findings from this review, not yet implemented:

- **No bulk "clear all" for manually added "My words".** Chips can only be removed
  individually. WhatsApp imports have a forget-all flow; manual words do not. (Also
  noted in earlier reviews; still open.)
- **No undo for chip removal in My words / spelling pairs.** Tapping a chip's close icon
  immediately removes the word or pair with no confirmation and no undo. (Also noted in
  earlier reviews; still open.)
- **No export/import of personal vocabulary.** Users cannot back up or transfer learned
  words, manual words, or spelling preferences to a new device. (Also noted in earlier
  reviews; still open.)
- **`WordLearner.eligible` rejects camelCase words.** `iPhone`, `eBay`, `MacBook` can
  never be learned by typing; only manual My words accepts them. The check
  `(i > 0 && !Character.isLowerCase(c))` rejects any uppercase letter after the first.
- **Learned words review shows lowercase keys, not typed case.** A user who always types
  `Soorsisch` sees `soorsisch` in the review list. The store uses the lowercase key;
  the display form is not preserved.
- Done in 0.14.0 (#107). **`canRemember()` still reads the stale `personal` snapshot for the 512-count cap.**
  The #68 fix corrects `remember()` but `canRemember()` still uses `personal.learned().get(key)`
  for the `count < 512` check. On a device this could allow the count to exceed 512 by
  one before the snapshot refreshes. Low impact; needs a fresh read or a synchronous
  snapshot update after `saveLearned()`.
- **`saveLearned()` rewrites the entire learned set on every word completion.** With
  1000 learned words, each completion re-parses and rewrites the full StringSet to
  SharedPreferences. Measure on a low-end device before optimizing.
- **`Vocabulary.protectedSpelling()` is O(n) over all words and preferred values.**
  Called from `corrections()` and `nonLetterCorrection()` on every word boundary. With
  large vocabularies, the `Prediction.lower()` calls allocate significantly.
- **No search/filter in the learned-word review.** 300 words in one dialog with no way
  to find a specific word. (Also noted in earlier reviews; still open.)
- **Empty context always returns Ech, Ich, I — preferences not applied.** A spelling
  preference like `isch → esch` does not affect the empty-context starters. (Also noted
  in earlier reviews; still open.)

## Mistral-large-4 review: Sursee vocabulary, mixed-language ranking, dialect variants

Focus: `soorsi.txt` coverage, mixed-language predictions, dialect variant spellings and word
ranking, probed with realistic synthetic examples through the pure-Java engine (javac 21
against the checked-in assets; harness not committed). Baseline: `745c895`, 226 tests green.

Changes implemented in open pull requests, not merged by this review:

- [#74](https://github.com/L-K-M/Soorsi/pull/74): umlaut-less spellings now complete to umlaut
  words. `Lozarn`, `gruezi`, `nuele`, `spoeter`, `oppis` produced no suggestion for `Lozärn`,
  `grüezi`, `nüele`, `spöter`, `öppis`, and phrase context broke the same way (`gruezi ` did not
  offer `mitenand`) because the phrase map was keyed by the raw spelling. A canonical `fold()`
  (ä/ö/ü → a/o/u, ae/oe/ue collapsing too) now drives suggestions only: cached folded seed keys,
  folded phrase-map keys and lookups, and bounded dictionary probing with umlaut variants of the
  prefix while exact results are weak. Exact spellings still rank first; `knows()` and
  corrections stay exact, so `Lozarn` is never auto-corrected or treated as known. Test:
  `PredictionTest.umlautLessSpellingsCompleteToUmlautWords`.
- [#80](https://github.com/L-K-M/Soorsi/pull/80): one missing or extra letter now auto-corrects
  at word end when the neighbour-slip search is not confident (`Rechung` → `Rechnung`,
  `instaliert` → `installiert`, `updte` → `update`, `funcktioniert` → `funktioniert`,
  `chunsh` → `chunsch`). Doubled letters are excluded from the deletion probe so deliberate
  spellings like `chunnsch` stay (pinned by the existing `keepSpellings` test); `mercii`,
  `soorsii`, `zobee`, `güet` stay below the confidence floor. This settles the
  "Missing/extra single-letter corrections" item in the Swe-2-1 section above. Test:
  `PredictionTest.oneMissingOrExtraLetterCorrectsOnlyWhenConfident`.

Verified working, no change needed: mid-message code switches (`chunsch hüt zobe au mit, do you `
→ English; `ech ha s Update installiert, can you ` → `send`; `merci, I have a ` → English;
`Can you send me the Rech` → `Rechnung`; `I am in So` and `see you in So` → `Soorsi`; `z So` /
`uf ` / `vo ` / `de Zug vo ` → `Soorsi`, `Lozärn`), language-of-sentence next words
(`ich habe das ` → `ist`, not `goht`), variant offers after German (`das isc` → `isch`,
`das es` → `esch`), key-adjacency umlaut corrections (`oppis` → `öppis`, `spoter` → `spöter`,
`gommer` → `gömmer`), and replacements (`r|Lozarn` already offered `Lozärn` via alphabet
probing, `r|gruezi` offered `grüezi`).

Measured (JVM, warm, synthetic keystrokes): `suggest()` 8–64 µs per keystroke, shallow
`correction()` 4–9 µs; the #80 deep pass adds roughly 20–50 µs once per word end only, so the
per-keystroke path is unchanged. #74 keeps the per-keystroke path allocation-neutral (folded
seed keys are computed once at load).

Remaining, still open:

- **Dialect numerals and particles are missing** and need a cited source per DIALECT.md before
  they enter `soorsi.txt`: `zwöi`, `drü`, `füüf`, `föif`, `nüün`, `sächs`, `ölf` are unknown
  (`föif` even suggests the wrong `Fiirabig`) and `ufe` is unknown; `zäh` is known. (Extends the
  dialect-numerals note in the Mistral 5 Nano section above.)
- **Ranking open questions**, unchanged and also listed above: the confirmed-spelling floor of
  218 applies for any prefix of two or more letters even in clear English (`The ec` →
  `ech, economic, EC`); `ich weiss ` still gives `es, ned, no`; after `hüt ` the confirmed
  boost lets the count-1 `ned` outrank the count-3 `am` (`esch, ned, zobe`).
- `Lozern` (mixed e/u spelling) matches neither `Lozärn` nor `Luzern` under the fold; treated as
  a deliberate spelling and left alone.

## Glm-5-3-editing review: tapped words, replacement boundaries, duplicate callbacks

Focus: tapping earlier words, selections, replacement boundaries, stale editor callbacks and
preserved surrounding text (the area of `745c895`), then the whole project. Baseline green at
`745c895` through the shared wrapper; PR #57 (combining accents in suggestion spans) skipped as
decided. Every behaviour was probed with synthetic input and the editor's selection updates
delivered after each committed key — the ordering a phone produces, where the keyboard's posted
refresh runs first and the update arrives second. In Robolectric this needs a manual
`onUpdateSelection` call; without it the revisit paths stay cold and hide the bugs below.

Changes implemented in open pull requests, not merged by this review:

- [#72](https://github.com/L-K-M/Soorsi/pull/72): a suggestion tap that shortens the word (a
  preference such as `issima → esch`) left the expected context shorter than the 96-unit window,
  so the exact comparison in `swap()` failed and Soorsi disowned the space it had just written:
  `.` after the tap produced `esch .` instead of `esch. `, and a second Space doubled it.
  `sameContext()` accepts the shorter expected context as a suffix of the editor window (what was
  cut from its start predates the replacement, and both edits stay cursor-anchored); equal lengths
  keep the exact comparison. Used by `swap()` and the Space branch of `followSpace()`. This
  settles the Opus item "Undo and automatic spaces after a much shorter replacement", narrowed
  on the way: `finishWord` corrections can never shorten the total text (a repeated-letter
  deletion returns exactly what the trailing space adds), so the correction-undo path was never
  affected — only the suggestion-tap path was.
- [#77](https://github.com/L-K-M/Soorsi/pull/77): a Backspace selection update is indistinguishable
  from a deliberate step left, so it armed the revisit flag. The strip switched to whole-word
  replacements for the word before the cursor, and that branch clears `WordTaps`, destroying the
  near-miss evidence: typing `wvag` with two near misses, deleting the last letter, retyping it
  and pressing Space left `wvag ` instead of `what ` (the strip degenerated to `evag`; the
  two-substitution correction exists only through `addTapEdits`). Each repeat of a held Backspace
  also re-ran `replacements()` (55-151 us JVM per the latency section) every 28-64 ms. The service
  now marks the deletion and its selection update computes the revisit without the left-step term;
  deletions inside an earlier word keep the replacement flow, both through the cursor sitting
  mid-word and through an already armed `wordEdit`.
- [#82](https://github.com/L-K-M/Soorsi/pull/82): settles the Opus item "Predictions run twice per
  key", confirmed first with counts (`before=2 selected=2 after=2` for one letter plus its update).
  `suggest()` snapshots the context, shift state, layout split, vocabulary, model and the revisit
  flag in the only form that can change the outcome (it only chooses between completions and
  replacements while a prefix is being typed, so an empty prefix makes it irrelevant — corrections,
  whose cursor advance flips the flag, stay skip-eligible). The duplicate refresh re-reads only the
  text before the cursor and keeps the strip when nothing changed.

The three branches merge cleanly together: 232 tests green, `lintDebug` and `assembleDebug` green
on the merged tips. Per branch through the shared offline wrapper: 227 tests on #72 and #82, 228
on #77, the same pre-existing lint warnings as `main`. Each discriminating test was
mutation-checked against unfixed `main` and fails there with the signature named in its PR
(`esch .` / `esch  `, an armed `wordEdit` / `evag`, `selected=2`). Not verified on a device, with
real editors or TalkBack; no visual or layout change, so the checked-in previews remain the visual
record.

Checks from this pass that close earlier questions:

- Backspace undo of a shortening correction (`helllo` → `hello` on Space in a 100+ character
  message) already worked on `main`: `hello ` and `helllo` are the same length in UTF-16 units, so
  the window never shrinks on the correction path. No fix was needed there.
- No stale-state hole found on paste, selections or app-driven cursor moves: every
  editor-mutating path re-reads and compares before editing, and a skipped duplicate update can
  never cause a wrong edit because the tap guards (`wordEdit.unchanged()`, `swap()`) re-verify.

Remaining ideas from this pass:

- **Cache `replacements()` while a word is parked.** With #82 skipping duplicate callbacks and
  #77 removing the held-Backspace repeats, what remains is every cursor move inside an earlier
  word recomputing the full one-edit search (55-151 us JVM, the allocation outlier of the latency
  section). A per-(word, prior, vocabulary) cache would make parking the cursor free; measure the
  real callback rate on a device before building it.
- **Residual of #82:** an app that edits only the text *after* the cursor while the text before it
  stays byte-identical leaves the strip one interaction stale; the next keystroke or the tap guards
  correct it. A full re-verify would spend the two reads the skip saves on every keystroke.
- **Test infrastructure:** an `InputConnectionWrapper` whose `sendKeyEvent` applies `KEYCODE_DEL`
  to the `Editable` lets plain-deletion flows run end-to-end against the unattached Robolectric
  editor (#77 uses it; the Glm-5.4 section notes the drops). The same wrapper can carry arrow keys
  for cursor-move tests that today assert only at the `Keyboard` listener.

## Deepseek-4-1-flash correction review: non-letter slips, undo, addresses and spacing

Scope: mistaken digit and punctuation taps, undo, accidental rewrites of codes and addresses,
automatic spacing and case, then the whole project. Baseline on `main` at `745c895`: tests and
`lintDebug` green through the shared wrapper. Every behaviour below was reproduced by replaying
synthetic keystrokes through `SoorsiService.type()` in a throw-away Robolectric test, or read from
the code. No device, no real messages, no new network or storage access.

Changes implemented in open pull requests, not merged by this review:

- [#78](https://github.com/L-K-M/Soorsi/pull/78) joins a typed ending before a clause mark.
  `soorsi.ch,` used to become `soorsi. ch, ` because `followSpace` continued the join only on
  Space, Enter, `/` and `?`. `AutoSpace.closes` adds `, . ! ; )` and the join keeps the automatic
  space that normally follows the mark; `:` and `?` stay excluded so a port or a query can follow.
  Backspace still undoes the join, and with **Space after punctuation** off the address joins
  without a space. `docs/guide.md` is updated. Two tests added.
- [#81](https://github.com/L-K-M/Soorsi/pull/81) ends the symbol pages with `,` and `.`: `?123` now
  reads `ABC globe , Soorsi . enter` (or the field's `@`/`/` in the first slot) and the underscore
  moves to `=<`. Same weights, so no geometry test moved. `addressFieldsSwapTheCommaWithTheirOwnSymbol`
  now also pins that an address field keeps its own key on the symbol page.
- [#83](https://github.com/L-K-M/Soorsi/pull/83) lets Backspace take a tapped correction back:
  tapping `hello` for `h3llo` used to leave `hello` for good. `choose()` writes the `Undo` record
  whenever the accepted word does not start with the typed token, so a completion (`Up` → `Update`)
  still only gives up its space, and the restored spelling is protected from a second correction.
- [#85](https://github.com/L-K-M/Soorsi/pull/85) keeps the space bar's stickers off a label that
  fills the key, for all five themes. At 2.0× on 320 dp the cap read `zigzag Soorsi checker`;
  `KeyArt.roomForStickers` wants 68 dp free beside the label, so 1.0× and 1.3× keep their art and
  2.0× gets a plain cap.

Verified as already correct, so nobody spends another pass on them (chat field, automatic spacing
and correction on, synthetic text): `IBAN CH93 0076 2011 6238 5295 7`, `040 123 45 67`,
`+41 79 123 45 67`, `CHF 1'250.00`, `3, dann`, `1'000 Lüt`, `27.12.2026`, `10.5.2026`, `12:30`,
`H2O`, `MP3`, `A1`, `SO-6210`, `X7-4412`, `3x4`, `80 %`, `WLAN 2.4/5`, `v0.10.0`, `#soorsi`,
`Bestellung #12`, `@soorsi`, `Art. 5`, `Nr. 4X7-2`, `Zimmer 5`, `6210 Sursee`,
`Bahnhofstrasse 12`, `J. Meier`, `Hans A. Meier`, `a@b.ch`, `www.soorsi.ch`, `soorsi.ch/a_b`,
`soorsi.ch/guide#abc`, `https://example.ch/a?b=1&c=2`. Digit and punctuation slips
(`h3llo`, `Gu5en`, `w9rld`, `e,ample`, `ti.e`) work, `test1`/`a1b2`/`2026`/`I'm`/`don't` stay
untouched, and a restricted field does none of it. The "undo and automatic spaces after a much
shorter replacement" item reproduces no longer: both sides of the comparison are suffixes of the
same text cut to 96 units, so a 120-character message with a preference pair behaves.

Still open in this area, in the order I would take them:

- **A bare host with a port or a query still splits.** `soorsi.ch:8080` → `soorsi.ch: 8080` and
  `soorsi.ch/a?b=1` → `soorsi.ch/a? b=1`, because `AutoSpace.shouldAdd` only recognises `@`,
  `://`, `www.` and `mailto:` as non-prose. Extend the test to a token whose last dot is followed
  by letters (the `domainEnding` machinery is already there) for `:` and `?` only; keep
  `Ziit: 12:30` and prose such as `Soorsi.ch: eifach schriibe` in mind, which is the reason this
  needs a taste call rather than a rule.
- Done in 0.14.0 (#98). **`e.g.` and `i.e.` still gain a space** (`e. g. `), while German `z. B.` is right. A language
  specific rule in `AutoSpace.shouldAdd` would work only if it also leaves `Hans A. Meier` alone.
  Needs a native English judgement first.
- Done in 0.14.0 (#95). **Enter never corrects the last word.** `wvag` + Enter stays `wvag`; in a Send field that is
  correct behaviour and must stay. A newline-time correction should fire only when the app will
  insert a line break (`IME_ACTION_NONE`/`UNSPECIFIED`, multi-line), reuse the `Undo` record and
  leave SEND/GO/SEARCH/DONE untouched.
- **One non-letter slip per word.** `h4ll0` is never corrected because the second digit restarts
  the candidate and a short token is rejected. Deliberate and bounded; worth one sentence in the
  guide rather than a change.
- Done in 0.14.0 (#104). **`deleteWord` has no undo** and clears a pending correction undo. The deleted range is already
  known, so the same `Undo` record would fit.
- **A spacebar drag drops a pending automatic space** (`moveCursor` clears `automaticSpace`), so
  Backspace after a drag cannot take back the space Soorsi added. Already listed above; still a
  decision, not a bug.
- **Two cursor keys on the MORE page.** MORE's bottom row is `_` and `.`; a pair of arrows costs
  nothing there and removes the only reason to reach for the spacebar drag inside a word. Keep the
  existing `Move cursor` accessibility actions.
- **Discoverability of undo.** The only hint is the settings line "Backspace undoes a correction."
  A short lake-coloured underline under the word Soorsi just changed, fading after ~600 ms and off
  with reduced motion, would answer "what did it just change?" without moving anything.
- Done in 0.14.0 (#105). **Settings order.** At 360×800 four full-width sliders separate the theme swatch from **Try
  typing here**, so the app's best demonstration sits below the fold. Moving the sample field above
  the sliders is a one-block change in `MainActivity.onCreate`; the sliders would then need a
  visible link to the field they affect.
- **`Vocabulary.protectedSpelling` does three linear scans per keystroke** (`words` twice through
  `preferred.values()`), which `words.contains` (already a `TreeSet` with a case-insensitive
  order) would reduce. Small win, no behaviour change.

Checked and ruled out again: `?!`, `...`, closing quotes and brackets, the second space being
swallowed, `Hoi` + `"` + `,`, sentence case from the app's `getCursorCapsMode`, and the contrast of
the settings palette (light 14.7 / 7.2 / 6.2 / 6.4 / 3.1:1, night 16.7 / 9.9 / 11.2 / 8.2 /
3.8:1 for ink, muted, lake, on-lake and the slider track).

## Swe-2-1 dictionary validation review: artifacts, privacy boundary and addresses

Focus: reproducibility and consistency of the dictionaries, phrase/source data, artwork,
packaged privacy boundary, validation and missing automated checks, then the rest of the
keyboard. The offline/privacy rules and the Sursee spellings were preserved; all text input was
synthetic. The starting baseline was `745c895` with 225 tests green, no failures/errors/skips
and six known lint warnings; `main` advanced while the review ran, and the implementation
branches are independent rather than stacked.

Reproduced before implementation:

- `python3 tools/dictionaries.py --check` exactly reproduces `words.bin` and `NOTICE.txt` from
  the pinned AOSP blobs: 120 462 words, SHA-256
  `5bbe664e565d6e8c7a6ed3877dfd87290ec8e716fc0544cc8ef21e007b7ed029`.
- The unsigned release APK is about 5.3 MB. `aapt` reports only the self-scoped
  `ch.lkm.soorsi.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, no Internet permission; the merged
  manifest keeps backup disabled and data-extraction rules present.
- The shipped index consumes exactly, has sorted unique lowercase keys, no `ß`, NFC Latin text
  and representative accented entries. Phrase assets remain small (96 German, 88 English and
  391 dialect lines; 556 unique lowercase words), portable UTF-8/NFC and apostrophe-consistent.
- Robolectric previews were inspected in English and German at 320 dp and unfolded widths,
  including large-font keyboard and settings states. Most interface and performance notes from
  this pass duplicated entries already above and are not repeated here.

Changes implemented in open pull requests, not merged by this review:

- [#86](https://github.com/L-K-M/Soorsi/pull/86) pins privacy and notice invariants in unit
  tests: no Internet permission in the source manifest, backup and broad extraction stay off,
  and the generated notice has a deliberate SHA-256 pin beside the existing `words.bin` pin.
- [#87](https://github.com/L-K-M/Soorsi/pull/87) runs `python3 tools/dictionaries.py --check`
  in the release workflow before the Gradle build, so the pinned upstream lists, binary index
  and notice cannot drift silently.
- [#88](https://github.com/L-K-M/Soorsi/pull/88) inspects the merged release APK with the
  build-tools `aapt` after `assembleRelease` and fails if `android.permission.INTERNET` appears
  or the compiled backup/data-extraction boundary disappears.
- [#89](https://github.com/L-K-M/Soorsi/pull/89) restores reproducibility of the Skull Club
  artwork. `tools/skull.txt` referenced a missing `pixeltool.py`; the branch adds a small
  stdlib-only renderer with validation, atomic output and `--check`, plus Python/Robolectric
  coverage, documentation and CI. The checked-in PNG matches byte-for-byte, SHA-256
  `904b308f1fa9e0c4297d474d56eab7b7d1ee0133e91f71b32fcc48f5b1e224f3`.
- [#90](https://github.com/L-K-M/Soorsi/pull/90) joins a completed `.ch`/`.com`/`.net`/`.org`
  domain before ordinary closing punctuation (`soorsi.ch,` no longer stays `soorsi. Ch,`),
  while keeping `/` and `?` available for paths and queries and leaving `:` open for ports. It
  preserves the explicit-space escape and the automatic-spacing setting and updates the guide.
  This is an independent implementation of the same item already recorded for #78; treat them
  as alternatives, not additive work.
- [#91](https://github.com/L-K-M/Soorsi/pull/91) pins malformed-UTF-8 rejection in WhatsApp
  imports. The suspected silent replacement turned out to be wrong — `CharsetDecoder` already
  reports malformed input — so this is regression coverage for the documented UTF-8 boundary,
  not an importer behavior change.

Verification: #86, #90 and #91 each ran the shared offline wrapper green with 228/228/226 tests
respectively and no lint errors (the same six known warnings); #89 ran 226 tests plus four
Python renderer tests and the byte-exact artwork check; #87 was workflow-only and the local
networked dictionary check matched exactly; #88's extracted shell check passed against the
locally assembled release APK. GitHub Actions is green on all six pull requests. Two first runs failed before
executing the changed behavior because Robolectric's runtime Maven artifact download hit an
`IOException`; a retry was green, and no review comments arrived. Not verified on a device or
emulator; no real messages, accounts or user data were used.

Remaining ideas from this review:

- **Dictionary generator edge cases.** Normalize NFC before the Latin filter, fold uppercase
  `ẞ` as well as lowercase `ß`, validate frequency-byte and encoded-length limits, and cover
  lowercase-expanding characters with synthetic in-memory rows. Python string lowercase, Java
  `String.toLowerCase` and the runtime's per-character `Character.toLowerCase` are not identical
  in that corner, even though the shipped corpus currently sorts correctly. Add a small stdlib
  `unittest` harness rather than networking in tests.
- **Index validation depth.** `DictionaryTest` catches trailing bytes, duplicate keys and
  ordering faults in the shipped asset, while the runtime loader trusts ordering after record
  parsing. Decide deliberately whether runtime defense-in-depth is worth its cost; do not add a
  per-keystroke validation pass.
- **CI stability for Robolectric.** Pin or cache the instrumented Android runtime artifacts
  Robolectric fetches at test time. The transient Maven `IOException` above cost otherwise green
  runs and is unrelated to Soorsi's offline application boundary.
- **README screenshot freshness.** `docs/completion.png` and `docs/autocorrection.png` are the
  documented copy targets, but fresh same-size previews are not pixel-identical; differences are
  confined to the suggestion-strip rows. Determine whether this is stale artwork or host font
  rendering noise before copying new binary screenshots, and prefer structured geometry/pixel
  assertions over fragile whole-image goldens.

## Release boundary

Leave versioning, signing, publishing and release automation to the separate release work. Soorsi
must remain offline and use only synthetic data in tests.
