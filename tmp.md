# Soorsi review — mistral-5-flash

Review of origin/main at `d798fb0` (Soorsi 0.13.x, offline Swiss QWERTZ keyboard).
Scope: whole keyboard — split layout, clipboard, typing, correction/recovery,
accessibility, performance, visual design, settings app. No code written in this step.
Draft #92 (decomposed accents in context, duplicate straight/curly apostrophe
suggestions) is explicitly left alone.

---

## Bugs and correctness

### B1. `e.g.` / `i.e.` gain a spurious space (`e. g. `)
`AutoSpace.shouldAdd` treats every period after a single letter as a sentence end.
English abbreviations `e.g.`, `i.e.` become `e. g. ` and `i. e. ` while German `z. B.`
is correct. A short allow-list of English abbreviation patterns in `shouldAdd` (not a
rule for every single letter) would fix it. Must also leave `Hans A. Meier` alone.
File: `AutoSpace.java` (`shouldAdd`). Already noted in ANALYSIS.md but still open.

### B2. A bare host with a port or query still splits
`soorsi.ch:8080` → `soorsi.ch: 8080` and `soorsi.ch/a?b=1` → `soorsi.ch/a? b=1`.
`AutoSpace.shouldAdd` only recognises `@`, `://`, `www.`, `mailto:` as non-prose.
`:` and `?` are deliberately excluded from `closesDomain` (they can continue a port or
query). Extending the `domainEnding` machinery to `:` and `?` only when the token's last
dot is followed by letters would fix it, but `Ziit: 12:30` and prose like
`Soorsi.ch: eifach schriibe` need a taste call. Noted in ANALYSIS.md, still open.

### B3. Enter never corrects the last word
`wvag` + Enter stays `wvag`. In a Send field that is correct and must stay. A
newline-time correction should fire only when the app will insert a line break
(`IME_ACTION_NONE`/`UNSPECIFIED`, multi-line), reuse the `Undo` record, and leave
SEND/GO/SEARCH/DONE untouched. Noted in ANALYSIS.md, still open.

### B4. `deleteWord` has no undo and clears a pending correction undo
The accessible Delete word action (`SoorsiService.deleteWord`) removes text with no
`Undo` record, so Backspace cannot restore it. It also clears `automaticSpace` and
`undo` via `forgetTyping()`. The deleted range is already known, so the same `Undo`
record shape used for corrections would fit. Noted in ANALYSIS.md, still open.

### B5. Spacebar drag drops a pending automatic space
`SoorsiService` clears `automaticSpace` on cursor moves, so Backspace after a
space-drag cannot take back the space Soorsi added. A decision, not clearly a bug —
but worth documenting in the guide if kept. Noted in ANALYSIS.md, still open.

### B6. One non-letter slip per word
`h4ll0` is never corrected because the second digit restarts the slip candidate and a
short token is rejected. Deliberate and bounded, but worth one sentence in the guide.
Noted in ANALYSIS.md, still open.

### B7. `canRemember()` still reads the stale `personal` snapshot for the 512-count cap
PR #68 fixed `remember()` to read fresh from `prefs.learned()`, but `canRemember()`
still uses `personal.learned().get(key)` for the `count < 512` check. On a device this
could allow the count to exceed 512 by one before the snapshot refreshes. Low impact.
File: `SoorsiService.java` (`canRemember`).

### B8. `saveLearned()` rewrites the entire learned set on every word completion
With 1000 learned words, each completion re-parses and rewrites the full StringSet to
SharedPreferences on the main thread. Measure on a low-end device before optimizing,
but the write-amplification is real. File: `Preferences.saveLearned`, called from
`SoorsiService.remember()`.

### B9. `Vocabulary.protectedSpelling()` is O(n) per call
Called from `corrections()` and `nonLetterCorrection()` on every word boundary. Does
three linear scans (`words` twice through `preferred.values()`). `words.contains`
(already a `TreeSet` with case-insensitive order) would reduce this. Small win, no
behaviour change. File: `Vocabulary.java`.

