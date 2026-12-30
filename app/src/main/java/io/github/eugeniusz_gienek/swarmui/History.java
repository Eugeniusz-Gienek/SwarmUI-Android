package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.util.AtomicFile;

import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What somebody has generated with, if they want that to be kept: only words, no pictures. It's one encrypted file with a key of its own. When
 * nothing is left in it, the key goes as well. Everything here is for the main thread, the file is read and written elsewhere.
 */
final class History {
    /** The oldest ones make room. */
    static final int MOST = 300;
    /** Longer than any prompt, but not a whole book. */
    private static final int LONG = 20_000;
    private static History only;

    /** A prompt and the negative one that belongs to it. */
    static final class One {
        final String prompt, negative;
        final long time;

        One(String prompt, String negative, long time) {
            this.prompt = prompt;
            this.negative = negative;
            this.time = time;
        }

        boolean same(String prompt, String negative) {
            return this.prompt.equals(prompt) && this.negative.equals(negative);
        }
    }

    private final AtomicFile file;
    private final Safe safe = new Safe("history");
    /** One after the other, so that an older state never overwrites a newer one. */
    private final ExecutorService line = Executors.newSingleThreadExecutor(run -> new Thread(run, "history"));
    /** The newest first, or null as long as nobody has asked. */
    private List<One> all;
    private final List<Consumer<List<One>>> asking = new ArrayList<>();

    static History get(Context context) {
        if (only == null) only = new History(context.getApplicationContext());
        return only;
    }

    private History(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "history"));
    }

    void read(Consumer<List<One>> then) {
        if (all != null) {
            then.accept(new ArrayList<>(all));
            return;
        }
        asking.add(then);
        if (asking.size() > 1) return;
        line.execute(() -> {
            List<One> there = load();
            Work.MAIN.post(() -> {
                all = there;
                List<Consumer<List<One>>> now = new ArrayList<>(asking);
                asking.clear();
                for (Consumer<List<One>> one : now) one.accept(new ArrayList<>(all));
            });
        });
    }

    void add(String prompt, String negative) {
        String plus = prompt.trim(), minus = negative.trim();
        if (plus.isEmpty() && minus.isEmpty() || plus.length() + minus.length() > LONG) return;
        long time = System.currentTimeMillis();
        read(there -> {
            // The same one again only comes to the top
            all.removeIf(one -> one.same(plus, minus));
            all.add(0, new One(plus, minus, time));
            while (all.size() > MOST) all.remove(all.size() - 1);
            write();
        });
    }

    void remove(Predicate<One> which, Runnable then) {
        read(there -> {
            if (all.removeIf(which)) write();
            then.run();
        });
    }

    /** The app is closed. What's kept is in the file, so nothing has to stay in the memory. */
    void closed() {
        if (asking.isEmpty()) all = null;
    }

    private void write() {
        List<One> now = new ArrayList<>(all);
        line.execute(() -> {
            if (now.isEmpty()) {
                file.delete();
                safe.forget();
            } else {
                save(now);
            }
        });
    }

    private List<One> load() {
        List<One> all = new ArrayList<>();
        if (!file.getBaseFile().exists()) return all;
        try {
            JSONObject kept = Json.read(safe.unlock(new String(file.readFully(), StandardCharsets.US_ASCII)));
            if (kept != null) for (JSONObject one : Json.objects(kept.optJSONArray("all"))) all.add(new One(Json.text(one, "prompt", ""), Json.text(one, "negative", ""), one.optLong("time")));
        } catch (IOException e) {
            android.util.Log.w("SwarmUI", "Can't read the history", e);
        }
        return all;
    }

    private void save(List<One> all) {
        JSONArray list = new JSONArray();
        for (One one : all) list.put(Json.of("prompt", one.prompt, "negative", one.negative, "time", one.time));
        String locked = safe.lock(Json.of("all", list).toString());
        // Without a key there's nothing to do. Better what was there before than nothing, and never in the open
        if (locked.isEmpty()) return;
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(locked.getBytes(StandardCharsets.US_ASCII));
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            android.util.Log.w("SwarmUI", "Can't write the history", e);
        }
    }
}
