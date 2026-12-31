package io.github.eugeniusz_gienek.swarmui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.os.SystemClock;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import io.github.eugeniusz_gienek.swarmui.net.Trust;
import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Media;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** From the first start to the finished picture, with the SwarmUI that runs next to the emulator. Each test goes on where the one before has stopped. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class SwarmTest {
    /** The computer that the emulator runs on. */
    private static final String HOME = "10.0.2.2", IDEA = "a quiet valley in the evening, oil painting";

    private static Swarm swarm() {
        return Swarm.get(Phone.CONTEXT);
    }

    private static String words(int id, Object... with) {
        return Phone.CONTEXT.getString(id, with);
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
        assertFalse(Phone.sees(words(R.string.negative_off, "CFG Scale")));
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "cfgscale", "1");
            Ui.keyboard(activity.getWindow().getDecorView(), false);
            android.view.View typed = activity.getWindow().getDecorView().findFocus();
            if (typed != null) typed.clearFocus();
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.see(words(R.string.negative_off, "CFG Scale"));
        SystemClock.sleep(500);
        Phone.picture("12d-negative-off");
        Phone.comfortable(activity, "negative off");
        // Folded up as well, it still finds the way
        Phone.tap(words(R.string.model_and_fields) + ", " + words(R.string.opened));
        Phone.tap(words(R.string.negative_off, "CFG Scale"));
        Phone.see(words(R.string.negative_off_title));
        Phone.picture("12e-negative-why");
        Phone.tap(words(R.string.show_cfg, "CFG Scale"));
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
        Phone.wait("no note", 10, () -> !Phone.sees(words(R.string.negative_off, "CFG Scale")));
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

    /** Fingers roll when they're lifted, and nobody can hit one step out of fifty. */
    @Test
    public void ed_slidersForFingers() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "20");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
            Ui.keyboard(activity.getWindow().getDecorView(), false);
        });
        SystemClock.sleep(800);
        Slider steps = shownSlider(activity, "Steps");
        double by = Phone.get(steps::by);
        assertTrue("a place wide enough for a finger: " + by, by >= 2 && by <= 5);
        // Four places further, waiting there, and then rolling over to the next one while it's lifted
        int[] at = place(steps);
        float wide = Phone.get(() -> (float) (steps.line() * by / 50)), start = at[0] + android.view.ViewConfiguration.get(activity).getScaledTouchSlop(), there = start + 4 * wide;
        Phone.finger(MotionEvent.ACTION_DOWN, at[0], at[1]);
        Phone.finger(MotionEvent.ACTION_MOVE, start, at[1]);
        for (int i = 1; i <= 8; i++) {
            Phone.finger(MotionEvent.ACTION_MOVE, start + (there - start) * i / 8, at[1] + i);
            SystemClock.sleep(20);
        }
        SystemClock.sleep(400);
        double meant = Phone.get(() -> number("steps"));
        assertEquals(steps.scale.near(20 + 4 * by, by), meant, by);
        float roll = Math.min(Ui.dp(activity, 9.5f), wide * 0.9f);
        Phone.finger(MotionEvent.ACTION_MOVE, there + roll, at[1] + 8);
        double rolled = Phone.get(() -> number("steps"));
        Phone.finger(MotionEvent.ACTION_UP, there + roll, at[1] + 8);
        SystemClock.sleep(300);
        android.util.Log.i("SwarmTest", "One place is " + by + " and " + Math.round(wide / Ui.dp(activity, 1)) + " dp. Meant " + meant + ", rolled to " + rolled);
        assertEquals(meant, Phone.get(() -> number("steps")), 0);
        // Exactly one more, and exactly one less
        Phone.tap("Steps, " + words(R.string.more));
        assertEquals(meant + 1, Phone.get(() -> number("steps")), 0);
        Phone.tap("Steps, " + words(R.string.less));
        Phone.tap("Steps, " + words(R.string.less));
        assertEquals(meant - 1, Phone.get(() -> number("steps")), 0);
        SystemClock.sleep(300);
        Phone.picture("12h-steps");
        // Held, it goes on and on, and stops with the finger
        int[] more = Phone.where("Steps, " + words(R.string.more));
        Phone.finger(MotionEvent.ACTION_DOWN, more[0] + more[2] / 2f, more[1] + more[3] / 2f);
        SystemClock.sleep(1300);
        Phone.finger(MotionEvent.ACTION_UP, more[0] + more[2] / 2f, more[1] + more[3] / 2f);
        double held = Phone.get(() -> number("steps"));
        assertTrue(meant + " " + held, held > meant + 2);
        SystemClock.sleep(500);
        assertEquals(held, Phone.get(() -> number("steps")), 0);
        // The usual end isn't the last one
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "50");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        SystemClock.sleep(500);
        Slider wider = shownSlider(activity, "Steps");
        assertEquals(100, Phone.get(() -> wider.scale.high()), 0);
        Phone.comfortable(activity, "sliders");
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "20");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
    }

    private static double number(String field) {
        return Double.parseDouble(swarm().choice.get(swarm().fields, field));
    }

    /** Finds a slider and brings it into the middle of the screen. */
    private static Slider shownSlider(MainActivity activity, String name) {
        Slider[] found = new Slider[1];
        Phone.wait("the slider " + name, 10, () -> Phone.get(() -> {
            found[0] = slider(activity.getWindow().getDecorView(), name);
            return found[0] != null && found[0].getWidth() > 0;
        }));
        Phone.on(() -> found[0].requestRectangleOnScreen(new android.graphics.Rect(0, -300, found[0].getWidth(), found[0].getHeight() + 300), true));
        SystemClock.sleep(600);
        return found[0];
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
        // 2 isn't the end: pulled there, there's more room
        for (double end : new double[]{2, 4}) {
            int[] at = place(shownSlider(activity, "watercolor"));
            Phone.swipe(at[0], at[1], activity.getResources().getDisplayMetrics().widthPixels - 2, at[1]);
            assertEquals(end, Phone.get(() -> swarm().choice.loras.get(0).weight), 0);
        }
        Phone.picture("15b-strong-lora");
        Phone.tap("watercolor, " + words(R.string.less));
        assertEquals(3.95, Phone.get(() -> swarm().choice.loras.get(0).weight), 0);
        Phone.on(() -> {
            swarm().choice.loras.get(0).weight = 0.8;
            swarm().tell(Swarm.CHOICE);
        });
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
        // Seeing what's in there, for every picture from now on, and then into the fields
        String quick = "Quick " + Build.VERSION.SDK_INT;
        Phone.tap(quick);
        Phone.see(words(R.string.apply_preset));
        Phone.see("1152");
        SystemClock.sleep(500);
        Phone.picture("19b-preset");
        Phone.tap(words(R.string.preset_always));
        assertEquals(java.util.Collections.singletonList(quick), Phone.get(() -> new java.util.ArrayList<>(swarm().choice.presets)));
        Phone.back();
        Phone.see(quick + "  ×");
        Phone.scrollTo(quick + "  ×");
        Phone.picture("19c-preset-on");
        Phone.comfortable(activity, "preset on");
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "aspectratio", "1:1");
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        Phone.on(() -> activity.open(new PresetsPage(activity)));
        Phone.tap(quick);
        Phone.tap(words(R.string.apply_preset));
        Phone.see(words(R.string.settings_taken));
        assertEquals("4:3", Phone.get(() -> swarm().choice.get(swarm().fields, "aspectratio")));
        assertTrue(Phone.get(() -> swarm().choice.presets.isEmpty()));
        Phone.tap(words(R.string.undo));
        assertEquals("1:1", Phone.get(() -> swarm().choice.get(swarm().fields, "aspectratio")));
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "aspectratio", "4:3");
            swarm().choice.presets.clear();
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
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
        closes(activity);
        Phone.wait("an empty cache", 15, () -> count(new File(Phone.CONTEXT.getCacheDir(), "pictures")) == 0 && count(new File(Phone.CONTEXT.getFilesDir(), "inputs")) == 0);
        lookThrough(Phone.CONTEXT.getDataDir());
        // Even if Android lets the app live on, it has forgotten
        MainActivity anew = Phone.open();
        ready();
        assertEquals("", set("prompt"));
        assertTrue(Phone.get(() -> swarm().items.isEmpty()));
        // And with the switch it does stay, but not readable
        Phone.on(() -> {
            swarm().store.set(Store.REMEMBER, true);
            anew.create().write(false, IDEA);
            swarm().save();
        });
        assertTrue(Phone.get(() -> String.valueOf(swarm().store.choice(swarm().server.id))).contains("quiet valley"));
        SystemClock.sleep(500);
        lookThrough(Phone.CONTEXT.getDataDir());
        closes(anew);
        Phone.open();
        ready();
        assertEquals(IDEA, set("prompt"));
        Phone.on(() -> {
            swarm().store.set(Store.REMEMBER, false);
            swarm().save();
        });
    }

    /** Like swiping it away, only that the test and so the app live on. */
    private static void closes(MainActivity activity) {
        Phone.on(() -> {
            MainActivity.ALIVE.remove(Phone.TEST);
            activity.finishAndRemoveTask();
        });
        Phone.wait("the app to be closed", 15, () -> Phone.get(() -> swarm().server == null));
    }

    private static void history(Consumer<List<History.One>> then) {
        java.util.concurrent.CountDownLatch there = new java.util.concurrent.CountDownLatch(1);
        List<History.One> all = new java.util.ArrayList<>();
        Phone.on(() -> History.get(Phone.CONTEXT).read(now -> {
            all.addAll(now);
            there.countDown();
        }));
        try {
            assertTrue(there.await(10, java.util.concurrent.TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        then.accept(all);
    }

    @Test
    public void ka_history() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        File kept = new File(Phone.CONTEXT.getFilesDir(), "history");
        Phone.on(() -> {
            Ui.keyboard(activity.getWindow().getDecorView(), false);
            swarm().choice.set(swarm().fields, "steps", "4");
            swarm().choice.set(swarm().fields, "images", "1");
            activity.create().write(false, "nobody should keep this");
        });
        // Off, so there's nothing, and no button for it
        makesPicture();
        history(all -> assertTrue(all.isEmpty()));
        assertFalse(kept.exists());
        assertFalse(Phone.has(words(R.string.history)));
        Phone.on(() -> activity.open(new HistoryPage(activity)));
        Phone.see(words(R.string.history_off));
        SystemClock.sleep(400);
        Phone.picture("37-history-off");
        Phone.comfortable(activity, "history off");
        Phone.tap(words(R.string.history_on));
        Phone.see(words(R.string.history_empty));
        Phone.on(() -> activity.go(MainActivity.CREATE));
        // Two of them, and the first one once more
        String fox = "a fox in the snow, a quiet valley behind it", owl = "an owl at night";
        for (String[] one : new String[][]{{fox, "blurry, text"}, {owl, ""}, {fox, "blurry, text"}}) {
            Phone.on(() -> {
                activity.create().write(false, one[0]);
                activity.create().write(true, one[1]);
            });
            makesPicture();
        }
        history(all -> {
            assertEquals(2, all.size());
            assertEquals(fox, all.get(0).prompt);
            assertEquals("blurry, text", all.get(0).negative);
            assertEquals(owl, all.get(1).prompt);
        });
        Phone.wait("the file", 10, kept::exists);
        SystemClock.sleep(500);
        lookThrough(kept.getParentFile());
        // It's right next to the prompt
        Phone.scrollTo(words(R.string.history));
        Phone.picture("37b-history-button");
        Phone.comfortable(activity, "history button");
        Phone.tap(words(R.string.history));
        Phone.see(fox);
        Phone.see(owl);
        Phone.see(words(R.string.negative_short) + ": blurry, text");
        SystemClock.sleep(600);
        Phone.picture("37c-history");
        Phone.comfortable(activity, "history");
        // A tap takes both, the empty negative one as well, and there's a way back
        Phone.tap(owl);
        Phone.see(words(R.string.history_taken));
        assertEquals(owl, set("prompt"));
        assertEquals("", set("negativeprompt"));
        SystemClock.sleep(500);
        Phone.picture("37d-taken-over");
        Phone.tap(words(R.string.undo));
        assertEquals(fox, set("prompt"));
        assertEquals("blurry, text", set("negativeprompt"));
        // Closed and opened again: the prompt is gone, the history isn't
        closes(activity);
        // The pictures have SwarmUI's words in them, and they go as well
        Phone.wait("an empty cache", 15, () -> count(new File(Phone.CONTEXT.getCacheDir(), "pictures")) == 0);
        lookThrough(Phone.CONTEXT.getDataDir());
        MainActivity anew = Phone.open();
        ready();
        assertEquals("", set("prompt"));
        Phone.tap(words(R.string.history));
        Phone.see(fox);
        // Only one half of it
        Phone.tap(words(R.string.more_actions));
        Phone.see(words(R.string.history_both));
        SystemClock.sleep(500);
        Phone.picture("37e-history-more");
        Phone.comfortable(anew, "history more");
        Phone.tap(words(R.string.history_negative));
        assertEquals("", set("prompt"));
        assertEquals("blurry, text", set("negativeprompt"));
        // Away with one of them
        Phone.tap(words(R.string.history));
        Phone.tap(words(R.string.more_actions));
        Phone.tap(words(R.string.delete));
        Phone.wait("one less", 10, () -> !Phone.sees(fox) && Phone.sees(owl));
        // Something old, to see that only that goes
        Phone.on(() -> {
            java.lang.reflect.Field all;
            try {
                all = History.class.getDeclaredField("all");
                all.setAccessible(true);
                @SuppressWarnings("unchecked") List<History.One> now = (List<History.One>) all.get(History.get(Phone.CONTEXT));
                now.add(new History.One("from long ago", "", System.currentTimeMillis() - 10 * 24 * 60 * 60_000L));
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        Phone.tap(words(R.string.history_clean));
        Phone.see(words(R.string.history_week));
        assertFalse(Phone.sees(words(R.string.history_month)));
        SystemClock.sleep(500);
        Phone.picture("37f-clean-up");
        Phone.comfortable(anew, "clean up");
        Phone.tap(words(R.string.history_week));
        history(all -> assertEquals(1, all.size()));
        // The settings know about it, too, and don't throw anything away by a wrong tap
        Phone.on(() -> anew.open(new SettingsPage(anew)));
        Phone.tap(words(R.string.history));
        Phone.see(words(R.string.history_off_ask));
        Phone.tap(words(R.string.cancel));
        assertTrue(Phone.get(() -> swarm().store.is(Store.HISTORY, false)));
        Phone.scrollTo(words(R.string.history_clean));
        SystemClock.sleep(400);
        Phone.picture("37g-history-settings");
        Phone.tap(words(R.string.history_clean));
        Phone.tap(words(R.string.history_all));
        // Then the file is gone, and the key with it
        Phone.wait("no file", 10, () -> !kept.exists());
        SystemClock.sleep(300);
        java.security.KeyStore keys = java.security.KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        assertFalse(keys.containsAlias("history"));
        assertTrue("the passwords have another one", keys.containsAlias("passwords"));
        Phone.tap(words(R.string.history));
        Phone.wait("off", 10, () -> Phone.get(() -> !swarm().store.is(Store.HISTORY, false)));
        Phone.on(() -> {
            anew.go(MainActivity.CREATE);
            anew.create().write(false, IDEA);
            anew.create().write(true, "");
        });
        SystemClock.sleep(300);
        assertFalse(Phone.has(words(R.string.history)));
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

    /** A name alone doesn't say if encryption is wanted, so a password waits until somebody has said that it may go without. */
    @Test
    public void ln_withoutEncryption() {
        MainActivity activity = Phone.open();
        ready();
        int servers = Phone.get(() -> swarm().store.servers().size());
        // The proxy's password
        Phone.on(() -> activity.open(new ConnectPage(activity, null, null)));
        Phone.type(words(R.string.address), HOME + ":8081");
        Phone.tap(words(R.string.connect));
        Phone.see(words(R.string.t_password), 30);
        Phone.see(Phone.CONTEXT.getString(R.string.open_secret, "http://" + HOME + ":8081"));
        Phone.picture("26d-not-encrypted");
        Phone.comfortable(activity, "not encrypted");
        Phone.type(words(R.string.user), "windy");
        Phone.type(words(R.string.password), "demo pass");
        Phone.tap(words(R.string.open_send));
        Phone.see("Core Parameters", 30);
        assertEquals("http://" + HOME + ":8081", Phone.get(() -> swarm().server.base));
        // A small sign, with an answer for whoever asks, and it goes away if that's fine
        Phone.picture("26f-open-lock");
        Phone.tap(words(R.string.not_encrypted));
        Phone.see(words(R.string.open_title));
        Phone.picture("26g-open-explained");
        Phone.comfortable(activity, "open explained");
        Phone.tap(words(R.string.open_fine));
        SystemClock.sleep(500);
        assertFalse(Phone.has(words(R.string.not_encrypted)));
        Phone.tap(words(R.string.tab_server));
        Phone.tap(words(R.string.open_title));
        Phone.tap(words(R.string.open_show));
        Phone.tap(words(R.string.tab_create));
        Phone.wait("the open lock", 10, () -> Phone.has(words(R.string.not_encrypted)));
        Phone.on(() -> swarm().forget(swarm().server));
        // An account of SwarmUI, which has to be asked at the address that wants it
        Phone.on(() -> activity.open(new ConnectPage(activity, null, null)));
        Phone.type(words(R.string.address), HOME + ":8082");
        Phone.tap(words(R.string.connect));
        Phone.see(words(R.string.t_login), 30);
        Phone.see(Phone.CONTEXT.getString(R.string.open_secret, "http://" + HOME + ":8082"));
        Phone.type(words(R.string.account), "Tester");
        Phone.type(words(R.string.password), "open sesame");
        Phone.tap(words(R.string.open_send));
        Phone.see("Core Parameters", 30);
        assertEquals("tester", Phone.get(() -> swarm().api.user));
        Phone.on(() -> swarm().forget(swarm().server));
        // A server that sends everybody from https back to http
        Phone.on(() -> activity.open(new ConnectPage(activity, null, null)));
        Phone.type(words(R.string.address), "https://windy:demo%20pass@" + HOME + ":8448");
        Phone.tap(words(R.string.connect));
        Phone.see(words(R.string.t_unknown_ca), 30);
        Phone.on(() -> ((ConnectPage) activity.current()).addCa(Trust.read(ca())));
        Phone.see(words(R.string.t_downgrade), 30);
        Phone.picture("26e-back-to-http");
        Phone.comfortable(activity, "back to http");
        Phone.tap(words(R.string.open_use));
        Phone.see(words(R.string.t_password), 30);
        // The app has the password, but going on without encryption didn't mean that it may be sent. Only now the server wants it
        Phone.see(Phone.CONTEXT.getString(R.string.open_secret, "http://" + HOME + ":8081"));
        assertEquals("nothing kept yet", servers, Phone.get(() -> swarm().store.servers().size()).intValue());
        Phone.tap(words(R.string.open_send));
        Phone.see("Core Parameters", 30);
        assertEquals("http://" + HOME + ":8081", Phone.get(() -> swarm().server.base));
        Phone.on(() -> swarm().forget(swarm().server));
        ready();
    }

    /** A camera, a time, a place and how the picture lies, the way a phone writes it into a photo. The last one is the byte at 49. */
    private static final String EXIF = "RXhpZgAATU0AKgAAAAgABQEPAAIAAAANAAAASgEQAAIAAAANAAAAWAESAAMAAAABAAYAAAEyAAIAAAAUAAAAZoglAAQAAAABAAAAegAAAABTZWNyZXQgTWFrZXIAAFNlY3JldCBQaG9uZQAAMjAyNj"
            + "oxMjoyOSAxNTo0NjowMAAABAABAAIAAAACTgAAAAACAAUAAAADAAAAsAADAAIAAAACRQAAAAAEAAUAAAADAAAAyAAAAAAAAAAyAAAAAQAAAAMAAAABAAAAKQAAAAEAAAATAAAAAQAAADgAAAABAAAAEgAAAAE=";

    private static void openPicture(MainActivity activity) {
        ready();
        Phone.see("Core Parameters");
        Phone.tap(words(R.string.finished_picture));
        Phone.see(words(R.string.more_short));
        SystemClock.sleep(1500);
        assertTrue(Phone.get(() -> activity.current() instanceof PicturePage));
    }

    @Test
    public void gc_wallpaper() {
        MainActivity activity = Phone.open();
        openPicture(activity);
        android.app.WallpaperManager manager = android.app.WallpaperManager.getInstance(Phone.CONTEXT);
        int before = manager.getWallpaperId(android.app.WallpaperManager.FLAG_SYSTEM);
        Phone.tap(words(R.string.more_short));
        Phone.tap(words(R.string.set_wallpaper));
        Phone.see(words(R.string.both_screens));
        SystemClock.sleep(1200);
        Phone.comfortable(activity, "wallpaper");
        android.graphics.Point size = new android.graphics.Point(activity.getResources().getDisplayMetrics().widthPixels, activity.getResources().getDisplayMetrics().heightPixels);
        Phone.picture("33-wallpaper");
        Phone.swipe(size.x * 3 / 4, size.y / 2, size.x / 4, size.y / 2);
        Phone.picture("33b-wallpaper-moved");
        Phone.tap(words(R.string.both_screens));
        Phone.wait("back at the picture", 30, () -> Phone.get(() -> activity.current() instanceof PicturePage));
        int after = manager.getWallpaperId(android.app.WallpaperManager.FLAG_SYSTEM), lock = manager.getWallpaperId(android.app.WallpaperManager.FLAG_LOCK);
        assertTrue(before + " " + after + " " + lock, after > before);
        // Other colors come with it, and Android likes to start everything anew for that. Nobody should lose the page
        SystemClock.sleep(3000);
        assertFalse(activity.isDestroyed());
        assertTrue(Phone.get(() -> activity.current() instanceof PicturePage));
        Phone.shell("input keyevent KEYCODE_HOME");
        SystemClock.sleep(2500);
        Phone.picture("33c-home-screen");
    }

    @Test
    public void gd_screensaver() {
        MainActivity activity = Phone.open();
        Dreams.clear(Phone.CONTEXT);
        openPicture(activity);
        Phone.tap(words(R.string.more_short));
        Phone.tap(words(R.string.set_screensaver));
        Phone.see(words(R.string.dream_step), 20);
        Phone.picture("34-screensaver-step");
        Phone.comfortable(activity, "screensaver");
        Phone.tap(words(R.string.later));
        assertEquals(1, Dreams.all(Phone.CONTEXT).size());
        File kept = Dreams.all(Phone.CONTEXT).get(0);
        try {
            assertFalse("the prompt is in there", new String(Files.readAllBytes(kept.toPath()), StandardCharsets.ISO_8859_1).contains("sui_image_params"));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        // One more, next to the first one
        Phone.tap(words(R.string.more_short));
        Phone.tap(words(R.string.set_screensaver));
        Phone.tap(words(R.string.dream_add));
        Phone.wait("two pictures", 20, () -> Dreams.all(Phone.CONTEXT).size() == 2);
        SystemClock.sleep(500);
        Phone.shell("settings put secure screensaver_components " + Phone.CONTEXT.getPackageName() + "/.Dream");
        Phone.shell("settings put secure screensaver_enabled 1");
        android.util.Log.i("SwarmTest", "The app sees that it's the screensaver: " + Dreams.chosen(Phone.CONTEXT));
        // The way it happens on the bedside table: it's charging, and nobody touches it until the screen would go off
        String stay = Phone.shell("settings get global stay_on_while_plugged_in").trim(), off = Phone.shell("settings get system screen_off_timeout").trim();
        Phone.shell("settings put secure screensaver_activate_on_sleep 1");
        Phone.shell("settings put global animator_duration_scale 1");
        Phone.shell("settings put global stay_on_while_plugged_in 0");
        Phone.shell("settings put system screen_off_timeout 5000");
        String dreams = "";
        try {
            for (int i = 0; i < 40 && !dreams.contains("swarmui"); i++) {
                SystemClock.sleep(1500);
                dreams = Phone.shell("dumpsys dreams");
            }
            SystemClock.sleep(4000);
            Phone.picture("34b-screensaver");
            android.graphics.Bitmap one = Phone.TEST.getUiAutomation().takeScreenshot();
            SystemClock.sleep(6000);
            Phone.picture("34c-screensaver-later");
            android.graphics.Bitmap two = Phone.TEST.getUiAutomation().takeScreenshot();
            android.util.Log.i("SwarmTest", "Dreaming: " + dreams.contains("swarmui") + ", moving: " + !one.sameAs(two));
            if (dreams.contains("swarmui")) assertFalse("it stands still", one.sameAs(two));
        } finally {
            Phone.shell("settings put global animator_duration_scale 0");
            Phone.shell("settings put global stay_on_while_plugged_in " + stay);
            Phone.shell("settings put system screen_off_timeout " + off);
            Phone.shell("input keyevent KEYCODE_WAKEUP");
        }
        Phone.shell("input keyevent KEYCODE_BACK");
        SystemClock.sleep(1500);
        assertTrue(dreams + Phone.shell("dumpsys power"), dreams.contains("swarmui"));
        MainActivity again = Phone.open();
        ready();
        Phone.on(() -> again.open(new SettingsPage(again)));
        Phone.tapBegins(words(R.string.screensaver));
        Phone.see(words(R.string.dream_words));
        Phone.tap(words(R.string.dream_clear));
        Phone.wait("nothing left", 10, () -> Dreams.all(Phone.CONTEXT).isEmpty());
        Phone.shell("settings delete secure screensaver_components");
    }

    private static String set(String field) {
        return Phone.get(() -> swarm().choice.get(swarm().fields, field));
    }

    private static void chooses(String model, String... loras) {
        Phone.on(() -> {
            swarm().chooseModel(model);
            swarm().choice.loras.clear();
            for (String lora : loras) swarm().choice.loras.add(new io.github.eugeniusz_gienek.swarmui.swarm.Lora(lora, 0.8, 0));
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        SystemClock.sleep(900);
    }

    @Test
    public void fa_keywords() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        String cfg = set("cfgscale");
        Phone.on(() -> {
            Ui.keyboard(activity.getWindow().getDecorView(), false);
            swarm().choice.set(swarm().fields, "cfgscale", "7");
            activity.create().write(false, "a lake");
            activity.create().write(true, "");
        });
        try {
            chooses("demo/meadow-xl", "watercolor", "styles/ink-lines", "flux-grain");
            // What it looks like
            Phone.wait("the preview", 20, () -> Phone.get(() -> {
                for (View one : Phone.views()) if ((words(R.string.preview_picture) + ": watercolor").contentEquals(String.valueOf(one.getContentDescription()))) return ((android.widget.ImageView) one).getDrawable() != null;
                return false;
            }));
            Phone.wait("the words", 20, () -> Phone.has(words(R.string.cue_in, "watercolor painting")) && Phone.has(words(R.string.cue_in_negative, "clean, digital")));
            Phone.scrollTo("watercolor");
            Phone.picture("15c-keywords");
            Phone.comfortable(activity, "keywords");
            // One tap puts them in, another one takes them out
            Phone.tap(words(R.string.cue_in, "watercolor painting"));
            assertEquals("a lake, watercolor painting", set("prompt"));
            Phone.tap(words(R.string.cue_in_negative, "photo, sharp edges"));
            assertEquals("photo, sharp edges", set("negativeprompt"));
            Phone.tap(words(R.string.all));
            assertEquals("a lake, watercolor painting, ink lines, black and white", set("prompt"));
            Phone.scrollTo("watercolor");
            Phone.picture("15d-keywords-in");
            Phone.tap(words(R.string.cue_out, "watercolor painting"));
            assertEquals("a lake, ink lines, black and white", set("prompt"));
            // Typed or tapped, it knows
            Phone.type(words(R.string.prompt), "a lake, Watercolor Painting");
            Phone.wait("the sign", 10, () -> Phone.has(words(R.string.cue_out, "watercolor painting")) && Phone.has(words(R.string.cue_in, "ink lines")));
            // At CFG 1 the negative ones do nothing, and it says so
            Phone.on(() -> {
                Ui.keyboard(activity.getWindow().getDecorView(), false);
                swarm().choice.set(swarm().fields, "cfgscale", "1");
                swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
            });
            SystemClock.sleep(900);
            Phone.scrollTo(words(R.string.cue_out_negative, "photo, sharp edges"));
            Phone.picture("15e-keywords-cfg-1");
            Phone.tap(words(R.string.cue_out_negative, "photo, sharp edges"));
            Phone.see(words(R.string.negative_off_title));
            Phone.tap(words(R.string.got_it));
            assertEquals("photo, sharp edges", set("negativeprompt"));
            Phone.on(() -> {
                swarm().choice.set(swarm().fields, "cfgscale", "7");
                swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
            });
            SystemClock.sleep(900);
            // The one for Flux says that it doesn't fit, and what to do
            Phone.scrollTo("flux-grain");
            Phone.picture("15f-doesnt-fit");
            Phone.tap(words(R.string.no_fit));
            SystemClock.sleep(600);
            Phone.picture("15g-why-not");
            Phone.see(words(R.string.no_fit_words, "flux-grain", "Flux", "SDXL"));
            Phone.comfortable(activity, "doesn't fit");
            Phone.tap(words(R.string.remove));
            SystemClock.sleep(500);
            assertEquals(2, Phone.get(() -> swarm().choice.loras.size()).intValue());
            assertFalse(Phone.has(words(R.string.no_fit)));
            // Models have words as well, and with this one the LoRAs are wrong
            chooses("demo/dusk-flux", "watercolor", "flux-grain");
            Phone.wait("the model's words", 20, () -> Phone.has(words(R.string.cue_in, "dusk light")));
            assertTrue(Phone.has(words(R.string.no_fit)));
            Phone.tap(words(R.string.cue_in, "dusk light"));
            assertEquals("a lake, Watercolor Painting, dusk light", set("prompt"));
            Phone.picture("15h-model-keywords");
            // In the list as well, when it shows all of them
            Phone.tap(words(R.string.tab_models));
            Phone.tap("LoRA");
            Phone.see("flux-grain");
            Phone.tapBegins(Phone.CONTEXT.getString(R.string.fits, "").trim());
            Phone.see("watercolor");
            assertTrue(Phone.has(words(R.string.no_fit)));
            SystemClock.sleep(600);
            Phone.picture("15i-list-doesnt-fit");
            Phone.tap(words(R.string.tab_create));
        } finally {
            // The next ones go on with what was there before
            Phone.on(() -> {
                swarm().choice.set(swarm().fields, "cfgscale", cfg);
                activity.create().write(false, IDEA);
                activity.create().write(true, "");
            });
            chooses("demo/meadow-xl", "watercolor");
        }
    }

    @Test
    public void ha_editsModels() {
        MainActivity activity = Phone.open();
        ready();
        Phone.on(() -> activity.open(new ModelPage(activity, "LoRA", "flux-grain")));
        Phone.tap(words(R.string.edit_details));
        Phone.see(words(R.string.edit_model_words));
        SystemClock.sleep(600);
        Phone.picture("17b-edit-model");
        Phone.comfortable(activity, "edit a model");
        Phone.type(words(R.string.m_title), "Grain of " + Build.VERSION.SDK_INT);
        Phone.type(words(R.string.m_hint), "Not too much");
        Phone.type(words(R.string.m_weight), "0.65");
        Phone.type(words(R.string.negative_words), "plastic; neon");
        // Not lost by accident
        Phone.back();
        Phone.see(words(R.string.discard_ask));
        Phone.tap(words(R.string.cancel));
        Phone.tap(words(R.string.save));
        Phone.see("Grain of " + Build.VERSION.SDK_INT, 40);
        Phone.see("Not too much");
        Phone.picture("17c-edited-model");
        // What wasn't touched is still there
        Phone.see("Flux.1 LoRA");
        Phone.see("0.65");
        // SwarmUI has kept the negative ones in the hint
        assertTrue(Phone.has(words(R.string.cue_in_negative, "plastic")));
        assertTrue(Phone.has(words(R.string.cue_in_negative, "neon")));
        Phone.see("Negative: plastic; neon");
        Phone.tap(words(R.string.edit_details));
        Phone.see(words(R.string.edit_model_words));
        assertEquals("Not too much", ((android.widget.EditText) typed(words(R.string.m_hint))).getText().toString());
        assertEquals("plastic; neon", ((android.widget.EditText) typed(words(R.string.negative_words))).getText().toString());
        Phone.back();
    }

    private static void rename(String from, String to) {
        try {
            swarm().api.call("RenameModel", Json.of("oldName", from, "newName", to + ".safetensors", "subtype", "LoRA"), 60_000, null);
        } catch (io.github.eugeniusz_gienek.swarmui.net.Trouble e) {
            throw new AssertionError(e);
        }
    }

    private static View typed(String name) {
        for (View view : Phone.get(Phone::views)) if (view instanceof android.widget.EditText && name.contentEquals(String.valueOf(view.getContentDescription()))) return view;
        throw new AssertionError(name);
    }

    private static int[] box(View view) {
        return Phone.get(() -> {
            int[] at = new int[2];
            view.getLocationOnScreen(at);
            return new int[]{at[0], at[1], view.getWidth(), view.getHeight()};
        });
    }

    /** A prompt that's longer than its field, on a page that scrolls as well. */
    @Test
    public void hc_longPrompt() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        String before = Phone.get(() -> swarm().choice.get(swarm().fields, "prompt"));
        StringBuilder text = new StringBuilder();
        for (int i = 1; i <= 40; i++) text.append(i == 1 ? "" : "\n").append(i).append(": hills, one behind the other");
        try {
            Phone.on(() -> {
                activity.create().prompt(text.toString());
                Ui.keyboard(activity.getWindow().getDecorView(), false);
                View focus = activity.getWindow().getDecorView().findFocus();
                if (focus != null) focus.clearFocus();
            });
            SystemClock.sleep(800);
            android.widget.EditText prompt = (android.widget.EditText) typed(words(R.string.prompt));
            Phone.on(() -> prompt.requestRectangleOnScreen(new android.graphics.Rect(0, 0, prompt.getWidth(), prompt.getHeight()), true));
            SystemClock.sleep(500);
            Phone.see(words(R.string.prompt_all));
            int[] at = box(prompt);
            int x = at[0] + at[2] / 2, low = at[1] + at[3] * 3 / 4, high = at[1] + at[3] / 4;
            assertEquals(0, prompt.getScrollY());
            // Older Androids give the focus back to the first field
            boolean focused = Phone.get(prompt::hasFocus);
            // Up: the text moves and goes on for a while, the page doesn't
            Phone.swipe(x, low, x, high);
            SystemClock.sleep(700);
            int moved = Phone.get(prompt::getScrollY);
            assertTrue("moved by " + moved + " of " + (low - high), moved > (low - high) * 0.8);
            assertEquals(at[1], box(prompt)[1]);
            assertEquals("only looking at it isn't typing", focused, Phone.get(prompt::hasFocus));
            Phone.picture("06b-long-prompt");
            for (int i = 0; i < 12 && Phone.get(() -> prompt.canScrollVertically(1)); i++) Phone.swipe(x, low, x, high);
            assertFalse("the end", Phone.get(() -> prompt.canScrollVertically(1)));
            // At the end it's the page's turn
            assertEquals(at[1], box(prompt)[1]);
            Phone.swipe(x, low, x, high);
            int then = box(prompt)[1];
            assertTrue(at[1] + " " + then, then < at[1]);
            // Or all of it at once
            Phone.tap(words(R.string.prompt_all));
            SystemClock.sleep(800);
            assertFalse(Phone.get(() -> prompt.canScrollVertically(1) || prompt.canScrollVertically(-1)));
            assertTrue(Phone.get(() -> prompt.getLineCount() >= 40 && prompt.getHeight() >= 40 * prompt.getLineHeight()));
            Phone.scrollTo(words(R.string.prompt_less));
            Phone.picture("06c-whole-prompt");
            Phone.comfortable(activity, "whole prompt");
            Phone.tap(words(R.string.prompt_less));
            SystemClock.sleep(800);
            int back = box(prompt)[1];
            assertTrue("the prompt is on the screen: " + back, back > 0 && back < activity.getResources().getDisplayMetrics().heightPixels / 2);
            // With the keyboard all of the field is above it, and the cursor is where it's typed
            Phone.on(() -> {
                prompt.requestFocus();
                prompt.setSelection(prompt.length());
                Ui.keyboard(prompt, true);
            });
            SystemClock.sleep(2500);
            Phone.picture("06d-typing-a-long-prompt");
            int lines = Phone.get(prompt::getMaxLines);
            android.util.Log.i("SwarmTest", "With the keyboard there are " + lines + " lines, " + Phone.get(prompt::getHeight) + " of " + Phone.get(() -> ((View) prompt.getParent().getParent().getParent().getParent()).getHeight()));
            assertTrue(String.valueOf(lines), lines >= 4 && lines <= 12);
        } finally {
            Phone.on(() -> {
                Ui.keyboard(activity.getWindow().getDecorView(), false);
                activity.create().prompt(before);
            });
            SystemClock.sleep(800);
        }
    }

    /** What a picture was made with: to copy, to mark, and to take over one by one. */
    @Test
    public void ge_singleFields() {
        MainActivity activity = Phone.open();
        openPicture(activity);
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "11");
            swarm().choice.set(swarm().fields, "cfgscale", "3");
            swarm().tell(Swarm.CHOICE);
        });
        Phone.tap(words(R.string.details));
        Phone.see(words(R.string.select_text));
        SystemClock.sleep(600);
        Phone.picture("09b-details");
        Phone.comfortable(activity, "details");
        String steps = Phone.get(() -> ((PicturePage) activity.current()).shot().meta().params.optString("steps"));
        assertNotEquals("11", steps);
        Phone.tap(words(R.string.take_field_named, "Steps"));
        assertEquals(steps, Phone.get(() -> swarm().choice.get(swarm().fields, "steps")));
        assertEquals("3", Phone.get(() -> swarm().choice.get(swarm().fields, "cfgscale")));
        assertEquals(words(R.string.field_taken, "Steps"), String.valueOf(Ui.said));
        Phone.tap(words(R.string.take_field_named, "Resolution"));
        assertEquals("1152×896", Phone.get(() -> swarm().choice.size(swarm().fields)[0] + "×" + swarm().choice.size(swarm().fields)[1]));
        Phone.picture("09c-taken");
        Phone.tap(words(R.string.select_text));
        Phone.wait("all in one text", 10, () -> Phone.get(() -> {
            for (View view : Phone.views()) if (view instanceof android.widget.TextView && ((android.widget.TextView) view).isTextSelectable() && ((android.widget.TextView) view).getText().toString().matches("(?s)Prompt: .*Steps: " + steps + ".*")) return true;
            return false;
        }));
        Phone.picture("09d-select-text");
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "cfgscale", "7");
            swarm().tell(Swarm.CHOICE);
        });
    }

    private static boolean barsShown(MainActivity activity) {
        return Phone.get(() -> {
            View decor = activity.getWindow().getDecorView();
            if (Build.VERSION.SDK_INT >= 30) return decor.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.navigationBars()) && decor.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.statusBars());
            return (decor.getWindowSystemUiVisibility() & (View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN)) == 0;
        });
    }

    /** One tap and there's only the picture, one more and everything is back. */
    @Test
    public void gf_wholeScreen() {
        MainActivity activity = Phone.open();
        openPicture(activity);
        assertTrue(barsShown(activity));
        int x = activity.getResources().getDisplayMetrics().widthPixels / 2, y = activity.getResources().getDisplayMetrics().heightPixels / 2;
        Phone.touch(x, y);
        Phone.wait("no bars", 10, () -> !barsShown(activity));
        SystemClock.sleep(900);
        Phone.picture("08b-only-the-picture");
        Phone.touch(x, y);
        Phone.wait("the bars again", 10, () -> barsShown(activity));
        SystemClock.sleep(600);
        Phone.picture("08c-with-bars");
        Phone.comfortable(activity, "picture");
        Phone.touch(x, y);
        Phone.wait("no bars", 10, () -> !barsShown(activity));
        // Whoever leaves the picture gets them back in any case
        Phone.back();
        Phone.wait("the bars on the other page", 10, () -> barsShown(activity) && !Phone.get(() -> activity.current() instanceof PicturePage));
    }

    @Test
    public void gg_cutsOut() {
        MainActivity activity = Phone.open();
        openPicture(activity);
        int before = Phone.get(() -> swarm().items.size());
        String old = Phone.get(() -> swarm().items.get(0).src);
        Phone.tap(words(R.string.cut_out_short));
        Phone.wait("a picture without a background", 60, () -> Phone.get(() -> swarm().items.size() > before && swarm().items.get(0).done() && !swarm().generating()));
        assertNull(Phone.get(() -> swarm().problem));
        assertNotEquals(old, Phone.get(() -> swarm().items.get(0).src));
        SystemClock.sleep(1500);
        Phone.picture("10b-cut-out");
        Phone.tap(words(R.string.finished_picture));
        SystemClock.sleep(2000);
        Phone.picture("10c-cut-out-large");
        assertTrue("it's transparent", Phone.get(() -> {
            for (View view : Phone.views()) if (view instanceof ZoomView && ((ZoomView) view).getDrawable() instanceof android.graphics.drawable.BitmapDrawable) return ((android.graphics.drawable.BitmapDrawable) ((ZoomView) view).getDrawable()).getBitmap().hasAlpha();
            return false;
        }));
        // Nothing of what's set has changed, and the words are still known
        assertFalse(Phone.get(() -> "true".equals(swarm().choice.get(swarm().fields, "removebackground"))));
        assertTrue(Phone.get(() -> ((PicturePage) activity.current()).shot().meta().prompt().length() > 3));
        Phone.on(() -> {
            swarm().items.remove(0);
            swarm().shown = null;
        });
    }

    @Test
    public void ea_thisPhone() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        String before = Phone.get(() -> swarm().choice.get(swarm().fields, "aspectratio"));
        Phone.on(() -> {
            swarm().store.set("open resolution", true);
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
        SystemClock.sleep(600);
        Phone.scrollTo("Aspect Ratio");
        Phone.tapBegins("Aspect Ratio: ");
        Phone.see(words(R.string.phone_wide));
        Phone.picture("12i-this-phone");
        Phone.tap(words(R.string.phone_tall));
        int[] size = Phone.get(() -> swarm().choice.size(swarm().fields));
        android.graphics.Point screen = new android.graphics.Point();
        Phone.on(() -> activity.getWindowManager().getDefaultDisplay().getRealSize(screen));
        android.util.Log.i("SwarmTest", "This phone: " + screen.x + "×" + screen.y + " -> " + size[0] + "×" + size[1]);
        assertEquals((double) screen.x / screen.y, (double) size[0] / size[1], 0.02);
        assertEquals(1024 * 1024, size[0] * size[1], 1024 * 1024 * 0.05);
        Phone.wait("it says so", 10, () -> Phone.sees(words(R.string.phone_tall)));
        Phone.picture("12j-this-phone-chosen");
        Phone.comfortable(activity, "this phone");
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "aspectratio", before);
            swarm().tell(Swarm.FIELDS | Swarm.CHOICE);
        });
    }

    @Test
    public void ed_tokens() {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        String before = Phone.get(() -> swarm().choice.get(swarm().fields, "prompt"));
        Phone.on(() -> activity.create().prompt("a quiet valley in the evening, (unbelievably:1.3) soft light"));
        Phone.wait("the count", 15, () -> Phone.words().contains("/75"));
        Phone.picture("06e-token-count");
        String says = Phone.get(() -> {
            for (View view : Phone.views()) if (view instanceof android.widget.TextView && ((android.widget.TextView) view).getText().toString().endsWith("/75")) return ((android.widget.TextView) view).getText().toString();
            return "";
        });
        Phone.tap(says);
        Phone.see("valley", 15);
        Phone.see("1.30");
        SystemClock.sleep(500);
        Phone.picture("06f-tokens");
        Phone.comfortable(activity, "tokens");
        Phone.back();
        Phone.on(() -> activity.create().prompt(before));
    }

    private static void makesPicture() {
        int before = Phone.get(() -> swarm().items.size());
        Phone.on(() -> swarm().generate());
        Phone.wait("a picture with it", 90, () -> Phone.get(() -> swarm().problem != null || swarm().items.size() > before && swarm().items.get(0).done() && !swarm().generating()));
        assertNull(Phone.get(() -> swarm().problem == null ? null : swarm().problem.getMessage()));
    }

    /** A model that has just been downloaded, used right away. It also has to work in ComfyUI, not only in SwarmUI's list. */
    @Test
    public void hd_downloadAndUse() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        String name = "new-model-" + Build.VERSION.SDK_INT + "-1-5", before = Phone.get(() -> swarm().choice.get(swarm().fields, "model"));
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "steps", "5");
            activity.open(new DownloadPage(activity, "Stable-Diffusion", "http://127.0.0.1:8083/new-model.safetensors"));
        });
        // SwarmUI leaves out the dot, so the app has to do something about it before
        Phone.type(words(R.string.file_name), "new-model-" + Build.VERSION.SDK_INT + "-1.5");
        try {
            Phone.tap(words(R.string.download));
            // A small file can be there before anybody has seen this
            Phone.wait("the last step", 20, () -> Phone.sees(words(R.string.download_finishing)) || Phone.get(() -> swarm().downloads.here().get(0).state == Downloads.State.DONE));
            Phone.picture("17n-finishing");
            Phone.wait("it's there", 60, () -> Phone.get(() -> swarm().downloads.here().get(0).state == Downloads.State.DONE));
            Phone.tap(words(R.string.use));
            assertEquals(name, Phone.get(() -> swarm().choice.get(swarm().fields, "model")));
            Phone.see(name);
            assertFalse(Phone.sees(words(R.string.gone_choose)));
            makesPicture();
        } finally {
            Phone.on(() -> {
                swarm().chooseModel(before);
                for (Downloads.One one : swarm().downloads.here()) swarm().downloads.remove(one);
            });
            swarm().api.call("DeleteModel", "modelName", name, "subtype", "Stable-Diffusion");
            Phone.on(() -> swarm().refresh(false, changes -> { }));
            SystemClock.sleep(1500);
        }
    }

    /** From a link to a picture with it, and everything that can be in the way. */
    @Test
    public void hd_downloads() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        // The way it comes from a browser
        android.content.Intent shared = new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "Look: http://127.0.0.1:8083/slow/new-lora.safetensors");
        Phone.on(() -> Phone.TEST.callActivityOnNewIntent(activity, shared));
        Phone.see(words(R.string.download_from), 20);
        assertTrue(Phone.get(() -> activity.current() instanceof DownloadPage));
        Phone.tapBegins(words(R.string.m_kind) + ": ");
        Phone.tap("LoRA");
        Phone.type(words(R.string.file_name), "from the phone " + Build.VERSION.SDK_INT);
        SystemClock.sleep(500);
        Phone.picture("17g-download");
        Phone.comfortable(activity, "download");
        String name = "from_the_phone_" + Build.VERSION.SDK_INT;
        try {
            Phone.tap(words(R.string.download));
            Phone.wait("progress", 20, () -> Phone.get(() -> !swarm().downloads.here().isEmpty() && swarm().downloads.here().get(0).part > 0.1));
            Phone.picture("17h-downloading");
            Phone.wait("it's there", 60, () -> Phone.get(() -> swarm().downloads.here().get(0).state == Downloads.State.DONE));
            Phone.see(words(R.string.download_done));
            assertTrue(Phone.get(() -> swarm().fields.has("LoRA", name)));
            Phone.scrollTo(words(R.string.use));
            Phone.picture("17i-downloaded");
            Phone.comfortable(activity, "downloaded");
            Phone.tap(words(R.string.use));
            assertTrue(Phone.get(() -> swarm().choice.loras.stream().anyMatch(lora -> lora.name.equals(name))));
            assertTrue(Phone.get(() -> activity.current() instanceof CreatePage));
            makesPicture();
            // In the list of models it's there and new, without looking for it
            Phone.tap(words(R.string.tab_models));
            Phone.tap("LoRA");
            Phone.see(name, 20);
            Phone.see(words(R.string.is_new));
            Phone.see(words(R.string.download_done));
            Phone.picture("17j-in-the-list");
            Phone.tap(words(R.string.remove));
            Phone.wait("no card", 10, () -> !Phone.sees(words(R.string.download_done)));
        } finally {
            Phone.on(() -> swarm().choice.loras.removeIf(lora -> lora.name.equals(name)));
            swarm().api.call("DeleteModel", "modelName", name, "subtype", "LoRA");
        }
        // One that isn't allowed says what to do
        Phone.on(() -> activity.open(new DownloadPage(activity, "LoRA", "http://127.0.0.1:8083/locked/secret.safetensors")));
        Phone.tap(words(R.string.download));
        Phone.wait("no", 20, () -> Phone.get(() -> !swarm().downloads.here().isEmpty() && swarm().downloads.here().get(0).state == Downloads.State.FAILED));
        Phone.see(words(R.string.download_needs_key));
        Phone.picture("17k-needs-key");
        Phone.tap(words(R.string.remove));
        for (Object[] one : new Object[][]{{"https://huggingface.co/some/repo", R.string.repo_only}, {"https://civitai.com/images/1", R.string.not_a_model}, {"https://example.org/a.ckpt", R.string.pickle}}) {
            Phone.type(words(R.string.link), (String) one[0]);
            Phone.see(words((Integer) one[1]), 10);
        }
        Phone.back();
    }

    /** What CivitAI says, without asking it: that's somebody else's server. */
    @Test
    public void he_civitai() {
        MainActivity activity = Phone.open();
        ready();
        String json = "{'id':42,'name':'Ink lines','type':'LORA','creator':{'username':'somebody'},'tags':['ink'],'modelVersions':[{'id':7,'name':'v2.0','baseModel':'SDXL 1.0','trainedWords':['ink lines','paper'],"
                + "'files':[{'id':1,'name':'ink.safetensors','type':'Model','primary':true,'sizeKB':223000,'downloadUrl':'https://civitai.com/api/download/models/7','metadata':{'fp':'fp16'}},{'id':2,'name':'ink-full.safetensors','type':'Model','sizeKB':446000,'downloadUrl':'https://civitai.com/api/download/models/7?x=1','metadata':{'fp':'fp32'}}]},"
                + "{'id':6,'name':'v1.0','baseModel':'SD 1.5','files':[{'id':3,'name':'old.pt','type':'Model','downloadUrl':'https://civitai.com/api/download/models/6'}]}]}";
        DownloadPage page = Phone.get(() -> new DownloadPage(activity, null, null));
        Phone.on(() -> {
            activity.open(page);
            page.found(new io.github.eugeniusz_gienek.swarmui.swarm.Civitai(Json.read(json.replace((char) 39, (char) 34))));
            Ui.keyboard(activity.getWindow().getDecorView(), false);
        });
        Phone.see("ink lines; paper");
        Phone.see("SDXL 1.0");
        assertEquals("Ink_lines_-_v2-0", Phone.get(() -> ((android.widget.EditText) typedNow(words(R.string.file_name))).getText().toString()));
        SystemClock.sleep(900);
        Phone.picture("17l-civitai");
        Phone.comfortable(activity, "civitai");
        Phone.tap(words(R.string.version) + ": v2.0");
        Phone.tap("v1.0");
        Phone.see(words(R.string.nothing_to_download));
        // A key for the server, and away with it again
        Phone.scrollTo(words(R.string.key_for, "Hugging Face"));
        Phone.tap(words(R.string.key_for, "Hugging Face"));
        Phone.type(words(R.string.key_paste), "only-for-tests");
        Phone.picture("17m-key");
        Phone.tap(words(R.string.save));
        String since = words(R.string.key_since, "20");
        Phone.wait("there's a key", 20, () -> Phone.sees(since));
        Phone.tap(words(R.string.key_for, "Hugging Face"));
        Phone.tap(words(R.string.key_remove));
        Phone.wait("no key", 20, () -> !Phone.sees(since));
        Phone.back();
    }

    private static View typedNow(String name) throws Exception {
        for (View view : Phone.views()) if (view instanceof android.widget.EditText && name.contentEquals(String.valueOf(view.getContentDescription()))) return view;
        throw new AssertionError(name);
    }

    @Test
    public void ia_nickname() {
        MainActivity activity = Phone.open();
        ready();
        String before = Phone.get(() -> swarm().server.title()), own = Phone.get(() -> swarm().server.name);
        Phone.tap(before);
        Phone.tap(words(R.string.rename_server));
        Phone.type(words(R.string.name_hint), "The big one");
        Phone.picture("20b-nickname");
        Phone.tap(words(R.string.save));
        Phone.see("The big one");
        assertEquals("The big one", Phone.get(() -> swarm().store.current().name));
        assertEquals(Swarm.State.READY, Phone.get(() -> swarm().state));
        // And at the top of its connection, where one looks for it as well
        Phone.on(() -> activity.open(new ConnectPage(activity, swarm().server, null)));
        Phone.type(words(R.string.name_hint), "The bigger one");
        Phone.picture("20c-name-in-connection");
        Phone.back();
        Phone.see("The bigger one");
        Phone.on(() -> swarm().rename(swarm().server.id, own));
        Phone.see(before);
    }

    /** On the server somebody renames a LoRA, so one is gone and there's a new one. The app has to find that out itself. */
    @Test
    public void hb_modelsComeAndGo() {
        MainActivity activity = Phone.open();
        ready();
        String old = "styles/ink-lines", now = "styles/pencil-" + Build.VERSION.SDK_INT;
        Phone.on(() -> {
            swarm().choice.set(swarm().fields, "model", "demo/meadow-xl");
            swarm().choice.loras.clear();
            swarm().choice.loras.add(new io.github.eugeniusz_gienek.swarmui.swarm.Lora(old, 0.5, 0));
            swarm().tell(Swarm.CHOICE | Swarm.FIELDS);
            Ui.keyboard(activity.getWindow().getDecorView(), false);
        });
        Phone.see("ink-lines");
        assertFalse(Phone.sees(words(R.string.gone_lora)));
        Phone.tap(words(R.string.tab_models));
        Phone.tap("LoRA");
        Phone.see("ink-lines", 20);
        Phone.tap(words(R.string.tab_create));
        rename(old, now);
        try {
            // The server was asked a moment ago, and it isn't asked all the time
            SystemClock.sleep(31_000);
            Phone.tap(words(R.string.tab_models));
            Phone.see("pencil-", 40);
            Phone.wait("the old one is gone", 15, () -> !Phone.sees("ink-lines"));
            Phone.see(words(R.string.is_new));
            Phone.wait("a word about it", 10, () -> String.valueOf(Ui.said).equals(words(R.string.new_ones, "pencil-" + Build.VERSION.SDK_INT) + " · " + words(R.string.gone_ones, "ink-lines")));
            Phone.picture("17d-new-model");
            Phone.comfortable(activity, "new model");
            // Nothing else happens in the meantime, and it says so
            Phone.tap(words(R.string.more_actions));
            Phone.tap(words(R.string.refresh_lists));
            Phone.wait("nothing new", 40, () -> String.valueOf(Ui.said).equals(words(R.string.nothing_new)));
            Phone.tap(words(R.string.tab_create));
            Phone.see(words(R.string.gone_lora));
            Phone.scrollTo(words(R.string.gone_lora));
            Phone.picture("17e-gone-lora");
            Phone.comfortable(activity, "gone lora");
            Phone.on(() -> activity.open(new ModelPage(activity, "LoRA", old)));
            Phone.see(words(R.string.gone_title), 20);
            Phone.back();
            // The model as well, which it can't do without
            Phone.on(() -> {
                swarm().choice.set(swarm().fields, "model", "demo/was-here");
                swarm().tell(Swarm.CHOICE | Swarm.FIELDS);
            });
            Phone.see(words(R.string.gone_choose));
            Phone.tapBegins(words(R.string.generate));
            Phone.see(words(R.string.gone_title));
            Phone.picture("17f-gone-model");
            Phone.tap(words(R.string.choose_another));
            Phone.tap("meadow-xl");
            Phone.wait("the model", 10, () -> !Phone.sees(words(R.string.gone_choose)));
            int before = Phone.get(() -> swarm().items.size());
            Phone.tapBegins(words(R.string.generate));
            Phone.tap(words(R.string.go_without));
            Phone.wait("a picture without it", 60, () -> Phone.get(() -> swarm().items.size() > before && swarm().items.stream().allMatch(Generator.Item::done) && !swarm().generating()));
            assertTrue(Phone.get(() -> swarm().choice.loras.isEmpty()));
            assertNull(Phone.get(() -> swarm().problem));
        } finally {
            rename(now, old);
        }
    }

    /** It only says that the server keeps pictures if that's true. */
    @Test
    public void ib_whoKeepsPictures() {
        MainActivity activity = Phone.open();
        ready();
        String name = Phone.get(() -> swarm().server.title());
        Phone.on(() -> activity.open(new SettingsPage(activity)));
        Phone.see(Phone.CONTEXT.getString(R.string.not_on_server_words, name), 20);
        Phone.back();
        try {
            save(false);
            Phone.on(() -> activity.open(new SettingsPage(activity)));
            Phone.see(Phone.CONTEXT.getString(R.string.never_on_server_words, name), 20);
            // It says for which server that is
            Phone.see(words(R.string.for_server, name));
            Phone.see(words(R.string.for_app));
            Phone.scrollTo(words(R.string.not_on_server));
            Phone.picture("22b-server-keeps-nothing");
            Phone.comfortable(activity, "server keeps nothing");
        } finally {
            save(true);
        }
    }

    private static void save(boolean files) {
        try {
            swarm().api.call("ChangeUserSettings", Json.of("settings", Json.of("savefiles", files)), 20_000, null);
        } catch (io.github.eugeniusz_gienek.swarmui.net.Trouble e) {
            throw new AssertionError(e);
        }
    }

    /** What a phone writes into its photos and videos stays on the phone. */
    @Test
    public void ga_photosTellNothing() throws Exception {
        // Without a window the app counts as closed, and then it clears away what was picked
        Phone.open();
        ready();
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(64, 48, android.graphics.Bitmap.Config.ARGB_8888);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 48; y++) bitmap.setPixel(x, y, x < 32 ? 0xffff0000 : 0xff0000ff);
        // Which way it lies, its size when it's upright, and if the top left corner is red then
        int[][] ways = {{0, 64, 1}, {1, 64, 1}, {2, 64, 0}, {3, 64, 0}, {4, 64, 1}, {5, 48, 1}, {6, 48, 1}, {7, 48, 0}, {8, 48, 0}};
        for (int[] way : ways) {
            java.io.ByteArrayOutputStream plain = new java.io.ByteArrayOutputStream(), photo = new java.io.ByteArrayOutputStream();
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, plain);
            byte[] exif = Base64.decode(EXIF, Base64.DEFAULT);
            exif[49] = (byte) way[0];
            photo.write(plain.toByteArray(), 0, 2);
            photo.write(new byte[]{-1, -31, 0, (byte) (exif.length + 2)}, 0, 4);
            photo.write(exif, 0, exif.length);
            photo.write(plain.toByteArray(), 2, plain.size() - 2);
            // Like a "motion photo". Android 8 also doesn't look into files that are smaller than this
            photo.write(new byte[6000], 0, 6000);
            photo.write("Secret Video".getBytes(StandardCharsets.ISO_8859_1), 0, 12);
            File file = Inputs.fresh(Phone.CONTEXT, "in");
            Files.write(file.toPath(), photo.toByteArray());
            android.media.ExifInterface before = new android.media.ExifInterface(file.getPath());
            assertEquals("Secret Phone", before.getAttribute(android.media.ExifInterface.TAG_MODEL));
            assertTrue(before.getLatLong(new float[2]));
            Media media = Inputs.picture(Phone.CONTEXT, file, "photo.jpg");
            android.media.ExifInterface after = new android.media.ExifInterface(media.file.getPath());
            assertNull(after.getAttribute(android.media.ExifInterface.TAG_MODEL));
            assertNull(after.getAttribute(android.media.ExifInterface.TAG_DATETIME));
            assertFalse(after.getLatLong(new float[2]));
            String left = new String(Files.readAllBytes(media.file.toPath()), StandardCharsets.ISO_8859_1);
            assertFalse(left.contains("Exif") || left.contains("Secret"));
            assertFalse(file.exists());
            android.graphics.Bitmap upright = android.graphics.BitmapFactory.decodeFile(media.file.getPath());
            assertEquals("" + way[0], way[1], upright.getWidth());
            assertEquals("" + way[0], way[1], media.width);
            assertEquals("" + way[0], way[2] == 1, android.graphics.Color.red(upright.getPixel(4, 4)) > 128);
        }
        // A video that can be cleaned, and a sound that can't
        byte[] video = "\0\0\0\u000cftypisom\0\0\0\u001cmoov\0\0\0\u0014udtaSecretPlace!\0\0\0\u000emdatFrames".getBytes(StandardCharsets.ISO_8859_1);
        File film = new File(Phone.CONTEXT.getCacheDir(), "film.mp4"), song = new File(Phone.CONTEXT.getCacheDir(), "song.ogg");
        Files.write(film.toPath(), video);
        Files.write(song.toPath(), "OggS and so on, Secret Place".getBytes(StandardCharsets.ISO_8859_1));
        String sent = new String(Files.readAllBytes(Inputs.take(Phone.CONTEXT, android.net.Uri.fromFile(film)).file.toPath()), StandardCharsets.ISO_8859_1);
        assertTrue(sent.contains("Frames") && !sent.contains("Secret"));
        try {
            Inputs.take(Phone.CONTEXT, android.net.Uri.fromFile(song));
            org.junit.Assert.fail("Nobody was asked");
        } catch (Inputs.Telling e) {
            assertTrue(e.media.file.exists());
        }
        assertTrue(film.delete());
        // The clean-up after the start is for the last time, not for what has just come in
        File shared = new File(Phone.CONTEXT.getCacheDir(), "shared.png");
        try (java.io.OutputStream out = Files.newOutputStream(shared.toPath())) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
        File old = new File(new File(Phone.CONTEXT.getFilesDir(), "inputs"), "old.in");
        Files.write(old.toPath(), new byte[1]);
        // Android ends the old window a while after the new one is there, and that isn't the end of the app
        Phone.open();
        Phone.open();
        Media media = Inputs.take(Phone.CONTEXT, android.net.Uri.fromFile(shared));
        SystemClock.sleep(4000);
        assertTrue(media.file.exists());
        Inputs.tidy(Phone.CONTEXT, java.util.Collections.emptyList(), false);
        assertTrue(media.file.exists());
        assertFalse(old.exists());
        Inputs.tidy(Phone.CONTEXT, java.util.Collections.emptyList(), true);
        assertFalse(media.file.exists());
        assertTrue(shared.delete() && song.delete());
    }

    /** Other apps don't always say what they send, and now and then it isn't a picture. */
    @Test
    public void gb_sharedFromOtherApps() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        Phone.see("Core Parameters");
        // It only claims to be a video
        File picture = new File(Phone.CONTEXT.getCacheDir(), "picture.mp4"), film = new File(Phone.CONTEXT.getCacheDir(), "film.mp4"), song = new File(Phone.CONTEXT.getCacheDir(), "song.ogg");
        try (java.io.OutputStream out = Files.newOutputStream(picture.toPath())) {
            android.graphics.Bitmap.createBitmap(64, 48, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
        Files.write(film.toPath(), "\0\0\0\u000cftypisom\0\0\0\u000emdatFrames".getBytes(StandardCharsets.ISO_8859_1));
        Files.write(song.toPath(), "OggS and so on".getBytes(StandardCharsets.ISO_8859_1));
        send(activity, picture);
        Phone.see(words(R.string.what_with_picture));
        Phone.tap(words(R.string.close));
        for (File file : new File[]{film, song}) {
            send(activity, file);
            Phone.see(words(R.string.only_pictures));
            Phone.see(words(R.string.only_pictures_words));
            Phone.picture("29b-only-pictures");
            Phone.tap(words(R.string.close));
        }
        assertTrue(picture.delete() && film.delete() && song.delete());
    }

    private static void send(MainActivity activity, File file) {
        SystemClock.sleep(500);
        Phone.on(() -> InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, new android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/*")
                .putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.fromFile(file))));
    }

    /** Something that's open while the phone is turned gets its width anew. */
    @Test
    public void ma_turningPages() {
        MainActivity activity = Phone.open();
        ready();
        try {
            TestTurn.turn(true);
            SystemClock.sleep(2500);
            Phone.on(() -> {
                Ui.keyboard(activity.getWindow().getDecorView(), false);
                activity.open(new SettingsPage(activity));
            });
            Phone.see(words(R.string.privacy));
            Phone.fits("settings, sideways");
            TestTurn.turn(false);
            SystemClock.sleep(2500);
            Phone.fits("settings, turned upright");
            Phone.picture("28b-settings-turned");
            Phone.on(() -> new Sheet(activity).title("Turn me").words("These are quite a few words, so that they need all the room there is, and a bit more than that.").buttons("No", "Yes", () -> { }).show());
            Phone.see("Turn me");
            Phone.fits("menu, upright");
            TestTurn.turn(true);
            SystemClock.sleep(2500);
            Phone.fits("menu, turned sideways");
            TestTurn.turn(false);
            SystemClock.sleep(2500);
            Phone.fits("menu, turned upright");
            Phone.picture("28c-menu-turned");
        } finally {
            TestTurn.turn(false);
            Phone.on(() -> Sheet.forget(activity));
        }
    }

    /** An 11-inch tablet with 1200×1920, in the two sizes that makers choose for it. */
    @Test
    public void mb_tablet() {
        try {
            for (String density : new String[]{"240", "320"}) {
                Phone.shell("wm size 1200x1920");
                Phone.shell("wm density " + density);
                SystemClock.sleep(4000);
                MainActivity activity = Phone.open();
                ready();
                Phone.on(() -> {
                    Ui.keyboard(activity.getWindow().getDecorView(), false);
                    swarm().store.set(Store.HISTORY, true);
                    activity.create().write(false, IDEA);
                });
                chooses("demo/meadow-xl", "watercolor");
                makesPicture();
                for (boolean side : new boolean[]{false, true}) {
                    TestTurn.turn(side);
                    SystemClock.sleep(3000);
                    String where = "40-tablet-" + density + (side ? "-lying-" : "-standing-");
                    Phone.on(() -> activity.go(MainActivity.CREATE));
                    Phone.see(words(R.string.generate));
                    tablet(activity, where + "1-create");
                    Phone.on(() -> activity.go(MainActivity.GALLERY));
                    SystemClock.sleep(1500);
                    tablet(activity, where + "2-gallery");
                    Phone.on(() -> activity.go(MainActivity.MODELS));
                    Phone.see("meadow-xl");
                    tablet(activity, where + "3-models");
                    Phone.on(() -> activity.go(MainActivity.SERVER));
                    SystemClock.sleep(1000);
                    tablet(activity, where + "4-server");
                    Phone.on(() -> activity.open(new SettingsPage(activity)));
                    tablet(activity, where + "5-settings");
                    Phone.on(() -> activity.open(new HistoryPage(activity)));
                    Phone.see(IDEA);
                    tablet(activity, where + "6-history");
                    Phone.on(() -> activity.go(MainActivity.CREATE));
                    Phone.tap(words(R.string.finished_picture));
                    SystemClock.sleep(1000);
                    tablet(activity, where + "7-picture");
                    Phone.tap(words(R.string.details));
                    Phone.see(words(R.string.select_text));
                    SystemClock.sleep(600);
                    tablet(activity, where + "8-details");
                    Phone.on(() -> Sheet.forget(activity));
                }
                TestTurn.turn(false);
            }
        } finally {
            TestTurn.turn(false);
            Phone.shell("wm size reset");
            Phone.shell("wm density reset");
            SystemClock.sleep(4000);
            Phone.on(() -> {
                swarm().store.set(Store.HISTORY, false);
                History.get(Phone.CONTEXT).remove(one -> true, () -> { });
            });
        }
    }

    private static void tablet(MainActivity activity, String where) {
        SystemClock.sleep(500);
        Phone.picture(where, 0.4f);
        Phone.fits(where);
        Phone.comfortable(activity, where);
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

    /** Android's own question for the PIN, above whatever is there. */
    private static void pin() {
        SystemClock.sleep(2500);
        // After the phone's own lock, Android 8 has the focus on "Cancel". A finger would tap on the field
        if (Build.VERSION.SDK_INT < 30 && "com.android.settings".contentEquals(top())) focus(Phone.TEST.getUiAutomation().getRootInActiveWindow());
        Phone.shell("input text 1234");
        Phone.shell("input keyevent 66");
        SystemClock.sleep(1500);
    }

    private static void comeBack() {
        Phone.shell("am start -n " + Phone.CONTEXT.getPackageName() + "/" + MainActivity.class.getName());
        SystemClock.sleep(1500);
    }

    private static void leaveAndComeBack() {
        Phone.shell("input keyevent 3");
        SystemClock.sleep(1500);
        comeBack();
    }

    private static void locked(MainActivity activity) {
        // Up to Android 10 the question for the PIN is a page of Android's own that covers the app and its lock
        Phone.wait("the lock", 15, () -> Build.VERSION.SDK_INT < 30 ? Phone.get(activity::locked) && "com.android.settings".contentEquals(top()) : Phone.sees(words(R.string.unlock)));
    }

    /** The app that's in front. */
    private static CharSequence top() {
        android.view.accessibility.AccessibilityNodeInfo root = Phone.TEST.getUiAutomation().getRootInActiveWindow();
        return root == null ? "" : String.valueOf(root.getPackageName());
    }

    private static void unlocks(MainActivity activity, String then) {
        locked(activity);
        assertFalse(Phone.words(), Phone.sees(then));
        for (int go = 1; ; go++) {
            pin();
            for (int i = 0; i < 12 && !(!Phone.sees(words(R.string.unlock)) && Phone.sees(then)); i++) SystemClock.sleep(500);
            if (!Phone.sees(words(R.string.unlock)) && Phone.sees(then)) return;
            android.util.Log.e("SwarmTest", "Try " + go + ", in front: " + top() + ", locked: " + Phone.get(activity::locked) + ", it says: " + says(Phone.TEST.getUiAutomation().getRootInActiveWindow()));
            assertTrue("It doesn't open", go < 3);
        }
    }

    private static boolean focus(android.view.accessibility.AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (String.valueOf(node.getClassName()).endsWith("EditText")) return node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS);
        for (int i = 0; i < node.getChildCount(); i++) if (focus(node.getChild(i))) return true;
        return false;
    }

    /** All the words in another app's window, and what has the focus. */
    private static String says(android.view.accessibility.AccessibilityNodeInfo node) {
        if (node == null) return "";
        StringBuilder all = new StringBuilder();
        if (node.getText() != null || node.isFocused()) all.append('[').append(node.getClassName()).append(node.isFocused() ? ", focused: " : ": ").append(node.getText()).append("] ");
        for (int i = 0; i < node.getChildCount(); i++) all.append(says(node.getChild(i)));
        return all.toString();
    }

    /** As somebody would try it out: switch it on, look at another app, lock the phone. */
    @Test
    public void n_lock() {
        Phone.shell("locksettings set-pin 1234");
        try {
            SystemClock.sleep(1000);
            MainActivity activity = Phone.open();
            ready();
            Phone.on(() -> {
                Ui.keyboard(activity.getWindow().getDecorView(), false);
                activity.open(new SettingsPage(activity));
            });
            // Not without the owner
            Phone.tap(words(R.string.lock));
            SystemClock.sleep(2500);
            Phone.shell("input keyevent 4");
            SystemClock.sleep(1000);
            Phone.shell("input keyevent 4");
            SystemClock.sleep(1000);
            assertFalse(Phone.get(() -> swarm().store.is(Store.LOCK, false)));
            if (!Phone.sees(words(R.string.privacy))) Phone.on(() -> activity.open(new SettingsPage(activity)));
            Phone.tap(words(R.string.lock));
            pin();
            Phone.wait("the lock is on", 15, () -> Phone.get(() -> swarm().store.is(Store.LOCK, false)));
            Phone.see(words(R.string.lock_now));
            Phone.scrollTo(words(R.string.lock_after));
            Phone.picture("29c-lock-settings");
            Phone.comfortable(activity, "lock settings");
            // Only a moment in another app
            leaveAndComeBack();
            locked(activity);
            SystemClock.sleep(1500);
            Phone.picture("29-locked");
            if (Build.VERSION.SDK_INT >= 30) {
                // Not now. Then there's a button to go on with
                Phone.shell("input keyevent 4");
                SystemClock.sleep(1200);
                Phone.picture("29d-lock");
                Phone.tap(words(R.string.unlock));
            }
            unlocks(activity, words(R.string.privacy));
            // The phone was locked while the app was there
            Phone.shell("input keyevent 223");
            SystemClock.sleep(2500);
            Phone.shell("input keyevent 224");
            SystemClock.sleep(1000);
            Phone.shell("wm dismiss-keyguard");
            pin();
            Phone.wait("the phone", 15, () -> !Phone.CONTEXT.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked());
            unlocks(activity, words(R.string.privacy));
            // A menu is a window of its own, and it mustn't stay above the lock
            Phone.on(() -> new Sheet(activity).title("Between us").words("Nobody else reads this").show());
            Phone.see("Between us");
            leaveAndComeBack();
            unlocks(activity, "Between us");
            Phone.on(() -> Sheet.forget(activity));
            // Another app shares something while it's locked
            Phone.shell("input keyevent 3");
            SystemClock.sleep(1500);
            comeBack();
            locked(activity);
            Phone.on(() -> new Sheet(activity).title("From elsewhere").show());
            SystemClock.sleep(500);
            assertFalse(Phone.sees("From elsewhere"));
            unlocks(activity, "From elsewhere");
            Phone.on(() -> Sheet.forget(activity));
            // Back from picking a picture, nobody has to unlock
            Phone.on(() -> activity.pick("image/*", uri -> { }));
            SystemClock.sleep(3000);
            Phone.shell("input keyevent 4");
            SystemClock.sleep(1500);
            Phone.see(words(R.string.privacy));
            assertFalse(Phone.sees(words(R.string.unlock)));
            // With more patience, another app is fine, but the screen off isn't
            Phone.tap(words(R.string.lock_now));
            Phone.tap(words(R.string.lock_minute));
            leaveAndComeBack();
            Phone.see(words(R.string.privacy));
            assertFalse(Phone.sees(words(R.string.unlock)));
            Phone.shell("input keyevent 3");
            SystemClock.sleep(1000);
            Phone.shell("input keyevent 223");
            SystemClock.sleep(2500);
            Phone.shell("input keyevent 224");
            SystemClock.sleep(1000);
            Phone.shell("wm dismiss-keyguard");
            pin();
            comeBack();
            unlocks(activity, words(R.string.privacy));
            // Another theme is no reason to ask
            Phone.on(activity::recreate);
            SystemClock.sleep(2500);
            assertFalse(Phone.sees(words(R.string.unlock)));
        } finally {
            Phone.on(() -> {
                swarm().store.set(Store.LOCK, false);
                swarm().store.set(Lock.AFTER, "0");
            });
            Phone.shell("locksettings clear --old 1234");
        }
    }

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
    /** The very same view, not one that looks like it. */
    private static View note(String words) {
        return Phone.get(() -> {
            for (View one : Phone.views()) if (one instanceof android.widget.TextView && ((android.widget.TextView) one).getText().toString().equals(words)) return one;
            return null;
        });
    }

    /** While the app tries again and again, nothing may flash. */
    private static void stands(Door door, String words, int tries) {
        Phone.see(words, 30);
        View note = note(words);
        assertNotNull(note);
        int until = door.knocks.get() + tries;
        long end = SystemClock.uptimeMillis() + 60_000;
        while (door.knocks.get() < until) {
            assertTrue("tries again", SystemClock.uptimeMillis() < end);
            assertTrue(words + " stays", Phone.get(() -> note.isAttachedToWindow() && note.isShown()));
            SystemClock.sleep(30);
        }
        SystemClock.sleep(300);
        assertTrue(words + " still stays", Phone.get(() -> note.isAttachedToWindow() && note.isShown()));
    }

    /** After those that need the pictures made before, because another server has none of them. */
    @Test
    public void lo_waitsForTheServer() throws Exception {
        MainActivity activity = Phone.open();
        ready();
        String home = Phone.get(() -> swarm().server.id);
        Door door = new Door(HOME, 7801);
        try {
            Phone.on(() -> {
                Server one = Store.fresh();
                one.name = "Attic";
                one.base = "http://127.0.0.1:" + door.port;
                swarm().store.keep(one);
                swarm().connect(one);
            });
            Phone.wait("the server behind the door", 40, () -> Phone.get(() -> swarm().state == Swarm.State.READY));
            Phone.see("Core Parameters");
            Phone.on(() -> Ui.keyboard(activity.getWindow().getDecorView(), false));
            // SwarmUI is turned off, only the proxy still answers
            door.off();
            Phone.on(() -> swarm().visible(true));
            String off = words(R.string.t_gateway);
            Phone.see(off, 30);
            Phone.see(words(R.string.a_gateway));
            Phone.see(words(R.string.keeps_trying));
            long before = Phone.get(() -> swarm().tried);
            stands(door, off, 3);
            assertTrue("says when", Phone.get(() -> swarm().tried) > before);
            Phone.picture("26h-server-off");
            Phone.comfortable(activity, "server off");
            // Trying by hand doesn't take it away either
            View note = note(off);
            int knocks = door.knocks.get();
            Phone.tap(words(R.string.try_again));
            Phone.wait("a try", 10, () -> door.knocks.get() > knocks);
            SystemClock.sleep(300);
            assertTrue(Phone.get(note::isAttachedToWindow));
            // One card, wherever one goes
            for (int tab : new int[]{R.string.tab_gallery, R.string.tab_models, R.string.tab_server}) {
                Phone.tap(words(tab));
                if (tab == R.string.tab_server) stands(door, off, 2);
                SystemClock.sleep(700);
                Phone.picture("26i-off-" + (tab == R.string.tab_gallery ? "gallery" : tab == R.string.tab_models ? "models" : "server"));
            }
            Phone.tap(words(R.string.tab_create));
            Phone.see(off);
            // It has started. Nobody touches the phone
            door.on();
            Phone.wait("the server again", 30, () -> Phone.get(() -> swarm().state == Swarm.State.READY));
            SystemClock.sleep(500);
            assertFalse(Phone.sees(off));
            Phone.see("Core Parameters");
            // Without a proxy it looks different on the inside, but it's the same for whoever reads it
            door.close();
            Phone.on(() -> swarm().visible(true));
            Phone.see(words(R.string.a_off), 30);
            Phone.see(off);
            Phone.picture("26j-off-without-proxy");
            // At the start of the app, with nothing but a server that's off
            Phone.on(() -> {
                Server attic = swarm().server;
                for (Server one : swarm().store.servers()) if (one.id.equals(home)) swarm().connect(one);
                swarm().connect(attic);
            });
            Phone.see(words(R.string.a_off), 30);
            Phone.tap(words(R.string.tab_gallery));
            Phone.see(off);
            Phone.tap(words(R.string.tab_models));
            Phone.see(off);
            Phone.picture("26k-off-from-the-start");
            Phone.tap(words(R.string.tab_create));
        } finally {
            door.close();
            Phone.on(() -> {
                for (Server one : swarm().store.servers()) {
                    if (one.name.equals("Attic")) swarm().forget(one);
                }
                for (Server one : swarm().store.servers()) if (one.id.equals(home)) swarm().connect(one);
            });
        }
        ready();
    }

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
                if (Phone.get(() -> swarm().items.isEmpty())) makesPicture();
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
                Phone.back();
                Phone.on(() -> activity.go(MainActivity.CREATE));
                String steps = Phone.get(() -> swarm().fields.get("steps").name);
                android.util.Log.i("SwarmTest", tag + ": " + steps + ", " + Phone.get(() -> swarm().fields.get("cfgscale").name));
                assertEquals(tag, tag.equals("en"), steps.equals("Steps"));
                shownSlider(activity, steps);
                Phone.picture("32b-" + tag + "-fields", 0.25f);
                Phone.comfortable(activity, tag + " fields");
                Phone.tap(steps);
                Phone.see(tag.equals("en") ? "Diffusion works by" : activity.getString(R.string.called_in_swarm, "Steps"));
                Phone.picture("32c-" + tag + "-explained", 0.25f);
                Phone.comfortable(activity, tag + " explained");
                Phone.back();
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