### B10. Learned words review shows lowercase keys, not typed case
A user who always types `Soorsisch` sees `soorsisch` in Review learned words. The
store uses the lowercase key; the display form is not preserved. Store the display
casing alongside the lowercase key. Noted in ANALYSIS.md, still open.

### B11. A completion the writer immediately undoes still counts toward the pending three
Typing a word, pressing Space and then Backspace three times graduates a word that was
never kept. PR #79 added `unrecord()` for the boundary-deletion case, but the
completion-then-undo path may still count. Verify against current code. Noted in
ANALYSIS.md.

---

## Performance

### P1. Height slider writes SharedPreferences on every 5% step
One drag rewrites the XML ~11 times on the main thread. Keep the live preview and
persist when the drag ends (`Slider.addOnSliderTouchListener` with `onStopTrackingTouch`).
File: `MainActivity.java` (height slider). Noted in ANALYSIS.md, still open.

### P2. `applyTheme()` re-styles every key with individual layout passes
`setTypeface`, `setPadding`, `setTextColor` and `invalidate` each can request a layout
pass, for all ~59 views. Batch into one pass. File: `Keyboard.applyTheme()` /
`Keyboard.style()`. Noted in ANALYSIS.md, still open.

### P3. `Prediction` model (~1.6 MB `words.bin`) is never released
Override `onTrimMemory()` in `SoorsiService` to drop the model under memory pressure
and reload lazily. File: `SoorsiService.java`. Noted in ANALYSIS.md, still open.

### P4. `corrections()` builds a `String` for every slip it probes
~1400 bytes for a three-letter prefix, most of the ~1500 bytes a keystroke allocates.
Probe the sorted index with a `char[]` key instead. After #26 the comparison already
walks characters, so the change is smaller. The seed check is the hard part (`seeds`
is a `LinkedHashMap<String, Seed>` and iteration order decides ties). Replacement taps
are the allocation outlier: 22–47 KB per call. Noted in ANALYSIS.md, still open.

### P5. Caps and predictions during a held Backspace
Every repeat (64 ms, accelerating to 28 ms) calls `changed(true)`, which queries
`getCursorCapsMode` and posts a `refresh` that reads 96 characters: up to 30 synchronous
editor calls per second. Run both only when the last deletion is more than ~150 ms old.
Extends #32. File: `SoorsiService.java` (`backspace`, `changed`). Noted in ANALYSIS.md.

### P6. Spacebar drag steps are the worst interactive path in the editor contract
Each 14 dp step asks the editor 2–3 questions (`atEdge`: selection plus text in the
direction of travel). A ten-step drag is up to thirty cross-process round trips on the
thread that must answer the next key. A cached window was implemented and abandoned
(needs `onUpdateSelection` to confirm the cursor landed, which Robolectric and some apps
do not deliver reliably). Any future attempt must keep the "never leaves the field"
safety property. Noted in ANALYSIS.md.

### P7. Cache `replacements()` while a word is parked
With #82 skipping duplicate callbacks and #77 removing held-Backspace repeats, what
remains is every cursor move inside an earlier word recomputing the full one-edit
search (55–151 µs JVM, the allocation outlier). A per-(word, prior, vocabulary) cache
would make parking the cursor free; measure the real callback rate on a device first.
Noted in ANALYSIS.md.

---

## Visual and layout

### V1. Non-CLASSIC themes do not adapt to dark mode
Memphis, Skull Club, Sunset Drive and Bubblegum use fixed colors and are glaring in
dark mode. Only Classic follows the system day/night appearance. Add night variants
for each theme's background and ink colors, selected via `uiMode` configuration.
File: `KeyArt.java`, `KeyTheme.java`, `res/values-night/`. Noted in ANALYSIS.md, still open.

