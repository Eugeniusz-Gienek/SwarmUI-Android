package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.SystemClock;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Changes;
import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Meta;
import io.github.eugeniusz_gienek.swarmui.swarm.Param;
import io.github.eugeniusz_gienek.swarmui.swarm.Words;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** The connection to the current server and everything known about it. Lives as long as the app, only touched on the main thread. */
final class Swarm implements Generator.Listener {
    enum State { NONE, CONNECTING, READY, TROUBLE }

    /** What has changed, for {@link Watcher}. */
    static final int STATE = 1, FIELDS = 2, CHOICE = 4, ITEMS = 8, STATUS = 16, USER = 32, PROBLEM = 64, DOWNLOADS = 128, TRIED = 256;

    interface Watcher {
        void news(int what);
    }

    /** More than anybody scrolls through. The gallery has them all anyway. */
    private static final int MOST_ITEMS = 200;
    @SuppressLint("StaticFieldLeak") // It's the application's own context
    private static Swarm only;

    final Context context;
    final Store store;
    private final List<Watcher> watchers = new ArrayList<>();
    private boolean visible;
    final Downloads downloads = new Downloads(this);

    Server server;
    State state = State.NONE;
    Trouble trouble;
    Api api;
    Fields fields;
    private Words words = Words.NONE;
    Choice choice = new Choice();
    private List<String> serverFeatures = new ArrayList<>();
    Set<String> features = new HashSet<>();
    List<JSONObject> presets = new ArrayList<>();
    final Map<String, Set<String>> starred = new HashMap<>();
    List<String> autocomplete = new ArrayList<>();
    /** What the server says about itself: "status", "class" and "message", or null. */
    JSONObject backend;
    int waiting, live, loading;

    private Generator generator;
    /** What has been generated since the app is open, the newest first. */
    final List<Generator.Item> items = new ArrayList<>();
    /** The one that's shown large. Null means the newest. */
    Generator.Item shown;
    /** What went wrong with generating, until it's read. */
    Trouble problem;
    /** The connection broke, SwarmUI goes on alone, and we wait for it to be done. */
    boolean recovering;
    private int requested;
    private long started;
    private int attempt, turn;
    private String restored, restoredFor, asked = "";
    private boolean polling;
    private int missed;
    /** The app is knocking at the server right now, and when it did that last, in the clock's milliseconds. */
    boolean trying;
    long tried;

    static Swarm get(Context context) {
        if (only == null) only = new Swarm(context.getApplicationContext());
        return only;
    }

    private Swarm(Context context) {
        this.context = context;
        store = Store.get(context);
        Http.agent = "SwarmUI-Android/" + BuildConfig.VERSION_NAME;
    }

    void watch(Watcher watcher) {
        if (!watchers.contains(watcher)) watchers.add(watcher);
    }

    void unwatch(Watcher watcher) {
        watchers.remove(watcher);
    }

    void tell(int what) {
        for (Watcher watcher : new ArrayList<>(watchers)) watcher.news(what);
    }

    // ---- Connecting ----

    /** The app is on the screen, or it isn't any more. Nothing is asked in the background, that would only cost battery. */
    void visible(boolean now) {
        visible = now;
        if (!now) return;
        if (server == null) {
            Server last = store.current();
            if (last != null) connect(last);
        } else if (state == State.TROUBLE && trouble != null && trouble.passing()) {
            connect(server);
        } else if (state == State.READY) {
            poll();
            look(5 * 60_000, changes -> { });
            downloads.look();
        }
    }

    /**
     * Android has closed the app in the background to make room, and now it's back. What was written until then comes from Android's
     * memory, never from the storage.
     */
    void restore(String id, String written) {
        if (server != null || id == null || written == null) return;
        restoredFor = id;
        restored = written;
    }

    private JSONObject kept(String id) {
        String written = id.equals(restoredFor) ? restored : null;
        restored = restoredFor = null;
        JSONObject o = written == null ? null : Json.read(written);
        return o == null ? store.choice(id) : o;
    }

