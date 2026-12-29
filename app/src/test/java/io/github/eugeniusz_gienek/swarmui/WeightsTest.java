package io.github.eugeniusz_gienek.swarmui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WeightsTest {
    private static String change(String text, double by) {
        int from = text.indexOf('['), to = text.indexOf(']') - 1;
        int[] selection = new int[2];
        String plain = text.replace("[", "").replace("]", ""), now = Weights.change(plain, from, to, by, selection);
        return now.substring(0, selection[0]) + "[" + now.substring(selection[0], selection[1]) + "]" + now.substring(selection[1]);
    }

    @Test
    public void whatIsSelected() {
        assertEquals("a [(red hair:1.1)] girl", change("a [red hair] girl", 0.1));
        assertEquals("a [(red hair:1.2)] girl", change("a [(red hair:1.1)] girl", 0.1));
        assertEquals("a [red hair] girl", change("a [(red hair:1.1)] girl", -0.1));
        assertEquals("a [(red hair:0.9)] girl", change("a [red hair] girl", -0.1));
        // The spaces around it stay outside
        assertEquals("a [(red:1.1)] girl", change("a[ red ]girl", 0.1));
    }

    @Test
    public void theWordAtTheCursor() {
        assertEquals("a cat, [(dog:1.1)], bird", change("a cat, d[]og, bird", 0.1));
        assertEquals("a [(red hair:1.3)] girl", change("a (red h[]air:1.2) girl", 0.1));
        assertEquals("a [(red hair:1.3)] girl", change("a ([red hair]:1.2) girl", 0.1));
        assertEquals("[]", change("[]", 0.1));
    }
}
