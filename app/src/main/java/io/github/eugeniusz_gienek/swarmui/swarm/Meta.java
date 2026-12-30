package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** What SwarmUI has written down about a picture: how it was made. */
public final class Meta {
    /** The parameters by id, never null. */
    public final JSONObject params;
    /** Time, date, original prompt and so on, never null. */
    public final JSONObject extra;
    public final boolean starred;

    private Meta(JSONObject params, JSONObject extra, boolean starred) {
        this.params = params;
        this.extra = extra;
        this.starred = starred;
    }

    public static Meta read(String text) {
        JSONObject o = text == null || !text.trim().startsWith("{") ? null : Json.read(text);
        JSONObject params = o == null ? null : o.optJSONObject("sui_image_params");
        JSONObject extra = o == null ? null : o.optJSONObject("sui_extra_data");
        return new Meta(params == null ? new JSONObject() : params, extra == null ? new JSONObject() : extra, Json.flag(o, "is_starred", false));
    }

    public boolean empty() {
        return params.length() == 0;
    }

    /**
     * The parameters the way somebody has set them, and not what became of them: the prompt before wildcards were filled in, and without the
     * LoRAs that came from the prompt itself.
     */
    public JSONObject typed() {
        JSONObject typed = Json.copy(params);
        if (!extra.isNull("original_prompt")) Json.put(typed, "prompt", extra.opt("original_prompt"));
        if (!extra.isNull("original_negativeprompt")) Json.put(typed, "negativeprompt", extra.opt("original_negativeprompt"));
        List<String> prompted = Json.texts(extra, "prompted_loras"), names = Choice.texts(params, Facts.LORAS);
        if (prompted.isEmpty() || names.isEmpty()) return typed;
        for (String key : new String[]{Facts.LORAS, "loraweights", "lorasectionconfinement"}) {
            List<String> all = Choice.texts(params, key), left = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) if (i >= names.size() || !prompted.contains(names.get(i))) left.add(all.get(i));
            if (typed.has(key)) Json.put(typed, key, new JSONArray(left));
        }
        return typed;
    }

    /** The prompt as it was typed, before wildcards and the like were filled in. */
    public String prompt() {
        return Json.text(extra, "original_prompt", Json.text(params, "prompt", ""));
    }
}
