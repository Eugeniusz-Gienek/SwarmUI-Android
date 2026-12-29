package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** The names of the fields in other languages, as they are in the app. */
public class WordsTest {
    private static final String[] LANGUAGES = {"pl", "uk", "de", "es", "fr", "pt", "fi"};

    private static File file(String folder) {
        // Gradle runs this in app/, others in the folder above
        File here = new File("src/main/res/" + folder + "/fields.txt");
        return here.exists() ? here : new File("app/" + here.getPath());
    }

    private static Words words(String language) throws IOException {
        return Words.read(new ByteArrayInputStream(Files.readAllBytes(file("raw-" + language).toPath())));
    }

    private static Fields fields() {
        JSONObject steps = Json.of("id", "steps", "name", "Steps", "type", "integer", "group", "coreparameters", "visible", true, "description", "How often.");
        JSONObject ratio = Json.of("id", "aspectratio", "name", "Aspect Ratio", "type", "dropdown", "group", "coreparameters", "visible", true, "values", new JSONArray().put("1:1").put("Custom"),
                "value_names", new JSONArray().put("1:1 (Square)").put("Custom"));
        JSONObject newer = Json.of("id", "brandnew", "name", "Brand New", "type", "integer", "visible", true);
        return new Fields(Json.of("groups", new JSONArray().put(Json.of("id", "coreparameters", "name", "Core Parameters", "description", "Fundamental.")), "list", new JSONArray().put(steps).put(ratio).put(newer)));
    }

    @Test
    public void everyLanguageHasTheSame() throws IOException {
        Set<String> first = null;
        for (String language : LANGUAGES) {
            Set<String> keys = new TreeSet<>();
            for (String line : Files.readAllLines(file("raw-" + language).toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith("#")) continue;
                String[] parts = line.split("\\|", -1);
                assertEquals(language + ": " + line, 2, parts.length);
                assertTrue(language + ": " + line, parts[0].matches("[NVA] .+") && !parts[1].trim().isEmpty() && parts[1].equals(parts[1].trim()));
                assertTrue(language + " twice: " + line, keys.add(parts[0]));
            }
            if (first == null) first = keys;
            assertEquals(language, first, keys);
        }
        assertSame(Words.NONE, Words.read(new ByteArrayInputStream(Files.readAllBytes(file("raw").toPath()))));
    }

    @Test
    public void callsThemByTheirNames() throws IOException {
        Fields fields = fields();
        fields.say(words("pl"));
        Param steps = fields.get("steps"), ratio = fields.get("aspectratio"), newer = fields.get("brandnew");
        assertEquals("Kroki", steps.name);
        assertEquals("Steps", steps.english);
        assertTrue(steps.about.contains("Turbo"));
        assertEquals("Podstawowe", steps.group.name);
        assertEquals("1:1 (kwadrat)", ratio.nameOf("1:1"));
        assertEquals("Własne", ratio.nameOf("Custom"));
        // What the app doesn't know stays as the server says it
        assertEquals("Brand New", newer.name);
        assertNull(newer.about);
        // Found by both names, and what's sent stays the same
        Choice choice = new Choice();
        for (String wanted : new String[]{"kroki", "steps", "podstawowe", "core param"}) assertTrue(wanted, choice.shown(fields, steps, Collections.emptyList(), false, wanted));
        assertFalse(choice.shown(fields, newer, Collections.emptyList(), false, "kroki"));
        assertEquals("Custom", ratio.values.get(1));
        // And back again
        fields.say(Words.NONE);
        assertEquals("Steps", steps.name);
        assertNull(steps.about);
        assertEquals("Custom", ratio.nameOf("Custom"));
    }
}
