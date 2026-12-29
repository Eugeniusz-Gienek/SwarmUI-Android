package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ScaleTest {
    /** On a phone there's room for about so many places. */
    private static final double ROOM = 33;

    private static Scale lora() {
        return new Scale(-10, 10, -1, 2, 0.05);
    }

    private static void near(double wanted, double got) {
        assertEquals(wanted, got, 0);
    }

    @Test
    public void pullsOverRoundValues() {
        near(0.1, lora().by(ROOM));
        near(2, new Scale(0, 500, 0, 50, 1).by(ROOM));
        near(1, new Scale(0, 100, 0, 20, 0.5).by(ROOM));
        near(0.05, new Scale(0, 1, 0, 1, 0.05).by(ROOM));
        near(64, new Scale(64, 16384, 256, 2048, 32).by(ROOM));
        // With enough room every value has a place of its own
        near(1, new Scale(0, 500, 0, 50, 1).by(80));
        // And with none at all there are still the ends
        assertTrue(new Scale(0, 1e9, 0, 1e9, 1).by(ROOM) > 0);
    }

    @Test
    public void neverSomethingLikeZeroPointThirty0000004() {
        Scale scale = lora();
        near(0.3, scale.near(0.3049, 0.1));
        near(0.7, scale.near(0.66, 0.1));
        near(1.15, scale.next(1.1, 1, 0.05));
        double value = 0;
        for (int i = 0; i < 60; i++) value = scale.next(value, 1, 0.05);
        near(3, value);
    }

    @Test
    public void theEndsCount() {
        Scale scale = new Scale(1, 200, 1, 60, 1);
        near(1, scale.near(1.2, 5));
        near(5, scale.near(4, 5));
        near(60, scale.near(61, 5));
        near(-1, lora().near(-3, 0.1));
    }

    /** A weight of 2 isn't the end of it. */
    @Test
    public void makesRoom() {
        Scale scale = lora();
        assertFalse(scale.around(1));
        near(2, scale.high());
        assertTrue(scale.around(2));
        near(4, scale.high());
        near(3.5, scale.near(3.52, 0.1));
        scale.around(4);
        near(8, scale.high());
        scale.around(9);
        near(10, scale.high());
        assertFalse(scale.around(10));
        near(10, scale.next(10, 1, 0.05));
        scale.around(-1);
        near(-2, scale.low());
        // Not narrower again while somebody is at it
        assertFalse(scale.around(0));
        near(10, scale.high());
        // What the server doesn't take doesn't show up
        Scale creativity = new Scale(0, 1, 0, 1, 0.05);
        assertFalse(creativity.around(1));
        assertFalse(creativity.around(0));
        Scale size = new Scale(64, 16384, 256, 2048, 32);
        size.around(64);
        near(64, size.low());
        size.around(5000);
        near(8192, size.high());
    }

    @Test
    public void stepsForTheButtons() {
        // Typed values go back to the usual steps
        near(1024, new Scale(64, 16384, 256, 2048, 32).next(1000, 1, 32));
        near(992, new Scale(64, 16384, 256, 2048, 32).next(1000, -1, 32));
        // 81 frames are 1 + 20 * 4
        Scale frames = new Scale(1, 1000, 1, 1000, 4);
        near(85, frames.next(81, 1, 4));
        near(77, frames.next(81, -1, 4));
        near(1, frames.next(1, -1, 4));
        // No limits at all
        near(-1, new Scale(-9999999, 9999999, -9999999, 9999999, 1).next(0, -1, 1));
    }

    @Test
    public void placesOnTheLine() {
        near(0, lora().part(-5));
        near(1, lora().part(5));
        assertEquals(2 / 3.0, lora().part(1), 1e-9);
    }
}
