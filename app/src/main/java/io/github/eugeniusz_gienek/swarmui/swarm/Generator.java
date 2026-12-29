package io.github.eugeniusz_gienek.swarmui.swarm;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lets SwarmUI generate and listens to how it's going. New wishes go over the same websocket while it's open, the way the web
 * interface does it. All news come from a background thread.
 */
public final class Generator {
    /** One picture (or video, or sound) of a generation. */
    public static final class Item {
        /** Unique within this app. */
        public final String key;
        public volatile String metadata;
        /** From 0 to 1: the whole thing, and the step it's at. */
        public volatile float overall, current;
        /** The latest look at an unfinished picture, or null. */
        public volatile byte[] preview;
        /** Where the finished one is (View/... or data:...), or null. */
        public volatile String src;
        public volatile boolean failed;
        /** Counts up with every change that can be seen. */
        public volatile int change;
        public final long since = System.currentTimeMillis();
        public volatile long took;

        Item(String key) {
            this.key = key;
        }

        public boolean done() {
            return src != null;
        }

        public boolean busy() {
            return src == null && !failed;
        }
    }

    public interface Listener {
        void added(Item item);

        void changed(Item item);

        void removed(Item item);

        /** waiting is how many are still to come. */
        void status(int waiting, int live, int loading, JSONObject backend, List<String> features);

        /** Something went wrong. The others may go on. */
        void trouble(Trouble trouble);

        /** Nothing left to do. */
        void idle();
    }

