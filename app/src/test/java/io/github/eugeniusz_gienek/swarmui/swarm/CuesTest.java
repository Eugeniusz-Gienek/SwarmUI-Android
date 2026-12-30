package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CuesTest {
    private static Cues of(String trigger, String hint, String description) {
        return Cues.of(Json.of("trigger_phrase", trigger, "usage_hint", hint, "description", description));
    }

    private static List<String> list(String... all) {
        return Arrays.asList(all);
    }

    @Test
    public void takesThemApart() {
        assertEquals(list("ink lines", "black and white, sketch"), of("ink lines; black and white, sketch;", "", "").positive);
        assertTrue(of("", "Steps 20 to 30, CFG 5 to 7", "Made for <b>landscapes</b>.").none());
        Cues both = of("Trigger word: wtrclr, soft\nNegative: photo; sharp edges", "", "");
        assertEquals(list("wtrclr, soft"), both.positive);
        assertEquals(list("photo", "sharp edges"), both.negative);
        assertFalse(both.guessed || both.negativeGuessed);
        both = of("", "Steps 8. Positive prompt: score_9, score_8_up. Negative prompt: score_4", "");
        assertEquals(list("score_9, score_8_up"), both.positive);
        assertEquals(list("score_4"), both.negative);
        // The hint is what one writes oneself, so it comes first
        assertEquals(list("blurry"), of("x; Negative: photo", "Negative: blurry", "Negative prompt: text").negative);
    }

    @Test
    public void readsDescriptions() {
        Cues found = of("", "", "<p>Lovely <b>rain</b>.</p><p>Trigger words: <code>rainy day</code></p><p><strong>Negative prompt</strong>:</p><p>sun, &quot;dry&quot;</p><p>Negative prompt: another one</p>");
        assertEquals(list("rainy day"), found.positive);
        assertEquals(list("sun, \"dry\""), found.negative);
        assertTrue(found.guessed && found.negativeGuessed);
        assertTrue(of("", "", "Negative prompt: none.\nKeywords: n/a").none());
        assertTrue(of("", "", "There's nothing negative about it. It triggers joy, and that: is all").none());
        // What the maker has noted counts more than a story about it
        found = of("rain", "", "Trigger words: something else");
        assertEquals(list("rain"), found.positive);
        assertFalse(found.guessed);
        assertTrue(of("", "", "Negative prompt: " + String.join(", ", Collections.nCopies(200, "word"))).none());
    }

    @Test
    public void keepsNegativeOnesInTheHint() {
        assertEquals("Not too much\nNegative: photo; sharp", Cues.hint("Not too much ", "photo\nsharp"));
        assertEquals("Negative: photo", Cues.hint("", " photo "));
        assertEquals("Not too much", Cues.hint("Not too much", " "));
        for (String[] one : new String[][]{{"Not too much\nor too little", "photo; sharp"}, {"", "photo"}, {"Just a hint", ""}}) {
            String written = Cues.hint(one[0], one[1]);
            assertEquals(one[0], Cues.hintOnly(written));
            assertEquals(one[1], Cues.negativeOnly(written));
        }
        // Not the app's line, so nobody takes it away
        assertEquals("Negative prompt: a. Steps: 3", Cues.hintOnly("Negative prompt: a. Steps: 3"));
        assertEquals(list("photo", "sharp"), of("", Cues.hint("Not too much", "photo; sharp"), "").negative);
    }

    @Test
    public void putsThemIntoAPrompt() {
        assertEquals("ink lines", Cues.with("", "ink lines"));
        assertEquals("a cat, ink lines", Cues.with("a cat, ", "ink lines"));
        assertEquals("a cat, Ink  Lines", Cues.with("a cat, Ink  Lines", "ink lines"));
        assertFalse(Cues.in("pink lines", "ink lines"));
        assertFalse(Cues.in("", "ink"));
        assertTrue(Cues.in("(ink lines:1.2)", "ink lines"));
        assertTrue(Cues.in("a <embed:bad(hands)>", "<embed:bad(hands)>"));
        assertEquals("a cat", Cues.without("a cat, ink lines", "ink lines"));
        assertEquals("a cat, at night", Cues.without("a cat, ink lines, at night", "ink lines"));
        assertEquals("a cat", Cues.without("ink lines, a cat", "ink lines"));
        assertEquals("", Cues.without("ink lines", "ink lines"));
        assertEquals("a drawing in of a cat", Cues.without("a drawing in ink lines of a cat", "ink lines"));
        assertEquals("a cat in, at night", Cues.without("a cat in ink lines, at night", "ink lines"));
        assertEquals("a cat", Cues.without("a cat", "ink lines"));
        assertEquals("$1 \\ a", Cues.without("$1 \\ a, b", "b"));
    }
}
