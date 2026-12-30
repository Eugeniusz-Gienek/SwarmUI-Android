package io.github.eugeniusz_gienek.swarmui.swarm;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.net.Site;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.net.WebSocket;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** One SwarmUI, once it has let us in. All calls block, so not on the main thread. */
public final class Api {
    private static final String SESSION = "/API/GetNewSession";

    public final Site site;
    private volatile String session;
    public volatile String user = "", version = "";
    private volatile boolean appendUser = true;
    public volatile Set<String> permissions = new HashSet<>();

    private Api(Site site) {
        this.site = site;
    }

    /**
     * Finds SwarmUI behind one of these addresses.
     *
     * @throws Trouble the one that says most, if there were several
     */
    public static Api connect(List<String> bases, Site site, Http.Call call) throws Trouble {
        // More than one means that nobody has typed http:// or https://
        return connect(bases, site, bases.size() > 1, call);
    }

    /** @param quiet a password isn't sent without encryption. If the server wants one, {@link Trouble#open} says where */
    public static Api connect(List<String> bases, Site site, boolean quiet, Http.Call call) throws Trouble {
        Trouble best = null, certificate = null;
        for (String base : bases) {
            Site to = site.at(base);
            boolean open = quiet && !to.secure();
            String there;
            try {
                Api api = connect(open ? to.bare() : to, site, call, 0);
                if (certificate == null || api.site.secure()) return api;
                there = api.site.base;
            } catch (Trouble e) {
                if (e.kind == Trouble.Kind.CANCELLED) throw e;
                if (open && !e.base.startsWith("https://") && (e.kind == Trouble.Kind.PASSWORD || e.kind == Trouble.Kind.LOGIN)) e.open = e.base;
                if (certificate == null && (e.kind == Trouble.Kind.UNKNOWN_CA || e.kind == Trouble.Kind.WRONG_NAME || e.kind == Trouble.Kind.EXPIRED)) certificate = e;
                if (best == null || telling(e) > telling(best)) best = e;
                there = e.open;
            }
            if (certificate != null && there != null) {
                // There is encryption, it only needs a hand. Going without it has to be said, not found out later
                certificate.open = there;
                throw certificate;
            }
        }
        if (best == null) throw new Trouble(Trouble.Kind.ADDRESS, "");
        throw best;
    }

    /** "Wrong password" is worth more than "nobody on that port". */
    private static int telling(Trouble trouble) {
        switch (trouble.kind) {
            case LOGIN: return 9;
            case PASSWORD:
            case WRONG_PASSWORD: return 8;
            case UNKNOWN_CA:
            case WRONG_NAME:
            case EXPIRED: return 7;
            case GATEWAY:
            case GATEWAY_TIMEOUT:
            case FORBIDDEN: return 6;
            case DOWNGRADE: return 5;
            case NOT_SWARM:
            case NOT_FOUND:
            case WANTS_TLS: return 4;
            case TLS:
            case PLAIN: return 3;
            case TIMEOUT:
            case UNREACHABLE: return 2;
            default: return 1;
        }
    }

    /** all has the passwords, even if they aren't for site. */
    private static Api connect(Site site, Site all, Http.Call call, int moved) throws Trouble {
        Api api = new Api(site);
        try {
            api.renew(call);
            return api;
        } catch (Moved e) {
            if (moved > 3) throw new Trouble(Trouble.Kind.NOT_SWARM, e.to).at(site.base);
            Site next = all.at(e.to);
            return connect(next.secure() || site.authorization != null || site.token != null ? next : next.bare(), all, call, moved + 1);
        } catch (Trouble e) {
            throw e.at(site.base);
        }
    }

    private static final class Moved extends Exception {
        final String to;

        Moved(String to) {
            super(to, null, false, false);
            this.to = to;
        }
    }

