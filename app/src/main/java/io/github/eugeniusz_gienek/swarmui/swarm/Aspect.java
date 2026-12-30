package io.github.eugeniusz_gienek.swarmui.swarm;

/** Turns "16:9" into pixels, exactly like SwarmUI does (params.js, and GetImageWidth in T2IParamInput). */
public final class Aspect {
    public static final String CUSTOM = "Custom";
    private static final String[] NAMES = {"1:1", "4:3", "3:2", "8:5", "16:9", "21:9", "3:4", "2:3", "5:8", "9:16", "9:21"};
    private static final int[][] SIZES = {{512, 512}, {576, 448}, {608, 416}, {608, 384}, {672, 384}, {768, 320}, {448, 576}, {416, 608}, {384, 608}, {384, 672}, {320, 768}};

    private Aspect() {
    }

    /**
     * @param exact true if width and height are what the model likes best, false for a side length that the user has chosen
     * @return width and height, or null for a ratio nobody knows
     */
    public static int[] size(String ratio, int width, int height, int precision, boolean exact) {
        for (int i = 0; i < NAMES.length; i++) {
            if (!NAMES[i].equals(ratio)) continue;
            if (exact && precision == 16) {
                int[] special = special(ratio, width, height);
                if (special != null) return special;
            }
            if (width != height) width = height = round(Math.sqrt((double) width * height), precision);
            int side = width <= 0 ? 512 : width;
            return new int[]{round(SIZES[i][0] * side / 512.0, precision), round(SIZES[i][1] * side / 512.0, precision)};
        }
        return null;
    }

    private static int[] special(String ratio, int w, int h) {
        if (w == 768 && h == 512 && (ratio.equals("3:2") || ratio.equals("2:3"))) return new int[]{768, 512};
        if (w == 640 && h == 640) {
            if (ratio.equals("16:9")) return new int[]{832, 480};
            if (ratio.equals("9:16")) return new int[]{480, 832};
        }
        if (w == 960 && h == 960) {
            if (ratio.equals("16:9")) return new int[]{1280, 720};
            if (ratio.equals("9:16")) return new int[]{720, 1280};
        }
        return null;
    }

    /** The shape of a screen with that many pixels, as close as the model's steps allow. */
    public static int[] screen(int width, int height, long pixels, int by) {
        double wide = Math.sqrt(pixels * (double) width / height), high = wide * height / width;
        return new int[]{Math.max(by, round(wide, by)), Math.max(by, round(high, by))};
    }

    public static int round(double value, int by) {
        return (int) (Math.floor(value / by + 0.5) * by);
    }

    /** The ratio that comes closest to a picture. */
    public static String closest(int width, int height) {
        String best = NAMES[0];
        double least = Double.MAX_VALUE;
        for (int i = 0; i < NAMES.length; i++) {
            double off = Math.abs(Math.log((double) SIZES[i][0] / SIZES[i][1]) - Math.log((double) width / height));
            if (off < least) {
                least = off;
                best = NAMES[i];
            }
        }
        return best;
    }
}