### V2. Layer switch labels are cryptic
`?123` (ABC→symbols), `=<` (symbols→more), `123` (more→symbols). Content descriptions
are proper but the visual labels could be clearer (e.g. `ABC`, `123`, `+#`). File:
`Keyboard.show()`. Noted in ANALYSIS.md.

### V3. No visual indicator of the current input layer
Consider a subtle background tint on the active layer's mode key. File: `Keyboard.java`.
Noted in ANALYSIS.md.

### V4. Theme picker swatches use a generic pressed overlay
A semi-transparent blue (`0x22007881`) that doesn't match any theme's pressed color.
Use a theme-appropriate pressed tint. File: `ThemePicker.java`. Noted in ANALYSIS.md.

### V5. Spacebar drag step is a fixed 14 dp
Inconsistent across screen densities. Make the step proportional to key width or use
velocity-based movement. File: `Keyboard.java` (`CURSOR_STEP_DP`). Noted in ANALYSIS.md.

### V6. Symbol page rows have drifting key columns
On symbol pages the rows hold 11, then 10, then 7 keys plus two 1.6-weight controls,
so key columns drift between rows. The letter pages (11/11/8 + 2) look settled by
comparison. File: `Keyboard.show()`. Noted in ANALYSIS.md.

### V7. At unfolded widths (780 dp) keys stretch with no maximum width
A centred block of phone width would read better on wide screens. File:
`Keyboard.onMeasure()`. Noted in ANALYSIS.md.

### V8. Empty suggestion slots are `INVISIBLE`
The bar reads as decoration until a word appears; nothing marks where a tap completes
a word. The slots also carry no role or hint for TalkBack. A subtle divider or
persistent pressed affordance could show the three targets without flattening the
themes. File: `Keyboard.updateBar()`. Noted in ANALYSIS.md.

### V9. Launcher icon is the raw vector, no adaptive icon
No adaptive icon and no monochrome layer, so Android 8+ letterboxes it inside a white
circle and themed icons cannot use it. Add `mipmap-anydpi-v26` adaptive icon with
foreground/background layers and a monochrome layer. Noted in ANALYSIS.md.

### V10. Settings header levels are inconsistent
"Keyboard theme" and "Keyboard height" are 16 sp muted; "Typing", "My words" and
"Import from WhatsApp" are 20 sp ink. Decide on one level for section titles. File:
`MainActivity.java`. Noted in ANALYSIS.md.

### V11. Suggestion strip alignment (taste call)
Each word is centred in a third of the width, which reads as three buttons.
Left-aligned text inside each slot scans faster and leaves more room for compounds.
Compare in the previews before changing. File: `Keyboard.java` (suggestion Key gravity).
Noted in ANALYSIS.md.

### V12. German "Tastatureinstellungen öffnen" breaks mid-word at 2.0x on 320 dp
Shorten the label or stack the Add button below the field when the row would overflow.
File: `MainActivity.java`, `values-de/strings.xml`. Noted in ANALYSIS.md.

### V13. Split threshold ignores custom spacing
`split = width >= dp(600)` does not account for left/right spacing. At 600 dp with
maximum spacing (64+64 dp), each half gets ~212 dp; with 6 keys on the right half of
the top row, keys are ~35 dp wide — below the 48 dp touch-target guideline. Consider
factoring post-spacing available width into the split decision, or enforcing a minimum
key width before committing to split. File: `Keyboard.onMeasure()`. Noted in ANALYSIS.md.

### V14. 11-key rows split 5/6, making left-half keys 20% wider
The top and home letter rows have 11 keys; `cut=5` splits 5/6. Each half gets equal
width after normalization, so `q`–`t` are visibly wider than `z`–`ü`. Alternatives:
split 6/5, or allow unequal half widths to keep key widths uniform. Any change affects
`SwissKeys.centre` and the diagonal slip cost — run `PredictionTest` after. File:
`Keyboard.splitIndex()`, `Keyboard.splitRow()`. Noted in ANALYSIS.md.

