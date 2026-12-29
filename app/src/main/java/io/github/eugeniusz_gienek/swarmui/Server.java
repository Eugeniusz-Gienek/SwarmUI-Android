package io.github.eugeniusz_gienek.swarmui;

import android.util.Base64;

import io.github.eugeniusz_gienek.swarmui.net.Site;
import io.github.eugeniusz_gienek.swarmui.net.Trust;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

/** One of the user's servers, with everything it takes to get in. */
final class Server {
    static final String OPEN = "", BASIC = "basic", KEY = "key";

    final String id;
    String name = "", base = "";
    /** Which lock the proxy has: none, user and password, or the whole Authorization header. */
    String lock = OPEN;
    String user = "", password = "", key = "";
    /** SwarmUI's own login. */
    String account = "", token = "";
    final List<X509Certificate> roots = new ArrayList<>(), exact = new ArrayList<>();
    private Trust trust;

    Server(String id) {
        this.id = id;
    }

    String title() {
        if (!name.isEmpty()) return name;
        return base.isEmpty() ? "SwarmUI" : new Site(base, null, null, null).place();
    }

    synchronized Trust trust() {
        if (trust == null) trust = new Trust(roots, exact);
        return trust;
    }

    synchronized void trustChanged() {
        trust = null;
    }

    Site site() {
        String authorization = lock.equals(BASIC) ? Site.basic(user, password) : lock.equals(KEY) ? key : null;
        return new Site(base, authorization, token, trust());
    }

    JSONObject write(Safe safe) {
        return Json.of("id", id, "name", name, "base", base, "lock", lock, "user", user, "password", safe.lock(password), "key", safe.lock(key),
                "account", account, "token", safe.lock(token), "roots", write(roots), "exact", write(exact));
    }

    static Server read(JSONObject o, Safe safe) {
        Server server = new Server(Json.text(o, "id", ""));
        server.name = Json.text(o, "name", "");
        server.base = Json.text(o, "base", "");
        server.lock = Json.text(o, "lock", OPEN);
        server.user = Json.text(o, "user", "");
        server.password = safe.unlock(Json.text(o, "password", ""));
        server.key = safe.unlock(Json.text(o, "key", ""));
        server.account = Json.text(o, "account", "");
        server.token = safe.unlock(Json.text(o, "token", ""));
        read(o, "roots", server.roots);
        read(o, "exact", server.exact);
        return server;
    }

    Server copy() {
        Server copy = new Server(id);
        copy.name = name;
        copy.base = base;
        copy.lock = lock;
        copy.user = user;
        copy.password = password;
        copy.key = key;
        copy.account = account;
        copy.token = token;
        copy.roots.addAll(roots);
        copy.exact.addAll(exact);
        return copy;
    }

    private static JSONArray write(List<X509Certificate> certificates) {
        JSONArray all = new JSONArray();
        for (X509Certificate one : certificates) {
            try {
                all.put(Base64.encodeToString(one.getEncoded(), Base64.NO_WRAP));
            } catch (CertificateEncodingException ignored) {
                // It has been read from this very encoding
            }
        }
        return all;
    }

    private static void read(JSONObject o, String key, List<X509Certificate> to) {
        for (String one : Json.texts(o, key)) to.addAll(Trust.read(Base64.decode(one, Base64.DEFAULT)));
    }
}
