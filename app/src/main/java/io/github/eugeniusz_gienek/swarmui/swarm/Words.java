package io.github.eugeniusz_gienek.swarmui.swarm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * What SwarmUI's fields are called in another language, as far as the app knows them. The fields themselves still come from the server, so
 * new ones and those of extensions are there as well, only with the name that the server gives them.
 */
public final class Words {
    /** As the server says it. */
    public static final Words NONE = new Words();

    private final Map<String, String> names = new HashMap<>(), values = new HashMap<>(), about = new HashMap<>();

    private Words() {
    }

    /** Reads lines like "N Steps|Kroki". N is a name, V a value in a list, and A explains the field with this id, or the group if there's a = before it. */
    public static Words read(InputStream in) throws IOException {
        Words words = new Words();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        for (String line; (line = reader.readLine()) != null; ) {
            int cut = line.indexOf('|');
            if (line.startsWith("#") || cut < 3) continue;
            Map<String, String> to = line.charAt(0) == 'N' ? words.names : line.charAt(0) == 'V' ? words.values : words.about;
            to.put(line.substring(2, cut), line.substring(cut + 1));
        }
        return words.names.isEmpty() ? NONE : words;
    }

    public String name(String english) {
        return names.getOrDefault(english, english);
    }

    public String value(String english) {
        return values.getOrDefault(english, english);
    }

    /** What a field does, in a few words. Null if only the server knows. */
    public String about(String id) {
        return about.get(id);
    }
}
