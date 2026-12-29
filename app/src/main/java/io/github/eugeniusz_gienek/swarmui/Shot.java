package io.github.eugeniusz_gienek.swarmui;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Meta;

/** One picture, video or sound that SwarmUI has made. */
final class Shot {
    /** Where to get it: View/... or data:... */
    final String src;
    /** Its path in the history, or null if it isn't saved there. */
    String path;
    final String metadata;
    private Meta meta;
    private Boolean starred;

    Shot(String src, String path, String metadata) {
        this.src = src;
        this.path = path;
        this.metadata = metadata;
    }

    Meta meta() {
        if (meta == null) meta = Meta.read(metadata);
        return meta;
    }

    boolean starred() {
        return starred != null ? starred : meta().starred || path != null && path.startsWith("Starred/");
    }

    void starred(boolean now) {
        starred = now;
    }

    String sort() {
        return Api.sort(src);
    }
}
