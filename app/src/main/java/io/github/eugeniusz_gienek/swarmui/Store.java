package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.content.SharedPreferences;

import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What stays on the phone: the servers, the settings, and what was last set for each server. */
final class Store {
    static final String THEME = "theme", LANGUAGE = "language", AUTO_SAVE = "autoSave", KEEP_ON = "keepOn", ADVANCED = "advanced", SHOW_PROMPT = "showPrompt", SHOW_REST = "showRest",
            NOTIFY = "notify", NOTIFY_PICTURE = "notifyPicture", REMEMBER = "remember", KEEP_PICTURES = "keepPictures", LOCK = "lock", SAVE_BARE = "saveBare", ENGLISH_FIELDS = "englishFields", HISTORY = "history";
    private static Store only;

    final SharedPreferences prefs;
    private final Safe safe = new Safe("passwords");
    private final List<Server> servers = new ArrayList<>();

    static synchronized Store get(Context context) {
        if (only == null) only = new Store(context.getApplicationContext());
        return only;
    }

    private Store(Context context) {
        prefs = context.getSharedPreferences("swarmui", Context.MODE_PRIVATE);
        JSONObject all = Json.read(prefs.getString("servers", "{}"));
        for (JSONObject one : Json.objects(all == null ? null : all.optJSONArray("all"))) servers.add(Server.read(one, safe));
    }

    List<Server> servers() {
        return new ArrayList<>(servers);
    }

    static Server fresh() {
        return new Server(UUID.randomUUID().toString());
    }

    /** The one that was used last, or null if there's none. */
    Server current() {
        String id = prefs.getString("current", "");
        for (Server server : servers) if (server.id.equals(id)) return server;
        return servers.isEmpty() ? null : servers.get(0);
    }

    void choose(Server server) {
        prefs.edit().putString("current", server.id).apply();
    }

    void keep(Server server) {
        for (int i = 0; i < servers.size(); i++) {
            if (servers.get(i).id.equals(server.id)) {
                servers.set(i, server);
                write();
                return;
            }
        }
        servers.add(server);
        write();
    }

    void forget(Server server) {
        servers.removeIf(one -> one.id.equals(server.id));
        prefs.edit().remove("choice " + server.id).remove("open is fine " + server.id).apply();
        write();
    }

    /**
     * What was last set for a server, encrypted like the passwords. Prompts and pictures are only in there if the user wants
     * that, see {@link io.github.eugeniusz_gienek.swarmui.swarm.Choice#write}.
     */
    void keepChoice(String server, JSONObject choice) {
        prefs.edit().putString("choice " + server, safe.lock(choice.toString())).apply();
    }

    boolean hasChoice(String server) {
        return prefs.contains("choice " + server);
    }

    JSONObject choice(String server) {
        return Json.read(safe.unlock(prefs.getString("choice " + server, "")));
    }

    private void write() {
        JSONArray all = new JSONArray();
        for (Server server : servers) all.put(server.write(safe));
        prefs.edit().putString("servers", Json.of("all", all).toString()).apply();
    }

    boolean is(String setting, boolean otherwise) {
        return prefs.getBoolean(setting, otherwise);
    }

    void set(String setting, boolean to) {
        prefs.edit().putBoolean(setting, to).apply();
    }

    String text(String setting, String otherwise) {
        return prefs.getString(setting, otherwise);
    }

    void set(String setting, String to) {
        prefs.edit().putString(setting, to).apply();
    }
}
