package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;

public class SourceTest {
    private static void civitai(String text, String model, String version) {
        Source source = Source.read(text);
        assertEquals(text, Source.Kind.CIVITAI, source.kind);
        assertEquals(text, model, source.model);
        assertEquals(text, version, source.version);
        assertTrue(text, Source.model(text));
    }

    private static void file(String text, String url, String name) {
        Source source = Source.read(text);
        assertEquals(text, Source.Kind.FILE, source.kind);
        assertEquals(text, url, source.url);
        assertEquals(text, name, source.name);
    }

    @Test
    public void knowsLinksFromCivitai() {
        civitai("https://civitai.com/models/4384", "4384", null);
        civitai("https://civitai.com/models/4384/dreamshaper", "4384", null);
        civitai("https://civitai.red/models/4384/dreamshaper?modelVersionId=128713", "4384", "128713");
        civitai("https://www.civitai.com/models/4384?foo=1&modelVersionId=128713#gallery", "4384", "128713");
        civitai("https://civitai.green/models/4384?modelVersionId=128713", "4384", "128713");
        civitai("https://civitai.com/api/download/models/128713?type=Model&format=SafeTensor", null, "128713");
        civitai("https://civitai.com/api/v1/model-versions/128713", null, "128713");
        civitai("Look at this one: https://civitai.com/models/4384/dreamshaper 🙂", "4384", null);
        assertEquals(Source.Kind.OTHER_PAGE, Source.read("https://civitai.com/images/12345").kind);
        assertFalse(Source.model("https://civitai.com/images/12345"));
    }

    @Test
    public void knowsLinksFromHuggingFace() {
        String file = "https://huggingface.co/some/repo/resolve/main/split files/a b.safetensors".replace(" ", "%20");
        file("https://huggingface.co/some/repo/blob/main/split%20files/a%20b.safetensors", file, "a_b");
        file("https://huggingface.co/some/repo/resolve/main/split%20files/a%20b.safetensors?download=true", file, "a_b");
        file("https://hf.co/some/repo/blob/main/x.Q8_0.gguf", "https://huggingface.co/some/repo/resolve/main/x.Q8_0.gguf", "x.Q8_0");
        assertEquals("https://huggingface.co/some/repo/tree/main", Source.read("https://huggingface.co/some/repo").url);
        for (String page : new String[]{"https://huggingface.co/some/repo", "https://huggingface.co/some/repo/tree/main", "https://huggingface.co/some/repo/blob/main/README.md"}) assertEquals(page, Source.Kind.REPO, Source.read(page).kind);
        assertEquals(Source.Kind.PICKLE, Source.read("https://huggingface.co/some/repo/blob/main/old.ckpt").kind);
    }

    @Test
    public void knowsOtherLinks() {
        file("http://192.168.0.5/files/My%20LoRA%20(v2).safetensors", "http://192.168.0.5/files/My%20LoRA%20(v2).safetensors", "My_LoRA_-v2-");
        assertEquals(Source.Kind.PICKLE, Source.read("https://example.org/a.pt?x=1").kind);
        assertEquals(Source.Kind.NOTHING, Source.read("a quiet valley in the evening").kind);
        assertEquals(Source.Kind.NOTHING, Source.read(null).kind);
        assertTrue(Source.model("https://example.org/a.safetensors?x=1"));
        // A link to anything else in a shared text is no download
        assertFalse(Source.model("https://example.org/recipe"));
        assertFalse(Source.model("a quiet valley, 4k"));
    }

    private static JSONObject file(String id, String name, String type, boolean main) {
        return Json.of("id", id, "name", name, "type", type, "primary", main, "sizeKB", 2048.5, "downloadUrl", "https://civitai.red/api/download/models/7" + (main ? "" : "?file=" + id), "metadata", Json.of("fp", "fp16"));
    }

