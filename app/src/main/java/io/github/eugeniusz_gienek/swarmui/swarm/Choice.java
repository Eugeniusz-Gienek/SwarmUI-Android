package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What's currently set: every field's value, which ones are switched on, the LoRAs, presets and pictures. */
public final class Choice {
    private final Map<String, String> values = new HashMap<>();
    /** Fields and groups that are switched on, of those that have a switch. */
    private final Set<String> on = new LinkedHashSet<>(), groupsOn = new LinkedHashSet<>();
    private final Map<String, Media> media = new HashMap<>();
    public final List<Lora> loras = new ArrayList<>();
    /** Titles of the presets that SwarmUI should apply. */
    public final List<String> presets = new ArrayList<>();
    /** Pictures that belong to the prompt, for models that can look at them. */
    public final List<Media> promptImages = new ArrayList<>();
    /** The size that the chosen model likes, or 0. */
    public int modelWidth, modelHeight;

    // ---- One field ----

    public String get(Param param) {
        String value = values.get(param.id);
        return value == null ? param.def : value;
    }

    public String get(Fields fields, String id) {
        Param param = fields.get(id);
        return param == null ? "" : get(param);
    }

    public void set(Param param, String value) {
        if (value == null || value.equals(param.def)) values.remove(param.id);
        else values.put(param.id, value);
    }

    public void set(Fields fields, String id, String value) {
        Param param = fields.get(id);
        if (param != null) set(param, value);
    }

    public Media media(Param param) {
        Media one = media.get(param.id);
        return one != null && one.there() ? one : null;
    }

    public void set(Param param, Media value) {
        if (value == null) media.remove(param.id);
        else media.put(param.id, value);
    }

    public Collection<Media> allMedia() {
        List<Media> all = new ArrayList<>(media.values());
        all.addAll(promptImages);
        return all;
    }

    public boolean on(Param param) {
        return !param.toggleable || on.contains(param.id);
    }

    public boolean on(Group group) {
        return !group.toggles || groupsOn.contains(group.id);
    }

    public void turn(Param param, boolean to) {
        if (to) on.add(param.id);
        else on.remove(param.id);
    }

    public void turn(Group group, boolean to) {
        if (to) groupsOn.add(group.id);
        else groupsOn.remove(group.id);
    }

    /** Whoever changes a field wants to use it, so it and the groups around it get switched on. */
    public void touch(Param param) {
        if (param.toggleable) on.add(param.id);
        for (Group group = param.home; group != null; group = group.parent) if (group.toggles) groupsOn.add(group.id);
    }

    private boolean groupsOn(Param param) {
        for (Group group = param.home != null ? param.home : param.group; group != null; group = group.parent) if (!on(group)) return false;
        return true;
    }

    // ---- What isn't on the server any more ----

    private static boolean gone(Fields fields, Param param, String value) {
        return param.type == Param.Type.MODEL && !value.isEmpty() && !value.equals(param.def) && (param.values == null || !param.values.contains(value)) && !fields.has(param.subtype, value);
    }

    /** The model, LoRAs, and models in other fields that are chosen, but that the server doesn't have (any more). */
    public List<String> gone(Fields fields, Collection<String> features) {
        List<String> gone = new ArrayList<>();
        String model = get(fields, "model");
        if (!model.isEmpty() && !fields.has("Stable-Diffusion", model)) gone.add(model);
        for (Lora lora : loras) if (!fields.has("LoRA", lora.name)) gone.add(lora.name);
        for (Param param : fields.all) {
            if (!param.id.equals("model") && enabled(param, features) && gone(fields, param, get(param))) gone.add(get(param));
        }
        return gone;
    }

    /** Leaves out all of those, except for the main model. Without that one nothing works. */
    public void leaveOutGone(Fields fields) {
        loras.removeIf(lora -> !fields.has("LoRA", lora.name));
        for (Param param : fields.all) if (!param.id.equals("model") && gone(fields, param, get(param))) set(param, param.def);
    }

    // ---- What's shown and what's sent ----

