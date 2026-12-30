package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the server lets one set: the answer to ListT2IParams. Nothing about fields is written into the app, so new ones,
 * from a new SwarmUI or from an extension, are simply there.
 */
public final class Fields {
    /** A kind of models that work with each other, like everything around SDXL. */
    public static final class Compat {
        public final String id, code;
        public final boolean textToVideo, imageToVideo, audio;
        public final int precision;

        Compat(JSONObject o) {
            id = Json.text(o, "id", "");
            code = Json.text(o, "short_code", "");
            textToVideo = Json.flag(o, "is_text2video", false);
            imageToVideo = Json.flag(o, "is_image2video", false);
            audio = Json.flag(o, "is_audio_model", false);
            int by = (int) Json.number(o, "resolution_precision", 16);
            precision = by <= 0 ? 16 : by;
        }
    }

    /** What exactly a model is, like "SDXL 1.0 Base". */
    public static final class Kind {
        public final String id, name;
        public final Compat compat;
        public final int width, height;

        Kind(JSONObject o, Map<String, Compat> compats) {
            id = Json.text(o, "id", "");
            name = Json.text(o, "name", id);
            compat = compats.get(Json.text(o, "compat_class", ""));
            width = (int) Json.number(o, "standard_width", 0);
            height = (int) Json.number(o, "standard_height", 0);
        }
    }

    /** A group with what's in it, in the order in which it's shown. The group is null for what comes before all groups. */
    public static final class Section {
        public final Group group;
        public final List<Param> params = new ArrayList<>();
        public final List<Section> inside = new ArrayList<>();

        Section(Group group) {
            this.group = group;
        }
    }

    public final List<Param> all = new ArrayList<>();
    public final Map<String, Group> groups = new LinkedHashMap<>();
    public final Map<String, Compat> compats = new HashMap<>();
    public final Map<String, Kind> kinds = new HashMap<>();
    /** By sub-type ("LoRA"), then by name without .safetensors: the id of its kind, or "". */
    public final Map<String, Map<String, String>> models = new HashMap<>();
    public final List<String> wildcards;
    public final List<Section> sections = new ArrayList<>();
    private final Map<String, Param> byId = new HashMap<>();

    /** The same for the same answer, to see quickly if anything is different now. */
    public final int mark;