    static JSONObject model() {
        JSONObject first = Json.of("id", 7, "name", "v2.0", "baseModel", "Pony", "createdAt", "2026-05-01T10:00:00Z", "description", "<p>Better</p>", "trainedWords", new JSONArray().put("ink lines").put("paper"),
                "files", new JSONArray().put(file("1", "text.safetensors", "Text Encoder", false)).put(file("2", "small.gguf", "Pruned Model", false)).put(file("3", "ink.safetensors", "Model", true)).put(file("4", "old.ckpt", "Model", false)),
                "images", new JSONArray().put(Json.of("url", "https://image.civitai.com/v.mp4", "type", "video")).put(Json.of("url", "https://image.civitai.com/a.jpeg", "type", "image")));
        JSONObject second = Json.of("id", 6, "name", "v1", "files", new JSONArray().put(file("5", "old.pt", "Model", true)));
        return Json.of("id", 42, "name", "Ink: lines & more", "type", "LORA", "description", "Lines.", "tags", new JSONArray().put("ink").put("style"), "creator", Json.of("username", "somebody"), "modelVersions", new JSONArray().put(first).put(second));
    }

    @Test
    public void readsWhatCivitaiSays() {
        Civitai found = new Civitai(model());
        Civitai.Version version = found.version(null);
        assertEquals("7", version.id);
        assertEquals("6", found.version("6").id);
        assertTrue(found.version("6").files.isEmpty());
        assertEquals("7", found.version("nobody").id);
        assertEquals(2, version.files.size());
        assertEquals("ink.safetensors", version.files.get(0).name);
        assertEquals("https://civitai.com/api/download/models/7", version.files.get(0).url);
        assertEquals("https://civitai.com/api/download/models/7?file=2#.gguf", version.files.get(1).url);
        assertEquals("fp16", version.files.get(0).precision);
        assertEquals(2048 * 1024 + 512, version.files.get(0).size);
        assertEquals("LoRA", found.kind(version.files.get(0)));
        assertEquals("LoRA", found.kind(version.files.get(1)));
        assertEquals("Ink-_lines_-_more_-_v2-0", found.file(version));
        assertEquals("[https://image.civitai.com/a.jpeg]", version.pictures.toString());
        assertEquals(1, version.videos.size());
        assertNull(version.paid);
        JSONObject about = found.about(version, "data:image/jpeg;base64,AA");
        assertEquals("Ink: lines & more - v2.0", about.optString("modelspec.title"));
        assertEquals("ink lines; paper", about.optString("modelspec.trigger_phrase"));
        assertEquals("ink, style", about.optString("modelspec.tags"));
        assertEquals("somebody", about.optString("modelspec.author"));
        assertEquals("Pony", about.optString("modelspec.usage_hint"));
        assertEquals("data:image/jpeg;base64,AA", about.optString("modelspec.thumbnail"));
        assertTrue(about.optString("modelspec.description").contains("https://civitai.com/models/42?modelVersionId=7"));
        assertFalse(found.about(version, null).has("modelspec.thumbnail"));
        JSONObject other = model();
        Json.put(other, "type", "Workflows");
        assertNull(new Civitai(other).kind(null));
    }

