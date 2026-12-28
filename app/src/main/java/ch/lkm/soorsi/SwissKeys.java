package ch.lkm.soorsi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Key centres in units of one letter key, shared with the QWERTZ view. */
final class SwissKeys {
    static final String TOP = "qwertzuiopü", HOME = "asdfghjklöä", BOTTOM = "yxcvbnm'";
    private static final String LEFT = TOP.substring(0, 5) + HOME.substring(0, 5) + BOTTOM.substring(0, 4);
    static final float SIDE = 1.5f; // Shift and Backspace flank the third row: 8 + 2×1.5 = 11 units.

    record Neighbour(char letter, int penalty) {}
    private static final Map<Character, Neighbour[]> NEAR = new HashMap<>();

    static {
        String[] rows = {TOP, HOME, BOTTOM};
        for (int row = 0; row < rows.length; row++) {
            for (char key : rows[row].toCharArray()) {
                if (!Character.isLetter(key)) continue;
                var neighbours = new ArrayList<Neighbour>();
                for (int r = Math.max(0, row - 1); r <= Math.min(row + 1, rows.length - 1); r++) {
                    for (char other : rows[r].toCharArray()) {
                        if (!Character.isLetter(other) || key == other) continue;
                        float dx = Math.abs(centre(rows[row], key) - centre(rows[r], other));
                        if (dx <= 1.01f) {
                            // Crossing a row, especially diagonally, is a less likely slip.
                            int cost = r == row ? 0 : 7 + Math.round(7 * dx);
                            neighbours.add(new Neighbour(other, cost));
                        }
                    }
                }
                NEAR.put(key, neighbours.toArray(new Neighbour[0]));
            }
        }
    }

    private static float centre(String row, char key) {
        float inset = row.equals(BOTTOM) ? SIDE : 0;
        return (inset + row.indexOf(key) + .5f) * TOP.length() / (row.length() + 2 * inset);
    }

    static Neighbour[] neighbours(char key) { return NEAR.get(key); }

    static boolean sameHalf(char a, char b) {
        return (LEFT.indexOf(a) >= 0) == (LEFT.indexOf(b) >= 0);
    }

    static boolean adjacent(char key, char other) {
        Neighbour[] near = neighbours(key);
        if (near != null) for (Neighbour n : near) if (n.letter == other) return true;
        return false;
    }
}
