package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads JSON without surprises: what isn't there is null, empty or the given default. */
public final class Json {
    private Json() {
    }

    public static JSONObject read(String text) {
        try {
            return new JSONObject(text);
        } catch (JSONException e) {
            return null;
        }
    }

    /** A new object from names and values, one after the other. A value that's null is left out. */
    public static JSONObject of(Object... all) {
        JSONObject o = new JSONObject();
        for (int i = 0; i < all.length; i += 2) put(o, (String) all[i], all[i + 1]);
        return o;
    }

    public static void put(JSONObject o, String key, Object value) {
        if (value == null) return;
        try {
            o.put(key, value);
        } catch (JSONException e) {
            throw new IllegalArgumentException(key, e);
        }
    }

    public static JSONObject copy(JSONObject o) {
        return read(o.toString());
    }

    public static String text(JSONObject o, String key) {
        return o == null || o.isNull(key) ? null : String.valueOf(o.opt(key));
    }

    public static String text(JSONObject o, String key, String otherwise) {
        String text = text(o, key);
        return text == null ? otherwise : text;
    }

    public static double number(JSONObject o, String key, double otherwise) {
        if (o == null || o.isNull(key)) return otherwise;
        double number = o.optDouble(key, otherwise);
        return Double.isNaN(number) ? otherwise : number;
    }

    public static boolean flag(JSONObject o, String key, boolean otherwise) {
        return o == null || o.isNull(key) ? otherwise : o.optBoolean(key, otherwise);
    }

    public static List<String> texts(JSONObject o, String key) {
        return o == null ? new ArrayList<>() : texts(o.optJSONArray(key));
    }

    public static List<String> texts(JSONArray array) {
        List<String> all = new ArrayList<>();
        if (array != null) for (int i = 0; i < array.length(); i++) if (!array.isNull(i)) all.add(String.valueOf(array.opt(i)));
        return all;
    }

    public static List<JSONObject> objects(JSONArray array) {
        List<JSONObject> all = new ArrayList<>();
        if (array != null) for (int i = 0; i < array.length(); i++) if (array.optJSONObject(i) != null) all.add(array.optJSONObject(i));
        return all;
    }

    /** 7, 0.35, 12.5: always with a point and without zeros that say nothing. */
    public static String plain(double number) {
        if (number == Math.rint(number) && Math.abs(number) < 1e15) return String.valueOf((long) number);
        return new java.math.BigDecimal(String.format(Locale.ROOT, "%.6f", number)).stripTrailingZeros().toPlainString();
    }
}
