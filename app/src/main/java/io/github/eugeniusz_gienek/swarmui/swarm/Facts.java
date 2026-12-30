package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/** What's written down about a picture or in a preset, as a list to read, to copy, and to take single things from. */
public final class Facts {
    /** Things that only make sense together: the LoRAs with their weights, and everything about the size. */
    public static final String LORAS = "loras", SIZE = "size";

    public static final class Fact {
        /** For {@link Choice#take}, or null if there's nothing to take over. */
        public final String id;
        public final String name, value;

        Fact(String id, String name, String value) {
            this.id = id;
            this.name = name;
            this.value = value;
        }
    }

    private Facts() {
    }

    /** Whether it belongs to {@link #SIZE}. */
    public static boolean size(String id) {
        return id.equals("aspectratio") || id.equals("sidelength") || id.equals("width") || id.equals("height");
    }

    public static List<Fact> of(Fields fields, JSONObject params) {
        List<Fact> all = new ArrayList<>();
        // What one looks for first
        for (String id : new String[]{"prompt", "negativeprompt", "model"}) if (params.has(id)) add(all, fields, params, id);
        boolean sized = false;
        for (Iterator<String> keys = params.keys(); keys.hasNext(); ) {
            String id = keys.next();
            if (id.equals("prompt") || id.equals("negativeprompt") || id.equals("model") || id.equals("swarm_version")) continue;
            if (id.startsWith("lora") && params.has(LORAS)) {
                if (id.equals(LORAS)) loras(all, fields, params);
            } else if (size(id)) {
                if (!sized) sizes(all, params);
                sized = true;
            } else {
                add(all, fields, params, id);
            }
        }
        return all;
    }

    private static void add(List<Fact> all, Fields fields, JSONObject params, String id) {
        Param param = fields == null ? null : fields.get(id);
        String value = params.optJSONArray(id) != null ? String.join(", ", Json.texts(params, id)) : Json.text(params, id, "");
        if (value.isEmpty()) return;
        if (param != null && param.type == Param.Type.MODEL) value = Fields.clean(value);
        all.add(new Fact(param == null || param.media() ? null : id, param == null ? id : param.name, param == null ? value : param.nameOf(value)));
    }

    private static void loras(List<Fact> all, Fields fields, JSONObject params) {
        List<String> names = Choice.texts(params, LORAS), weights = Choice.texts(params, "loraweights"), says = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) says.add(Fields.clean(names.get(i)) + (i < weights.size() ? " (" + weights.get(i) + ")" : ""));
        if (!says.isEmpty()) all.add(new Fact(fields == null || fields.get(LORAS) == null ? null : LORAS, "LoRA", String.join(", ", says)));
    }

    private static void sizes(List<Fact> all, JSONObject params) {
        String ratio = Json.text(params, "aspectratio", ""), side = Json.text(params, "sidelength", ""), size = params.has("width") && params.has("height") ? Json.text(params, "width") + "×" + Json.text(params, "height") : "";
        if (ratio.equals(Aspect.CUSTOM)) ratio = "";
        String value = size.isEmpty() ? ratio + (side.isEmpty() ? "" : (ratio.isEmpty() ? "" : ", ") + side) : size + (ratio.isEmpty() ? "" : " (" + ratio + ")");
        if (!value.isEmpty()) all.add(new Fact(SIZE, null, value));
    }

    /** Date, time it took and so on: only to know. */
    public static List<Fact> more(JSONObject extra) {
        List<Fact> all = new ArrayList<>();
        for (Iterator<String> keys = extra.keys(); keys.hasNext(); ) {
            String key = keys.next(), value = extra.optJSONArray(key) != null ? String.join(", ", Json.texts(extra, key)) : Json.text(extra, key, "");
            if (key.startsWith("original_") || value.isEmpty()) continue;
            String name = key.replace('_', ' ');
            all.add(new Fact(null, name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1), value));
        }
        return all;
    }
}