    private synchronized void renew(Http.Call call) throws Trouble, Moved {
        Http.Answer answer = Http.post(site, SESSION, "{}".getBytes(StandardCharsets.UTF_8), Http.READ, call);
        if (answer.status >= 300 && answer.status < 400 && answer.location != null) {
            // Mostly nginx sending http to https. Only to the same machine: the password isn't for anybody else
            String to = answer.location;
            if (to.startsWith("//")) to = (site.secure() ? "https:" : "http:") + to;
            int at = to.indexOf(SESSION);
            if (at > 0 && to.startsWith("http") && new Site(to.substring(0, at), null, null, null).host().equalsIgnoreCase(site.host()) && !to.startsWith(site.base + "/")) {
                // And never from https back to http, where everybody on the way could read it
                if (site.secure() && !to.startsWith("https://")) {
                    Trouble trouble = new Trouble(Trouble.Kind.DOWNGRADE, "→ " + to.substring(0, at));
                    trouble.open = to.substring(0, at);
                    throw trouble;
                }
                throw new Moved(to.substring(0, at));
            }
            throw new Trouble(Trouble.Kind.NOT_SWARM, "→ " + to).status(answer.status);
        }
        JSONObject o;
        try {
            o = open(answer);
        } catch (Trouble e) {
            // Something answers there, it only has no idea of sessions
            if (e.kind == Trouble.Kind.NOT_FOUND) throw new Trouble(Trouble.Kind.NOT_SWARM, e.getMessage()).status(e.status);
            throw e;
        }
        String id = Json.text(o, "session_id");
        if (id == null) throw new Trouble(o.has("error") ? Trouble.Kind.LOGIN : Trouble.Kind.NOT_SWARM, Json.text(o, "error", ""));
        session = id;
        user = Json.text(o, "user_id", "local");
        version = Json.text(o, "version", "");
        appendUser = Json.flag(o, "output_append_user", true);
        permissions = new HashSet<>(Json.texts(o, "permissions"));
    }

    /** The JSON in an answer. Whatever isn't JSON didn't come from SwarmUI but from something in front of it. */
    private JSONObject open(Http.Answer answer) throws Trouble {
        JSONObject o = answer.body.length > 0 && answer.body[0] == '{' ? Json.read(answer.text()) : null;
        if (o != null && (answer.status < 300 || o.has("error") || o.has("error_id"))) return o;
        Trouble trouble = Http.judge(site, answer);
        throw trouble != null ? trouble : new Trouble(Trouble.Kind.NOT_SWARM, answer.server);
    }

    public boolean may(String permission) {
        // Very old servers don't tell, so let them decide themselves
        return permissions.isEmpty() || permissions.contains("*") || permissions.contains(permission);
    }

    /**
     * The models that are in a graphics card's memory. SwarmUI marks them in its lists, but forgets that whenever it looks for new files. The
     * backends still know it.
     */
    public Set<String> loaded() throws Trouble {
        Set<String> names = new HashSet<>();
        for (JSONObject one : Json.objects(call("ListLoadedModels").optJSONArray("models"))) names.add(Fields.clean(Json.text(one, "name", "")));
        if (!names.isEmpty() || !may("view_backends_list")) return names;
        JSONObject backends = call("ListBackends", "nonreal", false, "full_data", true);
        for (Iterator<String> ids = backends.keys(); ids.hasNext(); ) {
            JSONObject one = backends.optJSONObject(ids.next());
            if (one == null || !Arrays.asList("running", "idle").contains(Json.text(one, "status", ""))) continue;
            String name = Fields.clean(Json.text(one, "current_model", ""));
            if (!name.isEmpty()) names.add(name);
        }
        return names;
    }

    /** What "Save Files" is set to in this user's settings: whether the server keeps new pictures at all. Null if it doesn't say. */
    public Boolean saves() throws Trouble {
        JSONObject all = call("GetUserSettings").optJSONObject("settings");
        // It's written "SaveFiles" in the settings' file and "savefiles" here
        JSONObject one = all == null ? null : all.optJSONObject(all.has("savefiles") ? "savefiles" : "SaveFiles");
        return one == null || one.isNull("value") ? null : (Boolean) Json.flag(one, "value", true);
    }

