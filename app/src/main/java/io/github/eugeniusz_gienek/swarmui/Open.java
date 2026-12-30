package io.github.eugeniusz_gienek.swarmui;

import io.github.eugeniusz_gienek.swarmui.net.Site;

/** A connection without encryption. Often that's all right, so there's only a small sign, and an answer for whoever asks. */
final class Open {
    private static final String FINE = "open is fine ";

    private Open() {
    }

    /** Whether somebody between here and the server could read along. */
    static boolean is(Swarm swarm) {
        return swarm.server != null && swarm.api != null && swarm.api.site.exposed();
    }

    static boolean shown(Swarm swarm) {
        return is(swarm) && !swarm.store.is(FINE + swarm.server.id, false);
    }

    static void show(Swarm swarm, boolean show) {
        if (swarm.server == null) return;
        swarm.store.set(FINE + swarm.server.id, !show);
        swarm.tell(Swarm.STATUS);
    }

    static void explain(MainActivity activity, Runnable changed) {
        Swarm swarm = Swarm.get(activity);
        if (!is(swarm)) return;
        Server server = swarm.server;
        boolean shown = shown(swarm);
        Site site = swarm.api.site;
        new Sheet(activity).title(activity.getString(R.string.open_title)).words(activity.getString(R.string.open_words, site.base))
                .item(R.drawable.ic_info, R.string.open_how, () -> Ui.browse(activity, "https://github.com/Eugeniusz-Gienek/SwarmUI-Android#https"))
                .item(R.drawable.ic_settings, R.string.change_address, () -> activity.open(new ConnectPage(activity, server, null)))
                .item(shown ? R.drawable.ic_check : R.drawable.ic_unlocked, shown ? R.string.open_fine : R.string.open_show, () -> {
                    swarm.store.set(FINE + server.id, shown);
                    changed.run();
                }).show();
    }
}