    public Fields(JSONObject o) {
        mark = o.toString().hashCode();
        JSONObject edits = o.optJSONObject("param_edits");
        JSONObject groupEdits = edits == null ? null : edits.optJSONObject("groups");
        JSONObject paramEdits = edits == null ? null : edits.optJSONObject("params");
        for (JSONObject one : Json.objects(o.optJSONArray("groups"))) {
            Group group = new Group(edited(one, groupEdits));
            groups.put(group.id, group);
        }
        for (Group group : groups.values()) if (group.parentId != null) group.parent = groups.get(group.parentId);
        for (JSONObject one : Json.objects(o.optJSONArray("list"))) {
            Param param = new Param(edited(one, paramEdits), Json.text(one, "group"));
            param.group = param.groupId == null ? null : groups.get(param.groupId);
            param.home = param.homeId == null ? null : groups.get(param.homeId);
            all.add(param);
            byId.put(param.id, param);
        }
        for (JSONObject one : values(o.optJSONObject("model_compat_classes"))) {
            Compat compat = new Compat(one);
            compats.put(compat.id, compat);
        }
        for (JSONObject one : values(o.optJSONObject("model_classes"))) {
            Kind kind = new Kind(one, compats);
            kinds.put(kind.id, kind);
        }
        JSONObject lists = o.optJSONObject("models");
        if (lists != null) {
            for (Iterator<String> types = lists.keys(); types.hasNext(); ) {
                String type = types.next();
                Map<String, String> names = new LinkedHashMap<>();
                JSONArray list = lists.optJSONArray(type);
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONArray pair = list.optJSONArray(i);
                    // Older servers send just the name
                    if (pair == null) names.put(clean(list.optString(i)), "");
                    else names.put(clean(pair.optString(0)), pair.isNull(1) ? "" : pair.optString(1));
                }
                models.put(type, names);
            }
        }
        wildcards = Json.texts(o, "wildcards");
        sort();
    }

    /** The user's own changes to a field from SwarmUI's settings: another default, another group, hidden, ... */
    private static JSONObject edited(JSONObject one, JSONObject edits) {
        JSONObject changes = edits == null ? null : edits.optJSONObject(Json.text(one, "id", ""));
        if (changes == null) return one;
        JSONObject changed = Json.copy(one);
        for (Iterator<String> keys = changes.keys(); keys.hasNext(); ) {
            String key = keys.next();
            if (key.equals("examples")) {
                JSONArray examples = new JSONArray();
                for (String example : Json.text(changes, key, "").split("\\|\\|")) if (!example.trim().isEmpty()) examples.put(example.trim());
                Json.put(changed, key, examples);
            } else if (!changes.isNull(key)) {
                Json.put(changed, key, changes.opt(key));
            }
        }
        return changed;
    }

    private static List<JSONObject> values(JSONObject o) {
        List<JSONObject> values = new ArrayList<>();
        if (o != null) for (Iterator<String> keys = o.keys(); keys.hasNext(); ) {
            JSONObject one = o.optJSONObject(keys.next());
            if (one != null) values.add(one);
        }
        return values;
    }

    private void sort() {
        Map<String, Section> made = new HashMap<>();
        Section first = new Section(null);
        for (Param param : all) (param.group == null ? first : section(param.group, made)).params.add(param);
        order(sections);
        for (Section section : made.values()) order(section.inside);
        first.params.sort((a, b) -> Double.compare(a.priority, b.priority));
        for (Section section : made.values()) section.params.sort((a, b) -> Double.compare(a.priority, b.priority));
        if (!first.params.isEmpty()) sections.add(0, first);
    }

    private static void order(List<Section> sections) {
        sections.sort((a, b) -> a.group.priority != b.group.priority ? Double.compare(a.group.priority, b.group.priority) : a.group.id.compareTo(b.group.id));
    }

    private Section section(Group group, Map<String, Section> made) {
        Section section = made.get(group.id);
        if (section == null) {
            section = new Section(group);
            made.put(group.id, section);
            if (group.parent == null || group.parent == group) sections.add(section);
            else section(group.parent, made).inside.add(section);
        }
        return section;
    }

    /** Calls everything by its name in this language, as far as that's known. */
    public void say(Words words) {
        for (Param param : all) param.say(words);
        for (Group group : groups.values()) group.say(words);
    }

    public Param get(String id) {
        return byId.get(id);
    }

    public Collection<String> modelsOf(String type) {
        Map<String, String> names = models.get(type);
        return names == null ? new ArrayList<>() : names.keySet();
    }

    /** Whether the server has this one. If it doesn't say what it has, nothing can be missing. */
    public boolean has(String type, String model) {
        Map<String, String> names = models.get(type);
        return names == null || names.containsKey(clean(model));
    }

    /** What a model is, or null if the server doesn't know either. */
    public Kind kindOf(String type, String model) {
        Map<String, String> names = models.get(type);
        String id = names == null || model == null ? null : names.get(clean(model));
        return id == null ? null : kinds.get(id);
    }

    /** SwarmUI leaves out ".safetensors" wherever a name is shown. */
    public static String clean(String model) {
        return model.endsWith(".safetensors") ? model.substring(0, model.length() - ".safetensors".length()) : model;
    }

    /** The name without folders. */
    public static String last(String model) {
        return clean(model.substring(model.lastIndexOf('/') + 1));
    }

    /**
     * Whether an addition like a LoRA or a VAE goes together with a model. The same rules as in SwarmUI's isModelArchCorrect.
     *
     * @param id     what SwarmUI calls "architecture", like "Flux.1-dev/lora"
     * @param compat its family
     * @param main   the family of the model
     */
    static boolean fits(String id, String compat, String main) {
        if (compat.isEmpty() || main.isEmpty() || !id.contains("/") || compat.equals(main)) return true;
        boolean lora = id.endsWith("/lora"), vae = id.endsWith("/vae");
        return vae && compat.startsWith("stable-diffusion-v3") && main.startsWith("stable-diffusion-v3")
                || vae && compat.startsWith("flux-1") && main.startsWith("hidream-i1")
                || lora && compat.startsWith("flux-1") && main.startsWith("chroma")
                || lora && compat.equals("minimax-h3") && main.equals("minimax-h3-image");
    }

    /** What the server can do, and what this model makes possible or impossible. The same rules as in SwarmUI's reviseBackendFeatureSet. */
    public Set<String> features(Collection<String> server, Kind model) {
        Set<String> features = new HashSet<>(server);
        String compat = model == null || model.compat == null ? "" : model.compat.id, arch = model == null ? "" : model.id;
        set(features, "sd3", compat, "stable-diffusion-v3");
        set(features, "cascade", compat, "stable-cascade-v1");
        set(features, "flux-dev", arch, "Flux.1-dev", "flux.2-dev", "flux.2-klein-4b", "flux.2-klein-9b", "hunyuan-video");
        set(features, "optional_reference_latent", compat, "krea-2");
        set(features, "sdxl", compat, "stable-diffusion-xl-v1");
        set(features, "model_has_ipadapter", compat, "stable-diffusion-v1", "stable-diffusion-xl-v1");
        set(features, "supports_reference_only", compat, "stable-diffusion-v1", "stable-diffusion-v2", "stable-diffusion-xl-v1");
        set(features, "supports_hypertile", compat, "stable-diffusion-v1", "stable-diffusion-v2", "stable-diffusion-xl-v1");
        set(features, "audio_ace_inputs", compat, "ace-step-1_5");
        // These two the server says itself, so models that are newer than the app work as well
        boolean known = model != null && model.compat != null;
        if (known && model.compat.textToVideo) features.add("text2video");
        else features.remove("text2video");
        if (known && model.compat.audio) features.add("text2audio");
        else features.remove("text2audio");
        return features;
    }

    private static void set(Set<String> features, String feature, String is, String... starts) {
        for (String start : starts) {
            if (is.startsWith(start)) {
                features.add(feature);
                return;
            }
        }
        features.remove(feature);
    }
}
