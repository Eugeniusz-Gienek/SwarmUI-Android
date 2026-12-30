package io.github.eugeniusz_gienek.swarmui;

import android.content.res.ColorStateList;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** How the server is doing: graphics cards, memory, backends. And the few buttons one needs when it isn't doing well. */
final class ServerPage extends Page {
    private static final int EVERY = 3000;
    private LinearLayout inside, machine, backends;
    private boolean asking, there;
    private Api shownFor;

    ServerPage(MainActivity activity) {
        super(activity);
    }

    @Override
    View make() {
        inside = Ui.column(activity);
        machine = Ui.column(activity);
        backends = Ui.column(activity);
        fill();
        return scrolling(top(text(R.string.tab_server), false, Ui.iconButton(activity, R.drawable.ic_settings, R.string.settings, () -> activity.open(new SettingsPage(activity)))), inside);
    }

    private void fill() {
        inside.removeAllViews();
        if (swarm.state == Swarm.State.TROUBLE && swarm.trouble != null) inside.addView(TroubleWords.connection(activity));
        LinearLayout card = Ui.card(activity);
        card.setPadding(0, dp(6), 0, dp(6));
        for (Server one : swarm.store.servers()) {
            boolean current = swarm.server != null && one.id.equals(swarm.server.id);
            LinearLayout row = Ui.item(activity, current ? R.drawable.ic_check : R.drawable.ic_none, one.title(), one.base, () -> {
                if (current) activity.open(new ConnectPage(activity, one, null));
                else swarm.connect(one);
            });
            row.addView(Ui.iconButton(activity, R.drawable.ic_settings, R.string.open_connection, () -> activity.open(new ConnectPage(activity, one, null))));
            card.addView(row);
        }
        card.addView(Ui.item(activity, R.drawable.ic_add, text(R.string.new_server), null, () -> activity.open(new ConnectPage(activity, null, null))));
        inside.addView(card, Ui.below(activity, 4));
        if (swarm.api == null) return;
        inside.addView(machine, Ui.wide());
        inside.addView(backends, Ui.wide());
        card = Ui.card(activity);
        card.setPadding(0, dp(6), 0, dp(6));
        if (swarm.may("control_mem_clean")) {
            card.addView(Ui.item(activity, R.drawable.ic_bolt, text(R.string.free_vram), text(R.string.free_vram_words), () -> free(false)));
            card.addView(Ui.item(activity, R.drawable.ic_bolt, text(R.string.free_ram), text(R.string.free_ram_words), () -> free(true)));
        }
        if (swarm.may("restart_backends")) {
            card.addView(Ui.item(activity, R.drawable.ic_refresh, text(R.string.restart_backends), text(R.string.restart_backends_words), () -> Sheet.ask(activity, text(R.string.restart_backends_ask), text(R.string.restart_backends_warn), text(R.string.restart), () -> restart("all"))));
        }
        if (swarm.may("view_logs")) card.addView(Ui.item(activity, R.drawable.ic_log, text(R.string.log), text(R.string.log_words), () -> activity.open(new LogPage(activity))));
        card.addView(Ui.item(activity, R.drawable.ic_save, text(R.string.download_model), text(R.string.download_model_words), () -> activity.open(new DownloadPage(activity, null, null))));
        card.addView(Ui.item(activity, R.drawable.ic_open, text(R.string.open_web), text(R.string.open_web_words), () -> Ui.browse(activity, swarm.api.site.base)));
        inside.addView(card, Ui.below(activity, 12));
        if (!swarm.may("read_server_info_panels") || !swarm.may("view_backends_list") || !swarm.may("view_logs")) {
            inside.addView(Ui.quiet(activity, text(R.string.little_permission)), Ui.below(activity, 14));
        }
        String about = "SwarmUI " + swarm.api.version;
        if (!swarm.api.user.isEmpty()) about += " · " + text(R.string.user_is, swarm.api.user);
        about += " · " + text(swarm.api.site.secure() ? R.string.over_https : R.string.over_http);
        inside.addView(Ui.quiet(activity, about), Ui.below(activity, 14));
        if (Open.is(swarm)) {
            LinearLayout open = Ui.card(activity);
            open.setPadding(0, dp(6), 0, dp(6));
            open.addView(Ui.item(activity, R.drawable.ic_unlocked, text(R.string.open_title), text(R.string.open_short), () -> Open.explain(activity, () -> activity.create().news(Swarm.STATE))));
            inside.addView(open, Ui.below(activity, 12));
        }
    }