### V15. SYMBOLS/MORE third row splits 5/4 on 9 children with weights 5.6 vs 4.6
After normalization each half gets 50% width, but right-half keys are ~22% wider than
left-half keys within that row, and the row's key widths don't align with the rows
above. A per-row cut that balances both key count and weight would even this out. Noted
in ANALYSIS.md.

### V16. NUMBER layer uses `cut=3` for all rows
Digit rows (5 keys) split 3/2, making left-half keys narrower than right-half keys. On
the number pad where digits are the primary input, uneven key widths are more noticeable.
Consider whether `cut=2` or `cut=3` gives more balanced widths per row. Noted in ANALYSIS.md.

### V17. Dialog buttons stack vertically at 320 dp
`Learn (0)` above `Cancel` above `Select all`. A review with few matching words leaves
a large empty vertical area. Material's column order puts the newest action lowest; if
that reads oddly, shorten the primary label or move select-all into the title row.
Noted in ANALYSIS.md.

### V18. Spacebar displays "Soorsi" as branding
Some users may find the branding distracting during fast typing. Content description
is "Space" so accessibility is correct. Consider a subtler alternative. Noted in
ANALYSIS.md.

### V19. No fold/unfold visual transition
Folding snaps the layout instantly and all key widths jump. A short cross-fade or width
animation (respecting reduced motion) would make the transition feel intentional. Low
priority; the instant snap is functional. Noted in ANALYSIS.md.

### V20. Spacing slider changes don't animate
Dragging a spacing slider snaps keys to new positions instantly. A 100–150 ms animation
would feel more polished. Low priority. Noted in ANALYSIS.md.

---

## Accessibility

### A1. Split-mode TalkBack focus order may not match visual layout
In split mode, keys are visually redistributed to left and right halves via margin and
weight changes, but the view hierarchy order (and thus TalkBack focus order) remains
the original left-to-right addition order. Verify that focus traversal matches visual
layout in split mode; may need explicit `nextFocusLeft`/`nextFocusRight`/
`nextFocusUp`/`nextFocusDown` settings or view reordering. File: `Keyboard.splitRow()`.
Noted in ANALYSIS.md.

### A2. Side cutouts in landscape are ignored
The keyboard ignores window insets and pads 2 dp horizontally, so `q`, `ü`, Shift and
Enter can sit under a side cutout or inside a side gesture zone. Apply
`displayCutout()` left/right insets as padding (zero when the window already avoids the
cutout). Noted in ANALYSIS.md.

### A3. Split-screen height cap uses the whole display
`applyHeight` caps the height at 70% of `screenHeightDp`, which is the whole display
for the IME process while the app may own half of it. Base the cap on the window
configuration bounds (API 30+) if the keyboard starves the editor. File:
`Keyboard.applyHeight()`. Noted in ANALYSIS.md.

### A4. Optional "Read top suggestion" setting for TalkBack
Suggestions change silently after every key, so a TalkBack user has to re-explore the
strip per letter. Announce only the first slot when it changes and the typed prefix has
at least two letters; off by default; never in restricted fields. Needs a TalkBack
trial first. Noted in ANALYSIS.md.

### A5. Minimum keyboard row height is 28 dp at 80% on short screens
Below the 48 dp touch-target guideline. Acceptable tradeoff for a keyboard; users can
increase height via the slider. Documented tradeoff, not a bug.

---

## Missing features

### F1. No emoji key or panel
The symbol layers have punctuation and math symbols but no emoji. Users must switch to
another keyboard to type emoji, breaking flow. Any emoji solution must remain offline
and avoid network permissions. Noted in ANALYSIS.md.

### F2. No gesture/swipe typing
Complex to implement well; nice-to-have. Noted in ANALYSIS.md.

### F3. No bulk "clear all" for manually added "My words"
Chips can only be removed individually. WhatsApp imports have a forget-all flow; manual
words do not. Add a bulk clear with confirmation. File: `MainActivity.java`. Noted in
ANALYSIS.md, still open.

