package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ChoiceTest {
    @Test
    public void knowsWhatFits() {
        assertTrue(Fields.fits("stable-diffusion-xl-v1-base/lora", "stable-diffusion-xl-v1", "stable-diffusion-xl-v1"));
        assertFalse(Fields.fits("Flux.1-dev/lora", "flux-1", "stable-diffusion-xl-v1"));
        // Relatives, as SwarmUI knows them
        assertTrue(Fields.fits("Flux.1-dev/lora", "flux-1", "chroma"));
        assertTrue(Fields.fits("Flux.1-dev/vae", "flux-1", "hidream-i1"));
        assertFalse(Fields.fits("Flux.1-dev/vae", "flux-1", "chroma"));
        // Nobody knows, so nobody complains
        assertTrue(Fields.fits("", "", "flux-1"));
        assertTrue(Fields.fits("Flux.1-dev/lora", "flux-1", ""));
    }

    private Fields fields;
    private Choice choice;
    private Set<String> can;

    private static JSONObject param(String id, String type, String def, Object... more) {
        JSONObject o = Json.of("id", id, "name", id.toUpperCase(), "type", type, "default", def, "visible", true);
        for (int i = 0; i < more.length; i += 2) Json.put(o, (String) more[i], more[i + 1]);
        return o;
    }

    @Before
    public void make() throws Exception {
        JSONArray groups = new JSONArray(Arrays.asList(
                Json.of("id", "core", "name", "Core", "priority", -50, "open", true),
                Json.of("id", "init", "name", "Init", "priority", -5, "toggles", true),
                Json.of("id", "refine", "name", "Refine", "priority", -3, "toggles", true),
                Json.of("id", "overrides", "name", "Overrides", "priority", 50, "advanced", true, "parent", "refine"),
                Json.of("id", "video", "name", "Video", "priority", 0, "toggles", true),
                Json.of("id", "starred", "name", "Starred", "priority", -100)));
        JSONArray list = new JSONArray(Arrays.asList(
                param("prompt", "text", "", "visible", false, "view_type", "prompt"), param("negativeprompt", "text", "", "visible", false),
                param("model", "model", "", "visible", false, "subtype", "Stable-Diffusion"),
                param("images", "integer", "1", "group", "core", "min", 1, "max", 10000),
                param("seed", "integer", "-1", "group", "core", "min", -1, "max", 9.223372036854776E18, "view_type", "seed", "priority", -30),
                param("cfgscale", "decimal", "7", "group", "core", "min", 0, "max", 100, "step", 0.5, "view_type", "slider", "view_max", 20, "priority", -18),
                param("aspectratio", "dropdown", "1:1", "values", new JSONArray(Arrays.asList("1:1", "16:9", "Custom")), "value_names", new JSONArray(Arrays.asList("Square", "Wide", ""))),
                param("width", "integer", "512", "min", 64, "max", 16384), param("height", "integer", "512", "min", 64, "max", 16384),
                param("sidelength", "integer", "1024", "toggleable", true, "min", 64, "max", 16384),
                param("fluxguidancescale", "decimal", "3.5", "toggleable", true, "feature_flag", "flux-dev", "max", 100),
                param("initimage", "image", null, "group", "init"), param("initimagecreativity", "decimal", "0.6", "group", "init", "max", 1),
                param("maskimage", "image", null, "group", "init"), param("maskblur", "integer", "4", "group", "init", "depend_non_default", "maskimage", "max", 64),
                param("refinersteps", "integer", "40", "group", "overrides", "toggleable", true, "advanced", true, "max", 200),
                param("refinercfgscale", "decimal", "7", "group", "overrides", "toggleable", true, "advanced", true, "max", 100),
                param("videomodel", "model", "", "group", "video", "subtype", "Stable-Diffusion"), param("videocfg", "decimal", "7", "group", "video", "toggleable", true, "max", 500),
                param("vae", "model", "None", "toggleable", true, "advanced", true, "subtype", "VAE"), param("automaticvae", "boolean", "false", "visible", false),
                param("loras", "list", "", "visible", false, "values", new JSONArray(Arrays.asList("ink", "styles/water"))), param("loraweights", "list", "", "visible", false),
                param("lorasectionconfinement", "list", "", "visible", false),
                param("personalnote", "text", "", "advanced", true), param("donotsave", "boolean", "false", "advanced", true)));
        JSONObject all = Json.of("groups", groups, "list", list,
                "model_compat_classes", Json.of("sdxl", Json.of("id", "stable-diffusion-xl-v1", "short_code", "SDXL"), "flux", Json.of("id", "flux-1", "short_code", "Flux")),
                "model_classes", Json.of("a", Json.of("id", "stable-diffusion-xl-v1-base", "name", "SDXL", "compat_class", "stable-diffusion-xl-v1", "standard_width", 1024, "standard_height", 1024),
                        "b", Json.of("id", "Flux.1-dev", "name", "Flux Dev", "compat_class", "flux-1", "standard_width", 1024, "standard_height", 1024)),
                "models", Json.of("Stable-Diffusion", new JSONArray("[[\"x/meadow.safetensors\",\"stable-diffusion-xl-v1-base\"],[\"dusk.safetensors\",\"Flux.1-dev\"],[\"odd.gguf\",null]]"), "VAE", new JSONArray("[[\"v.safetensors\",\"\"]]")),
                "param_edits", Json.of("groups", new JSONObject(), "params", Json.of("maskblur", Json.of("group", "starred", "default", "6"))));
        fields = new Fields(all);
        choice = new Choice();
        choice.modelWidth = choice.modelHeight = 1024;
        can = new HashSet<>(Arrays.asList("comfyui", "refiners"));
    }

    private JSONObject request() throws Exception {
        return choice.request(fields, can);
    }

    @Test
    public void order() throws Exception {
        assertNull(fields.sections.get(0).group);
        assertEquals("starred", fields.sections.get(1).group.id);
        assertEquals("core", fields.sections.get(2).group.id);
        assertEquals("seed", fields.sections.get(2).params.get(0).id);
        Fields.Section refine = fields.sections.get(4);
        assertEquals("refine", refine.group.id);
        assertEquals("overrides", refine.inside.get(0).group.id);
        assertEquals("video", fields.sections.get(5).group.id);
        assertEquals(6, fields.sections.size());
    }

    @Test
    public void defaultsAreSentButNotTheHiddenOnes() throws Exception {
        JSONObject o = request();
        assertEquals("7", o.getString("cfgscale"));
        assertEquals("-1", o.getString("seed"));
        assertTrue(o.getBoolean("automaticvae"));
        for (String id : new String[]{"prompt", "model", "vae", "initimagecreativity", "maskblur", "refinersteps", "sidelength", "fluxguidancescale", "loras"}) assertFalse(id, o.has(id));
    }

    @Test
    public void groupsAndSwitches() throws Exception {
        Param steps = fields.get("refinersteps");
        choice.set(steps, "12");
        assertFalse(request().has("refinersteps"));
        choice.touch(steps);
        // The group around the group as well
        assertTrue(choice.on(fields.groups.get("refine")));
        assertEquals("12", request().getString("refinersteps"));
        choice.turn(fields.groups.get("refine"), false);
        assertFalse(request().has("refinersteps"));
        assertFalse(choice.altered(steps));
    }

    @Test
    public void onlyWhatTheModelCanDo() throws Exception {
        Param flux = fields.get("fluxguidancescale");
        choice.touch(flux);
        assertFalse(request().has("fluxguidancescale"));
        can = fields.features(can, fields.kindOf("Stable-Diffusion", "dusk"));
        assertTrue(can.contains("flux-dev"));
        assertFalse(can.contains("sdxl"));
        assertEquals("3.5", request().getString("fluxguidancescale"));
        assertTrue(fields.features(can, fields.kindOf("Stable-Diffusion", "x/meadow.safetensors")).contains("sdxl"));
        assertFalse(fields.features(can, null).contains("flux-dev"));
    }

    @Test
    public void sizes() throws Exception {
        assertArrayEquals(new int[]{1024, 1024}, choice.size(fields));
        choice.set(fields, "aspectratio", "16:9");
        assertArrayEquals(new int[]{1344, 768}, choice.size(fields));
        choice.set(fields, "sidelength", "512");
        choice.turn(fields.get("sidelength"), true);
        assertArrayEquals(new int[]{672, 384}, choice.size(fields));
        assertEquals("512", request().getString("sidelength"));
        choice.set(fields, "aspectratio", "Custom");
        choice.set(fields, "width", "900");
        assertArrayEquals(new int[]{900, 512}, choice.size(fields));
        JSONObject o = request();
        assertFalse(o.has("sidelength"));
        assertEquals("900", o.getString("width"));
    }

    @Test
    public void whatIsShown() throws Exception {
        assertTrue(choice.shown(fields, fields.get("cfgscale"), can, false, ""));
        assertFalse(choice.shown(fields, fields.get("prompt"), can, true, ""));
        assertFalse(choice.shown(fields, fields.get("width"), can, true, ""));
        assertFalse(choice.shown(fields, fields.get("maskblur"), can, true, ""));
        assertFalse(choice.shown(fields, fields.get("personalnote"), can, false, ""));
        assertTrue(choice.shown(fields, fields.get("personalnote"), can, true, ""));
        assertTrue(choice.shown(fields, fields.get("personalnote"), can, false, "note"));
        choice.set(fields, "personalnote", "x");
        assertTrue(choice.shown(fields, fields.get("personalnote"), can, false, ""));
        choice.set(fields.get("maskimage"), new Media(null, "raw/a.png", "image/png", "a.png", 5, 5));
        assertTrue(choice.shown(fields, fields.get("maskblur"), can, false, ""));
    }

    @Test
    public void editsFromTheBrowser() throws Exception {
        assertEquals("6", fields.get("maskblur").def);
        assertEquals("starred", fields.get("maskblur").group.id);
        assertEquals("init", fields.get("maskblur").home.id);
    }

    @Test
    public void lorasAndPresets() throws Exception {
        choice.loras.add(new Lora("ink", 0.75, 0));
        choice.presets.add("Mine");
        JSONObject o = request();
        assertEquals("[\"ink\"]", o.getJSONArray("loras").toString());
        assertEquals("[\"0.75\"]", o.getJSONArray("loraweights").toString());
        assertFalse(o.has("lorasectionconfinement"));
        assertEquals("[\"Mine\"]", o.getJSONArray("presets").toString());
        choice.apply(fields, Json.of("prompt", "{value}, painting", "loras", "styles/water", "loraweights", "0.5", "cfgscale", "5", "refinersteps", "9"));
        assertEquals(", painting", choice.get(fields, "prompt"));
        assertEquals(2, choice.loras.size());
        assertEquals("9", request().getString("refinersteps"));
        assertEquals("cat, painting <segment:face>", Choice.fill("{value}, painting", "cat <segment:face>"));
    }

    @Test
    public void reuse() throws Exception {
        choice.set(fields, "model", "dusk");
        choice.set(fields, "cfgscale", "3");
        String text = "{\"sui_image_params\":{\"prompt\":\"a red cat\",\"model\":\"x/meadow.safetensors\",\"seed\":123456789012345678,\"width\":832,\"height\":1216,\"loras\":[\"ink\",\"styles/water\"],"
                + "\"loraweights\":[\"0.5\",\"1\"],\"initimagecreativity\":0.4,\"vae\":\"gone\"},\"sui_extra_data\":{\"original_prompt\":\"a <random:red|blue> cat\",\"prompted_loras\":[\"styles/water\"],\"initimage_filename\":\"raw/1.png\"},\"is_starred\":true}";
        Meta meta = Meta.read(text);
        assertTrue(meta.starred);
        List<String> missing = choice.reuse(fields, meta);
        assertEquals("[VAE: gone]", missing.toString());
        JSONObject o = request();
        assertEquals("a <random:red|blue> cat", o.getString("prompt"));
        assertEquals("x/meadow", o.getString("model"));
        assertEquals("123456789012345678", o.getString("seed"));
        assertEquals("7", o.getString("cfgscale"));
        assertEquals("Custom", o.getString("aspectratio"));
        assertEquals("832", o.getString("width"));
        assertEquals("raw/1.png", o.getString("initimage"));
        assertEquals("0.4", o.getString("initimagecreativity"));
        assertEquals("[\"ink\"]", o.getJSONArray("loras").toString());
    }

    @Test
    public void ideasStayOutOfWhatIsKept() throws Exception {
        choice.set(fields, "prompt", "my secret idea");
        choice.set(fields, "negativeprompt", "ugly secret");
        choice.set(fields, "personalnote", "secret note");
        choice.set(fields, "cfgscale", "3");
        choice.promptImages.add(new Media(null, "raw/secret.png", "", "secret.png", 1, 1));
        choice.set(fields.get("initimage"), new Media(null, "raw/secret.png", "", "secret.png", 1, 1));
        String kept = choice.write(fields, false).toString();
        assertFalse(kept, kept.contains("secret"));
        Choice again = Choice.read(Json.read(kept));
        assertEquals("3", again.get(fields, "cfgscale"));
        assertEquals("", again.get(fields, "prompt"));
        again = Choice.read(Json.read(choice.write(fields, true).toString()));
        assertEquals("my secret idea", again.get(fields, "prompt"));
        assertEquals("raw/secret.png", again.media(fields.get("initimage")).path);
        assertEquals("my secret idea", choice.copy().get(fields, "prompt"));
    }

    @Test
    public void numbers() throws Exception {
        Param cfg = fields.get("cfgscale"), seed = fields.get("seed"), images = fields.get("images");
        assertEquals("7.5", cfg.fit(" 7,5 "));
        assertEquals("100", cfg.fit("900"));
        assertNull(cfg.fit("x"));
        assertEquals("3", images.fit("3.2"));
        assertEquals("1", images.fit("-4"));
        assertEquals("1234567890123456789", seed.fit("1234567890123456789"));
        assertEquals("-1", seed.fit("-5"));
        assertEquals("0.35", Json.plain(0.35));
        assertEquals("0.3", Json.plain(0.1 + 0.2));
        assertEquals("1024", Json.plain(1024.0));
    }

    @Test
    public void reset() throws Exception {
        choice.set(fields, "model", "dusk");
        choice.set(fields, "prompt", "p");
        choice.set(fields, "cfgscale", "3");
        choice.touch(fields.get("refinersteps"));
        choice.loras.add(new Lora("ink", 1, 0));
        choice.reset(fields);
        assertEquals("dusk", choice.get(fields, "model"));
        assertEquals("p", choice.get(fields, "prompt"));
        assertEquals("7", choice.get(fields, "cfgscale"));
        assertFalse(choice.on(fields.groups.get("refine")));
        assertTrue(choice.loras.isEmpty());
    }

    private boolean counts(JSONObject... presets) {
        return choice.negativeCounts(fields, can, Arrays.asList(presets));
    }

    /** With a CFG of 1 nothing looks at the negative prompt, unless something else has a CFG of its own. */
    @Test
    public void negativePromptAtCfg1() {
        assertTrue(counts());
        choice.set(fields, "cfgscale", "1.5");
        assertTrue(counts());
        for (String one : new String[]{"1", "1.0"}) {
            choice.set(fields, "cfgscale", one);
            assertFalse(counts());
        }
        // The refiner uses the same, until it gets its own
        choice.turn(fields.get("refinersteps").home, true);
        choice.touch(fields.get("refinersteps"));
        assertFalse(counts());
        choice.touch(fields.get("refinercfgscale"));
        assertTrue(counts());
        choice.set(fields, "refinercfgscale", "1");
        assertFalse(counts());
        // A video takes what's best for its model
        choice.touch(fields.get("videomodel"));
        assertFalse(counts());
        choice.set(fields, "videomodel", "dusk");
        assertTrue(counts());
        choice.touch(fields.get("videocfg"));
        assertTrue(counts());
        choice.set(fields, "videocfg", "1");
        assertFalse(counts());
        // Presets and the prompt can change it as well
        assertFalse(counts(Json.of("steps", "8")));
        assertTrue(counts(Json.of("cfgscale", "5")));
        assertTrue(counts(Json.of("refinercfgscale", "5")));
        choice.set(fields, "prompt", "a cat <param[cfgscale]:4>");
        assertTrue(counts());
        choice.set(fields, "prompt", "a cat");
        choice.set(fields, "cfgscale", "7");
        assertFalse(counts(Json.of("cfgscale", "1")));
    }
}
