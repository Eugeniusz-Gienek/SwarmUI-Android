package io.github.eugeniusz_gienek.swarmui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.os.SystemClock;
import android.util.Base64;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import io.github.eugeniusz_gienek.swarmui.net.Trust;
import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/** From the first start to the finished picture, with the SwarmUI that runs next to the emulator. Each test goes on where the one before has stopped. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class SwarmTest {
    /** The computer that the emulator runs on. */
    private static final String HOME = "10.0.2.2", IDEA = "a quiet valley in the evening, oil painting";

    private static Swarm swarm() {
        return Swarm.get(Phone.CONTEXT);
    }

    private static String words(int id) {
        return Phone.CONTEXT.getString(id);
    }

    private static byte[] ca() {
        String ca = InstrumentationRegistry.getArguments().getString("ca");
        assertNotNull(ca);
        return Base64.decode(ca, Base64.DEFAULT);
    }

    private static void ready() {
        // If the first test has stumbled, the others still have something to say
        Phone.on(() -> {
            if (!swarm().store.servers().isEmpty()) return;
            Server home = Store.fresh();
            home.name = "Home";
            home.base = "https://" + HOME + ":8443";
            home.lock = Server.BASIC;
            home.user = "windy";
            home.password = "demo pass";
            for (java.security.cert.X509Certificate one : Trust.read(ca())) home.roots.add(one);
            swarm().store.keep(home);
            swarm().connect(home);
        });
        Phone.wait("the server", 40, () -> Phone.get(() -> swarm().state == Swarm.State.READY));
    }

    @Test
    public void a_connects() {
        MainActivity activity = Phone.open();
        Phone.see("Where is your SwarmUI");
        Phone.picture("01-hello");
        Phone.comfortable(activity, "hello");
        // Nobody there
        Phone.type(words(R.string.address), "http://" + HOME + ":7999");
        Phone.tap(words(R.string.connect));
        Phone.see(words(R.string.t_refused));
        // https with a root CA that the phone doesn't know
        Phone.type(words(R.string.address), HOME + ":8443");
        Phone.tap(words(R.string.connect));
        Phone.see(words(R.string.t_unknown_ca), 30);
        Phone.see("Home Root CA");
        Phone.picture("02-unknown-ca");
        Phone.comfortable(activity, "unknown ca");
        // The file picker belongs to Android, so what it would bring comes in here
        Phone.on(() -> ((ConnectPage) activity.current()).addCa(Trust.read(ca())));
        Phone.see(words(R.string.t_password), 30);
        Phone.picture("03-password");
        Phone.type(words(R.string.user), "windy");
        Phone.type(words(R.string.password), "wrong");
        Phone.tap(words(R.string.get_in));
        Phone.see(words(R.string.t_wrong_password), 30);
        Phone.type(words(R.string.user), "windy");
        Phone.type(words(R.string.password), "demo pass");
        Phone.tap(words(R.string.get_in));
        ready();
        Phone.see("Core Parameters", 30);
        Phone.picture("04-create");
        Phone.comfortable(activity, "create");
        assertEquals("https://" + HOME + ":8443", Phone.get(() -> swarm().server.base));
        // Passwords aren't readable where they're kept
        String kept = Phone.get(() -> swarm().store.prefs.getAll().toString());
        assertFalse(kept.contains("demo pass"));
    }

    @Test
    public void b_choosesAModel() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.tapBegins(words(R.string.model) + ":");
        Phone.see("dusk-flux");
        Phone.picture("05-choose-model");
        Phone.comfortable(activity, "models");
        Phone.tap("dusk-flux");
        // Only this kind of model has it
        Phone.see("dusk-flux");
        Phone.wait("Flux's own field", 10, () -> Phone.get(() -> swarm().features.contains("flux-dev")));
        Phone.tapBegins(words(R.string.model) + ":");
        Phone.tap("meadow-xl");
        Phone.wait("the model", 10, () -> Phone.get(() -> swarm().choice.get(swarm().fields, "model").equals("demo/meadow-xl")));
        assertFalse(Phone.get(() -> swarm().features.contains("flux-dev")));
    }

    @Test
    public void c_generates() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.type(words(R.string.prompt), IDEA);
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "25");
            swarm().choice.set(swarm().fields, "images", "3");
            swarm().choice.set(swarm().fields, "seed", "5");
            swarm().choice.set(swarm().fields, "aspectratio", "4:3");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.see("1152×896");
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a preview", 40, () -> Phone.get(() -> swarm().items.stream().anyMatch(item -> item.preview != null && item.overall > 0.5)));
        Phone.picture("06-generating");
        Phone.wait("three pictures", 90, () -> Phone.get(() -> swarm().items.size() == 3 && swarm().items.stream().allMatch(Generator.Item::done)));
        SystemClock.sleep(1200);
        Phone.picture("07-generated");
        assertNull(Phone.get(() -> swarm().problem));
        Phone.wait("rest", 20, () -> Phone.get(() -> !swarm().generating()));
        Phone.tap(words(R.string.finished_picture));
        Phone.see(words(R.string.reuse_short));
        SystemClock.sleep(1000);
        Phone.picture("08-picture");
        Phone.tap(words(R.string.details));
        Phone.see("demo/meadow-xl", 5);
        Phone.picture("09-details");
        // All the ways out: the button, beside it, and pulling it down
        int[] title = Phone.where(words(R.string.details));
        assertTrue("Room above it: " + title[1], title[1] > Ui.dp(activity, 90));
        Phone.tap(words(R.string.close));
        Phone.wait("no details", 5, () -> !Phone.sees("demo/meadow-xl"));
        Phone.tap(words(R.string.details));
        Phone.see("demo/meadow-xl", 5);
        SystemClock.sleep(500);
        Phone.touch(title[0] + 100, title[1] - Ui.dp(activity, 48));
        Phone.wait("no details", 5, () -> !Phone.sees("demo/meadow-xl"));
        Phone.tap(words(R.string.details));
        Phone.see("demo/meadow-xl", 5);
        SystemClock.sleep(500);
        Phone.swipe(title[0] + 100, title[1] + title[3] / 2, title[0] + 100, title[1] + Ui.dp(activity, 260));
        Phone.wait("no details", 5, () -> !Phone.sees("demo/meadow-xl"));
        Phone.tap(words(R.string.more_short));
        Phone.see(words(R.string.upscale));
        Phone.picture("10-more");
        Phone.back();
        Phone.tap(words(R.string.share));
        Phone.see(words(R.string.share_bare));
        Phone.picture("11-share");
        Phone.back();
        Phone.tap(words(R.string.reuse_short));
        Phone.see("Core Parameters");
        assertEquals(IDEA, Phone.get(() -> swarm().choice.get(swarm().fields, "prompt")));
        Phone.comfortable(activity, "after reuse");
    }

    @Test
    public void d_stops() {
        Phone.open();
        ready();
        Phone.see("Core Parameters");
        int before = Phone.get(() -> swarm().items.size());
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "300");
            swarm().choice.set(swarm().fields, "images", "2");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a beginning", 40, () -> Phone.get(() -> swarm().items.stream().anyMatch(item -> item.busy() && item.preview != null)));
        Phone.tap(words(R.string.stop));
        Phone.wait("the end", 40, () -> Phone.get(() -> !swarm().generating()));
        assertEquals(before, (int) Phone.get(() -> swarm().items.size()));
        assertNull(Phone.get(() -> swarm().problem));
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "8");
            swarm().choice.set(swarm().fields, "images", "1");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
    }

    @Test
    public void e_fields() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.tap(words(R.string.advanced));
        Phone.see("Advanced Sampling");
        Phone.tapBegins("Sampling,");
        Phone.tapBegins("Core Parameters,");
        Phone.tapBegins("Core Parameters,");
        Phone.tap("CFG Scale");
        Phone.see("Classifier-Free Guidance");
        Phone.picture("12-explained");
        Phone.back();
        Phone.tap(words(R.string.search));
        Phone.type(words(R.string.search_fields), "sampler");
        Phone.see("Sampler Sigma Min");
        Phone.picture("13-search-fields");
        Phone.comfortable(activity, "fields");
        Phone.tap(words(R.string.close_search));
        Phone.tap(words(R.string.advanced));
    }

    /** Folded up, there's nothing left that could be changed by accident, and it stays like that. */
    @Test
    public void ea_folds() {
        String open = ", " + words(R.string.opened), closed = ", " + words(R.string.closed);
        MainActivity first = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.tap(words(R.string.model_and_fields) + open);
        Phone.wait("no fields", 5, () -> !Phone.sees("Core Parameters"));
        Phone.see("meadow-xl  ·  1152×896");
        SystemClock.sleep(300);
        Phone.picture("12b-only-the-prompt");
        Phone.comfortable(first, "without fields");
        Phone.tap(words(R.string.prompt) + open);
        Phone.wait("no prompt", 5, () -> Phone.where(words(R.string.insert)) == null);
        Phone.see(IDEA);
        Phone.picture("12c-folded");
        Phone.comfortable(first, "folded");
        MainActivity again = Phone.open();
        ready();
        Phone.see("meadow-xl  ·  1152×896");
        int before = Phone.get(() -> swarm().items.size());
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a picture", 60, () -> Phone.get(() -> !swarm().generating() && swarm().items.size() == before + 1 && swarm().items.get(0).done()));
        Phone.tap(words(R.string.prompt) + closed);
        Phone.tap(words(R.string.model_and_fields) + closed);
        Phone.see("Core Parameters");
        Phone.comfortable(again, "unfolded");
    }

    @Test
    public void eb_negativePromptAtCfg1() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.tap(words(R.string.negative_prompt));
        Phone.type(words(R.string.negative_prompt), "blurry");
        assertFalse(Phone.sees(words(R.string.negative_off)));
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "cfgscale", "1");
            Ui.keyboard(activity.getWindow().getDecorView(), false);
            android.view.View typed = activity.getWindow().getDecorView().findFocus();
            if (typed != null) typed.clearFocus();
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.see(words(R.string.negative_off));
        SystemClock.sleep(500);
        Phone.picture("12d-negative-off");
        Phone.comfortable(activity, "negative off");
        // Folded up as well, it still finds the way
        Phone.tap(words(R.string.model_and_fields) + ", " + words(R.string.opened));
        Phone.tap(words(R.string.negative_off));
        Phone.see(words(R.string.negative_off_title));
        Phone.picture("12e-negative-why");
        Phone.tap(words(R.string.show_cfg));
        SystemClock.sleep(1200);
        int[] cfg = Phone.where("CFG Scale");
        int height = activity.getResources().getDisplayMetrics().heightPixels;
        assertTrue("CFG Scale is on the screen", cfg != null && cfg[1] > 0 && cfg[1] < height * 0.8);
        Phone.picture("12f-cfg");
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "cfgscale", "7");
            swarm().choice.set(swarm().fields, "negativeprompt", "");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.wait("no note", 10, () -> !Phone.sees(words(R.string.negative_off)));
    }

    /** Scrolling over a slider or touching its line isn't meant to change it. */
    @Test
    public void ec_slidersNeedTheirKnob() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.on(() -> Ui.keyboard(activity.getWindow().getDecorView(), false));
        SystemClock.sleep(800);
        Slider[] steps = new Slider[1];
        Phone.wait("the slider", 10, () -> Phone.get(() -> {
            steps[0] = slider(activity.getWindow().getDecorView(), "Steps");
            return steps[0] != null && steps[0].getWidth() > 0;
        }));
        Phone.on(() -> steps[0].requestRectangleOnScreen(new android.graphics.Rect(0, -300, steps[0].getWidth(), steps[0].getHeight() + 300), true));
        SystemClock.sleep(600);
        Phone.picture("12g-sliders");
        String before = Phone.get(() -> swarm().choice.get(swarm().fields, "steps"));
        int[] at = place(steps[0]);
        // The line, far away from the knob
        Phone.touch(at[2], at[1]);
        assertEquals(before, Phone.get(() -> swarm().choice.get(swarm().fields, "steps")));
        // Over the knob, but up
        Phone.swipe(at[0], at[1], at[0] + 12, at[1] - 260);
        assertEquals(before, Phone.get(() -> swarm().choice.get(swarm().fields, "steps")));
        // And now it's meant
        at = place(steps[0]);
        Phone.swipe(at[0], at[1], at[2], at[1]);
        String after = Phone.get(() -> swarm().choice.get(swarm().fields, "steps"));
        assertTrue(before + " " + after, Integer.parseInt(after) > Integer.parseInt(before) + 5);
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", before);
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
    }

    private static Slider slider(android.view.View in, String name) {
        if (in instanceof Slider && name.contentEquals(String.valueOf(in.getContentDescription()))) return (Slider) in;
        if (in instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) in).getChildCount(); i++) {
            Slider found = slider(((android.view.ViewGroup) in).getChildAt(i), name);
            if (found != null) return found;
        }
        return null;
    }

    /** The knob, the height of the line, and a place far to the right of the knob. */
    private static int[] place(Slider slider) {
        return Phone.get(() -> {
            int[] at = new int[2];
            slider.getLocationOnScreen(at);
            return new int[]{at[0] + Math.round(slider.knob()), at[1] + slider.getHeight() / 2, at[0] + slider.getWidth() * 4 / 5};
        });
    }

    @Test
    public void f_loras() {
        MainActivity activity = Phone.open();
        ready();
        Phone.tap("LoRA");
        Phone.see("watercolor");
        // The one for Flux doesn't fit
        assertFalse(Phone.words(), Phone.sees("flux-grain"));
        Phone.picture("14-loras");
        Phone.tap("watercolor");
        Phone.wait("the LoRA with its maker's weight", 10, () -> Phone.get(() -> swarm().choice.loras.size() == 1 && swarm().choice.loras.get(0).weight == 0.8));
        SystemClock.sleep(300);
        Phone.picture("15-with-lora");
        Phone.comfortable(activity, "loras");
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a picture with it", 60, () -> Phone.get(() -> !swarm().generating() && swarm().items.get(0).done() && swarm().items.get(0).metadata.contains("watercolor")));
        assertNull(Phone.get(() -> swarm().problem));
    }

    @Test
    public void g_gallery() {
        MainActivity activity = Phone.open();
        ready();
        Phone.tap(words(R.string.tab_gallery));
        Phone.wait("pictures", 20, () -> Phone.get(() -> activity.findViewById(android.R.id.content) != null) && Phone.sees("raw"));
        SystemClock.sleep(2500);
        Phone.picture("16-gallery");
        Phone.comfortable(activity, "gallery");
        Phone.tap(words(R.string.search));
        Phone.type(words(R.string.search_gallery), "nothing is called like this");
        Phone.see(words(R.string.nothing_found));
        Phone.type(words(R.string.search_gallery), "quiet valley");
        Phone.wait("found ones", 15, () -> !Phone.sees(words(R.string.nothing_found)));
        Phone.tap(words(R.string.close_search));
    }

    @Test
    public void h_modelsAndPresets() {
        MainActivity activity = Phone.open();
        ready();
        Phone.tap(words(R.string.tab_models));
        Phone.tap("meadow-xl");
        Phone.see("Steps 20 to 30", 20);
        SystemClock.sleep(600);
        Phone.picture("17-model");
        Phone.back();
        Phone.tap(words(R.string.type_wildcards));
        Phone.tap("weather");
        Phone.wait("the lines", 15, () -> Phone.sees("first snow"));
        Phone.back();
        Phone.tap(words(R.string.tab_create));
        Phone.tap(words(R.string.presets));
        Phone.see(words(R.string.no_presets).substring(0, 20));
        Phone.on(() -> PresetsPage.save(activity));
        Phone.type(words(R.string.name), "Quick " + Build.VERSION.SDK_INT);
        Phone.picture("18-save-preset");
        Phone.tap(words(R.string.save));
        Phone.see("Quick " + Build.VERSION.SDK_INT, 20);
        Phone.picture("19-presets");
        Phone.comfortable(activity, "presets");
        Phone.on(() -> {
            for (org.json.JSONObject preset : swarm().presets) {
                String title = Json.text(preset, "title");
                Work.run(() -> swarm().api.call("DeletePreset", "preset", title), o -> swarm().refreshUser(), e -> { });
            }
        });
    }

    @Test
    public void i_serverAndSettings() {
        MainActivity activity = Phone.open();
        ready();
        Phone.tap(words(R.string.tab_server));
        Phone.see("Pretend ComfyUI", 20);
        SystemClock.sleep(500);
        Phone.picture("20-server");
        Phone.comfortable(activity, "server");
        Phone.tap(words(R.string.log));
        Phone.see("requested", 20);
        Phone.picture("21-log");
        Phone.back();
        Phone.tap(words(R.string.settings));
        Phone.see(words(R.string.privacy));
        Phone.picture("22-settings");
        Phone.comfortable(activity, "settings");
        Phone.tap(words(R.string.theme));
        Phone.tap(words(R.string.theme_dark));
        SystemClock.sleep(1500);
        Phone.picture("23-dark");
    }

    @Test
    public void j_mask() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        String src = Phone.get(() -> swarm().items.get(0).src);
        String path = Phone.get(() -> swarm().api.path(src));
        io.github.eugeniusz_gienek.swarmui.swarm.Media media = new io.github.eugeniusz_gienek.swarmui.swarm.Media(null, path, "image/png", "x.png", 1152, 896);
        Phone.on(() -> activity.create().init(media));
        Phone.tap(words(R.string.paint_mask));
        Phone.see(words(R.string.brush));
        SystemClock.sleep(1500);
        int[] middle = Phone.get(() -> new int[]{activity.getWindow().getDecorView().getWidth() / 2, activity.getWindow().getDecorView().getHeight() / 2});
        Phone.shell("input swipe " + (middle[0] - 200) + " " + middle[1] + " " + (middle[0] + 200) + " " + (middle[1] + 60) + " 400");
        SystemClock.sleep(500);
        Phone.picture("24-mask");
        Phone.tap(words(R.string.done));
        Phone.wait("the mask", 15, () -> Phone.get(() -> swarm().choice.media(swarm().fields.get("maskimage")) != null));
        SystemClock.sleep(500);
        Phone.picture("25-init-image");
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a picture from the picture", 60, () -> Phone.get(() -> !swarm().generating() && swarm().items.get(0).done() && swarm().items.get(0).metadata.contains("initimagecreativity")));
        assertNull(Phone.get(() -> swarm().problem));
    }

    /** What was promised: nothing that somebody has thought up stays on the phone. */
    @Test
    public void k_keepsNothing() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        assertEquals(IDEA, Phone.get(() -> swarm().choice.get(swarm().fields, "prompt")));
        Phone.on(() -> swarm().save());
        assertFalse(Phone.get(() -> swarm().choice.write(swarm().fields, false).toString()).contains("quiet valley"));
        assertFalse(Phone.get(() -> String.valueOf(swarm().store.choice(swarm().server.id))).contains("quiet valley"));
        assertTrue(Phone.get(() -> String.valueOf(swarm().store.choice(swarm().server.id))).contains("meadow-xl"));
        Phone.on(activity::finish);
        Phone.wait("an empty cache", 15, () -> count(new File(Phone.CONTEXT.getCacheDir(), "pictures")) == 0 && count(new File(Phone.CONTEXT.getFilesDir(), "inputs")) == 0);
        lookThrough(Phone.CONTEXT.getDataDir());
        // And with the switch it does stay, but not readable
        Phone.on(() -> {
            swarm().store.set(Store.REMEMBER, true);
            swarm().save();
        });
        assertTrue(Phone.get(() -> String.valueOf(swarm().store.choice(swarm().server.id))).contains("quiet valley"));
        SystemClock.sleep(500);
        lookThrough(Phone.CONTEXT.getDataDir());
        Phone.on(() -> {
            swarm().store.set(Store.REMEMBER, false);
            swarm().save();
        });
    }

    private static int count(File folder) {
        String[] files = folder.list();
        return files == null ? 0 : files.length;
    }

    private static void lookThrough(File folder) throws Exception {
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) {
                lookThrough(file);
                continue;
            }
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
            assertFalse("The prompt is in " + file, text.contains("quiet valley"));
        }
    }

    @Test
    public void l_withoutWebsockets() {
        MainActivity activity = Phone.open();
        ready();
        Phone.on(() -> {
            Server other = Store.fresh();
            other.name = "No websockets";
            other.base = "https://" + HOME + ":8444";
            other.roots.addAll(swarm().server.roots);
            swarm().store.keep(other);
            swarm().connect(other);
        });
        ready();
        Phone.see("Core Parameters", 20);
        Phone.on(() -> {
            swarm().chooseModel("demo/meadow-xl");
            swarm().choice.set(swarm().fields, "steps", "4");
        });
        Phone.type(words(R.string.prompt), "blind");
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a picture without previews", 60, () -> Phone.get(() -> !swarm().generating() && !swarm().items.isEmpty() && swarm().items.get(0).done()));
        Phone.see("proxy_set_header Upgrade");
        Phone.picture("26-no-websockets");
        Phone.comfortable(activity, "no websockets");
        Phone.on(() -> swarm().forget(swarm().server));
        ready();
    }

    @Test
    public void lm_logsIn() {
        MainActivity activity = Phone.open();
        ready();
        Phone.on(() -> activity.open(new ConnectPage(activity, null, null)));
        Phone.type(words(R.string.address), HOME + ":8446");
        Phone.tap(words(R.string.connect));
        Phone.see(words(R.string.t_unknown_ca), 30);
        Phone.on(() -> ((ConnectPage) activity.current()).addCa(Trust.read(ca())));
        Phone.see(words(R.string.t_login), 30);
        Phone.picture("26b-login");
        Phone.type(words(R.string.account), "Tester");
        Phone.type(words(R.string.password), "open sesame");
        Phone.tap(words(R.string.log_in));
        Phone.see("Core Parameters", 30);
        assertEquals("tester", Phone.get(() -> swarm().api.user));
        // What this account may not do says so, or isn't there at all
        Phone.on(() -> activity.go(MainActivity.SERVER));
        SystemClock.sleep(2500);
        Phone.see(words(R.string.little_permission));
        Phone.picture("26c-little-permission");
        assertNull(Phone.get(() -> swarm().problem));
        Phone.on(() -> swarm().forget(swarm().server));
        ready();
    }

    @Test
    public void m_turning() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.on(() -> swarm().choice.set(swarm().fields, "prompt", "a lake"));
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a picture", 60, () -> Phone.get(() -> !swarm().generating() && !swarm().items.isEmpty() && swarm().items.get(0).done()));
        TestTurn.turn(true);
        SystemClock.sleep(2500);
        Phone.picture("27-turned");
        Phone.comfortable(activity, "turned");
        Phone.tap(words(R.string.finished_picture));
        SystemClock.sleep(1500);
        Phone.picture("28-turned-picture");
        Phone.back();
        TestTurn.turn(false);
        SystemClock.sleep(1500);
        assertNotNull(activity);
    }

    @Test
    public void n_lock() {
        Phone.shell("locksettings set-pin 1234");
        try {
            SystemClock.sleep(1000);
            Phone.on(() -> {
                swarm().store.set(Store.LOCK, true);
                Lock.lastOpen = -Lock.PATIENCE;
            });
            Phone.open();
            Phone.see(words(R.string.unlock));
            SystemClock.sleep(2000);
            Phone.picture("29-locked");
            Phone.shell("input text 1234");
            Phone.shell("input keyevent 66");
            Phone.wait("the open lock", 20, () -> !Phone.sees(words(R.string.unlock)) && Phone.sees("Core Parameters"));
        } finally {
            Phone.on(() -> swarm().store.set(Store.LOCK, false));
            Phone.shell("locksettings clear --old 1234");
        }
    }

    /** The prompt is in SwarmUI's files. Without it means without it, also in the name, and the picture is still the same. */
    @Test
    public void ha_savesAndShares() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        for (boolean bare : new boolean[]{false, true}) {
            Phone.on(() -> swarm().store.set(Store.SAVE_BARE, bare));
            Phone.tap(words(R.string.finished_picture));
            Phone.tap(words(R.string.save));
            // Old Androids ask first
            if (Build.VERSION.SDK_INT < 29 && !Saved.allowed(activity)) Phone.allow();
            String[] saved = new String[2];
            byte[][] content = new byte[1][];
            Phone.wait("the saved picture", 20, () -> {
                if (Build.VERSION.SDK_INT < 29) {
                    File[] all = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), Saved.FOLDER).listFiles();
                    if (all == null || all.length != (bare ? 2 : 1)) return false;
                    java.util.Arrays.sort(all, java.util.Comparator.comparingLong(File::lastModified));
                    saved[1] = all[all.length - 1].getName();
                    try {
                        SystemClock.sleep(300);
                        content[0] = Files.readAllBytes(all[all.length - 1].toPath());
                    } catch (java.io.IOException e) {
                        return false;
                    }
                    return true;
                }
                try (android.database.Cursor found = Phone.CONTEXT.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{"_id", "_display_name", "_size"}, null, null, "_id DESC")) {
                    if (found == null || !found.moveToFirst() || found.getLong(2) < 1000) return false;
                    saved[0] = found.getString(0);
                    saved[1] = found.getString(1);
                    return found.getCount() == (bare ? 2 : 1);
                }
            });
            byte[] file = content[0] != null ? content[0] : read(android.net.Uri.withAppendedPath(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, saved[0]));
            assertEquals(!bare, new String(file, StandardCharsets.ISO_8859_1).contains("quiet valley"));
            assertEquals(saved[1], !bare, saved[1].contains("quiet valley"));
            assertNotNull(android.graphics.BitmapFactory.decodeByteArray(file, 0, file.length));
            Phone.back();
        }
        Phone.on(() -> swarm().store.set(Store.SAVE_BARE, false));
        String src = Phone.get(() -> swarm().items.get(0).src);
        File file = new File(Phone.CONTEXT.getCacheDir(), "for-the-test.png");
        Files.write(file.toPath(), io.github.eugeniusz_gienek.swarmui.net.Http.get(swarm().api.site, swarm().api.address(src), null).body);
        byte[] whole = read(Saved.forOthers(activity, file, Saved.name(src), false));
        android.net.Uri bare = Saved.forOthers(activity, file, Saved.name(src), true);
        assertTrue(file.delete());
        assertTrue(new String(whole, StandardCharsets.ISO_8859_1).contains("quiet valley"));
        assertFalse(new String(read(bare), StandardCharsets.ISO_8859_1).contains("quiet valley"));
        assertFalse(bare.toString(), android.net.Uri.decode(bare.toString()).contains("valley"));
        // Nor is anything hidden in the last bit of the pixels
        byte[] painted = read(bare);
        android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(painted, 0, painted.length);
        assertTrue(bitmap.getWidth() > 500);
        for (int x = 0; x < bitmap.getWidth(); x += 7) {
            int pixel = bitmap.getPixel(x, x % bitmap.getHeight());
            assertEquals(0, (pixel ^ pixel >>> 1) & 0x010101);
        }
    }

    private static byte[] read(android.net.Uri uri) throws Exception {
        try (java.io.InputStream in = Phone.CONTEXT.getContentResolver().openInputStream(uri)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    /** The phone loses the network in the middle. SwarmUI goes on, and the app gets what was made in the meantime. */
    @Test
    public void hc_losesTheConnection() {
        Phone.open();
        ready();
        Phone.see("Core Parameters");
        int before = Phone.get(() -> swarm().items.size());
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "images", "2");
            swarm().choice.set(swarm().fields, "steps", "40");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a beginning", 40, () -> Phone.get(() -> swarm().items.stream().anyMatch(item -> item.busy() && item.preview != null)));
        try {
            Phone.shell("svc wifi disable");
            Phone.shell("svc data disable");
            Phone.wait("that it's noticed", 60, () -> Phone.get(() -> swarm().recovering || !swarm().generating()));
            // The old emulator has a second way out that can't be cut
            if (Build.VERSION.SDK_INT < 30 && Phone.get(() -> !swarm().recovering)) return;
            Phone.picture("33-lost");
        } finally {
            Phone.shell("svc wifi enable");
            Phone.shell("svc data enable");
        }
        Phone.wait("both pictures", 90, () -> Phone.get(() -> !swarm().generating() && swarm().items.size() == before + 2 && swarm().items.stream().allMatch(Generator.Item::done)));
        assertNull(Phone.get(() -> swarm().problem));
    }

    /** Goes on when the app isn't on the screen, and says so, without giving away what it's about. */
    @Test
    public void hb_inTheBackground() {
        Phone.open();
        ready();
        Phone.see("Core Parameters");
        int before = Phone.get(() -> swarm().items.size());
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "images", "2");
            swarm().choice.set(swarm().fields, "steps", "40");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("a beginning", 40, () -> Phone.get(() -> swarm().items.stream().anyMatch(item -> item.busy() && item.preview != null)));
        Phone.shell("input keyevent 3");
        SystemClock.sleep(2500);
        String notes = Phone.shell("dumpsys notification --noredact");
        assertTrue("The progress is shown", notes.contains(Phone.CONTEXT.getPackageName()));
        assertFalse("The prompt is in a notification", notes.contains("quiet valley"));
        Phone.shell("cmd statusbar expand-notifications");
        Phone.picture("34-notification");
        Phone.wait("both pictures", 60, () -> Phone.get(() -> !swarm().generating()));
        assertEquals(before + 2, (int) Phone.get(() -> swarm().items.size()));
        String done = Phone.CONTEXT.getResources().getQuantityString(R.plurals.finished, 2, 2);
        Phone.wait("the note that it's done", 10, () -> Phone.shell("dumpsys notification --noredact").contains(done));
        assertFalse("The prompt is in a notification", Phone.shell("dumpsys notification --noredact").contains("quiet valley"));
        Phone.picture("35-done");
        Phone.shell("cmd statusbar collapse");
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "images", "1");
            swarm().choice.set(swarm().fields, "steps", "8");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
    }

    /** Longer words need more room, so every language gets looked at. */
    @Test
    public void o_languages() {
        try {
            for (String tag : SettingsPage.LANGUAGES) {
                if (tag.isEmpty()) continue;
                MainActivity before = Phone.open();
                Phone.on(() -> before.language(tag));
                SystemClock.sleep(1200);
                MainActivity activity = Phone.open();
                ready();
                Phone.see(activity.getString(R.string.generate), 20);
                assertEquals(tag, activity.getResources().getConfiguration().getLocales().get(0).getLanguage());
                Phone.picture("30-" + tag + "-create", 0.25f);
                Phone.comfortable(activity, tag + " create");
                Phone.tap(activity.getString(R.string.finished_picture));
                SystemClock.sleep(500);
                Phone.picture("31-" + tag + "-picture", 0.25f);
                Phone.on(() -> activity.go(MainActivity.SERVER));
                Phone.on(() -> activity.open(new SettingsPage(activity)));
                Phone.see(activity.getString(R.string.privacy));
                Phone.picture("32-" + tag + "-settings", 0.25f);
                Phone.comfortable(activity, tag + " settings");
            }
        } finally {
            MainActivity last = Phone.open();
            Phone.on(() -> last.language(""));
            SystemClock.sleep(1200);
        }
    }

    /** Not a test, but the pictures for the readme and for F-Droid. */
    @Test
    public void p_picturesForTheReadme() {
        if (Build.VERSION.SDK_INT < 33) return;
        Phone.on(() -> {
            swarm().store.set(Store.THEME, "light");
            swarm().server.name = "Home";
            swarm().items.clear();
            swarm().shown = null;
        });
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.type(words(R.string.prompt), "misty hills at sunrise, (soft light:1.2), oil painting");
        Phone.on(() -> {
            Choice choice = swarm().choice;
            choice.set(swarm().fields, "steps", "30");
            choice.set(swarm().fields, "images", "4");
            choice.set(swarm().fields, "seed", "20");
            choice.set(swarm().fields, "aspectratio", "4:3");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
            Ui.keyboard(activity.getWindow().getDecorView(), false);
        });
        Phone.tapBegins(words(R.string.generate));
        Phone.wait("the third one", 60, () -> Phone.get(() -> swarm().items.size() >= 3 && swarm().items.get(0).preview != null && swarm().items.get(0).overall > 0.3 && swarm().items.get(0).current > 0.65));
        Phone.store("1");
        Phone.wait("all four", 60, () -> Phone.get(() -> !swarm().generating() && swarm().items.size() == 4));
        SystemClock.sleep(1000);
        Phone.scroll(activity, 0.36f);
        Phone.store("2");
        Phone.scroll(activity, 0);
        Phone.on(() -> activity.go(MainActivity.GALLERY));
        SystemClock.sleep(3000);
        Phone.store("3");
        Phone.on(() -> activity.go(MainActivity.CREATE));
        Phone.tap(words(R.string.finished_picture));
        SystemClock.sleep(1500);
        Phone.tap(words(R.string.share));
        SystemClock.sleep(500);
        Phone.store("4");
        Phone.back();
        Phone.back();
        Phone.on(() -> activity.open(new ConnectPage(activity, null, null)));
        Phone.type(words(R.string.address), HOME + ":8443");
        Phone.tap(words(R.string.connect));
        Phone.see(words(R.string.t_unknown_ca), 30);
        Phone.type(words(R.string.address), "https://swarm.home");
        Phone.on(() -> Ui.keyboard(activity.getWindow().getDecorView(), false));
        SystemClock.sleep(800);
        Phone.store("5");
        Phone.on(() -> swarm().store.set(Store.THEME, "dark"));
        MainActivity dark = Phone.open();
        ready();
        Phone.on(() -> dark.go(MainActivity.SERVER));
        Phone.on(() -> dark.open(new SettingsPage(dark)));
        Phone.see(words(R.string.privacy));
        Phone.scroll(dark, 0.42f);
        Phone.store("6");
        Phone.on(() -> swarm().store.set(Store.THEME, ""));
    }

    /** After everything above. The tests' own lines don't count. */
    @Test
    public void y_logsNothing() {
        for (String line : Phone.shell("logcat -d -v brief SwarmTest:S TestRunner:S").split("\n")) {
            if (line.contains("(" + String.format(Locale.ROOT, "%5d", android.os.Process.myPid()) + ")")) assertFalse(line, line.contains("quiet valley"));
        }
    }

    @Test
    public void z_isComfortable() {
        assertTrue(String.join("\n", Phone.UNCOMFORTABLE), Phone.UNCOMFORTABLE.isEmpty());
    }
}
