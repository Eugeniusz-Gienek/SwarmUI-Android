package io.github.eugeniusz_gienek.swarmui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.net.Site;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.net.Trust;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Meta;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

/** The way to a real SwarmUI, through nginx. Only runs where tools/test-server has started one, and TEST_SERVER says where. */
public class RealServerTest {
    private static final String KEY = Site.basic("windy", "demo pass");
    private String folder;
    private Trust home, nobody;

    @Before
    public void find() throws Exception {
        folder = System.getenv("TEST_SERVER");
        assumeNotNull(folder);
        home = new Trust(Trust.read(Files.readAllBytes(Paths.get(folder, "ca.pem"))), Collections.emptyList());
        nobody = new Trust(Collections.emptyList(), Collections.emptyList());
    }

    private static Trouble.Kind trouble(String typed, String key, Trust trust) {
        try {
            Api.connect(Site.read(typed).bases, new Site("", key, null, trust), null);
            return null;
        } catch (Trouble e) {
            return e.kind;
        }
    }

    @Test
    public void findsItsWayIn() throws Exception {
        assertEquals(Trouble.Kind.UNKNOWN_CA, trouble("localhost:8443", KEY, nobody));
        assertEquals(Trouble.Kind.PASSWORD, trouble("localhost:8443", null, home));
        assertEquals(Trouble.Kind.WRONG_PASSWORD, trouble("localhost:8443", Site.basic("windy", "x"), home));
        assertEquals(Trouble.Kind.WRONG_NAME, trouble("https://localhost:8445", null, home));
        assertEquals(Trouble.Kind.PLAIN, trouble("https://localhost:7801", null, home));
        assertEquals(Trouble.Kind.WANTS_TLS, trouble("http://localhost:8443", null, home));
        assertEquals(Trouble.Kind.REFUSED, trouble("http://localhost:7999", null, home));
        assertEquals(Trouble.Kind.NOT_SWARM, trouble("http://localhost:8188", null, home));
        assertEquals(null, trouble("localhost:7801", null, nobody));
        // From http to https on its own
        Api api = Api.connect(Site.read("http://localhost:8080").bases, new Site("", KEY, null, home), null);
        assertEquals("https://localhost:8443", api.site.base);
        // Only this one certificate, whatever its name is
        Trust exactly = new Trust(Collections.emptyList(), Trust.read(Files.readAllBytes(Paths.get(folder, "other.pem"))));
        assertEquals(null, trouble("https://localhost:8445", null, exactly));
    }

    private static Trouble wrong(String typed, Site site) {
        try {
            Api.connect(Site.read(typed).bases, site, null);
            fail(typed);
            return null;
        } catch (Trouble e) {
            return e;
        }
    }

    private String heard() throws Exception {
        java.nio.file.Path log = Paths.get(folder, "nginx", "heard.log");
        String all = "";
        // nginx answers first and writes it down a moment later
        for (int i = 0; i < 15 && all.isEmpty(); i++) {
            Thread.sleep(100);
            // When somebody tries https there, it writes down a request without anything in it
            all = new String(Files.readAllBytes(log), java.nio.charset.StandardCharsets.UTF_8).replace("- - [-] [-]\n", "");
        }
        Files.write(log, new byte[0]);
        return all;
    }

