package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What CivitAI says about a model. SwarmUI asks it for us, the phone never talks to CivitAI. */
public final class Civitai {
    public static final class File {
        public final String id, name, url, precision;
        public final long size;
        final String type;
        final boolean main;

        File(JSONObject o) {
            id = Json.text(o, "id", "");
            name = Json.text(o, "name", "");
            String address = Source.home(Json.text(o, "downloadUrl", ""));
            // SwarmUI looks at the end of the address to know what it's going to be
            url = name.toLowerCase(java.util.Locale.ROOT).endsWith(".gguf") ? address + "#.gguf" : address;
            JSONObject more = o.optJSONObject("metadata");
            precision = Json.text(more, "fp", "");
            size = (long) (Json.number(o, "sizeKB", 0) * 1024);
            type = Json.text(o, "type", "");
            main = Json.flag(o, "primary", false);
        }
    }

    public static final class Version {
        public final String id, name, base, date;
        /** Those that SwarmUI can use, the most likely one first. */
        public final List<File> files = new ArrayList<>();
        /** Addresses of examples. */
        public final List<String> pictures = new ArrayList<>(), videos = new ArrayList<>();
        public final List<String> words;
        /** Until when it costs something, or null. */
        public final String paid;
        final String description;

        Version(JSONObject o) {
            id = Json.text(o, "id", "");
            name = Json.text(o, "name", "");
            base = Json.text(o, "baseModel", "");
            date = Json.text(o, "createdAt", "");
            description = Json.text(o, "description", "");
            words = Json.texts(o, "trainedWords");
            paid = Json.text(o.optJSONObject("paidAccess"), "endsAt");
            for (JSONObject one : Json.objects(o.optJSONArray("files"))) {
                File file = new File(one);
                if (!Source.safe(file.name) || file.url.isEmpty() || file.type.equals("Text Encoder")) continue;
                if (file.main) files.add(0, file);
                else files.add(file);
            }
            for (JSONObject one : Json.objects(o.optJSONArray("images"))) {
                String url = Json.text(one, "url", "");
                if (!url.isEmpty()) (Json.text(one, "type", "image").equals("video") ? videos : pictures).add(url);
            }
        }
    }

    public final String id, name, creator, type;
    public final List<Version> versions = new ArrayList<>();
    private final String description;
    private final List<String> tags;

    public Civitai(JSONObject o) {
        id = Json.text(o, "id", "");
        name = Json.text(o, "name", "");
        type = Json.text(o, "type", "");
        creator = Json.text(o.optJSONObject("creator"), "username", "");
        description = Json.text(o, "description", "");
        tags = Json.texts(o, "tags");
        for (JSONObject one : Json.objects(o.optJSONArray("modelVersions"))) versions.add(new Version(one));
    }

    /** The one that was asked for, or the newest that has something to download. Null if there's nothing. */
    public Version version(String id) {
        for (Version one : versions) if (one.id.equals(id)) return one;
        for (Version one : versions) if (!one.files.isEmpty()) return one;
        return versions.isEmpty() ? null : versions.get(0);
    }

    /** Which of SwarmUI's kinds it belongs to, or null for something that isn't for SwarmUI. */
    public String kind(File file) {
        String own = file == null ? null : kind(file.type);
        return own != null ? own : kind(type);
    }

    private static String kind(String type) {
        if (type.equals("Checkpoint")) return "Stable-Diffusion";
        if (Arrays.asList("LORA", "LoCon", "LyCORIS", "DoRA").contains(type)) return "LoRA";
        if (type.equals("TextualInversion")) return "Embedding";
        if (type.equals("Controlnet") || type.equals("ControlNet")) return "ControlNet";
        return type.equals("VAE") ? "VAE" : null;
    }

    public String page(Version version) {
        return "https://civitai.com/models/" + id + "?modelVersionId=" + version.id;
    }

    /** A name for the file, like SwarmUI makes it. */
    public String file(Version version) {
        return Source.clean((name + " - " + version.name).replace('.', '-'));
    }

    /**
     * What SwarmUI writes next to the file, so that the model has a title, trigger words and a picture from the start.
     *
     * @param picture a small one as a data: URL, or null
     */
    public JSONObject about(Version version, String picture) {
        String page = page(version);
        JSONObject about = Json.of(
                "modelspec.title", name + " - " + version.name,
                "modelspec.description", "From <a href=\"" + page + "\" target=\"_blank\">" + page + "</a>\n" + version.description + "\n" + description + "\n",
                "modelspec.date", version.date);
        if (!creator.isEmpty()) Json.put(about, "modelspec.author", creator);
        if (!version.words.isEmpty()) Json.put(about, "modelspec.trigger_phrase", String.join("; ", version.words));
        if (!tags.isEmpty()) Json.put(about, "modelspec.tags", String.join(", ", tags));
        if (version.base.equals("Illustrious") || version.base.equals("Pony")) Json.put(about, "modelspec.usage_hint", version.base);
        if (picture != null) Json.put(about, "modelspec.thumbnail", picture);
        return about;
    }
}