    // ---- Every few seconds, as long as somebody looks ----

    private final Runnable again = this::ask;

    private void ask() {
        Work.MAIN.removeCallbacks(again);
        Api api = swarm.api;
        if (!there || asking || api == null || swarm.state != Swarm.State.READY) return;
        asking = true;
        Work.run(() -> {
            JSONObject info = null, list = null;
            try {
                if (api.may("read_server_info_panels")) info = api.call("GetServerResourceInfo");
            } catch (Trouble e) {
                if (e.kind != Trouble.Kind.FORBIDDEN && e.kind != Trouble.Kind.SWARM) throw e;
            }
            try {
                if (api.may("view_backends_list")) list = api.call("ListBackends", "nonreal", false, "full_data", true);
            } catch (Trouble e) {
                if (e.kind != Trouble.Kind.FORBIDDEN && e.kind != Trouble.Kind.SWARM) throw e;
            }
            return new JSONObject[]{info, list};
        }, both -> {
            asking = false;
            if (api != swarm.api) return;
            fillMachine(both[0]);
            fillBackends(both[1]);
            Work.MAIN.postDelayed(again, EVERY);
        }, e -> {
            asking = false;
            if (api == swarm.api) swarm.lost(e);
            Work.MAIN.postDelayed(again, EVERY * 2);
        });
    }

    private void fillMachine(JSONObject info) {
        machine.removeAllViews();
        if (info == null) return;
        LinearLayout card = Ui.card(activity);
        JSONObject gpus = info.optJSONObject("gpus");
        if (gpus != null && gpus.length() > 0) for (Iterator<String> keys = gpus.keys(); keys.hasNext(); ) {
            JSONObject gpu = gpus.optJSONObject(keys.next());
            if (gpu == null) continue;
            card.addView(Ui.bold(activity, Json.text(gpu, "name", "GPU"), 15.5f), Ui.below(activity, card.getChildCount() == 0 ? 0 : 12));
            double used = Json.number(gpu, "used_memory", 0), total = Json.number(gpu, "total_memory", 0);
            gauge(card, text(R.string.vram), used / Math.max(1, total), Ui.size(activity, used) + " / " + Ui.size(activity, total));
            double busy = Json.number(gpu, "utilization_gpu", 0);
            gauge(card, text(R.string.busy), busy / 100, (int) busy + " %  ·  " + (int) Json.number(gpu, "temperature", 0) + " °C");
        }
        else card.addView(Ui.quiet(activity, text(R.string.no_gpu)));
        JSONObject ram = info.optJSONObject("system_ram"), cpu = info.optJSONObject("cpu");
        if (ram != null && Json.number(ram, "total", 0) > 0) {
            double used = Json.number(ram, "used", 0), total = Json.number(ram, "total", 1);
            card.addView(Ui.bold(activity, text(R.string.computer), 15.5f), Ui.below(activity, card.getChildCount() == 0 ? 0 : 12));
            gauge(card, text(R.string.ram), used / total, Ui.size(activity, used) + " / " + Ui.size(activity, total));
        }
        if (cpu != null) {
            double usage = Math.max(0, Math.min(1, Json.number(cpu, "usage", 0)));
            gauge(card, "CPU", usage, Math.round(usage * 100) + " %");
        }
        machine.addView(card, Ui.below(activity, 12));
    }

    private void gauge(LinearLayout to, String name, double part, String says) {
        LinearLayout row = Ui.row(activity);
        row.addView(Ui.quiet(activity, name), Ui.rest());
        row.addView(Ui.quiet(activity, says));
        to.addView(row, Ui.below(activity, 6));
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgress((int) Math.round(Math.max(0, Math.min(1, part)) * 1000));
        bar.setProgressTintList(ColorStateList.valueOf(activity.getColor(part > 0.95 ? R.color.bad : R.color.accent)));
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        to.addView(bar, new LinearLayout.LayoutParams(Ui.FULL, dp(10)));
    }