### F4. No undo for chip removal in My words / spelling pairs
Tapping a chip's close icon immediately removes the word or pair with no confirmation
and no undo. Add a short Undo (e.g. a Snackbar) that restores the exact word or pair.
File: `MainActivity.java`. Noted in ANALYSIS.md, still open.

### F5. No export/import of personal vocabulary
Users lose custom vocabulary (My words, spelling preferences, learned counts) when
switching devices. Add JSON export/import. Must stay offline, no network permission.
Noted in ANALYSIS.md, still open.

### F6. No custom delimiter after suggestion tap
Suggestions always insert a trailing space. Some users may want to control this. Noted
in ANALYSIS.md.

### F7. No per-app or per-input-type keyboard settings
Height, theme and typing toggles are global. Consider per-app overrides for height
(e.g. taller in messaging, shorter in browsers). Noted in ANALYSIS.md.

### F8. No long-press accent popup on letter keys
A small popup per key offering regional alternates (e.g. `a` → `à â`, `s` → `ß`,
`u` → `û ù`). Include uppercase forms. The accent row is lowercase-only today and has
no shift state. Needs popup infrastructure and a reduced-motion-safe animation. Noted
in ANALYSIS.md.

### F9. No word-wise backspace deletion via touch
The accessible action exists (#50); the touch route (hold past the repeat delay, first
repeat deletes the word) is still open. Must stay disabled in restricted fields. Noted
in ANALYSIS.md.

### F10. No theme thumbnails in the picker
Draw a miniature three-key motif with `KeyArt.cap` inside each swatch so the dialog
previews actual keycaps instead of only the banner art and name. File: `ThemePicker.java`.
Noted in ANALYSIS.md.

### F11. No search/filter in the import review list or learned-words review
Up to 300 rows in one dialog with no way to find a specific word. Add a filter field
and an alphabetical toggle; counts stay visible. File: `ChatImport.java`,
`MainActivity.java`. Noted in ANALYSIS.md.

### F12. No quick settings from keyboard
Long-press the globe for a quick settings bottom sheet (theme, height, toggles) without
leaving the keyboard. Noted in ANALYSIS.md.

### F13. No pause-learning quick toggle
Long-press the globe for a "Pause learning" pill for the next field. Nothing is ever
written. Pairs with F12. Noted in ANALYSIS.md.

### F14. ChatImport.pickFile() sends `*/*` with `EXTRA_MIME_TYPES`
Providers that ignore the extra show every file, and picking a PDF ends in "Couldn't
read this chat". Use a more specific primary MIME type or improve the error handling.
File: `ChatImport.java`. Noted in ANALYSIS.md.

### F15. Import failure messages are all the same
"Export too large", "Ambiguous archive", "Too many entries" and "No matching chat" all
surface as `R.string.no_chat`. Distinct strings for too large, more than one text file
and no messages would answer it. Keep provider names out of the text. File:
`ChatImport.java`, `strings.xml`. Noted in ANALYSIS.md.

### F16. The export is read twice
Once to discover sender labels, once to count the chosen sender's words. A 15 MiB
synthetic export takes roughly 1 s per pass per 12 MiB of text. Keeping the first
pass's counts per sender would halve it; the 50 000-word cap bounds the memory. File:
`ChatImport.java`. Noted in ANALYSIS.md.

### F17. The sender picker shows no sizes
One label per row, with no hint which of six participants holds the messages. A count
per label, from what the discovery pass already sees, would make the choice one glance.
File: `ChatImport.java`. Noted in ANALYSIS.md.

### F18. No cursor arrow keys on the MORE page
MORE's bottom row is `_` and `.`; a pair of arrows costs nothing there and removes the
only reason to reach for the spacebar drag inside a word. Keep the existing `Move
cursor` accessibility actions. File: `Keyboard.show()`. Noted in ANALYSIS.md.