    /** Without encryption a password only goes where somebody has said so. */
    @Test
    public void keepsPasswordsToItself() throws Exception {
        Site site = new Site("", KEY, "a token", home);
        heard();
        // Back from https to http: doesn't go there at all
        Trouble trouble = wrong("https://localhost:8448", site);
        assertEquals(Trouble.Kind.DOWNGRADE, trouble.kind);
        assertEquals("http://localhost:8081", trouble.open);
        assertEquals("", heard());
        // Only a guess: it asks, but without the password
        trouble = wrong("localhost:8081", site);
        assertEquals(Trouble.Kind.PASSWORD, trouble.kind);
        assertEquals("http://localhost:8081", trouble.open);
        assertEquals("POST /API/GetNewSession [-] [-]", heard().trim());
        trouble = wrong("localhost:8082", site);
        assertEquals(Trouble.Kind.LOGIN, trouble.kind);
        assertEquals("http://localhost:8082", trouble.base);
        assertEquals("POST /API/GetNewSession [-] [-]", heard().trim());
        // Fine without encryption, but nobody has said that the password may go, too
        try {
            Api.connect(Collections.singletonList("http://localhost:8081"), site, true, null);
            fail();
        } catch (Trouble e) {
            assertEquals(Trouble.Kind.PASSWORD, e.kind);
            assertEquals("http://localhost:8081", e.open);
        }
        assertEquals("POST /API/GetNewSession [-] [-]", heard().trim());
        Api open = Api.connect(Collections.singletonList("http://localhost:7801"), site, true, null);
        assertTrue(open.site.authorization == null && open.site.token == null);
        // Now it's meant
        Api api = Api.connect(Site.read("http://localhost:8081").bases, site.as(null), null);
        assertEquals("http://localhost:8081", api.site.base);
        assertTrue(heard().contains("[" + KEY + "]"));
        // https with an unknown CA isn't left out only because there's something without encryption next to it
        List<String> both = java.util.Arrays.asList("https://localhost:8443", "http://localhost:7801");
        try {
            Api.connect(both, new Site("", null, null, nobody), null);
            fail();
        } catch (Trouble e) {
            assertEquals(Trouble.Kind.UNKNOWN_CA, e.kind);
            assertEquals("http://localhost:7801", e.open);
        }
        assertEquals("http://localhost:7801", Api.connect(java.util.Arrays.asList("https://localhost:7801", "http://localhost:7801"), site, null).site.base);
    }

    /** Waits for what a generation says. */
    private static final class Ear implements Generator.Listener {
        final List<Generator.Item> done = Collections.synchronizedList(new ArrayList<>());
        final List<Trouble> troubles = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch end = new CountDownLatch(1);
        volatile int previews, added;

        @Override
        public void added(Generator.Item item) {
            added++;
        }

        @Override
        public void changed(Generator.Item item) {
            if (item.preview != null) previews++;
            if (item.done() && !done.contains(item)) done.add(item);
        }

        @Override
        public void removed(Generator.Item item) {
        }

        @Override
        public void status(int waiting, int live, int loading, JSONObject backend, List<String> features) {
        }

        @Override
        public void trouble(Trouble trouble) {
            troubles.add(trouble);
        }

        @Override
        public void idle() {
            end.countDown();
        }

        void end(int seconds) throws InterruptedException {
            assertTrue("Still busy, " + done.size() + " done, " + troubles, end.await(seconds, TimeUnit.SECONDS));
        }
    }

    private static Choice choice(Fields fields, String prompt, String images) {
        Choice choice = new Choice();
        choice.modelWidth = choice.modelHeight = 1024;
        choice.set(fields, "model", "demo/meadow-xl");
        choice.set(fields, "prompt", prompt);
        choice.set(fields, "steps", "8");
        choice.set(fields, "aspectratio", "16:9");
        choice.set(fields, "images", images);
        return choice;
    }