    void connect(Server to) {
        boolean other = server == null || !server.id.equals(to.id);
        if (other) {
            leave();
            items.clear();
            shown = null;
            fields = null;
            choice = Choice.read(kept(to.id));
        }
        server = to;
        store.choose(to);
        attempt = other ? 0 : attempt;
        // While the app tries again and again, what's wrong stays on the screen. Otherwise it would flash each time, and nobody could read it
        boolean again = !other && state == State.TROUBLE && trouble != null && trouble.passing();
        if (!again) {
            state = State.CONNECTING;
            trouble = null;
        }
        trying = true;
        int mine = ++turn;
        tell(again ? TRIED : STATE | (other ? FIELDS | CHOICE | ITEMS : 0));
        Work.run(() -> {
            Api made = Api.connect(Collections.singletonList(to.base), to.site(), null);
            JSONObject list = made.call("ListT2IParams"), me = made.call("GetMyUserData"), status = made.call("GetCurrentStatus");
            return new Object[]{made, new Fields(list), me, status};
        }, all -> {
            if (mine == turn) welcome((Api) all[0], (Fields) all[1], (JSONObject) all[2], (JSONObject) all[3]);
        }, e -> {
            if (mine != turn) return;
            trying = false;
            broken(e);
            if (e.passing()) {
                // Maybe the VPN is just coming up, or the server
                int wait = Math.min(10, 2 << Math.min(attempt++, 3));
                Work.MAIN.postDelayed(() -> {
                    if (mine == turn && visible && state == State.TROUBLE) connect(server);
                }, wait * 1000L);
            }
        });
    }

    /** Whether the server hasn't heard anything of it. */
    static boolean away(Trouble e) {
        return e.kind == Trouble.Kind.GATEWAY || e.kind == Trouble.Kind.REFUSED || e.kind == Trouble.Kind.UNREACHABLE || e.kind == Trouble.Kind.NO_HOST;
    }

    /** The server that's chosen can't be reached, and that's known. */
    boolean gone() {
        return state == State.TROUBLE && trouble != null;
    }

    /** There's no connection. If that's no news, only the time is. */
    private void broken(Trouble e) {
        tried = System.currentTimeMillis();
        boolean known = state == State.TROUBLE && trouble != null && trouble.kind == e.kind;
        state = State.TROUBLE;
        if (!known) trouble = e;
        tell(known ? TRIED : STATE);
    }

    /** Takes over a connection that has just been tried out. */
    void welcome(Server to, Api made, Fields list, JSONObject me, JSONObject status) {
        if (server == null || !server.id.equals(to.id)) {
            leave();
            items.clear();
            shown = null;
            fields = null;
            choice = Choice.read(kept(to.id));
        }
        server = to;
        store.choose(to);
        turn++;
        welcome(made, list, me, status);
        tell(ITEMS);
    }

    private void welcome(Api made, Fields list, JSONObject me, JSONObject status) {
        if (api != made && generator != null && !generator.busy()) {
            generator.close();
            generator = null;
        }
        api = made;
        came(list);
        fields = list;
        list.say(words);
        state = State.READY;
        trouble = null;
        trying = false;
        attempt = missed = 0;
        // It never got to the server, and now the server is there
        if (problem != null && away(problem)) problem = null;
        user(me);
        status(status);
        if (!store.hasChoice(server.id)) {
            // SwarmUI starts with the preset called "default", if there's one
            for (JSONObject preset : presets) {
                if ("default".equalsIgnoreCase(Json.text(preset, "title")) && preset.optJSONObject("param_map") != null) choice.apply(list, preset.optJSONObject("param_map"));
            }
        }
        String model = choice.get(fields, "model");
        // One that's gone stays chosen, and the page says so. Taking another one silently would only surprise
        if (model.isEmpty()) firstModel();
        else if (fields.has("Stable-Diffusion", model)) sizeOf(model);
        features();
        lists++;
        forgetModels();
        tell(STATE | FIELDS | CHOICE | USER | STATUS);
        poll();
        look(5 * 60_000, changes -> { });
    }