    public JSONObject call(String route, Object... input) throws Trouble {
        return call(route, Json.of(input), Http.READ, null);
    }

    public JSONObject call(String route, JSONObject input, int timeout, Http.Call call) throws Trouble {
        for (int attempt = 0; ; attempt++) {
            String used = session;
            Json.put(input, "session_id", used);
            JSONObject o = open(Http.post(site, "/API/" + route, input.toString().getBytes(StandardCharsets.UTF_8), timeout, call));
            if (expired(o) && attempt == 0) {
                again(used, call);
                continue;
            }
            complain(o);
            return o;
        }
    }

    private static boolean expired(JSONObject o) {
        return "invalid_session_id".equals(Json.text(o, "error_id"));
    }

    /** SwarmUI has been restarted, or it's been a long time. */
    private synchronized void again(String used, Http.Call call) throws Trouble {
        if (!used.equals(session)) return;
        try {
            renew(call);
        } catch (Moved e) {
            throw new Trouble(Trouble.Kind.NOT_SWARM, e.to);
        }
    }

    static void complain(JSONObject o) throws Trouble {
        if (!o.has("error") && !o.has("error_id")) return;
        String id = Json.text(o, "error_id");
        Trouble trouble = new Trouble("bad_permissions".equals(id) ? Trouble.Kind.FORBIDDEN : Trouble.Kind.SWARM, Json.text(o, "error", id));
        trouble.id = id;
        throw trouble;
    }

    /** Gets told about every message of a websocket. */
    public interface Listener {
        /** @return false to stop listening */
        boolean on(JSONObject message) throws Trouble;
    }

    /** Opens a websocket route and sends the input. The first message is looked at already, so an old session is no trouble. */
    public Line line(String route, JSONObject input) throws Trouble {
        return line(route, input, line -> { });
    }

    /** @param early gets the line as soon as the input is sent. The first message can take a while, and somebody may want to stop it before */
    public Line line(String route, JSONObject input, Consumer<Line> early) throws Trouble {
        for (int attempt = 0; ; attempt++) {
            String used = session;
            Json.put(input, "session_id", used);
            WebSocket socket = WebSocket.open(site, "/API/" + route);
            boolean fine = false;
            try {
                socket.send(input.toString());
                early.accept(new Line(this, socket, null));
                String first = socket.next();
                JSONObject o = first == null ? null : Json.read(first);
                if (o != null && expired(o) && attempt == 0) {
                    again(used, null);
                    continue;
                }
                fine = true;
                return new Line(this, socket, o);
            } finally {
                if (!fine) socket.close();
            }
        }
    }

    /** An open websocket route. */
    public static final class Line implements AutoCloseable {
        private final Api api;
        private final WebSocket socket;
        private JSONObject first;

        Line(Api api, WebSocket socket, JSONObject first) {
            this.api = api;
            this.socket = socket;
            this.first = first;
        }

        /** The next message, or null at the end. */
        public JSONObject next() throws Trouble {
            if (first != null) {
                JSONObject o = first;
                first = null;
                return o;
            }
            while (true) {
                String text = socket.next();
                if (text == null) return null;
                JSONObject o = Json.read(text);
                if (o != null) return o;
            }
        }

        public void send(JSONObject o) throws Trouble {
            Json.put(o, "session_id", api.session);
            socket.send(o.toString());
        }

        public boolean open() {
            return socket.open();
        }

        @Override
        public void close() {
            socket.close();
        }
    }

    /** Logs in to a SwarmUI with accounts. Gives back the token that stands for the login from then on. */
    public static String login(Site site, String user, String password) throws Trouble {
        String small = user.toLowerCase(Locale.ROOT);
        try {
            return enter(site, user, password);
        } catch (Trouble e) {
            // SwarmUI itself doesn't care about capital letters in the name, but what it's sent of the password depends on them
            if (!"invalid_login".equals(e.id) || small.equals(user)) throw e;
            return enter(site, small, password);
        }
    }