    @Test
    public void generates() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        JSONObject list = api.call("ListT2IParams");
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(packed)) {
            out.write(list.toString().getBytes("UTF-8"));
        }
        System.out.println("SAYS params " + java.util.Base64.getEncoder().encodeToString(packed.toByteArray()));
        Fields fields = new Fields(list);
        // A newer SwarmUI may have fields that nobody has translated yet. They work anyway, but it's good to know
        try (java.io.InputStream in = Files.newInputStream(Paths.get(Files.exists(Paths.get("src")) ? "src" : "app/src", "main", "res", "raw-pl", "fields.txt"))) {
            fields.say(io.github.eugeniusz_gienek.swarmui.swarm.Words.read(in));
        }
        assertEquals("Kroki", fields.get("steps").name);
        List<String> left = new java.util.ArrayList<>();
        for (io.github.eugeniusz_gienek.swarmui.swarm.Param param : fields.all) if (param.visible && param.name.equals(param.english)) left.add(param.english);
        System.out.println("SAYS not translated " + left);
        assertTrue(left.toString(), left.size() < fields.all.size() / 3);
        fields.say(io.github.eugeniusz_gienek.swarmui.swarm.Words.NONE);
        JSONObject status = api.call("GetCurrentStatus");
        Set<String> can = fields.features(Json.texts(status, "supported_features"), fields.kindOf("Stable-Diffusion", "demo/meadow-xl"));
        System.out.println("SAYS features " + can);
        assertTrue(can.contains("sdxl"));
        assertEquals("[demo/meadow-xl, demo/dusk-flux]".length(), fields.modelsOf("Stable-Diffusion").toString().length());
        System.out.println("SAYS me " + api.call("GetMyUserData"));
        System.out.println("SAYS model " + api.call("DescribeModel", "modelName", "demo/meadow-xl", "subtype", "Stable-Diffusion").getJSONObject("model").toString().replaceAll("base64,[^\"]+", "…"));
        System.out.println("SAYS backends " + api.call("ListBackends", "nonreal", false, "full_data", true));
        System.out.println("SAYS info " + api.call("GetServerResourceInfo"));

        Ear ear = new Ear();
        Generator generator = new Generator(api, ear);
        generator.generate(choice(fields, "a meadow in the evening, 50% fog", "2").request(fields, can));
        ear.end(90);
        assertEquals(ear.troubles.toString(), 0, ear.troubles.size());
        assertEquals(2, ear.done.size());
        assertTrue("previews", ear.previews > 5);
        Generator.Item item = ear.done.get(0);
        System.out.println("SAYS picture " + item.src + " " + item.metadata);
        Meta meta = Meta.read(item.metadata);
        assertEquals("a meadow in the evening, 50% fog", meta.prompt());
        assertEquals(1344, meta.params.getInt("width"));
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        Http.Answer answer = Http.get(api.site, api.address(item.src), null, file, null);
        assertEquals(200, answer.status);
        assertTrue(file.size() > 10_000);
        assertEquals(200, Http.get(api.site, api.address(item.src) + "?preview=true", null).status);

        JSONObject history = api.call("ListImages", "path", "", "depth", 10, "sortBy", "Date");
        System.out.println("SAYS history " + history.toString().substring(0, Math.min(600, history.toString().length())));
        String path = api.path(item.src);
        boolean found = false;
        for (JSONObject one : Json.objects(history.getJSONArray("files"))) found |= path.equals(Json.text(one, "src"));
        assertTrue(path + " in the history", found);

        // Twice from what's there already
        choice(fields, "x", "1");
        ear = new Ear();
        generator = new Generator(api, ear);
        JSONObject again = choice(fields, "from another one", "1").request(fields, can);
        Json.put(again, "initimage", path);
        Json.put(again, "initimagecreativity", "0.4");
        generator.generate(again);
        ear.end(60);
        assertEquals(ear.troubles.toString(), 1, ear.done.size());

        assertTrue(api.call("ToggleImageStarred", "path", path).getBoolean("new_state"));
        api.call("DeleteImage", "path", api.path(ear.done.get(0).src));
        api.call("AddNewPreset", Json.of("title", "Evening", "description", "Warm", "param_map", Json.of("steps", "12")), Http.READ, null);
        assertEquals("Evening", Json.objects(api.call("GetMyUserData").getJSONArray("presets")).get(0).getString("title"));
        api.call("DeletePreset", "preset", "Evening");
        System.out.println("SAYS wildcard " + api.call("DescribeModel", "modelName", "weather", "subtype", "Wildcards"));
        System.out.println("SAYS log " + api.call("ListRecentLogMessages", Json.of("types", new org.json.JSONArray("[\"Info\"]"), "last_sequence_ids", new JSONObject()), Http.READ, null).toString().substring(0, 700));
    }

    private static JSONObject lora(Api api) throws Trouble {
        return api.call("DescribeModel", "modelName", "styles/ink-lines", "subtype", "LoRA").optJSONObject("model");
    }

    /** What the app's own page for it sends. */
    @Test
    public void editsModels() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        JSONObject before = lora(api);
        System.out.println("SAYS lora " + before.toString().replaceAll("base64,[^\"]+", "…"));
        String picture = "data:image/png;base64," + "iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAAEUlEQVR4nGNocFDAihiGlgQA+gM4Acru2/oAAAAASUVORK5CYII=";
        api.call("EditModelMetadata", Json.of("model", before.getString("name"), "subtype", "LoRA", "title", "Ink", "author", "Me", "type", before.getString("architecture"), "description", "Thin\nlines", "standard_width", 1024,
                "standard_height", 768, "usage_hint", "With paper", "date", "2026", "license", "CC0", "trigger_phrase", "ink lines; black and white", "prediction_type", "", "tags", "ink, paper", "preview_image", picture,
                "is_negative_embedding", false, "lora_default_weight", "0.7", "lora_default_confinement", "0"), Http.READ, null);
        JSONObject after = lora(api);
        for (String[] one : new String[][]{{"title", "Ink"}, {"author", "Me"}, {"usage_hint", "With paper"}, {"date", "2026"}, {"license", "CC0"}, {"trigger_phrase", "ink lines; black and white"}, {"lora_default_weight", "0.7"},
                {"architecture", before.getString("architecture")}, {"class", before.getString("class")}, {"description", "Thin\nlines"}}) assertEquals(one[0], one[1], after.getString(one[0]));
        assertEquals("[ink, paper]", Json.texts(after, "tags").toString());
        assertEquals(768, after.getInt("standard_height"));
        assertTrue(after.getString("preview_image").startsWith("data:") || !after.getString("preview_image").contains("placeholder"));
        api.call("EditModelMetadata", Json.of("model", before.getString("name"), "subtype", "LoRA", "title", "Ink lines", "author", "", "type", before.getString("architecture"), "description", "", "standard_width", 1024,
                "standard_height", 1024, "usage_hint", "", "date", "", "license", "", "trigger_phrase", "ink lines; black and white", "prediction_type", "", "tags", "", "preview_image", "clear", "is_negative_embedding", false,
                "lora_default_weight", "", "lora_default_confinement", ""), Http.READ, null);
        assertEquals("Ink lines", lora(api).getString("title"));
    }

    private static Fields until(Api api, String lora, boolean there) throws Exception {
        // SwarmUI doesn't look again within ten seconds, that's why the app waits, too
        for (int i = 0; ; i++) {
            Fields now = new Fields(api.call("TriggerRefresh", Json.of("strong", true), 60_000, null));
            if (now.has("LoRA", lora) == there || i == 15) return now;
            Thread.sleep(1000);
        }
    }

    /** Somebody copies a file into the server's folder, and later it's deleted there. */
    @Test
    public void findsNewFiles() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        assertTrue(api.may("control_model_refresh"));
        java.nio.file.Path loras = Paths.get(folder, "SwarmUI", "Models", "Lora"), copy = loras.resolve("just-copied.safetensors");
        api.call("SelectModel", Json.of("model", "demo/meadow-xl"), 60_000, null);
        Fields before = new Fields(api.call("ListT2IParams"));
        assertEquals(before.mark, new Fields(api.call("ListT2IParams")).mark);
        Files.copy(loras.resolve("watercolor.safetensors"), copy);
        try {
            // Without being asked to look, it doesn't know
            assertFalse(new Fields(api.call("TriggerRefresh", "strong", false)).has("LoRA", "just-copied"));
            Fields after = until(api, "just-copied", true);
            assertEquals("{LoRA=[just-copied]}", new io.github.eugeniusz_gienek.swarmui.swarm.Changes(before, after).added.toString());
        } finally {
            Files.delete(copy);
        }
        Fields last = until(api, "just-copied", false);
        // Looking makes SwarmUI forget what's loaded, in its lists. The app asks the backends then
        System.out.println("SAYS loaded " + api.call("ListLoadedModels").getJSONArray("models").length() + " " + api.loaded());
        assertTrue(api.loaded().toString(), api.loaded().contains("demo/meadow-xl"));
        assertFalse(new io.github.eugeniusz_gienek.swarmui.swarm.Changes(before, last).any());
    }

    private static boolean download(Api api, String url, String name, JSONObject about, int messages) throws Trouble {
        try (Api.Line line = api.line("DoModelDownloadWS", Json.of("url", url, "type", "LoRA", "name", name, "metadata", about == null ? null : about.toString()))) {
            for (JSONObject o; (o = line.next()) != null; ) {
                if (o.has("error")) throw new Trouble(Trouble.Kind.SWARM, Json.text(o, "error"));
                if (o.has("success")) return true;
                assertTrue(o.toString(), o.has("current_percent"));
                if (--messages == 0) return false;
            }
        }
        return false;
    }

    /** Generates a picture with this LoRA. Gives back what went wrong, or null. */
    private String with(Api api, String lora) throws Exception {
        Fields fields = new Fields(api.call("ListT2IParams"));
        Set<String> can = fields.features(Json.texts(api.call("GetCurrentStatus"), "supported_features"), fields.kindOf("Stable-Diffusion", "demo/meadow-xl"));
        Choice choice = choice(fields, "a meadow", "1");
        choice.loras.add(new io.github.eugeniusz_gienek.swarmui.swarm.Lora(lora, 1, 0));
        Ear ear = new Ear();
        new Generator(api, ear).generate(choice.request(fields, can));
        ear.end(60);
        if (!ear.troubles.isEmpty()) return ear.troubles.get(0).getMessage();
        assertEquals(1, ear.done.size());
        api.call("DeleteImage", "path", api.path(ear.done.get(0).src));
        return null;
    }

    /** The server gets models from a link, writes down what's known about them, and doesn't need the phone for it. */
    @Test
    public void downloadsModels() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        JSONObject about = Json.of("modelspec.title", "From a link", "modelspec.trigger_phrase", "a new one", "modelspec.author", "Somebody");
        String here = "http://127.0.0.1:8083/";
        try {
            assertTrue(download(api, here + "new-lora.safetensors", "got/new-lora", about, 1_000_000));
            // It's in the lists without looking for new files
            assertTrue(new Fields(api.call("TriggerRefresh", "strong", false)).has("LoRA", "got/new-lora"));
            // But ComfyUI doesn't know it before a full refresh. That's why the app does one
            String refused = String.valueOf(with(api, "got/new-lora"));
            System.out.println("SAYS before the refresh: " + refused);
            assertTrue(refused, refused.contains("but the backend does not have that LoRA"));
            Thread.sleep(10_500);
            api.call("TriggerRefresh", Json.of("strong", true), 60_000, null);
            assertEquals(null, with(api, "got/new-lora"));
            JSONObject model = api.call("DescribeModel", "modelName", "got/new-lora", "subtype", "LoRA").getJSONObject("model");
            assertEquals("From a link", model.getString("title"));
            assertEquals("a new one", model.getString("trigger_phrase"));
            try {
                download(api, here + "new-lora.safetensors", "got/new-lora", null, 1_000_000);
                assertTrue("twice the same", false);
            } catch (Trouble e) {
                assertTrue(e.getMessage(), e.getMessage().contains("already exists"));
            }
            try {
                download(api, here + "locked/x.safetensors", "got/locked", null, 1_000_000);
                assertTrue("locked", false);
            } catch (Trouble e) {
                System.out.println("SAYS locked: " + e.getMessage());
                assertTrue(e.getMessage(), e.getMessage().contains("403"));
            }
            // The phone goes away in the middle
            assertFalse(download(api, here + "slow/new-lora.safetensors", "got/alone", null, 1));
            boolean there = false;
            for (int i = 0; i < 40 && !there; i++) {
                Thread.sleep(1000);
                there = new Fields(api.call("TriggerRefresh", "strong", false)).has("LoRA", "got/alone");
                if (i == 0) assertFalse("it was too quick to say something", there);
            }
            assertTrue("the server goes on alone", there);
        } finally {
            for (String name : new String[]{"got/new-lora", "got/alone"}) {
                try {
                    api.call("DeleteModel", "modelName", name, "subtype", "LoRA");
                } catch (Trouble e) {
                    System.out.println("SAYS " + name + ": " + e.getMessage());
                }
            }
        }
    }

    @Test
    public void keepsKeysAndCountsTokens() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        assertEquals("not set", api.call("GetAPIKeyStatus", "keyType", "civitai_api").getString("status"));
        api.call("SetAPIKey", "keyType", "civitai_api", "key", "only-for-tests");
        assertTrue(api.call("GetAPIKeyStatus", "keyType", "civitai_api").getString("status").startsWith("last updated 20"));
        api.call("SetAPIKey", "keyType", "civitai_api", "key", "none");
        assertEquals("not set", api.call("GetAPIKeyStatus", "keyType", "civitai_api").getString("status"));
        assertTrue(api.may("use_tokenizer"));
        List<JSONObject> tokens = Json.objects(api.call("TokenizeInDetail", "text", "a quiet valley, (unbelievably:1.3) <segment:face> soft", "skipPromptSyntax", true).getJSONArray("tokens"));
        System.out.println("SAYS tokens " + tokens);
        assertEquals("quiet</w>", tokens.get(1).getString("text"));
        assertEquals(1.3, tokens.get(tokens.size() - 1).getDouble("weight"), 0.001);
        assertEquals(tokens.size(), api.call("CountTokens", "text", "a quiet valley, (unbelievably:1.3) <segment:face> soft", "skipPromptSyntax", true).getInt("count"));
    }

    /** The background goes, and nothing is painted anew. */
    @Test
    public void removesBackgrounds() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        Fields fields = new Fields(api.call("ListT2IParams"));
        Set<String> can = fields.features(Json.texts(api.call("GetCurrentStatus"), "supported_features"), fields.kindOf("Stable-Diffusion", "demo/meadow-xl"));
        Ear ear = new Ear();
        Generator generator = new Generator(api, ear);
        generator.generate(choice(fields, "a meadow", "1").request(fields, can));
        ear.end(60);
        assertEquals(ear.troubles.toString(), 1, ear.done.size());
        String path = api.path(ear.done.get(0).src);
        ear = new Ear();
        generator = new Generator(api, ear);
        Choice what = new Choice();
        what.set(fields, "model", "demo/meadow-xl");
        JSONObject request = what.request(fields, can);
        for (Object[] one : new Object[][]{{"initimage", path}, {"initimagecreativity", 0}, {"images", 1}, {"aspectratio", "Custom"}, {"width", 1344}, {"height", 768}, {"removebackground", true}, {"imageformat", "PNG"}}) Json.put(request, (String) one[0], one[1]);
        generator.generate(request);
        ear.end(60);
        assertEquals(ear.troubles.toString(), 1, ear.done.size());
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        assertEquals(200, Http.get(api.site, api.address(ear.done.get(0).src), null, file, null).status);
        byte[] png = file.toByteArray();
        assertEquals("PNG with a fourth channel for what's transparent", 6, png[25]);
        for (String gone : new String[]{path, api.path(ear.done.get(0).src)}) api.call("DeleteImage", "path", gone);
    }

    /** Not a test: CivitAI is somebody else's, and it can be away or say no. But if it answers, it has to be understood. */
    @Test
    public void asksCivitai() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        try {
            JSONObject answer = api.call("ForwardMetadataRequest", Json.of("url", "https://civitai.com/api/v1/models/4384"), 60_000, null).optJSONObject("response");
            if (answer == null || answer.has("error")) {
                System.out.println("SAYS civitai: " + answer);
                return;
            }
            io.github.eugeniusz_gienek.swarmui.swarm.Civitai found = new io.github.eugeniusz_gienek.swarmui.swarm.Civitai(answer);
            io.github.eugeniusz_gienek.swarmui.swarm.Civitai.Version version = found.version(null);
            System.out.println("SAYS civitai: " + found.name + " by " + found.creator + ", " + found.type + ", " + found.versions.size() + " versions, " + version.name + ", " + version.base + ", " + version.files.size() + " files, " + version.files.get(0).url
                    + ", " + version.files.get(0).size + ", " + version.pictures.size() + " pictures, " + found.file(version));
            assertEquals("Stable-Diffusion", found.kind(version.files.get(0)));
            JSONObject picture = api.call("ForwardImageRequest", Json.of("url", version.pictures.get(0)), 60_000, null);
            System.out.println("SAYS civitai picture: " + picture.optString("image").length() + " " + picture.optString("image").substring(0, 30));
        } catch (Trouble e) {
            System.out.println("SAYS civitai: " + e.getMessage());
        }
    }

    /** The server has a word in it, too, whether pictures are kept. */
    @Test
    public void knowsIfPicturesAreKept() throws Exception {
        Api api = Api.connect(Collections.singletonList("http://localhost:7801"), new Site("", null, null, nobody), null);
        assertEquals(true, api.saves());
        try {
            api.call("ChangeUserSettings", Json.of("settings", Json.of("savefiles", false)), Http.READ, null);
            assertEquals(false, api.saves());
        } finally {
            api.call("ChangeUserSettings", Json.of("settings", Json.of("savefiles", true)), Http.READ, null);
        }
        assertEquals(true, api.saves());
    }

    @Test
    public void withoutWebsockets() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8444"), new Site("", null, null, home), null);
        Fields fields = new Fields(api.call("ListT2IParams"));
        Ear ear = new Ear();
        Generator generator = new Generator(api, ear);
        generator.generate(choice(fields, "no websockets", "1").request(fields, Collections.singleton("comfyui")));
        ear.end(90);
        assertTrue(generator.blind);
        assertEquals(1, ear.troubles.size());
        assertEquals(Trouble.Kind.NO_SOCKET, ear.troubles.get(0).kind);
        assertEquals(1, ear.done.size());
        assertNotNull(ear.done.get(0).src);
    }

    @Test
    public void inAFolder() throws Exception {
        assertEquals(Trouble.Kind.NOT_SWARM, trouble("https://localhost:8447", null, home));
        Api api = Api.connect(Site.read("localhost:8447/swarm/").bases, new Site("", null, null, home), null);
        assertEquals("https://localhost:8447/swarm", api.site.base);
        Fields fields = new Fields(api.call("ListT2IParams"));
        Ear ear = new Ear();
        Generator generator = new Generator(api, ear);
        generator.generate(choice(fields, "in a folder", "1").request(fields, Collections.singleton("comfyui")));
        ear.end(60);
        assertEquals(ear.troubles.toString(), 1, ear.done.size());
        assertFalse(generator.blind);
        assertTrue(Http.get(api.site, api.address(ear.done.get(0).src), null).body.length > 1000);
    }

    @Test
    public void accounts() throws Exception {
        assertEquals(Trouble.Kind.LOGIN, trouble("https://localhost:8446", null, home));
        Site site = new Site("https://localhost:8446", null, null, home);
        try {
            Api.login(site, "Tester", "not this one");
            fail();
        } catch (Trouble e) {
            assertEquals("invalid_login", e.id);
        }
        String token = Api.login(site, "Tester", "open sesame");
        Api api = Api.connect(Collections.singletonList(site.base), site.as(token), null);
        assertEquals("tester", api.user);
        assertFalse(api.may("edit_server_settings"));
        Fields fields = new Fields(api.call("ListT2IParams"));
        Ear ear = new Ear();
        new Generator(api, ear).generate(choice(fields, "with an account", "1").request(fields, Collections.singleton("comfyui")));
        ear.end(60);
        assertEquals(ear.troubles.toString(), 1, ear.done.size());
        // Pictures need the login as well
        assertTrue(Http.get(api.site, api.address(ear.done.get(0).src), null).body.length > 1000);
        try {
            api.call("ListBackends");
            fail();
        } catch (Trouble e) {
            System.out.println("SAYS not allowed: " + e.kind + " " + e.id + " " + e.getMessage());
            assertEquals(Trouble.Kind.FORBIDDEN, e.kind);
        }
    }

    @Test
    public void interrupts() throws Exception {
        Api api = Api.connect(Collections.singletonList("https://localhost:8443"), new Site("", KEY, null, home), null);
        Fields fields = new Fields(api.call("ListT2IParams"));
        Ear ear = new Ear();
        Generator generator = new Generator(api, ear);
        Choice choice = choice(fields, "too long", "3");
        choice.set(fields, "steps", "200");
        generator.generate(choice.request(fields, Collections.singleton("comfyui")));
        for (int i = 0; i < 200 && ear.previews < 3; i++) Thread.sleep(100);
        assertTrue(ear.previews >= 3);
        generator.interrupt();
        ear.end(40);
        assertEquals(0, ear.done.size());
        assertEquals(ear.troubles.toString(), 0, ear.troubles.size());
    }

    @Test
    public void saysWhatIsWrong() throws Exception {
        Api api = Api.connect(Collections.singletonList("http://localhost:7801"), new Site("", null, null, nobody), null);
        Ear ear = new Ear();
        new Generator(api, ear).generate(Json.of("images", 1, "prompt", "x", "model", "not there"));
        ear.end(30);
        assertEquals(1, ear.troubles.size());
        assertEquals(Trouble.Kind.SWARM, ear.troubles.get(0).kind);
        System.out.println("SAYS wrong model: " + ear.troubles.get(0).getMessage());
        try {
            api.call("DescribeModel", "modelName", "not there");
            fail();
        } catch (Trouble e) {
            assertEquals("Model not found.", e.getMessage());
        }
        assertFalse(api.permissions.isEmpty());
        System.out.println("SAYS permissions " + api.permissions);
    }
}