    /** What the fields are called from now on. */
    void speak(Words now) {
        words = now;
        if (fields != null) fields.say(now);
    }

    private Api translator;
    private String translatorTo;
    private JSONObject translations;

    /** SwarmUI has explanations in a few languages itself. If it has this one, then gets it. */
    void translated(String english, String language, Consumer<String> then) {
        Api now = api;
        if (now == null || english.isEmpty()) return;
        if (now == translator && language.equals(translatorTo)) {
            String text = translations == null ? "" : Json.text(translations, english, "");
            if (!text.isEmpty()) then.accept(text);
            return;
        }
        Work.run(() -> now.call("GetLanguage", "language", language), answer -> {
            JSONObject found = answer.optJSONObject("language");
            translations = found == null ? null : found.optJSONObject("keys");
            translator = now;
            translatorTo = language;
            if (now == api) translated(english, language, then);
        }, e -> {
            // Older ones can't do that, and some languages aren't there. English is fine, too
            if (e.kind != Trouble.Kind.SWARM && e.kind != Trouble.Kind.NOT_FOUND && e.kind != Trouble.Kind.FORBIDDEN) return;
            translations = null;
            translator = now;
            translatorTo = language;
        });
    }

    private void leave() {
        save();
        if (generator != null) generator.close();
        generator = null;
        recovering = false;
        requested = 0;
        api = null;
        waiting = live = loading = 0;
        problem = null;
        forgetModels();
        looked = 0;
        looking = trying = false;
        fresh.clear();
        turn++;
    }

    /**
     * The app was swiped away. Android may let it live on for a while, but what was written should be gone then, unless it's meant to stay.
     * While something is still being made, somebody will want to see it.
     */
    void closed() {
        if (server == null || generating() || downloads.busy()) return;
        if (BuildConfig.DEBUG) android.util.Log.d("SwarmUI", "Closed");
        leave();
        server = null;
        fields = null;
        state = State.NONE;
        trouble = null;
        items.clear();
        shown = null;
        asked = "";
        choice = new Choice();
        restored = restoredFor = null;
        History.get(context).closed();
    }

    void forget(Server gone) {
        store.forget(gone);
        if (server == null || !server.id.equals(gone.id)) return;
        leave();
        server = null;
        fields = null;
        state = State.NONE;
        items.clear();
        tell(STATE | FIELDS | ITEMS);
        Server next = store.current();
        if (next != null) connect(next);
    }

    private void user(JSONObject me) {
        presets = Json.objects(me.optJSONArray("presets"));
        Set<String> titles = new HashSet<>();
        for (JSONObject preset : presets) titles.add(Json.text(preset, "title", ""));
        // What's deleted in the browser can't be added to a picture any more
        if (choice != null) choice.presets.retainAll(titles);
        starred.clear();
        JSONObject stars = me.optJSONObject("starred_models");
        if (stars != null) for (java.util.Iterator<String> types = stars.keys(); types.hasNext(); ) {
            String type = types.next();
            starred.put(type, new HashSet<>(Json.texts(stars, type)));
        }
        autocomplete = Json.texts(me, "autocompletions");
    }

    /** Presets and stars again, after something has changed there. */
    void refreshUser() {
        Api now = api;
        if (now == null) return;
        Work.run(() -> now.call("GetMyUserData"), me -> {
            if (now != api) return;
            user(me);
            tell(USER);
        }, this::lost);
    }

    // ---- What the server has ----

    private final Map<String, JSONObject> known = new HashMap<>();
    private final Map<String, List<Consumer<JSONObject>>> wanted = new HashMap<>();