    private final Api api;
    private final Listener listener;
    private final ExecutorService worker = Executors.newCachedThreadPool(run -> {
        Thread thread = new Thread(run, "generator");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Item> items = new HashMap<>();
    private Api.Line line;
    private int running;
    private long last;
    private volatile boolean interrupted;
    /** The proxy lets no websockets through. Then it goes without previews. */
    public volatile boolean blind;

    public Generator(Api api, Listener listener) {
        this.api = api;
        this.listener = listener;
    }

    public synchronized boolean busy() {
        return running > 0;
    }

    /** Asks for this. What comes of it, the listener hears. */
    public void generate(JSONObject request) {
        synchronized (this) {
            running++;
            interrupted = false;
        }
        worker.execute(() -> {
            try {
                if (blind) plain(request);
                else listen(request);
            } catch (Trouble e) {
                if (e.kind == Trouble.Kind.NO_SOCKET && !blind) {
                    blind = true;
                    listener.trouble(e);
                    try {
                        plain(request);
                    } catch (Trouble again) {
                        fail(again);
                    }
                } else {
                    fail(e);
                }
            } finally {
                boolean done;
                synchronized (this) {
                    done = --running == 0;
                }
                if (done) {
                    clear();
                    listener.idle();
                }
            }
        });
    }

    private void fail(Trouble e) {
        if (interrupted && (e.kind == Trouble.Kind.CANCELLED || e.kind == Trouble.Kind.BROKEN)) return;
        listener.trouble(e);
    }

    private void listen(JSONObject request) throws Trouble {
        Api.Line now;
        synchronized (this) {
            now = line != null && line.open() ? line : null;
            if (now != null) {
                try {
                    now.send(request);
                } catch (Trouble e) {
                    now = null;
                }
            }
        }
        // Whoever has opened it reads the answers to this one, too
        if (now != null) return;
        now = api.line("GenerateText2ImageWS", request);
        synchronized (this) {
            line = now;
        }
        last = System.currentTimeMillis();
        try {
            for (JSONObject o; (o = now.next()) != null; ) hear(o, now);
        } finally {
            synchronized (this) {
                if (line == now) line = null;
            }
            now.close();
        }
    }

    private void hear(JSONObject o, Api.Line from) {
        if ("close".equals(Json.text(o, "socket_intention"))) {
            // It closes in two seconds, so the next wish needs a new one
            synchronized (this) {
                if (line == from) line = null;
            }
            return;
        }
        if (o.has("status")) {
            JSONObject status = o.optJSONObject("status");
            if (status != null) {
                listener.status(status.optInt("waiting_gens"), status.optInt("live_gens"), status.optInt("loading_models"),
                        o.optJSONObject("backend_status"), Json.texts(o, "supported_features"));
            }
        }
        JSONObject progress = o.optJSONObject("gen_progress");
        if (progress != null) progress(progress);
        if (o.has("image")) image(o);
        JSONArray discard = o.optJSONArray("discard_indices");
        if (discard != null) for (int i = 0; i < discard.length(); i++) discard(discard.optInt(i, Integer.MIN_VALUE));
        if (o.has("error")) {
            String request = Json.text(o, "request_id");
            for (Item item : copy()) {
                if (item.busy() && (request == null || item.key.startsWith(request + "_"))) {
                    item.failed = true;
                    item.change++;
                    listener.changed(item);
                }
            }
            if (!interrupted) {
                Trouble trouble = new Trouble(Trouble.Kind.SWARM, Json.text(o, "error", ""));
                trouble.id = Json.text(o, "error_id");
                listener.trouble(trouble);
            }
        }
    }

    /** One that's finished already and comes from the history. */
    public static Item found(String key, String src, String metadata) {
        Item item = new Item(key);
        item.src = src;
        item.metadata = metadata;
        item.overall = item.current = 1;
        return item;
    }

    private synchronized List<Item> copy() {
        return new ArrayList<>(items.values());
    }

    private Item item(JSONObject o) {
        String key = Json.text(o, "request_id", "") + "_" + Json.text(o, "batch_index", "0");
        Item item;
        synchronized (this) {
            item = items.get(key);
            if (item != null) return item;
            item = new Item(key);
            item.metadata = Json.text(o, "metadata");
            items.put(key, item);
        }
        listener.added(item);
        return item;
    }

    private void progress(JSONObject o) {
        Item item = item(o);
        if (item.done()) return;
        item.overall = (float) Math.max(0, Math.min(1, Json.number(o, "overall_percent", item.overall)));
        item.current = (float) Math.max(0, Math.min(1, Json.number(o, "current_percent", item.current)));
        String preview = Json.text(o, "preview");
        if (preview != null) {
            byte[] bytes = bytes(preview);
            if (bytes != null) item.preview = bytes;
        }
        item.change++;
        listener.changed(item);
    }

    private void image(JSONObject o) {
        Item item = item(o);
        item.metadata = Json.text(o, "metadata", item.metadata);
        item.src = Json.text(o, "image");
        item.overall = 1;
        item.current = 1;
        item.preview = null;
        long now = System.currentTimeMillis();
        item.took = now - last;
        last = now;
        item.change++;
        listener.changed(item);
    }

    private void discard(int index) {
        for (Item item : copy()) {
            if (!item.key.endsWith("_" + index)) continue;
            synchronized (this) {
                items.remove(item.key);
            }
            listener.removed(item);
        }
    }

    /** At the end nothing is under way any more. */
    private void clear() {
        List<Item> left = copy();
        synchronized (this) {
            items.clear();
        }
        for (Item item : left) if (!item.done()) listener.removed(item);
    }

    /** The content of data:image/jpeg;base64,... or null. */
    public static byte[] bytes(String data) {
        int comma = data.indexOf(',');
        if (!data.startsWith("data:") || comma < 0) return null;
        try {
            return Base64.getMimeDecoder().decode(data.substring(comma + 1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Without a websocket: one long request, and at the end the pictures. */
    private void plain(JSONObject request) throws Trouble {
        last = System.currentTimeMillis();
        String id = "plain" + last;
        Item waiting = new Item(id + "_0");
        synchronized (this) {
            items.put(waiting.key, waiting);
        }
        listener.added(waiting);
        try {
            JSONObject o = api.call("GenerateText2Image", request, 3_600_000, null);
            Set<String> pictures = new LinkedHashSet<>(Json.texts(o, "images"));
            int n = 0;
            for (String picture : pictures) image(Json.of("image", picture, "batch_index", n++, "request_id", id));
        } finally {
            if (!waiting.done()) {
                synchronized (this) {
                    items.remove(waiting.key);
                }
                listener.removed(waiting);
            }
        }
    }

    /** Stops everything, including what has only been asked for. */
    public void interrupt() throws Trouble {
        interrupted = true;
        api.call("InterruptAll", Json.of("other_sessions", false), Http.READ, null);
    }

    /** The server is about to change, or the app ends. */
    public void close() {
        interrupted = true;
        synchronized (this) {
            if (line != null) line.close();
            line = null;
        }
        worker.shutdown();
    }
}
