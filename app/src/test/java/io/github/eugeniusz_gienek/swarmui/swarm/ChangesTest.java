package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ChangesTest {
    private static JSONArray models(String... names) {
        JSONArray all = new JSONArray();
        for (String name : names) all.put(new JSONArray().put(name + ".safetensors").put("stable-diffusion-xl-v1-base"));
        return all;
    }

    private static Fields fields(JSONArray models, JSONArray loras, String... wildcards) {
        JSONArray list = new JSONArray()
                .put(Json.of("id", "model", "name", "Model", "type", "model", "subtype", "Stable-Diffusion", "default", ""))
                .put(Json.of("id", "refinermodel", "name", "Refiner Model", "type", "model", "subtype", "Stable-Diffusion", "default", "(Use Base)", "toggleable", true))
                .put(Json.of("id", "vae", "name", "VAE", "type", "model", "subtype", "VAE", "default", "None"));
        JSONObject lists = new JSONObject();
        if (models != null) Json.put(lists, "Stable-Diffusion", models);
        if (loras != null) Json.put(lists, "LoRA", loras);
        return new Fields(Json.of("groups", new JSONArray(), "list", list, "models", lists, "wildcards", new JSONArray(Arrays.asList(wildcards))));
    }

    @Test
    public void seesWhatCameAndWhatWent() {
        Fields before = fields(models("a", "b"), models("x"), "weather"), now = fields(models("b", "sub/c", "d"), models("x"));
        Changes changes = new Changes(before, now);
        assertTrue(changes.any());
        assertEquals("{Stable-Diffusion=[sub/c, d]}", changes.added.toString());
        assertEquals("{Stable-Diffusion=[a], Wildcards=[weather]}", changes.gone.toString());
        assertEquals(Arrays.asList("sub/c", "d"), Changes.names(changes.added));
        assertNotEquals(before.mark, now.mark);
        Fields same = fields(models("a", "b"), models("x"), "weather");
        assertFalse(new Changes(before, same).any());
        assertEquals(before.mark, same.mark);
        // Nothing to compare with yet, so nothing is new
        assertFalse(new Changes(null, now).any());
    }

    @Test
    public void knowsWhatIsChosenButGone() {
        Fields before = fields(models("a", "b"), models("x", "y")), now = fields(models("b"), models("y"));
        Choice choice = new Choice();
        choice.set(before, "model", "a");
        choice.loras.add(new Lora("x", 1, 0));
        choice.loras.add(new Lora("y", 1, 0));
        choice.set(before, "refinermodel", "a");
        choice.set(before, "vae", "None");
        List<String> none = Collections.emptyList();
        assertEquals(none, choice.gone(before, none));
        // The refiner's model isn't switched on, so it doesn't matter that it's gone
        assertEquals(Arrays.asList("a", "x"), choice.gone(now, none));
        choice.turn(now.get("refinermodel"), true);
        assertEquals(Arrays.asList("a", "x", "a"), choice.gone(now, none));
        choice.leaveOutGone(now);
        assertEquals(Collections.singletonList("a"), choice.gone(now, none));
        assertEquals("a", choice.get(now, "model"));
        assertEquals("(Use Base)", choice.get(now, "refinermodel"));
        assertEquals(1, choice.loras.size());
        choice.set(now, "model", "b");
        assertEquals(none, choice.gone(now, none));
        // A server that doesn't say what it has
        Fields silent = fields(null, null);
        assertEquals(none, choice.gone(silent, none));
    }
}
