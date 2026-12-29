package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One field, the way the server describes it. */
public final class Param {
    public enum Type { TEXT, INTEGER, DECIMAL, BOOLEAN, DROPDOWN, IMAGE, MODEL, LIST, IMAGE_LIST, AUDIO, AUDIO_LIST, VIDEO, VIDEO_LIST, UNKNOWN }

    public enum View { NORMAL, PROMPT, SMALL, BIG, SLIDER, POT_SLIDER, SEED, VIDEO_FRAMES }

    public final String id, description, def, subtype, dependsOn;
    /** What the server calls it, and what it's called here. */
    public final String english;
    public String name;
    /** What it does, in the language of the app. Null if there's only the server's description. */
    public String about;
    private Words words = Words.NONE;
    public final Type type;
    public final View view;
    public final double min, max, viewMin, viewMax, step, priority;
    /** What can be chosen, and how that's called. Null if anything goes. */
    public final List<String> values, valueNames;
    public final List<String> examples;
    /** The server has to be able to do all of these. */
    public final List<String> needs = new ArrayList<>();
    public final boolean visible, advanced, toggleable, doNotSave, nonreusable;
    /** Where it's shown, and where it belongs: the user can move fields to other groups in SwarmUI. */
    public Group group, home;
    final String groupId, homeId;

    Param(JSONObject o, String homeId) {
        id = Json.text(o, "id", "");
        english = name = Json.text(o, "name", id);
        description = Json.text(o, "description", "");
        def = Json.text(o, "default", "");
        subtype = Json.text(o, "subtype", "Stable-Diffusion");
        dependsOn = Json.text(o, "depend_non_default");
        type = find(Type.values(), Json.text(o, "type"), Type.UNKNOWN);
        view = find(View.values(), Json.text(o, "view_type"), View.NORMAL);
        double low = Json.number(o, "min", 0), high = Json.number(o, "max", 0);
        boolean free = low == 0 && high == 0;
        min = free ? -9999999 : low;
        max = free ? 9999999 : high;
        double viewLow = Json.number(o, "view_min", 0), viewHigh = Json.number(o, "view_max", 0);
        viewMin = viewLow == 0 ? min : viewLow;
        viewMax = viewHigh == 0 ? max : viewHigh;
        double by = Json.number(o, "step", 1);
        step = by <= 0 ? 1 : by;
        priority = Json.number(o, "priority", 10);
        values = o.isNull("values") ? null : Json.texts(o, "values");
        valueNames = o.isNull("value_names") ? values : Json.texts(o, "value_names");
        examples = Json.texts(o, "examples");
        for (String flag : Json.text(o, "feature_flag", "").split(",")) if (!flag.trim().isEmpty()) needs.add(flag.trim());
        visible = Json.flag(o, "visible", true) && !Json.flag(o, "extra_hidden", false);
        advanced = Json.flag(o, "advanced", false);
        toggleable = Json.flag(o, "toggleable", false);
        doNotSave = Json.flag(o, "do_not_save", false);
        nonreusable = Json.flag(o, "nonreusable", false);
        groupId = Json.text(o, "group");
        this.homeId = homeId;
    }

    private static <E extends Enum<E>> E find(E[] all, String name, E otherwise) {
        if (name != null) for (E one : all) if (one.name().equals(name.toUpperCase(Locale.ROOT))) return one;
        return otherwise;
    }

    public boolean media() {
        switch (type) {
            case IMAGE:
            case IMAGE_LIST:
            case AUDIO:
            case AUDIO_LIST:
            case VIDEO:
            case VIDEO_LIST:
                return true;
            default:
                return false;
        }
    }

    /** Whether it's something that somebody writes freely. SwarmUI's extensions have such fields, too. */
    public boolean words() {
        return type == Type.TEXT && (values == null || values.isEmpty()) || type == Type.UNKNOWN;
    }

    public boolean number() {
        return type == Type.INTEGER || type == Type.DECIMAL;
    }

    public boolean slider() {
        return number() && (view == View.SLIDER || view == View.POT_SLIDER);
    }

    /** How a value is called on the screen. */
    public String nameOf(String value) {
        if (values != null && valueNames != null) {
            int at = values.indexOf(value);
            if (at >= 0 && at < valueNames.size() && !valueNames.get(at).isEmpty()) return words.value(valueNames.get(at));
        }
        return value;
    }

    void say(Words words) {
        this.words = words;
        name = words.name(english);
        about = words.about(id);
    }

    /** The nearest value that the server takes, written the way it likes it. Null if it isn't a number at all. */
    public String fit(String typed) {
        if (!number()) return typed;
        String text = typed.trim().replace(',', '.');
        try {
            if (type == Type.INTEGER && text.matches("[+-]?\\d{16,}")) {
                // Seeds are longer than a double can hold
                long number = Long.parseLong(text);
                return number < min ? Json.plain(min) : max < 1e15 && number > max ? Json.plain(max) : String.valueOf(number);
            }
            double number = Double.parseDouble(text);
            if (Double.isNaN(number)) return null;
            if (type == Type.INTEGER) number = Math.rint(number);
            return Json.plain(Math.max(min, Math.min(max, number)));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
