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

### Features

- No clipboard access (long-press or dedicated key to paste). Standard keyboard feature.
- No gesture/swipe typing. Complex to implement well; nice-to-have.
- No emoji key or panel. The symbol layers have punctuation and math symbols but no emoji.
- No bulk "clear all" for manually added "My words" — chips can only be removed individually.
  WhatsApp imports have a forget-all flow; manual words do not.
- No custom delimiter after suggestion tap — suggestions always insert a trailing space.

### Visual and layout

- Layer switch labels are cryptic: "?123" (ABC→symbols), "=<" (symbols→more), "123"
  (more→symbols). Content descriptions are proper but the visual labels could be clearer.
- The space bar displays "Soorsi" as visual branding. Content description is "Space" so
  accessibility is correct, but some users may find the branding distracting.
- Minimum keyboard row height is 28dp at 80% on short screens, below the 48dp touch-target
  guideline. Acceptable tradeoff for a keyboard; users can increase height via the slider.

### Code quality

- `startActivityForResult` / `onActivityResult` are deprecated; the Activity Result API is
  preferred. Low-priority refactor.
- The settings screen is built programmatically in Java rather than XML, preventing Android
  Studio layout preview. A rewrite to XML would be a large refactor.
- Scoring constants in `Prediction.java` (255, 350, 520, 410, etc.) are undocumented. A
  comment block explaining the scoring tiers would help future maintainers.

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

## Release boundary

Leave versioning, signing, publishing and release automation to the separate release work. Soorsi
must remain offline and use only synthetic data in tests.