    /** What the server knows about a model or a LoRA. At once if that's here already. */
    void about(String type, String name, Consumer<JSONObject> then) {
        String key = type + "/" + Fields.clean(name);
        JSONObject had = known.get(key);
        Api now = api;
        if (had != null) then.accept(had);
        if (had != null || now == null) return;
        List<Consumer<JSONObject>> others = wanted.get(key);
        if (others != null) {
            others.add(then);
            return;
        }
        List<Consumer<JSONObject>> all = new ArrayList<>();
        all.add(then);
        wanted.put(key, all);
        Work.run(() -> now.call("DescribeModel", "modelName", name, "subtype", type).optJSONObject("model"), model -> {
            if (wanted.get(key) != all) return;
            wanted.remove(key);
            if (model == null) return;
            known.put(key, model);
            for (Consumer<JSONObject> one : new ArrayList<>(all)) one.accept(model);
        }, e -> wanted.remove(key, all));
    }

    /** Something about the models may be different now. */
    void forgetModels() {
        known.clear();
        wanted.clear();
    }

    /** Whether it goes together with what's chosen, as far as the server knows. */
    boolean fits(String type, String name) {
        Fields.Kind kind = fields == null ? null : fields.kindOf(type, name);
        return kind == null || kind.compat == null || choice.fits(fields, features, kind.id, kind.compat.id);
    }

    /** Goes up whenever lists of models may look different now, so that a page knows if its own is old. */
    int lists;
    /** Goes up when somebody has given a model another picture, because the address of it stays the same. */
    int edits;
    /** What has come since the app is open, like "LoRA/watercolor". */
    final Set<String> fresh = new HashSet<>();
    /** When the server has last looked into its folders for us, and if it's doing that right now. */
    private long looked;
    private boolean looking;

    /**
     * SwarmUI only looks into its folders when somebody asks it to. So whoever has just copied a LoRA there wouldn't see it. This asks, unless that
     * was done a moment ago. Not while something is being generated: then ComfyUI answers slowly, and the server's lists wait for it.
     *
     * @param every not more often than that, in milliseconds
     */
    void look(long every, Consumer<Changes> done) {
        if (state != State.READY || looking || generating() || !may("control_model_refresh")) return;
        if (looked != 0 && SystemClock.elapsedRealtime() - looked < every) return;
        ask(true, true, done);
    }

    /** The server's lists as they are now. Nothing moves on the screen if nothing is different. */
    void peek(Consumer<Changes> done) {
        ask(false, true, done);
    }

    /** Whether somebody looks at the app. */
    boolean watched() {
        return visible;
    }

    /** What the user calls a server. Kept right away, there's nothing to try out. */
    void rename(String id, String name) {
        for (Server one : store.servers()) {
            if (!one.id.equals(id)) continue;
            one.name = name.trim();
            store.keep(one);
        }
        if (server != null && server.id.equals(id)) server.name = name.trim();
        tell(STATE);
    }

    /**
     * Takes over the server's lists and fields as they are now.
     *
     * @param strong the server should look for new files first. Not needed for what it has done itself
     * @param done gets what's different, or null if that didn't work
     */
    void refresh(boolean strong, Consumer<Changes> done) {
        // SwarmUI doesn't look twice within ten seconds and just gives the old answer. Whoever is that quick gets the right one a bit later
        long wait = strong && looked != 0 ? looked + 10_500 - SystemClock.elapsedRealtime() : 0;
        if (wait <= 0) {
            ask(strong, false, done);
            return;
        }
        Api now = api;
        Work.MAIN.postDelayed(() -> {
            if (now == api) ask(true, false, done);
        }, wait);
    }

    private Changes came(Fields list) {
        Changes changes = new Changes(fields, list);
        for (Map.Entry<String, List<String>> one : changes.added.entrySet()) for (String name : one.getValue()) fresh.add(one.getKey() + "/" + name);
        return changes;
    }

    private void ask(boolean strong, boolean quiet, Consumer<Changes> done) {
        Api now = api;
        if (now == null) return;
        looking |= strong;
        Work.run(() -> new Fields(now.call("TriggerRefresh", Json.of("strong", strong), 300_000, null)), list -> {
            if (now != api) return;
            if (strong) {
                looking = false;
                looked = SystemClock.elapsedRealtime();
            }
            Changes changes = came(list);
            // Nobody has asked for it, so nothing moves on the screen if everything is as it was
            if (!quiet || fields == null || fields.mark != list.mark) {
                fields = list;
                list.say(words);
                features();
                lists++;
                forgetModels();
                tell(FIELDS | CHOICE);
            }
            done.accept(changes);
        }, e -> {
            if (now != api) return;
            if (strong) looking = false;
            if (!quiet || e.passing()) lost(e);
            else android.util.Log.d("SwarmUI", "Can't look for new models: " + e.kind);
            done.accept(null);
        });
    }