    public static boolean supported(Param param, Collection<String> features) {
        return features.containsAll(param.needs);
    }

    /** Whether it's going to be sent. */
    public boolean enabled(Param param, Collection<String> features) {
        return supported(param, features) && on(param) && groupsOn(param);
    }

    /**
     * Whether the negative prompt changes anything. With a CFG of 1 the model doesn't look at it. But the refiner, segments and videos can have
     * a CFG of their own, and so can presets and the prompt itself, so it only says no when it's certain.
     *
     * @param chosen what's in the presets that SwarmUI adds
     */
    public boolean negativeCounts(Fields fields, Collection<String> features, Collection<JSONObject> chosen) {
        Param main = fields.get("cfgscale");
        String prompt = get(fields, "prompt");
        if (main == null || prompt.contains("<param[") || prompt.contains("<preset:")) return true;
        String cfg = get(main);
        for (JSONObject preset : chosen) {
            for (Iterator<String> keys = preset.keys(); keys.hasNext(); ) {
                String id = keys.next();
                if (id.equals(main.id)) cfg = preset.optString(id);
                else if (id.contains("cfg") || id.equals("videomodel") || id.equals("prompt")) return true;
            }
        }
        if (decimal(cfg, 7) != 1) return true;
        for (String id : new String[]{"refinercfgscale", "segmentcfgscale", "videocfg"}) {
            Param own = fields.get(id);
            if (own != null && enabled(own, features) && decimal(get(own), 7) != 1) return true;
        }
        // Without a CFG of its own the video takes what's best for its model, and only the server knows that
        Param video = fields.get("videomodel"), its = fields.get("videocfg");
        return video != null && enabled(video, features) && !get(video).isEmpty() && (its == null || !enabled(its, features));
    }

    /**
     * Whether an addition like a LoRA fits one of the models in use. The refiner and the video can have a model of their own. True if nobody knows.
     *
     * @param id     what SwarmUI calls "architecture"
     * @param compat its family, or null
     */
    public boolean fits(Fields fields, Collection<String> features, String id, String compat) {
        if (id == null || compat == null) return true;
        Fields.Kind main = fields.kindOf("Stable-Diffusion", get(fields, "model"));
        if (main == null || main.compat == null) return true;
        for (Param param : fields.all) {
            if (param.type != Param.Type.MODEL || !param.subtype.equals("Stable-Diffusion") || !param.id.equals("model") && !enabled(param, features)) continue;
            Fields.Kind kind = fields.kindOf("Stable-Diffusion", get(param));
            if (kind != null && kind.compat != null && Fields.fits(id, compat, kind.compat.id)) return true;
        }
        return false;
    }

    /** Whether the user has set it to something of their own. */
    public boolean altered(Param param) {
        if (!groupsOn(param)) return false;
        if (param.toggleable) return on.contains(param.id);
        return param.media() ? media(param) != null : !get(param).equals(param.def);
    }

    /** Some fields only make sense once another one is in use, like the blur of a mask. */
    private boolean dependsFine(Fields fields, Param param) {
        Param other = param.dependsOn == null ? null : fields.get(param.dependsOn);
        if (other == null) return true;
        if (other.media()) return media(other) != null;
        return other.toggleable ? on.contains(other.id) : !get(other).equals(other.def);
    }

    /**
     * Whether it's shown among the fields.
     *
     * @param filter lower case, or ""
     */
    public boolean shown(Fields fields, Param param, Collection<String> features, boolean advanced, String filter) {
        if (!param.visible || !supported(param, features) || !dependsFine(fields, param)) return false;
        // These are the ones that make sense only one way or the other
        boolean custom = Aspect.CUSTOM.equals(get(fields, "aspectratio"));
        if ((param.id.equals("width") || param.id.equals("height")) && !custom) return false;
        if (param.id.equals("sidelength") && custom) return false;
        if (!filter.isEmpty()) {
            // Whatever somebody knows it by: guides use the English names
            String text = (param.id + " " + param.name + " " + param.english + " " + param.about + " " + param.description + " "
                    + (param.group == null ? "" : param.group.name + " " + param.group.english)).toLowerCase(java.util.Locale.ROOT);
            return text.contains(filter);
        }
        boolean hard = param.advanced || param.group != null && param.group.advanced;
        return !hard || advanced || altered(param);
    }

