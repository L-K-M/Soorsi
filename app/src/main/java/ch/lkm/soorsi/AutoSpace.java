package ch.lkm.soorsi;

/** A space that Soorsi inserted and the short, possible domain ending typed after it. */
record AutoSpace(String before, String suffix, String local) {
    AutoSpace(String before) {
        this(before, "", null);
    }

    static AutoSpace afterDot(String before, String current, AutoSpace previous) {
        String local = null;
        if (previous != null && previous.local() != null
                && current.endsWith(previous.local())) {
            local = previous.local() + ". ";
        } else {
            int start = current.length();
            while (start > 0 && emailPart(current.charAt(start - 1))) start--;
            if (start < current.length()) {
                String fragment = current.substring(start);
                local = fragment + ". ";
            }
        }
        return new AutoSpace(before, "", local);
    }

    static boolean punctuation(String text) {
        return text.length() == 1 && ".,!?;:…".contains(text);
    }

    // A question mark or colon can still start a query or a port number.
    static boolean closesDomain(String text) {
        return text.length() == 1 && ",.!;…".contains(text);
    }

    static boolean shouldAdd(String current, String mark) {
        int end = current.length();
        if (end == 0 || Character.isWhitespace(current.charAt(end - 1))) return false;
        int start = end;
        while (start > 0 && !Character.isWhitespace(current.charAt(start - 1))) start--;
        String token = Prediction.lower(current.substring(start));
        if (token.contains("@") || token.contains("://") || token.startsWith("www.")
                || token.startsWith("mailto:")) return false;
        if (mark.equals(".") && token.equals("www")) return false;
        // A bare digit token before a comma or colon is a numeric separator (3,14 / 12:30),
        // not sentence punctuation. Skip the space so the intermediate state stays clean;
        // a following digit just extends the number and an explicit space still works.
        // An optional sign (-5, +5) is part of the number, not a separate token.
        if (mark.equals(",") || mark.equals(":")) {
            String digits = token.startsWith("-") || token.startsWith("+") ? token.substring(1) : token;
            if (!digits.isEmpty() && digits.chars().allMatch(Character::isDigit)) return false;
        }
        if (mark.equals(":")) {
            return switch (token) {
                case "http", "https", "ftp", "mailto" -> false;
                default -> true;
            };
        }
        return true;
    }

    boolean fresh() { return suffix.isEmpty(); }

    boolean joinsNumber(String text) {
        int mark = before.length() - 2;
        return mark > 0 && ".,:".indexOf(before.charAt(mark)) >= 0
                && Character.isDigit(before.charAt(mark - 1)) && Character.isDigit(text.charAt(0));
    }

    // Wait for a boundary. "Ch" could still be the start of "Chunsch".
    // Avoid endings that double as everyday words in our languages, e.g. "de" and "it".
    private static final String[] ENDINGS = {"ch", "com", "org", "net"};

    static boolean emailPart(char c) {
        return Character.isLetterOrDigit(c) || "_+-%'’".indexOf(c) >= 0;
    }

    AutoSpace extend(String text) {
        if (!before.endsWith(". ") || before.length() < 3 || text.length() != 1 || suffix.length() >= 64
                || !Character.isLetterOrDigit(before.charAt(before.length() - 3))
                || !emailPart(text.charAt(0))) return null;
        return new AutoSpace(before, suffix + text, local == null ? null : local + text);
    }

    // Called only after deleting a character from the suffix we just checked.
    AutoSpace shortened() {
        return new AutoSpace(before, suffix.substring(0, suffix.length() - 1),
                local == null ? null : local.substring(0, local.length() - 1));
    }

    // "i.e. net income" is not an address.
    boolean domain() {
        return domainEnding(suffix) && !before.endsWith("e.g. ") && !before.endsWith("i.e. ");
    }

    // English "e.g." and "i.e." are written tight, unlike German "z. B.". A lone "i." or "e."
    // can also end a sentence, so its space stays until the second letter is followed by a dot.
    // The first letter has to be lowercase: a capital "I." is no abbreviation. The second may be
    // a capital, because Shift comes on after the first dot.
    boolean abbreviation() {
        int first = before.length() - 3;
        if (first < 0 || !before.endsWith(". ")) return false;
        String letters = before.charAt(first) + Prediction.lower(suffix);
        return (letters.equals("eg") || letters.equals("ie"))
                && (first == 0 || Character.isWhitespace(before.charAt(first - 1))
                || "([{\"«„“/".indexOf(before.charAt(first - 1)) >= 0);
    }

    // The space after a closed abbreviation. Its letters can still start an email address.
    AutoSpace afterAbbreviation(String after) {
        return new AutoSpace(after, "", local == null ? null
                : local.substring(0, local.length() - 2) + Prediction.lower(suffix) + ". ");
    }

    static boolean domainEnding(String suffix) {
        for (String ending : ENDINGS) if (ending.equalsIgnoreCase(suffix)) return true;
        return false;
    }
}