    void star(String type, String model) {
        Set<String> set = starred.computeIfAbsent(type, t -> new HashSet<>());
        if (!set.remove(model)) set.add(model);
        JSONObject all = new JSONObject();
        for (Map.Entry<String, Set<String>> one : starred.entrySet()) Json.put(all, one.getKey(), new JSONArray(one.getValue()));
        Api now = api;
        tell(USER);
        Work.run(() -> now.call("SetStarredModels", all, Http.READ, null), o -> { }, this::note);
    }

    // ---- How the server is doing ----

    private void status(JSONObject o) {
        JSONObject now = o.optJSONObject("status");
        if (now != null) {
            waiting = now.optInt("waiting_gens");
            live = now.optInt("live_gens");
            loading = now.optInt("loading_models");
        }
        backend = o.optJSONObject("backend_status");
        List<String> can = Json.texts(o, "supported_features");
        if (!can.isEmpty() && !can.equals(serverFeatures)) {
            serverFeatures = can;
            Set<String> before = features;
            features();
            if (!before.equals(features)) tell(FIELDS);
        }
    }

    private void features() {
        if (fields != null) features = fields.features(serverFeatures, fields.kindOf("Stable-Diffusion", choice.get(fields, "model")));
    }

    private final Runnable polls = this::poll;

    private void poll() {
        Work.MAIN.removeCallbacks(polls);
        if (polling || !visible || state != State.READY) return;
        polling = true;
        Api now = api;
        Work.run(() -> now.call("GetCurrentStatus"), o -> {
            polling = false;
            if (now != api) return;
            missed = 0;
            boolean wasLoading = backend != null && backend.optBoolean("any_loading");
            status(o);
            // Backends know some models and samplers only when they have started
            if (wasLoading && !backend.optBoolean("any_loading")) refresh(false, changes -> { });
            tell(STATUS);
            boolean restless = generating() || backend != null && !Json.text(backend, "class", "").isEmpty();
            Work.MAIN.removeCallbacks(polls);
            Work.MAIN.postDelayed(polls, restless ? 3000 : 20_000);
        }, e -> {
            polling = false;
            if (now != api || generating() || state != State.READY) return;
            // Once is nothing, that's just the Wi-Fi. A message that's gone again after a moment only confuses
            if (e.passing() && missed++ == 0) {
                Work.MAIN.postDelayed(polls, 1500);
                return;
            }
            broken(e);
            if (e.passing()) Work.MAIN.postDelayed(() -> {
                if (now == api && visible && state == State.TROUBLE) connect(server);
            }, 3000);
        });
    }

    // ---- What's set ----

    /** Something about the fields has been changed. Kept a moment later, so that typing stays quick. */
    void changed() {
        Work.MAIN.removeCallbacks(saving);
        Work.MAIN.postDelayed(saving, 800);
    }

    private final Runnable saving = this::save;

    void save() {
        Work.MAIN.removeCallbacks(saving);
        if (server != null && fields != null) store.keepChoice(server.id, choice.write(fields, store.is(Store.REMEMBER, false)));
    }

    void chooseModel(String name) {
        choice.set(fields, "model", Fields.clean(name));
        features();
        sizeOf(name);
        changed();
        tell(FIELDS | CHOICE);
    }

