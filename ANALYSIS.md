# Soorsi review backlog

## Mistral-5-nano review

Changes implemented in open pull requests, not merged by this review:

- [#5](https://github.com/L-K-M/Soorsi/pull/5): German localization wording fixes — unified
  Backspace label on "Löschtaste", replaced "Zeilenumbruch" with "Eingabe" for Return,
  "Zurück" with "Vorheriges" for previous field, "Tastaturdesign" with "Tastaturlayout",
  "Worthäufigkeiten" with "Wortzählungen", and corrected "40 letters" to "40 characters".
- [#17](https://github.com/L-K-M/Soorsi/pull/17): IME robustness — recalculate keyboard row
  heights in `onConfigurationChanged` (rotation/unfold/multi-window), cancel key press on
  horizontal slide-off (not just vertical), and skip malformed entries in saved word counts
  instead of crashing on `NumberFormatException`.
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
  state changes. Cache each key cap as a Bitmap per theme and pressed state, regenerating
  only when those change. This is the largest remaining drawing-performance win.
- `Prediction.suggest()` iterates all seed entries and probes the sorted index on the main
  thread per keystroke. Likely fast enough on modern hardware but could jank on low-end
  devices. Consider a background computation with a generation counter.
- The `Prediction` model (~1.6 MB `words.bin` loaded into memory) is never released.
  Override `onTrimMemory()` to drop the model under memory pressure and reload lazily.
- `SoorsiService.refresh()` calls `ic.getTextBeforeCursor(96, 0)` on every keystroke — an
  IPC round-trip to the input connection. Debounce prediction requests or cache the context
  text between keystrokes to reduce IPC overhead.
- `Prediction.Context.parse()` runs a regex split (`[^\p{L}'’]+`) on every prediction request,
  allocating a new array each time. Replace with a manual character scan to reduce GC pressure.
- Switching themes creates a new `KeyArt` instance, re-decoding the skull bitmap each time.
  Cache `KeyArt` instances per theme or at least cache the decoded bitmap statically.

### Features

- No clipboard access (long-press or dedicated key to paste). Standard keyboard feature.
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
- Memphis theme spacebar zigzag/checker decorations may overlap the "Soorsi" text on narrow
  screens (320dp). Hide decorations when key width is below a threshold.
- Bubblegum theme heart decorations on the spacebar may overlap text on narrow screens.
  Same fix: conditionally hide decorations on narrow keys.
- Theme picker swatches use a generic semi-transparent blue pressed overlay (`0x22007881`)
  that doesn't match any theme's pressed color. Use a theme-appropriate pressed tint.
- No visual indicator of the current input layer (ABC vs symbols vs more). Consider a subtle
  background tint on the active layer's mode key.
- Spacebar drag-to-move-cursor uses a fixed 14dp step, which feels inconsistent across
  screen densities. Make the step proportional to key width or use velocity-based movement.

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
- **Customizable accent color**: let users pick an accent color that overrides each theme's
  primary color for personalization.

## Step-5 review changes

These changes are implemented in open pull requests, not merged by this review:

- [#4](https://github.com/L-K-M/Soorsi/pull/4): accepting a completion before existing whitespace no longer inserts a second space.
- [#10](https://github.com/L-K-M/Soorsi/pull/10): punctuation and digits refresh sentence-case state, including when automatic spacing is disabled.
- [#6](https://github.com/L-K-M/Soorsi/pull/6): suggestions are hidden at mid-word cursors and over selections where replacement is not allowed.
- [#8](https://github.com/L-K-M/Soorsi/pull/8): Backspace can retry a partially typed recognized domain ending without deleting the original automatic space.
- [#7](https://github.com/L-K-M/Soorsi/pull/7): regression coverage for editor actions, rejected actions, no-enter-action fallback, numeric/phone/date opt-outs and restart cleanup.
- [#9](https://github.com/L-K-M/Soorsi/pull/9): malformed local word counts no longer crash vocabulary loading or hide valid entries.
- [#14](https://github.com/L-K-M/Soorsi/pull/14): `tail()` no longer splits UTF-16 surrogate pairs (emoji) at the 96-character context boundary, preventing incorrect word-boundary detection during prediction and correction.
- [#15](https://github.com/L-K-M/Soorsi/pull/15): double-tapping the spacebar within 400ms on the ABC layer inserts ". " (period + space), with correct auto-capitalization and compatibility with automatic spacing and typo correction.

Validation is tracked in the pull requests. The shared Gradle queue prevented a clean local baseline
from starting during the initial review window; no device installation or real user data was used.

## IME editing and field behavior

- Number, phone and date/time fields currently share `123+*`, `456-#`, `789,/`, `.0:`. Add a
  phone-specific variation only after checking platform expectations: convenient `+ 0 * #`,
  parentheses and pause/wait without taking space from decimal or signed-number entry. Keep
  predictions, corrections, automatic spacing and personal vocabulary disabled in every variant.
  Cover narrow and landscape layouts with Robolectric.
- The keyboard has no select-all, cut, copy or paste actions. Add a compact keyboard-tools surface
  using `InputConnection.performContextMenuAction`, with correct enabled states and no action when
  the connection is unavailable. Test selection/cursor behavior and keep the main layout uncluttered.
- `joinDomain` lowercases the typed suffix, so `Example.Ch ` becomes `example.ch `. Preserve the
  user's casing while keeping recognized endings case-insensitive. Bundle with any future domain
  state work and test mixed-case input, backspace undo and cursor movement.
- Globe intentionally opens Android's input-method picker. If adding a long-press direct-next-IME
  shortcut, retain an accessible picker action and test `supportsSwitchingToNextInputMethod`.

## Settings, import and privacy

- `ChatImport` holds the URI, sender and review selection only in memory. Rotation or process
  recreation loses an in-progress import. Save only non-sensitive UI state (stage and selected
  word keys), reacquire the content URI safely, and never persist sender names or message bodies.
  Add lifecycle and privacy tests before changing this flow.
- My words and spelling preferences are removed immediately by a chip's close icon with no Undo.
  Add a short Undo that restores the exact word or pair. Keep the existing explicit confirmation
  for forgetting all imported words, and do not retain message context.
- Clipboard history, text expansion and one-handed layouts are possible future conveniences, but
  each needs an explicit local-storage, expiry and discoverability design. Do not add cloud
  suggestions, network permissions or automatic learning to implement them.

## Prediction, spelling and typing comfort

- The keyboard has no emoji input method — no emoji key, panel, or long-press variants. Users must
  switch to another keyboard to type emoji, breaking flow in multilingual conversations. Any emoji
  solution must remain offline and avoid network permissions.
- `AutoSpace.shouldAdd` adds a transient space after a bare digit token before `.`, `,` or `:`
  (e.g. typing `12:` produces `12: ` until the next digit triggers `joinsNumber` to remove it).
  The final result is correct, but the intermediate state is visible if the user stops mid-number.
  A fix could skip the space when the token is all digits and the mark is a numeric separator,
  but must preserve sentence-ending periods after numbers (e.g. "I have 3. Next").
- Measure cold and warm prediction latency and allocations on a low-end Android target before
  changing the ranking engine. Current loading is off the main thread and corrections probe the
  sorted index; retain that bounded design unless measurements justify more work.
- `Prediction.suggest` scans the entire matching dictionary range on the main thread for every one-letter prefix. Benchmark cold and warm a, s and e with 300 synthetic imported words. Compare top three and allocations across language contexts before caching anything.
- Keyboard ellipsizes long suggestions at the end. At 320dp try three saved compounds with the same first 15 letters. Explore middle ellipsis only on collisions, preserve the full accessible name and committed word. Check 780dp and German and English settings at large font scale.
- `WhatsApp.WORD` accepts only a subset of Latin letters despite the broader README description. Decide supported accents and combining marks with local speakers. Test synthetic café, façade and decomposed umlauts across three messages and keep exclusions for identifiers, links and attachments.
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
- [#12](https://github.com/L-K-M/Soorsi/pull/12): spelling preference pairs skip entries with
  empty halves, and a new `PreferencesTest` pins the robust reading of saved counts (malformed,
  empty, negative) plus the legacy `imported` to `learned` upgrade. Main's `5ab7a7f` already fixed
  the counts side; this PR closes the preferred-pairs gap and covers both.
- [#22](https://github.com/L-K-M/Soorsi/pull/22): holding a suggestion for half a second saves it
  under My words with a short toast; a tap still completes. Standard long-click action for
  accessibility; unreachable in restricted fields.
- [#13](https://github.com/L-K-M/Soorsi/pull/13) is superseded by main's `5ab7a7f`, which already
  rebuilds the running keyboard's vocabulary when `words`, `preferred` or `learned` changes.
  Kept open for the user to close.

Verified locally on the merged state of #11, #12 and #22 with the shared Gradle wrapper:
`testDebugUnitTest lintDebug assembleDebug` green, 59 tests, no lint errors. Not verified on a
device; no real user data used.

New ideas from this review (settings/vocabulary scope; the WhatsApp import items were dropped
because 0.7.0 replaces the importer):

- Long-press accents on letter keys: a small popup per key offering the regional alternates that
  make sense on a Swiss QWERTZ (for example `a` → `à â`, `s` → `ß`, `u` → `û ù`). Needs popup
  infrastructure and a reduced-motion-safe animation; keep the popup keys at the same tap height
  as the row below.
- Word-wise backspace deletion: after a hold threshold (about 1.5 s), repeat deletes whole words
  via `deleteSurroundingTextInCodePoints` instead of characters, with the same undo record shape
  the correction undo uses so Backspace can restore. Must stay disabled in restricted fields.
- Theme thumbnails in the picker: draw a miniature three-key motif with `KeyArt.cap` inside each
  swatch so the dialog previews actual keycaps instead of only the banner art and name. Reuse the
  existing preview rendering so tests can assert it.

## Release boundary

Leave versioning, signing, publishing and release automation to the separate release work. Soorsi
must remain offline and use only synthetic data in tests.