---

## Ranking and prediction open questions

### R1. Confirmed dialect spellings get a floor of 218 in any context
Once two characters are typed, even in clear English (`The ec` → `ech, economic, EC`).
Limiting that floor to German, dialect or unknown contexts is an open question, not a
settled fix. File: `Prediction.java`. Noted in ANALYSIS.md.

### R2. A word in both German and dialect cannot disambiguate its follower
`Ich weiss ` gives `es, ned, no`, with dialect `ned` ahead of German `nicht`, because
both get the same language bonus. Weighting the older word higher, or dropping the
`+12` when the two words disagree, would decide it. File: `Prediction.java`. Noted in
ANALYSIS.md.

### R3. Dialect numerals and particles are missing
`zwöi`, `drü`, `füüf`, `föif`, `nüün`, `sächs`, `ölf` are unknown (`föif` even suggests
the wrong `Fiirabig`) and `ufe` is unknown; `zäh` is known. Adding them needs a cited
source per DIALECT.md before they enter `soorsi.txt`. Noted in ANALYSIS.md.

### R4. Empty context always returns Ech, Ich, I — preferences not applied
A spelling preference like `isch → esch` does not affect the empty-context starters.
Explore applying explicit preferences to those slots without duplicates or changing
defaults. File: `Prediction.java`. Noted in ANALYSIS.md.

### R5. After `hüt ` the confirmed boost lets count-1 `ned` outrank count-3 `am`
`esch, ned, zobe`. Ranking open question, unchanged. Noted in ANALYSIS.md.

---

## Code quality (notes for coordinator — major architecture)

### C1. `KeyArt.java` is a god class (384 lines) with large switch statements for all five themes
Extract each theme into its own renderer class implementing a common interface. Major
refactor; leave as note.

### C2. `SoorsiService.java` (1006 lines) tightly couples input connection handling, predictions, auto-space, undo and keyboard events
Extract auto-space and undo logic into separate classes. Major refactor; leave as note.

### C3. `Keyboard.java` (1460 lines) is very large
Contains the keyboard view, all key layers, the clipboard panel, the split pad, and the
Key touch-handling class. Consider splitting. Major refactor; leave as note.

### C4. Many magic numbers throughout the codebase
14 dp cursor step, 400 ms double-tap, 64 ms repeat, 96 context chars, various scoring
values in `Prediction.java` (255, 350, 520, 410, etc.). Extract named constants. Scoring
constants need a comment block explaining the tiers.

### C5. No ProGuard/R8 rules
The binary dictionary format and reflection usage in tests may break with minification.
Add rules for release builds.

### C6. Settings screen built programmatically in Java rather than XML
Prevents Android Studio layout preview. A rewrite to XML would be a large refactor.

### C7. `startActivityForResult` / `onActivityResult` are deprecated
The Activity Result API is preferred. Low-priority refactor. File: `ChatImport.java`.

---

## Delight and polish (novel ideas)

### D1. First-run undo hint where the correction happens
A short "Space corrected wvag to what · Backspace undoes it" the first three times,
instead of leaving the gesture to the README. The #29 toast proves short messages do
not fight the keyboard.

### D2. Haptic tick when a spacebar drag reaches the start or end of the text
So a drag that stops moving says why instead of feeling broken. Cheap: the drag already
knows the boundary from the editor read it makes per step.

### D3. A narrower fourth slot for the typed word
So a strip with one or two alternatives does not look unfinished (`gschribe` currently
fills one slot of three).

### D4. Discoverability of undo: a fading underline
A short lake-coloured underline under the word Soorsi just changed, fading after ~600 ms
and off with reduced motion, would answer "what did it just change?" without moving
anything.

### D5. Language tag on the spacebar
A small CH / DE / EN tag showing which vocabulary leads the current suggestions would
make Soorsi's trilingual nature visible. `Prediction.suggest` already computes the
leading language.