    /** The size a model likes: at first what's usual for its kind, then what's written in the file. */
    private void sizeOf(String name) {
        Fields.Kind kind = fields.kindOf("Stable-Diffusion", name);
        if (kind != null) {
            choice.modelWidth = kind.width;
            choice.modelHeight = kind.height;
        }
        Api now = api;
        Work.run(() -> now.call("DescribeModel", "modelName", name, "subtype", "Stable-Diffusion"), o -> {
            JSONObject model = o.optJSONObject("model");
            if (now != api || model == null || !choice.get(fields, "model").equals(Fields.clean(name))) return;
            int width = model.optInt("standard_width"), height = model.optInt("standard_height");
            if (width > 0 && height > 0 && (width != choice.modelWidth || height != choice.modelHeight)) {
                choice.modelWidth = width;
                choice.modelHeight = height;
                changed();
                tell(CHOICE);
            }
        }, e -> { });
    }

    /** Nobody has chosen a model yet, so take the one that's loaded, or the only one there is. */
    private void firstModel() {
        Api now = api;
        Work.run(now::loaded, loaded -> {
            if (now != api) return;
            java.util.Collection<String> all = fields.modelsOf("Stable-Diffusion");
            if (!loaded.isEmpty()) chooseModel(loaded.iterator().next());
            else if (all.size() == 1) chooseModel(all.iterator().next());
            else if (!choice.get(fields, "model").isEmpty() && !all.isEmpty()) chooseModel("");
        }, e -> { });
    }

    // ---- Generating ----

    boolean generating() {
        return recovering || generator != null && generator.busy();
    }

    boolean blind() {
        return generator != null && generator.blind;
    }

    /** How many are still to come. */
    int left() {
        int busy = 0;
        for (Generator.Item item : items) if (item.busy()) busy++;
        return Math.max(Math.max(waiting, live), busy);
    }

    void generate() {
        // Only if somebody has asked for it
        if (state == State.READY && store.is(Store.HISTORY, false)) History.get(context).add(choice.get(fields, "prompt"), choice.get(fields, "negativeprompt"));
        generate(choice.copy(), Collections.emptyMap());
    }

    /**
     * @param with what's different from what's set, for things like "twice as large". Null takes something out
     */
    void generate(Choice what, Map<String, Object> with) {
        if (state != State.READY) return;
        Fields list = fields;
        Set<String> can = new HashSet<>(features);
        what.modelWidth = choice.modelWidth;
        what.modelHeight = choice.modelHeight;
        problem = null;
        shown = null;
        if (generator == null) generator = new Generator(api, new Relay());
        Generator now = generator;
        if (!now.busy()) {
            requested = 0;
            started = System.currentTimeMillis();
        }
        GenerateService.start(context);
        Work.run(() -> {
            JSONObject request = what.request(list, can);
            for (Map.Entry<String, Object> one : with.entrySet()) {
                if (one.getValue() == null) request.remove(one.getKey());
                else Json.put(request, one.getKey(), one.getValue());
            }
            return request;
        }, request -> {
            requested += Math.max(1, request.optInt("images", 1)) * Math.max(1, request.optInt("batchsize", 1));
            asked = Json.text(request, "prompt", "");
            now.generate(request);
            tell(STATUS | PROBLEM);
        }, e -> {
            trouble(e);
            idle();
        });
        tell(STATUS | PROBLEM);
    }

    void interrupt() {
        Generator now = generator;
        recovering = false;
        if (now == null) return;
        Work.run(() -> {
            now.interrupt();
            return true;
        }, o -> tell(STATUS), this::note);
    }

    /** The generator speaks from its own threads. */
    private final class Relay implements Generator.Listener {
        @Override
        public void added(Generator.Item item) {
            Work.MAIN.post(() -> Swarm.this.added(item));
        }

        @Override
        public void changed(Generator.Item item) {
            Work.MAIN.post(() -> Swarm.this.changed(item));
        }

        @Override
        public void removed(Generator.Item item) {
            Work.MAIN.post(() -> Swarm.this.removed(item));
        }

        @Override
        public void status(int waiting, int live, int loading, JSONObject backend, List<String> features) {
            Work.MAIN.post(() -> Swarm.this.status(waiting, live, loading, backend, features));
        }