    /** Width and height of what will come out, as far as that's known before. */
    public int[] size(Fields fields) {
        String ratio = get(fields, "aspectratio");
        Param side = fields.get("sidelength");
        if (!Aspect.CUSTOM.equals(ratio)) {
            Fields.Kind kind = fields.kindOf("Stable-Diffusion", get(fields, "model"));
            int precision = kind == null || kind.compat == null ? 16 : kind.compat.precision;
            int width = modelWidth, height = modelHeight;
            boolean own = side != null && on.contains(side.id);
            if (own) width = height = whole(get(side), 1024);
            int[] size = Aspect.size(ratio, width, height, precision, !own);
            if (size != null) return size;
        }
        return new int[]{whole(get(fields, "width"), 512), whole(get(fields, "height"), 512)};
    }

    private static int whole(String text, int otherwise) {
        try {
            return (int) Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** The message that makes SwarmUI generate this. Reads the pictures from the phone, so not on the main thread. */
    public JSONObject request(Fields fields, Collection<String> features) throws IOException {
        JSONObject o = new JSONObject(), extra = new JSONObject();
        for (Param param : fields.all) {
            if (!enabled(param, features) || !dependsFine(fields, param)) continue;
            if (param.media()) {
                Media one = media(param);
                if (one == null) continue;
                Json.put(o, param.id, one.value());
                Json.put(extra, param.id + "_filename", one.path != null ? one.path : one.name);
                if (one.width > 0) Json.put(extra, param.id + "_resolution", one.width + "x" + one.height);
                continue;
            }
            String value = get(param);
            // An empty model or number isn't a choice, the server would only complain
            if (value.isEmpty() && param.type != Param.Type.TEXT) continue;
            // Things nobody sees here only count if something has set them on purpose
            if (!param.visible && value.equals(param.def)) continue;
            if (param.type == Param.Type.BOOLEAN) Json.put(o, param.id, value.equals("true"));
            else if (param.type == Param.Type.LIST && param.values != null) Json.put(o, param.id, new JSONArray(list(value)));
            else Json.put(o, param.id, value);
        }
        if (Aspect.CUSTOM.equals(o.optString("aspectratio"))) {
            o.remove("sidelength");
        } else if (o.has("aspectratio")) {
            int[] size = size(fields);
            Json.put(o, "width", size[0]);
            Json.put(o, "height", size[1]);
        }
        String vae = o.optString("vae");
        if (fields.get("automaticvae") != null && (vae.isEmpty() || vae.equals("Automatic"))) {
            Json.put(o, "automaticvae", true);
            o.remove("vae");
        }
        if (!loras.isEmpty() && fields.get("loras") != null) {
            JSONArray names = new JSONArray(), weights = new JSONArray(), places = new JSONArray();
            boolean confined = false;
            for (Lora lora : loras) {
                names.put(lora.name);
                weights.put(Json.plain(lora.weight));
                places.put(String.valueOf(lora.confinement));
                confined |= lora.confinement != 0;
            }
            Json.put(o, "loras", names);
            Json.put(o, "loraweights", weights);
            if (confined) Json.put(o, "lorasectionconfinement", places);
        }
        if (!promptImages.isEmpty() && fields.get("promptimages") != null) {
            JSONArray pictures = new JSONArray(), names = new JSONArray();
            for (Media one : promptImages) {
                if (!one.there()) continue;
                pictures.put(one.value());
                names.put(one.path != null ? one.path : one.name);
            }
            if (pictures.length() > 0) {
                Json.put(o, "promptimages", pictures);
                Json.put(extra, "promptimages_filename", names);
            }
        }
        Json.put(o, "presets", new JSONArray(presets));
        Json.put(o, "extra_metadata", extra);
        if (!o.has("images")) Json.put(o, "images", 1);
        return o;
    }

    /** A value of a list field, taken apart. */
    public static List<String> list(String value) {
        List<String> all = new ArrayList<>();
        for (String one : value.split(value.contains("\n|||\n") ? "\n\\|\\|\\|\n" : ",")) if (!one.trim().isEmpty()) all.add(one.trim());
        return all;
    }

    // ---- Many fields at once ----

    /** Everything as the server suggests it. The model and the prompts stay, they aren't settings. */
    public void reset(Fields fields) {
        Map<String, String> keep = new HashMap<>();
        for (String id : new String[]{"model", "prompt", "negativeprompt"}) if (values.containsKey(id)) keep.put(id, values.get(id));
        values.clear();
        values.putAll(keep);
        on.clear();
        groupsOn.clear();
        media.clear();
        loras.clear();
        presets.clear();
        promptImages.clear();
    }

    /**
     * Sets everything the way it was for a picture.
     *
     * @return ids of what couldn't be taken over, like a model that's gone
     */
    public List<String> reuse(Fields fields, Meta meta) {
        List<String> missing = new ArrayList<>();
        JSONObject params = meta.typed();
        if (!params.has("aspectratio") && params.has("width") && params.has("height")) Json.put(params, "aspectratio", Aspect.CUSTOM);
        Map<String, Media> pictures = new HashMap<>(media);
        String model = get(fields, "model");
        reset(fields);
        set(fields, "prompt", "");
        set(fields, "negativeprompt", "");
        loras(params);
        for (Iterator<String> keys = params.keys(); keys.hasNext(); ) {
            String id = keys.next();
            Param param = fields.get(id);
            if (param == null || param.nonreusable || id.startsWith("lora") || params.isNull(id)) continue;
            if (param.media()) continue;
            String value = params.optJSONArray(id) != null ? String.join(",", Json.texts(params, id)) : String.valueOf(params.opt(id));
            if (param.type == Param.Type.MODEL) {
                value = Fields.clean(value);
                boolean there = param.values != null && param.values.contains(value) || fields.modelsOf(param.subtype).contains(value);
                if (!there) {
                    missing.add(param.name + ": " + value);
                    if (id.equals("model")) set(param, model);
                    continue;
                }
            }
            set(param, value);
            touch(param);
        }
        for (Param param : fields.all) {
            if (param.type != Param.Type.IMAGE && param.type != Param.Type.AUDIO && param.type != Param.Type.VIDEO) continue;
            String path = Json.text(meta.extra, param.id + "_filename");
            if (path == null) continue;
            if (Media.usable(path)) {
                set(param, new Media(null, path, "", path.substring(path.lastIndexOf('/') + 1), 0, 0));
                touch(param);
            } else {
                Media same = pictures.get(param.id);
                if (same != null && path.equals(same.name) && same.there()) {
                    set(param, same);
                    touch(param);
                } else {
                    missing.add(param.name + ": " + path);
                }
            }
        }
        return missing;
    }

    /** Adds them to those that are there. One that's there already gets the new weight. */
    private void loras(JSONObject params) {
        List<String> names = texts(params, "loras"), weights = texts(params, "loraweights"), places = texts(params, "lorasectionconfinement");
        for (int i = 0; i < names.size(); i++) {
            String name = Fields.clean(names.get(i));
            loras.removeIf(lora -> lora.name.equals(name));
            loras.add(new Lora(name, i < weights.size() ? decimal(weights.get(i), 1) : 1, i < places.size() ? (int) decimal(places.get(i), 0) : 0));
        }
    }

    /**
     * Takes over a single thing from a picture or a preset, everything else stays as it is.
     *
     * @param id from {@link Facts}
     * @return what the server doesn't have, or null if it worked
     */
    public String take(Fields fields, JSONObject params, String id) {
        if (id.equals(Facts.LORAS)) {
            List<String> gone = new ArrayList<>();
            for (String name : texts(params, "loras")) if (!fields.has("LoRA", name)) gone.add(Fields.clean(name));
            if (!gone.isEmpty()) return String.join(", ", gone);
            loras(params);
            return null;
        }
        if (id.equals(Facts.SIZE)) {
            size(fields, params);
            return null;
        }
        Param param = fields.get(id);
        if (param == null || param.media() || params.isNull(id)) return id;
        String value = params.optJSONArray(id) != null ? String.join(",", Json.texts(params, id)) : String.valueOf(params.opt(id));
        if (value.contains("{value}")) value = fill(value, get(param));
        if (param.type == Param.Type.MODEL) {
            value = Fields.clean(value);
            boolean there = value.equals(param.def) || param.values != null && param.values.contains(value) || fields.has(param.subtype, value);
            if (!there) return value;
        }
        set(param, value);
        touch(param);
        return null;
    }

    /** Exactly this many pixels, whatever the model likes. A ratio without pixels is taken as a ratio. */
    private void size(Fields fields, JSONObject params) {
        String ratio = Json.text(params, "aspectratio", ""), width = Json.text(params, "width", ""), height = Json.text(params, "height", ""), length = Json.text(params, "sidelength", "");
        Param side = fields.get("sidelength");
        if (side != null) {
            turn(side, !length.isEmpty());
            if (!length.isEmpty()) set(side, length);
        }
        if (!ratio.isEmpty()) set(fields, "aspectratio", ratio);
        if (width.isEmpty() || height.isEmpty()) return;
        int[] now = size(fields);
        if (!ratio.isEmpty() && !ratio.equals(Aspect.CUSTOM) && width.equals(String.valueOf(now[0])) && height.equals(String.valueOf(now[1]))) return;
        exactly(fields, (int) decimal(width, 1024), (int) decimal(height, 1024));
    }

    public void exactly(Fields fields, int width, int height) {
        set(fields, "aspectratio", Aspect.CUSTOM);
        set(fields, "width", String.valueOf(width));
        set(fields, "height", String.valueOf(height));
    }

    /** The size in the shape of a screen, with about as many pixels as the model likes. */
    public int[] screen(Fields fields, int width, int height) {
        Fields.Kind kind = fields.kindOf("Stable-Diffusion", get(fields, "model"));
        Param side = fields.get("sidelength");
        boolean own = side != null && on.contains(side.id);
        int wide = own ? whole(get(side), 1024) : modelWidth, high = own ? wide : modelHeight;
        return Aspect.screen(width, height, wide <= 0 || high <= 0 ? 1024 * 1024L : (long) wide * high, kind == null || kind.compat == null ? 16 : kind.compat.precision);
    }

    static List<String> texts(JSONObject o, String key) {
        return o.optJSONArray(key) != null ? Json.texts(o, key) : list(Json.text(o, key, ""));
    }

    private static double decimal(String text, double otherwise) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** Puts a preset's values into the fields, the same as "Direct Apply" in SwarmUI. */
    public void apply(Fields fields, JSONObject values) {
        loras(values);
        for (Iterator<String> keys = values.keys(); keys.hasNext(); ) {
            String id = keys.next();
            Param param = fields.get(id);
            if (param == null || param.media() || id.startsWith("lora") || values.isNull(id)) continue;
            String value = String.valueOf(values.opt(id));
            if (value.contains("{value}")) value = fill(value, get(param));
            if (param.type == Param.Type.MODEL) value = Fields.clean(value);
            set(param, value);
            touch(param);
        }
    }

    /** "{value}, masterpiece" around a prompt. What's in tags for regions and segments stays behind it. */
    static String fill(String pattern, String prompt) {
        String low = prompt.toLowerCase(java.util.Locale.ROOT);
        int end = -1;
        for (String tag : new String[]{"<segment:", "<object:", "<region:"}) {
            int at = low.indexOf(tag);
            if (at >= 0 && (end < 0 || at < end)) end = at;
        }
        if (end < 0) return pattern.replace("{value}", prompt);
        return pattern.replace("{value}", prompt.substring(0, end).trim()) + " " + prompt.substring(end).trim();
    }

    /** Everything that differs from the defaults, as a preset wants it. */
    public JSONObject preset(Fields fields, Collection<String> ids) {
        JSONObject o = new JSONObject();
        for (Param param : fields.all) if (ids.contains(param.id) && !param.media()) Json.put(o, param.id, get(param));
        if (ids.contains(Facts.SIZE)) {
            // SwarmUI takes width and height from a preset as they are, also next to a ratio. So they have to be those that really come out
            int[] size = size(fields);
            String ratio = get(fields, "aspectratio");
            Param side = fields.get("sidelength");
            if (!ratio.isEmpty()) Json.put(o, "aspectratio", ratio);
            Json.put(o, "width", String.valueOf(size[0]));
            Json.put(o, "height", String.valueOf(size[1]));
            if (side != null && on(side) && !ratio.equals(Aspect.CUSTOM)) Json.put(o, "sidelength", get(side));
        }
        if (ids.contains("loras") && !loras.isEmpty()) {
            List<String> names = new ArrayList<>(), weights = new ArrayList<>();
            for (Lora lora : loras) {
                names.add(lora.name);
                weights.add(Json.plain(lora.weight));
            }
            Json.put(o, "loras", String.join(",", names));
            Json.put(o, "loraweights", String.join(",", weights));
        }
        return o;
    }

    // ---- Kept until the next time ----

    /**
     * @param ideas false leaves out everything that belongs to the user's ideas and not to the settings: whatever was written
     *              in words, and the pictures
     */
    public JSONObject write(Fields fields, boolean ideas) {
        JSONObject kept = new JSONObject();
        for (Map.Entry<String, String> one : values.entrySet()) {
            Param param = fields == null ? null : fields.get(one.getKey());
            if (param == null ? ideas : !param.doNotSave && (ideas || !param.words())) Json.put(kept, one.getKey(), one.getValue());
        }
        JSONObject files = new JSONObject();
        JSONArray used = new JSONArray(), pictures = new JSONArray();
        if (ideas) {
            for (Map.Entry<String, Media> one : media.entrySet()) Json.put(files, one.getKey(), one.getValue().write());
            for (Media one : promptImages) pictures.put(one.write());
        }
        for (Lora lora : loras) used.put(Json.of("name", lora.name, "weight", lora.weight, "confinement", lora.confinement));
        return Json.of("values", kept, "on", new JSONArray(on), "groups", new JSONArray(groupsOn), "media", files, "loras", used,
                "presets", new JSONArray(presets), "promptImages", pictures, "modelWidth", modelWidth, "modelHeight", modelHeight);
    }

    public static Choice read(JSONObject o) {
        Choice choice = new Choice();
        if (o == null) return choice;
        JSONObject values = o.optJSONObject("values");
        if (values != null) for (Iterator<String> keys = values.keys(); keys.hasNext(); ) {
            String key = keys.next();
            choice.values.put(key, Json.text(values, key, ""));
        }
        choice.on.addAll(Json.texts(o, "on"));
        choice.groupsOn.addAll(Json.texts(o, "groups"));
        JSONObject files = o.optJSONObject("media");
        if (files != null) for (Iterator<String> keys = files.keys(); keys.hasNext(); ) {
            String key = keys.next();
            Media one = Media.read(files.optJSONObject(key));
            if (one != null && one.there()) choice.media.put(key, one);
        }
        for (JSONObject lora : Json.objects(o.optJSONArray("loras"))) {
            choice.loras.add(new Lora(Json.text(lora, "name", ""), Json.number(lora, "weight", 1), lora.optInt("confinement")));
        }
        choice.presets.addAll(Json.texts(o, "presets"));
        for (JSONObject picture : Json.objects(o.optJSONArray("promptImages"))) {
            Media one = Media.read(picture);
            if (one != null && one.there()) choice.promptImages.add(one);
        }
        choice.modelWidth = o.optInt("modelWidth");
        choice.modelHeight = o.optInt("modelHeight");
        return choice;
    }

    /** Independent of this one, for a generation that's already on its way. */
    public Choice copy() {
        Choice copy = read(write(null, true));
        copy.media.putAll(media);
        return copy;
    }
}
