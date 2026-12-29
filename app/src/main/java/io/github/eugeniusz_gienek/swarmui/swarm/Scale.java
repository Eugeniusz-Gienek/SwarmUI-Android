package io.github.eugeniusz_gienek.swarmui.swarm;

/**
 * Which values a slider goes through. A finger can't hit a place that's narrower than itself, so pulling goes in steps that are wide
 * enough, always over round values. The ones in between are for the buttons next to it, and for typing.
 *
 * What the server shows at first is only the usual range. When a value gets to its end, there's more room behind it, up to what the
 * server really takes.
 */
public final class Scale {
    private static final double[] TENS = {1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000}, TWOS = {1, 2, 4, 8, 16, 32, 64, 128, 256, 512, 1024, 2048};
    private static final double TINY = 1e-6;

    /** What the server takes, and the smallest step. */
    public final double min, max, step;
    private double low, high;
    /** Where the steps are counted from: 0, or the smallest value if 0 isn't one of them. 81 frames are 1 + 20 * 4. */
    private final double base;

    public Scale(double min, double max, double low, double high, double step) {
        this.min = min;
        this.max = Math.max(min, max);
        this.step = step <= 0 ? 1 : step;
        double first = min / this.step;
        base = Math.abs(first - Math.rint(first)) < 1e-4 ? 0 : min;
        this.low = Math.max(min, low);
        this.high = Math.max(this.low + this.step, Math.min(this.max, high));
    }

    public Scale(Param param) {
        this(param.min, param.max, param.viewMin, param.viewMax, param.step);
    }

    public double low() {
        return low;
    }

    public double high() {
        return high;
    }

    /** Makes room for this value, if there isn't any. It never gets narrower again, so the knob doesn't jump back and forth. */
    public boolean around(double value) {
        double first = low, last = high;
        while (value > high - TINY && high < max - TINY) high = Math.min(max, high > 0 ? high * 2 : high + (high - low));
        while (value < low + TINY && low > min + TINY) low = Math.max(min, low < 0 ? low * 2 : low > 0 ? low / 2 : -high);
        return first != low || last != high;
    }

    /** From 0 at the left end to 1 at the right one. */
    public double part(double value) {
        return Math.max(0, Math.min(1, (value - low) / (high - low)));
    }

    /** The distance between two values that can be pulled to, if there's room for so many of them. */
    public double by(double room) {
        double exponent = Math.log(step) / Math.log(2);
        // 32, 64, 128 for sizes, and 0.05, 0.1, 0.25 for the others
        double[] all = step != 1 && Math.abs(exponent - Math.rint(exponent)) < TINY ? TWOS : TENS;
        for (double times : all) if ((high - low) / (step * times) <= Math.max(1, room) + TINY) return step * times;
        return high - low;
    }

    /** The nearest value that can be pulled to. */
    public double near(double value, double by) {
        if (value <= low) return low;
        if (value >= high) return high;
        double round = tidy(base + Math.rint((value - base) / by) * by);
        // The ends count, too, even if they aren't round
        if (round < low || value - low < Math.abs(value - round)) return low;
        if (round > high || high - value < Math.abs(value - round)) return high;
        return round;
    }

    /** One step up or down, for the buttons. A value between two steps goes to the next one. */
    public double next(double value, int way, double by) {
        double steps = (value - base) / by, whole = Math.rint(steps);
        double to = Math.abs(steps - whole) < 1e-4 ? whole + way : way > 0 ? Math.ceil(steps) : Math.floor(steps);
        return Math.max(min, Math.min(max, tidy(base + to * by)));
    }

    /** 0.1 * 3 isn't quite 0.3 for a computer. */
    private static double tidy(double value) {
        return Math.rint(value * 1e6) / 1e6;
    }
}
