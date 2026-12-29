package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONObject;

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

    /** The prompt as it was typed, before wildcards and the like were filled in. */
    public String prompt() {
        return Json.text(extra, "original_prompt", Json.text(params, "prompt", ""));
    }
}
