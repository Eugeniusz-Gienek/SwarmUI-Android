package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words that a model or a LoRA was taught with, for the prompt and for the negative prompt. SwarmUI has a field for the first ones only. The
 * others are where people write them down: in the hint or in the description, after something like "Negative prompt:".
 */
public final class Cues {
    private static final String MORE = "(?:[ _-](?:prompts?|key ?words?|words?|triggers?|tags?|phrases?|text))*";
    private static final Pattern LABEL = Pattern.compile("(?<![\\p{L}\\p{N}])(?:(negatives?" + MORE + ")|(?:positives?|trigger(?:s|ed)?|activation|trained words?|key ?words?)" + MORE
            + ")(?: ?\\([^)\\n]{1,30}\\))? ?[:：]", Pattern.CASE_INSENSITIVE);
    /** "Negative prompt: none" isn't a word for the prompt. */
    private static final Set<String> NOTHING = new HashSet<>(Arrays.asList("none", "no", "nothing", "n/a", "na", "-", "empty", "not needed", "not required", "not necessary"));
    /** A description can hold whole stories. */
    private static final int LONG = 600;

    public final List<String> positive, negative;
    /** They come from the description, so they may be from an example only. */
    public final boolean guessed, negativeGuessed;

    private Cues(List<String> positive, List<String> negative, boolean guessed, boolean negativeGuessed) {
        this.positive = positive;
        this.negative = negative;
        this.guessed = guessed;
        this.negativeGuessed = negativeGuessed;
    }

    /** @param model as SwarmUI describes it */
    public static Cues of(JSONObject model) {
        Parts trigger = new Parts(Json.text(model, "trigger_phrase", "")), hint = new Parts(Json.text(model, "usage_hint", "")), about = new Parts(plain(Json.text(model, "description", "")));
        List<String> positive = words(trigger.rest + "\n" + trigger.positive), negative = words(hint.negative);
        if (positive.isEmpty()) positive = words(hint.positive);
        if (negative.isEmpty()) negative = words(trigger.negative);
        boolean guessed = positive.isEmpty(), negativeGuessed = negative.isEmpty();
        if (guessed) positive = first(about.positives);
        if (negativeGuessed) negative = first(about.negatives);
        return new Cues(positive, negative, guessed && !positive.isEmpty(), negativeGuessed && !negative.isEmpty());
    }

    public boolean none() {
        return positive.isEmpty() && negative.isEmpty();
    }

    // ---- What's written down where ----

    /** A text, taken apart at "Negative prompt:" and the like. */
    private static final class Parts {
        final StringBuilder rest = new StringBuilder(), positive = new StringBuilder(), negative = new StringBuilder();
        final List<String> positives = new ArrayList<>(), negatives = new ArrayList<>();

        Parts(String text) {
            boolean waiting = false, minus = false;
            for (String line : text.split("\\r?\\n")) {
                Matcher label = LABEL.matcher(line);
                int from = 0;
                boolean any = false;
                while (true) {
                    boolean found = label.find(from);
                    String said = line.substring(from, found ? label.start() : line.length());
                    // "Positive: a, b. Negative: c"
                    if (found) said = said.replaceAll("\\.\\s*$", "");
                    if (any || waiting) {
                        if (!said.trim().isEmpty()) {
                            (minus ? negative : positive).append(said).append('\n');
                            (minus ? negatives : positives).add(said);
                            waiting = false;
                        }
                    } else {
                        rest.append(said).append('\n');
                    }
                    if (!found) break;
                    any = waiting = true;
                    minus = label.group(1) != null;
                    from = label.end();
                }
            }
        }
    }

    /** SwarmUI puts a ; between them. What's between commas belongs together. */
    private static List<String> words(CharSequence text) {
        List<String> all = new ArrayList<>();
        Set<String> had = new HashSet<>();
        for (String one : text.toString().split("[;\\n]")) {
            String word = one.trim().replaceAll("^[,\\s]+|[,\\s]+$", "");
            if (word.isEmpty() || NOTHING.contains(word.toLowerCase(Locale.ROOT).replaceAll("[.!]+$", "")) || !had.add(word.toLowerCase(Locale.ROOT))) continue;
            all.add(word);
        }
        return all;
    }

    private static List<String> first(List<String> found) {
        for (String one : found) {
            List<String> words = one.length() > LONG ? Collections.<String>emptyList() : words(one);
            if (!words.isEmpty()) return words;
        }
        return new ArrayList<>();
    }

    /** Descriptions are HTML most of the time. */
    static String plain(String html) {
        if (html.indexOf('<') < 0 && html.indexOf('&') < 0) return html;
        return html.replaceAll("(?i)<(?:br|/p|/li|/h\\d|/div|/tr)[^>]*>", "\n").replaceAll("<[a-zA-Z/!][^>]*>", "")
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&");
    }

    // ---- For whoever edits them ----

    /** The hint without the line for the negative prompt. */
    public static String hintOnly(String hint) {
        return at(hint) < 0 ? hint : hint.substring(0, at(hint)).trim();
    }

    /** And what's in that line. */
    public static String negativeOnly(String hint) {
        int at = at(hint);
        return at < 0 ? "" : hint.substring(hint.indexOf(':', at) + 1).trim();
    }

    /** The last line, if the app has written it. */
    private static int at(String hint) {
        int from = hint.lastIndexOf('\n') + 1;
        return hint.startsWith("Negative:", from) ? from : -1;
    }

    public static String hint(String hint, String negative) {
        String words = negative.trim().replaceAll("\\s*\\n\\s*", "; "), said = hint.trim();
        return words.isEmpty() ? said : (said.isEmpty() ? "" : said + "\n") + "Negative: " + words;
    }

    // ---- In a prompt ----

    private static Matcher find(String prompt, String words) {
        StringBuilder pattern = new StringBuilder("(?<![\\p{L}\\p{N}])");
        String gap = "";
        for (String word : words.trim().split("\\s+")) {
            pattern.append(gap).append(Pattern.quote(word));
            gap = "\\s+";
        }
        return Pattern.compile(pattern + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(prompt);
    }

    public static boolean in(String prompt, String words) {
        return !words.trim().isEmpty() && find(prompt, words).find();
    }

    /** The prompt with the words at its end, unless they're in it already. */
    public static String with(String prompt, String words) {
        if (in(prompt, words)) return prompt;
        String before = prompt.replaceAll("[,\\s]+$", "");
        return before.isEmpty() ? words : before + ", " + words;
    }

    /** The prompt without them, and without a comma too many. */
    public static String without(String prompt, String words) {
        Matcher found = find(prompt, words);
        if (words.trim().isEmpty() || !found.find()) return prompt;
        String before = prompt.substring(0, found.start()), after = prompt.substring(found.end());
        boolean between = (before.trim().isEmpty() || before.trim().endsWith(",")) && (after.trim().isEmpty() || after.trim().startsWith(","));
        String left = before.replaceAll(between ? "[,\\s]+$" : "\\s+$", ""), right = after.replaceAll(between ? "^[,\\s]+" : "^\\s+", "");
        if (left.isEmpty() || right.isEmpty()) return left + right;
        return left + (between ? ", " : right.matches("(?s)[,.;:!?)].*") ? "" : " ") + right;
    }
}
