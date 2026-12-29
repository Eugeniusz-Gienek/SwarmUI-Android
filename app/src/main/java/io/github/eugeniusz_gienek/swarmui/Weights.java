package io.github.eugeniusz_gienek.swarmui;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes parts of a prompt stronger or weaker: (red hair:1.2). */
final class Weights {
    private static final Pattern WEIGHED = Pattern.compile("\\((.*):(\\d+(?:\\.\\d+)?)\\)", Pattern.DOTALL);

    private Weights() {
    }

    /**
     * @param selection gets where the selection should be afterwards
     * @return the same text if there was nothing to do
     */
    static String change(String all, int from, int to, double by, int[] selection) {
        if (from == to) {
            // Inside of brackets it's about all that's in there
            int left = all.lastIndexOf('(', Math.max(0, from - 1)), right = all.indexOf(')', from);
            if (left >= 0 && right >= 0 && all.substring(left, from).indexOf(')') < 0 && WEIGHED.matcher(all.substring(left, right + 1)).matches()) {
                from = left;
                to = right + 1;
            } else {
                while (from > 0 && !splits(all.charAt(from - 1))) from--;
                while (to < all.length() && !splits(all.charAt(to))) to++;
            }
        }
        while (from < to && all.charAt(from) == ' ') from++;
        while (to > from && all.charAt(to - 1) == ' ') to--;
        selection[0] = from;
        selection[1] = to;
        if (from >= to) return all;
        String inside = all.substring(from, to);
        double weight = 1;
        // The brackets may lie just outside of what's selected
        Matcher matcher = WEIGHED.matcher(inside);
        if (matcher.matches()) {
            inside = matcher.group(1);
            weight = Double.parseDouble(matcher.group(2));
        } else if (from > 0 && all.charAt(from - 1) == '(') {
            Matcher after = Pattern.compile(":(\\d+(?:\\.\\d+)?)\\)").matcher(all);
            if (after.find(to) && after.start() == to) {
                from--;
                to = after.end();
                weight = Double.parseDouble(after.group(1));
            }
        }
        weight = Math.round((weight + by) * 100) / 100.0;
        if (weight < 0) weight = 0;
        String now = weight == 1 ? inside : "(" + inside + ":" + String.format(Locale.ROOT, "%.2f", weight).replaceAll("0+$", "").replaceAll("\\.$", "") + ")";
        selection[0] = from;
        selection[1] = from + now.length();
        return all.substring(0, from) + now + all.substring(to);
    }

    private static boolean splits(char c) {
        return Character.isWhitespace(c) || ",()<>|".indexOf(c) >= 0;
    }
}