    private void fillBackends(JSONObject list) {
        backends.removeAllViews();
        if (list == null) return;
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.heading(activity, text(R.string.backends)));
        List<String> keys = new ArrayList<>();
        for (Iterator<String> all = list.keys(); all.hasNext(); ) keys.add(all.next());
        for (String key : keys) {
            JSONObject backend = list.optJSONObject(key);
            if (backend == null || !backend.has("status")) continue;
            String title = Json.text(backend, "title", ""), status = Json.text(backend, "status", ""), model = Json.text(backend, "current_model", "");
            if (title.isEmpty()) title = Json.text(backend, "type", "") + " " + key;
            boolean on = backend.optBoolean("enabled", true);
            LinearLayout row = Ui.row(activity);
            row.setMinimumHeight(dp(52));
            View dot = new View(activity);
            int color = status.equals("running") ? R.color.good : status.equals("errored") ? R.color.bad : status.equals("disabled") ? R.color.faint : R.color.warn;
            dot.setBackground(Ui.shape(activity, color, 5));
            LinearLayout.LayoutParams params = Ui.square(activity, 10);
            params.setMarginEnd(dp(12));
            row.addView(dot, params);
            LinearLayout words = Ui.column(activity);
            words.addView(Ui.oneLine(Ui.body(activity, title)));
            words.addView(Ui.oneLine(Ui.quiet(activity, status(status) + (model.isEmpty() ? "" : " · " + Fields.last(model)))));
            row.addView(words, Ui.rest());
            if (swarm.may("toggle_backends") || swarm.may("restart_backends")) {
                String name = title;
                row.addView(Ui.iconButton(activity, R.drawable.ic_more, R.string.more_actions, () -> {
                    Sheet sheet = new Sheet(activity).title(name);
                    if (swarm.may("restart_backends")) sheet.item(R.drawable.ic_refresh, R.string.restart, () -> restart(key));
                    if (swarm.may("toggle_backends")) sheet.item(on ? R.drawable.ic_stop : R.drawable.ic_play, on ? R.string.switch_off : R.string.switch_on, () -> {
                        Api api = swarm.api;
                        Work.run(() -> api.call("ToggleBackend", "backend_id", Integer.parseInt(key), "enabled", !on), o -> ask(), this::say);
                    });
                    sheet.show();
                }));
            }
            card.addView(row);
        }
        if (card.getChildCount() == 1) card.addView(Ui.body(activity, text(R.string.no_backends)), Ui.below(activity, 6));
        backends.addView(card, Ui.below(activity, 12));
    }

    private String status(String status) {
        switch (status) {
            case "running": return text(R.string.b_running);
            case "errored": return text(R.string.b_errored);
            case "disabled": return text(R.string.b_disabled);
            case "idle": return text(R.string.b_idle);
            case "loading":
            case "waiting": return text(R.string.b_loading);
            default: return status;
        }
    }

    private void free(boolean all) {
        Api api = swarm.api;
        Work.run(() -> api.call("FreeBackendMemory", "system_ram", all), o -> {
            Ui.say(activity, o.optInt("count") > 0 ? R.string.memory_freed : R.string.nothing_to_free);
            ask();
        }, this::say);
    }

    private void restart(String which) {
        Api api = swarm.api;
        Ui.say(activity, R.string.restarting);
        Work.run(() -> api.call("RestartBackends", Json.of("backend", which), 300_000, null), o -> {
            Ui.say(activity, R.string.restarted);
            ask();
        }, this::say);
    }

    private void say(Trouble e) {
        new Sheet(activity).title(TroubleWords.title(activity, e)).words(TroubleWords.advice(activity, e)).show();
    }

    @Override
    void shown() {
        there = true;
        if (shownFor != swarm.api) {
            shownFor = swarm.api;
            machine.removeAllViews();
            backends.removeAllViews();
        }
        fill();
        ask();
    }

    @Override
    void hidden() {
        there = false;
        Work.MAIN.removeCallbacks(again);
    }

    @Override
    public void news(int what) {
        if ((what & Swarm.STATE) != 0) shown();
    }
}
