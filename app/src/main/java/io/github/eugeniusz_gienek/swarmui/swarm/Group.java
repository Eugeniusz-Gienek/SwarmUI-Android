package io.github.eugeniusz_gienek.swarmui.swarm;

import org.json.JSONObject;

/** Fields that belong together, as SwarmUI has sorted them. */
public final class Group {
    public final String id, description;
    /** What the server calls it, what it's called here, and what it's for if the app knows that. */
    public final String english;
    public String name, about;
    /** The whole group is switched on and off as one. */
    public final boolean toggles;
    public final boolean open, advanced, canShrink;
    public final double priority;
    public Group parent;
    final String parentId;

    Group(JSONObject o) {
        id = Json.text(o, "id", "");
        english = name = Json.text(o, "name", id);
        description = Json.text(o, "description", "");
        toggles = Json.flag(o, "toggles", false);
        open = Json.flag(o, "open", false);
        advanced = Json.flag(o, "advanced", false);
        canShrink = Json.flag(o, "can_shrink", true);
        priority = Json.number(o, "priority", 10);
        parentId = Json.text(o, "parent");
    }

    void say(Words words) {
        name = words.name(english);
        about = words.about("=" + id);
    }
}
