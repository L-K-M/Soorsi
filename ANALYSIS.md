# Soorsi review backlog

## Prediction, spelling and typing comfort

- `Prediction.suggest` scans the entire matching dictionary range on the main thread for every one-letter prefix. Benchmark cold and warm a, s and e with 300 synthetic imported words. Compare top three and allocations across language contexts before caching anything.
- Keyboard ellipsizes long suggestions at the end. At 320dp try three saved compounds with the same first 15 letters. Explore middle ellipsis only on collisions, preserve the full accessible name and committed word. Check 780dp and German and English settings at large font scale.
- `WhatsApp.WORD` accepts only a subset of Latin letters despite the broader README description. Decide supported accents and combining marks with local speakers. Test synthetic café, façade and decomposed umlauts across three messages and keep exclusions for identifiers, links and attachments.
- Empty context always returns Ech, Ich, I. Explore applying explicit preferences to those slots without duplicates or changing defaults. Test shift state, preference removal, and absence of personal suggestions in restricted fields.
- A reversible way to keep a spelling after undo could save repeated visits to My words. Prototype an explicit save action after undo only, with no automatic learning, no retained message context and no action in restricted fields. Verify normal Backspace and separator retry remain one tap.
- Check long spelling pairs in MainActivity chip removal with TalkBack and large fonts. Keep the close action reachable and announce both forms. Avoid adding permanent controls to the compact typing surface.