    @Test
    public void takesSingleThings() {
        JSONArray list = new JSONArray();
        for (String[] one : new String[][]{{"prompt", "text", ""}, {"model", "model", ""}, {"steps", "integer", "20"}, {"cfgscale", "decimal", "7"}, {"loras", "list", ""}, {"width", "integer", "1024"}, {"height", "integer", "1024"}, {"initimage", "image", ""}}) {
            list.put(Json.of("id", one[0], "name", "The " + one[0], "type", one[1], "default", one[2], "subtype", "Stable-Diffusion"));
        }
        list.put(Json.of("id", "aspectratio", "name", "Aspect Ratio", "type", "dropdown", "default", "1:1", "values", new JSONArray(Arrays.asList("1:1", "4:3", "Custom"))));
        list.put(Json.of("id", "sidelength", "name", "Side Length", "type", "integer", "default", "1024", "toggleable", true));
        Fields fields = new Fields(Json.of("groups", new JSONArray(), "list", list, "models", Json.of("Stable-Diffusion", new JSONArray().put(new JSONArray().put("a.safetensors").put("")), "LoRA", new JSONArray().put(new JSONArray().put("x.safetensors").put("")))));
        Meta meta = Meta.read(Json.of("sui_image_params", Json.of("prompt", "a red cat", "model", "b", "steps", 12, "cfgscale", 3.5, "aspectratio", "4:3", "width", 1152, "height", 896, "loras", new JSONArray().put("x").put("y"), "loraweights", new JSONArray().put("0.5").put("1"),
                "initimage", "…", "swarm_version", "0.9", "something", "new"), "sui_extra_data", Json.of("original_prompt", "a <random:red|blue> cat", "date", "2026-12-30", "prompted_loras", new JSONArray().put("y"))).toString());
        StringBuilder all = new StringBuilder();
        for (Facts.Fact one : Facts.of(fields, meta.params)) all.append(one.id).append(" ").append(one.name).append("=").append(one.value).append("; ");
        assertEquals("prompt The prompt=a red cat; model The model=b; ", all.substring(0, all.indexOf("b; ") + 3));
        for (String part : new String[]{"steps The steps=12; ", "cfgscale The cfgscale=3.5; ", "size null=1152×896 (4:3); ", "loras LoRA=x (0.5), y (1); ", "null The initimage=…; ", "null something=new; "}) assertTrue(part + " in " + all, all.toString().contains(part));
        assertFalse(all.toString(), all.toString().contains("swarm_version"));
        assertEquals("Date", Facts.more(meta.extra).get(0).name);

        Choice choice = new Choice();
        choice.set(fields, "steps", "30");
        choice.set(fields, "prompt", "my own");
        assertNull(choice.take(fields, meta.typed(), "cfgscale"));
        assertEquals("3.5", choice.get(fields, "cfgscale"));
        assertEquals("30", choice.get(fields, "steps"));
        assertEquals("my own", choice.get(fields, "prompt"));
        // The one that's gone is called by its name, and nothing changes
        assertEquals("b", choice.take(fields, meta.typed(), "model"));
        assertEquals("", choice.get(fields, "model"));
        assertNull(choice.take(fields, meta.typed(), "prompt"));
        assertEquals("a <random:red|blue> cat", choice.get(fields, "prompt"));
        // y comes from the prompt, so it isn't added a second time
        assertNull(choice.take(fields, meta.typed(), Facts.LORAS));
        assertEquals(1, choice.loras.size());
        assertEquals(0.5, choice.loras.get(0).weight, 0);
        assertEquals("x, y", String.join(", ", Choice.texts(meta.params, "loras")));
        assertEquals("y", choice.take(fields, meta.params, Facts.LORAS));
        // For this model 4:3 is something else, so it's taken by the pixel
        choice.modelWidth = choice.modelHeight = 512;
        assertNull(choice.take(fields, meta.typed(), Facts.SIZE));
        assertEquals("[1152, 896]", Arrays.toString(choice.size(fields)));
        assertEquals("Custom", choice.get(fields, "aspectratio"));
        choice.modelWidth = choice.modelHeight = 1024;
        assertNull(choice.take(fields, meta.typed(), Facts.SIZE));
        assertEquals("4:3", choice.get(fields, "aspectratio"));
        // A preset gets the size that really comes out, not an old one that isn't used any more
        choice.set(fields, "width", "688");
        choice.set(fields, "height", "1520");
        JSONObject preset = choice.preset(fields, java.util.Collections.singleton(Facts.SIZE));
        assertEquals("1152 896 4:3", preset.optString("width") + " " + preset.optString("height") + " " + preset.optString("aspectratio"));
        assertFalse(preset.has("sidelength"));
        choice.set(fields, "aspectratio", "Custom");
        preset = choice.preset(fields, java.util.Collections.singleton(Facts.SIZE));
        assertEquals("688 1520 Custom", preset.optString("width") + " " + preset.optString("height") + " " + preset.optString("aspectratio"));
        choice.set(fields, "aspectratio", "4:3");
        // A preset's words around the own ones
        assertNull(choice.take(fields, Json.of("prompt", "{value}, oil"), "prompt"));
        assertEquals("a <random:red|blue> cat, oil", choice.get(fields, "prompt"));
        // A phone with 1644 × 3840, both ways
        assertEquals("[672, 1568]", Arrays.toString(choice.screen(fields, 1644, 3840)));
        assertEquals("[1568, 672]", Arrays.toString(choice.screen(fields, 3840, 1644)));
        choice.modelWidth = choice.modelHeight = 512;
        assertEquals("[336, 784]", Arrays.toString(choice.screen(fields, 1644, 3840)));
    }
}
