package io.github.eugeniusz_gienek.swarmui;

import android.widget.EditText;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.util.function.Consumer;

/**
 * The user's keys for CivitAI and Hugging Face. They're kept by SwarmUI, which downloads with them. They only pass through here: the phone doesn't
 * keep them, and SwarmUI never gives them back either.
 */
final class Keys {
    static final String CIVITAI = "civitai_api", HUGGING_FACE = "huggingface_api";
    private static final String NONE = "not set", SINCE = "last updated ";

    private Keys() {
    }

    static String title(String key) {
        return key.equals(CIVITAI) ? "CivitAI" : "Hugging Face";
    }

    /** Which key a download from there needs, or null. */
    static String of(String url) {
        if (url.contains("://civitai.")) return CIVITAI;
        return url.startsWith("https://huggingface.co/") ? HUGGING_FACE : null;
    }

    /** Gets the day since when there's a key, "" if there's none, or null if the server doesn't say. */
    static void status(Swarm swarm, String key, Consumer<String> then) {
        Api api = swarm.api;
        if (api == null || !api.may("read_user_settings")) {
            then.accept(null);
            return;
        }
        Work.run(() -> Json.text(api.call("GetAPIKeyStatus", "keyType", key), "status", NONE), status -> then.accept(status.equals(NONE) ? "" : status.replace(SINCE, "")), e -> then.accept(null));
    }

    static String says(MainActivity activity, String status) {
        return status == null ? activity.getString(R.string.key_unknown) : status.isEmpty() ? activity.getString(R.string.key_none) : activity.getString(R.string.key_since, status);
    }

    /** Asks for a new one. */
    static void show(MainActivity activity, String key, Runnable done) {
        Swarm swarm = Swarm.get(activity);
        if (swarm.api == null) return;
        if (!swarm.may("edit_user_settings")) {
            new Sheet(activity).title(activity.getString(R.string.key_for, title(key))).words(activity.getString(R.string.key_not_allowed)).show();
            return;
        }
        status(swarm, key, status -> {
            EditText input = Ui.input(activity, activity.getString(R.string.key_paste), "", Ui.SECRET);
            input.setContentDescription(activity.getString(R.string.key_paste));
            Sheet sheet = new Sheet(activity).title(activity.getString(R.string.key_for, title(key)));
            sheet.words(says(activity, status) + "\n\n" + activity.getString(R.string.key_words) + (swarm.api != null && swarm.api.site.exposed() ? "\n\n" + activity.getString(R.string.key_open) : "")).view(input);
            sheet.item(R.drawable.ic_open, activity.getString(R.string.key_where), activity.getString(R.string.key_where_words),
                    () -> Ui.browse(activity, key.equals(CIVITAI) ? "https://civitai.com/user/account" : "https://huggingface.co/settings/tokens"));
            if (status != null && !status.isEmpty()) sheet.item(R.drawable.ic_delete, R.string.key_remove, () -> send(activity, key, "none", done));
            sheet.buttons(activity.getString(R.string.cancel), activity.getString(R.string.save), () -> {
                String typed = input.getText().toString().trim();
                if (!typed.isEmpty()) send(activity, key, typed, done);
            }).show();
            Ui.keyboard(input, true);
        });
    }

    private static void send(MainActivity activity, String key, String value, Runnable done) {
        Api api = Swarm.get(activity).api;
        if (api == null) return;
        JSONObject input = Json.of("keyType", key, "key", value);
        Work.run(() -> api.call("SetAPIKey", input, 30_000, null), o -> {
            Ui.say(activity, R.string.saved_server);
            if (done != null) done.run();
        }, e -> new Sheet(activity).title(TroubleWords.title(activity, e)).words(TroubleWords.advice(activity, e)).show());
    }
}