### D6. Local word of the week card in the app
One Sursee word and an original example sentence from `soorsi.txt`; tapping inserts it
into the test field. Offline, no new sources.

### D7. Long-press period key for punctuation menu
Popup with `!`, `?`, `...`, `…` for fast access without switching layers. Pairs with
the popup infrastructure from F8.

### D8. Drag the suggestion bar to move the cursor
With the same step the spacebar uses. The strip is the other wide, dead area of the
keyboard, and thumbs already rest there.

### D9. Swipe down on suggestion bar to dismiss
Temporarily collapse the suggestion bar to reclaim vertical space. Tap or type to
restore.

### D10. Loading state for suggestions
Subtle skeleton dots in suggestion slots while the prediction model loads on first
keyboard open.

### D11. Settings order: move the test field above the sliders
At 360×800 four full-width sliders separate the theme swatch from **Try typing here**,
so the app's best demonstration sits below the fold. Moving the sample field above the
sliders is a one-block change in `MainActivity.onCreate`.

### D12. Theme transition animation
Cross-fade or slide between themes (0.2–0.3 s) instead of instant switching. Respect
reduced motion. Pairs with V19 (fold/unfold transition).

---

## Implementable shortlist (Step 2 candidates)

Ordered by confidence × impact ÷ risk. Each is independent and small enough for its own
branch off origin/main.

1. **P1 — Height slider persists on drag end, not per step.** Clear win, tiny change in
   `MainActivity.java`. Low risk.
2. **B9 — `Vocabulary.protectedSpelling()` use `TreeSet.contains`.** Small, safe
   performance win. Low risk.
3. **F4 — Undo for chip removal in My words / spelling pairs.** Snackbar with undo.
   Clear UX win. Low risk.
4. **F3 — Bulk "clear all" for My words.** With confirmation dialog. Clear gap. Low risk.
5. **V2 — Clearer layer switch labels.** `?123` → e.g. `123`, `=<` → `+#`. Visual
   improvement, low risk. Needs EN/DE strings.
6. **V4 — Theme-appropriate pressed tint in theme picker.** Small visual fix. Low risk.
7. **F18 — Cursor arrows on the MORE page bottom row.** Replaces `_` and `.` slots
   (which moved in #81). Small, useful. Low risk.
8. **D11 — Move test field above sliders in settings.** One-block change. Low risk.
9. **V10 — Consistent settings header levels.** Small visual consistency fix. Low risk.
10. **D2 — Haptic tick at text boundary during spacebar drag.** Cheap delight. Low risk.
11. **B7 — `canRemember()` read fresh learned counts.** Correctness fix following #68.
    Low risk.
12. **F15 — Distinct import failure messages.** Better error UX. Low risk. Needs EN/DE
    strings.
13. **A2 — Side cutout padding in landscape.** Apply `displayCutout()` insets. Moderate
    risk (insets handling), clear correctness win on notched devices.
14. **V9 — Adaptive launcher icon.** Add `mipmap-anydpi-v26`. Clear platform-conformance
    win. Low risk.
15. **D1 — First-run undo hint.** Short toast on first corrections. Delight + discoverability.
    Low risk.

### Left as notes for the coordinator (sensitive data, major architecture, concurrency)

- C1–C7 (code quality refactors)
- P3–P7 (deep performance work needing device measurement)
- F5 (vocabulary export/import — touches sensitive data storage)
- F8 (long-press accent popup — needs popup infrastructure, major UI work)
- F12/F13 (quick settings from keyboard — major UI surface)
- V1 (dark mode variants for all themes — large visual change)
- V13–V16 (split layout geometry — affects `SwissKeys.centre` and slip costs)
- R1–R5 (ranking questions — need native-speaker judgement)
- B1, B2, B3 (AutoSpace/correction behaviour — need taste calls)
- A1 (split-mode focus order — needs device verification)
- Draft #92 work (decomposed accents, apostrophe duplicates) — explicitly excluded