        @Override
        public void trouble(Trouble trouble) {
            Work.MAIN.post(() -> Swarm.this.trouble(trouble));
        }

        @Override
        public void idle() {
            Work.MAIN.post(Swarm.this::idle);
        }
    }

    @Override
    public void added(Generator.Item item) {
        items.add(0, item);
        while (items.size() > MOST_ITEMS) items.remove(items.size() - 1);
        tell(ITEMS);
    }

    @Override
    public void changed(Generator.Item item) {
        if (item.done() && requested > 0) {
            requested--;
            Pictures.get(context).finished(item);
        }
        tell(ITEMS);
    }

    @Override
    public void removed(Generator.Item item) {
        items.remove(item);
        if (shown == item) shown = null;
        tell(ITEMS);
    }

    @Override
    public void status(int waiting, int live, int loading, JSONObject backend, List<String> features) {
        this.waiting = waiting;
        this.live = live;
        this.loading = loading;
        if (backend != null) this.backend = backend;
        tell(STATUS);
    }

    @Override
    public void trouble(Trouble e) {
        if (e.kind == Trouble.Kind.CANCELLED) return;
        problem = e;
        if ((e.kind == Trouble.Kind.BROKEN || e.kind == Trouble.Kind.TIMEOUT || e.kind == Trouble.Kind.GATEWAY_TIMEOUT) && requested > 0) recover();
        tell(PROBLEM);
    }

    private void note(Trouble e) {
        trouble(e);
    }

    /** Something in the background didn't work. If it's the connection, that's one message for everything and not one more. */
    void lost(Trouble e) {
        if (e.passing()) poll();
        else note(e);
    }

    @Override
    public void idle() {
        waiting = live = loading = 0;
        if (generating()) return;
        tell(STATUS | ITEMS);
        if (visible) poll();
    }

    /**
     * The phone has lost the server in the middle, for example on the way from the Wi-Fi to mobile data. SwarmUI goes on anyway,
     * so wait until it's done and then get the pictures from the history.
     */
    private void recover() {
        if (recovering) return;
        recovering = true;
        Api now = api;
        long since = started;
        int missing = requested;
        String prompt = asked;
        Work.run(() -> {
            long end = System.currentTimeMillis() + 60 * 60_000L;
            while (System.currentTimeMillis() < end && recovering && now == api) {
                Thread.sleep(3000);
                try {
                    JSONObject status = now.call("GetCurrentStatus").optJSONObject("status");
                    if (status == null || status.optInt("waiting_gens") + status.optInt("live_gens") > 0) continue;
                } catch (Trouble e) {
                    if (e.passing()) continue;
                    throw e;
                }
                return Json.objects(now.call("ListImages", "path", "", "depth", 5, "sortBy", "Date").optJSONArray("files"));
            }
            return new ArrayList<JSONObject>();
        }, files -> {
            if (!recovering || now != api) return;
            recovering = false;
            int found = 0;
            Set<String> known = new HashSet<>();
            for (Generator.Item item : items) if (item.src != null) known.add(now.path(item.src));
            List<Generator.Item> back = new ArrayList<>();
            for (JSONObject file : files) {
                if (found >= missing) break;
                String path = Json.text(file, "src", ""), text = Json.text(file, "metadata");
                Meta meta = Meta.read(text);
                if (known.contains(path) || path.startsWith("Starred/") || !meta.prompt().equals(prompt)) continue;
                back.add(Generator.found("back" + since + path, now.view(path, true), text));
                found++;
            }
            for (Generator.Item item : back) {
                items.add(0, item);
                Pictures.get(context).finished(item);
            }
            requested = 0;
            if (found > 0) problem = null;
            tell(ITEMS | PROBLEM);
            idle();
        }, e -> {
            recovering = false;
            requested = 0;
            problem = e;
            tell(PROBLEM);
            idle();
        });
    }

    // ---- Small things pages ask for ----

    boolean may(String permission) {
        return api != null && api.may(permission);
    }

    Param param(String id) {
        return fields == null ? null : fields.get(id);
    }
}
