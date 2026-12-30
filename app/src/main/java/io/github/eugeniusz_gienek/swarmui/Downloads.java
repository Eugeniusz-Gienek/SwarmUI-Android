package io.github.eugeniusz_gienek.swarmui;

import android.graphics.Bitmap;
import android.os.SystemClock;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Changes;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Models on their way to the server. The server gets them itself and goes on when the phone is away. Only touched on the main thread. */
final class Downloads {
    enum State {
        RUNNING,
        /** It's there, but ComfyUI doesn't know it yet. */
        FINISHING, DONE, FAILED,
        /** The phone has lost the connection, but the server goes on. */
        ALONE
    }

    /** SwarmUI's own word for a folder of its own, for models without a VAE and text encoder. In the lists they're with the others. */
    static final String PARTS = "Diffusion-Models";
    private static final int EVERY = 12_000;

    static final class One {
        final String type, name, url;
        final JSONObject about;
        final Bitmap picture;
        final String server;
        State state = State.RUNNING;
        /** How far it is, from 0 to 1, or less than 0 if nobody knows yet. And how many bytes come in a second. */
        double part = -1, speed;
        /** What SwarmUI says about what went wrong. */
        String error = "";
        /** What the server calls it in its lists, once it's there. */
        String model;
        private volatile Api.Line line;
        private volatile boolean begun;
        private boolean stopped;
        private long since;

        One(String server, String type, String name, String url, JSONObject about, Bitmap picture) {
            this.server = server;
            this.type = type;
            this.name = name;
            this.url = url;
            this.about = about;
            this.picture = picture;
            model = name;
        }

        /** In which of the server's lists it's going to be. */
        String list() {
            return type.equals(PARTS) ? "Stable-Diffusion" : type;
        }

        boolean needsKey() {
            return error.contains("401") || error.contains("403") || error.contains("API key");
        }

        boolean taken() {
            return error.contains("already exists");
        }
    }

    private final Swarm swarm;
    private final List<One> all = new ArrayList<>();
    private long told;

    Downloads(Swarm swarm) {
        this.swarm = swarm;
    }

    /** Those of the server that's connected now, the newest first. */
    /** Whether something is on its way. */
    boolean busy() {
        for (One one : here()) if (one.state == State.RUNNING || one.state == State.FINISHING) return true;
        return false;
    }

    List<One> here() {
        List<One> here = new ArrayList<>();
        for (One one : all) if (swarm.server != null && one.server.equals(swarm.server.id)) here.add(0, one);
        return here;
    }

    void start(One one) {
        Api api = swarm.api;
        if (api == null) return;
        if (!all.contains(one)) all.add(one);
        one.state = State.RUNNING;
        one.part = -1;
        one.speed = 0;
        one.error = "";
        one.begun = one.stopped = false;
        swarm.tell(Swarm.DOWNLOADS);
        Work.run(() -> {
            JSONObject input = Json.of("url", one.url, "type", one.type, "name", one.name, "metadata", one.about == null ? null : one.about.toString());
            // From here on the server has it. It only says something for every 5 MB
            try (Api.Line line = api.line("DoModelDownloadWS", input, early -> {
                one.line = early;
                one.begun = true;
            })) {
                for (JSONObject o; (o = line.next()) != null; ) {
                    if (o.has("error")) throw new Trouble(Trouble.Kind.SWARM, Json.text(o, "error"));
                    if (o.has("success")) return true;
                    double part = Json.number(o, "current_percent", -1), speed = Json.number(o, "per_second", 0);
                    Work.MAIN.post(() -> {
                        one.part = part;
                        one.speed = speed;
                        // It comes many times a second
                        if (SystemClock.uptimeMillis() - told < 300) return;
                        told = SystemClock.uptimeMillis();
                        swarm.tell(Swarm.DOWNLOADS);
                    });
                }
                return false;
            } finally {
                one.line = null;
            }
        }, good -> {
            if (good) there(one);
            else alone(one);
        }, e -> {
            if (one.stopped) {
                remove(one);
            } else if (e.kind == Trouble.Kind.SWARM || e.kind == Trouble.Kind.FORBIDDEN || !one.begun) {
                one.state = State.FAILED;
                one.error = e.kind == Trouble.Kind.SWARM ? String.valueOf(e.getMessage()) : TroubleWords.title(swarm.context, e) + "\n" + TroubleWords.advice(swarm.context, e);
                swarm.tell(Swarm.DOWNLOADS);
            } else {
                alone(one);
            }
        });
    }

    /**
     * SwarmUI has put it into its own lists, but ComfyUI behind it has a list as well, and only gets a new one with a full refresh. Until then every
     * picture with it is refused, because "the backend does not have that model". So there's no "Use" before that.
     */
    private void there(One one) {
        one.state = State.FINISHING;
        one.since = SystemClock.elapsedRealtime();
        swarm.tell(Swarm.DOWNLOADS);
        swarm.refresh(true, changes -> {
            if (changes == null) {
                alone(one);
                return;
            }
            done(one, changes);
            swarm.tell(Swarm.DOWNLOADS);
        });
    }

    private void done(One one, Changes changes) {
        one.state = State.DONE;
        Fields fields = swarm.fields;
        if (fields == null) return;
        String name = Fields.clean(one.name);
        if (fields.has(one.list(), name)) one.model = name;
        else if (fields.has(one.list(), name + ".gguf")) one.model = name + ".gguf";
        // SwarmUI doesn't like every letter in a name, so it can be called a bit different there
        else if (changes != null && changes.added.containsKey(one.list()) && changes.added.get(one.list()).size() == 1) one.model = changes.added.get(one.list()).get(0);
    }

    private void alone(One one) {
        one.state = State.ALONE;
        swarm.tell(Swarm.DOWNLOADS);
        Work.MAIN.removeCallbacks(looks);
        Work.MAIN.postDelayed(looks, 3000);
    }

    private final Runnable looks = this::look;

    /** Whether something that the server has gone on with alone is there by now. */
    void look() {
        Work.MAIN.removeCallbacks(looks);
        boolean some = false;
        for (One one : here()) {
            some |= one.state == State.ALONE;
            // The server was changed in the middle of it, and now it's back
            if (one.state == State.FINISHING && SystemClock.elapsedRealtime() - one.since > 90_000) there(one);
        }
        if (!some || !swarm.watched()) return;
        if (swarm.state != Swarm.State.READY) {
            Work.MAIN.postDelayed(looks, EVERY);
            return;
        }
        swarm.peek(changes -> {
            boolean left = false;
            for (One one : here()) {
                if (one.state != State.ALONE) continue;
                if (swarm.fields != null && (swarm.fields.has(one.list(), one.name) || swarm.fields.has(one.list(), one.name + ".gguf"))) there(one);
                else left = true;
            }
            swarm.tell(Swarm.DOWNLOADS);
            if (left) Work.MAIN.postDelayed(looks, EVERY);
        });
    }

    void stop(One one) {
        Api.Line line = one.line;
        one.stopped = true;
        if (line == null) return;
        Work.quietly(() -> {
            try {
                line.send(Json.of("signal", "cancel"));
            } catch (Trouble e) {
                line.close();
            }
        });
    }

    void remove(One one) {
        all.remove(one);
        swarm.tell(Swarm.DOWNLOADS);
    }
}
