package io.github.eugeniusz_gienek.swarmui.swarm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Which models, LoRAs, wildcards and so on the server has got since the last time, and which are gone. */
public final class Changes {
    public static final String WILDCARDS = "Wildcards";
    /** By type, like "LoRA". Only types where something has happened are in there. */
    public final Map<String, List<String>> added = new TreeMap<>(), gone = new TreeMap<>();

    public Changes(Fields before, Fields now) {
        if (before == null || now == null) return;
        Set<String> types = new TreeSet<>(before.models.keySet());
        types.addAll(now.models.keySet());
        for (String type : types) compare(type, before.modelsOf(type), now.modelsOf(type));
        compare(WILDCARDS, before.wildcards, now.wildcards);
    }

    private void compare(String type, Collection<String> before, Collection<String> now) {
        List<String> more = without(now, before), less = without(before, now);
        if (!more.isEmpty()) added.put(type, more);
        if (!less.isEmpty()) gone.put(type, less);
    }

    private static List<String> without(Collection<String> some, Collection<String> others) {
        Set<String> known = new HashSet<>(others);
        List<String> left = new ArrayList<>();
        for (String one : some) if (!known.contains(one)) left.add(one);
        return left;
    }

    public boolean any() {
        return !added.isEmpty() || !gone.isEmpty();
    }

    /** All of them, whatever they are. */
    public static List<String> names(Map<String, List<String>> some) {
        List<String> all = new ArrayList<>();
        for (List<String> names : some.values()) all.addAll(names);
        return all;
    }
}