    private static String enter(Site site, String user, String password) throws Trouble {
        byte[] input = Json.of("username", user, "password", hashed(user, password)).toString().getBytes(StandardCharsets.UTF_8);
        Http.Answer answer = Http.post(site, "/API/Login", input, Http.READ, null);
        JSONObject o = answer.body.length > 0 && answer.body[0] == '{' ? Json.read(answer.text()) : null;
        if (o == null) {
            Trouble trouble = Http.judge(site, answer);
            throw trouble != null ? trouble : new Trouble(Trouble.Kind.NOT_SWARM, answer.server);
        }
        complain(o);
        for (Map.Entry<String, List<String>> header : answer.headers.entrySet()) {
            if (header.getKey() == null || !header.getKey().equalsIgnoreCase("Set-Cookie")) continue;
            for (String cookie : header.getValue()) {
                if (!cookie.startsWith("swarm_token=")) continue;
                String token = cookie.substring("swarm_token=".length()).split(";", 2)[0];
                if (!token.isEmpty()) return decode(token);
            }
        }
        throw new Trouble(Trouble.Kind.LOGIN, "No token");
    }

    /** SwarmUI's own page doesn't send the password itself either, only this, so the server's owner never sees what somebody types. */
    static String hashed(String user, String password) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(("swarmclientpw:" + user + ":" + password).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- Addresses of files ----

    /** Where a file from the history can be fetched. path is relative to the user's folder: raw/2026-12-29/1.png */
    public String view(String path) {
        return (appendUser ? "/View/" + escape(user) : "/Output") + "/" + escape(path);
    }

    /** The same as SwarmUI itself writes it, not escaped. */
    public String view(String path, boolean raw) {
        return raw ? (appendUser ? "View/" + user : "Output") + "/" + path : view(path);
    }

    /** Where to fetch what a generation or a model list calls src. SwarmUI doesn't escape anything there. */
    public String address(String src) {
        String path = src.startsWith("/") ? src.substring(1) : src;
        String query = "";
        int at = path.indexOf('?');
        if (path.startsWith("ViewSpecial/") && at > 0) {
            query = path.substring(at);
            path = path.substring(0, at);
        }
        return "/" + escape(path) + query;
    }

    /** The way back: "View/local/raw/x.png" is raw/x.png in the history. Null if it's something else. */
    public String path(String src) {
        String path = src.startsWith("/") ? src.substring(1) : src;
        String own = appendUser ? "View/" + user + "/" : "Output/";
        if (path.startsWith(own)) return path.substring(own.length());
        return path.startsWith("View/") && !appendUser ? path.substring(5) : null;
    }

    static String escape(String path) {
        StringBuilder all = new StringBuilder();
        for (String part : path.split("/", -1)) {
            if (all.length() > 0 || part.isEmpty()) all.append('/');
            try {
                all.append(URLEncoder.encode(part, "UTF-8").replace("+", "%20"));
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        }
        return all.toString();
    }

    private static String decode(String text) {
        if (text.indexOf('%') < 0) return text;
        try {
            return URLDecoder.decode(text.replace("+", "%2B"), "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return text;
        }
    }

    /** What kind of file it is, by its name: "image", "video", "audio", "html". */
    public static String sort(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        if (low.startsWith("data:")) return low.substring(5).split("/", 2)[0];
        int query = low.indexOf('?');
        if (query > 0) low = low.substring(0, query);
        switch (low.substring(low.lastIndexOf('.') + 1)) {
            case "webm":
            case "mp4":
            case "mov": return "video";
            case "mp3":
            case "aac":
            case "wav":
            case "ogg":
            case "flac": return "audio";
            case "html": return "html";
            default: return "image";
        }
    }
}
