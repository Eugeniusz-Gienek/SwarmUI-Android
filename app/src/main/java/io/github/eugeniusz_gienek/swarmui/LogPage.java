package io.github.eugeniusz_gienek.swarmui;

import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the server writes into its log, live. */
final class LogPage extends Page {
    private static final int MOST = 1500;

    private static final class Line {
        final long number;
        final String type, time, text;

        Line(long number, String type, String time, String text) {
            this.number = number;
            this.type = type;
            this.time = time;
            this.text = text;
        }
    }

    private final List<Line> lines = new ArrayList<>();
    private final List<JSONObject> types = new ArrayList<>();
    private final Map<String, Integer> colors = new HashMap<>();
    private String type = "Info";
    private long last = -1;
    private boolean there, asking;
    private int turn;
    private LinearLayout chips;
    private Rows<Line> rows;
    private ListView list;

    LogPage(MainActivity activity) {
        super(activity);
    }

    @Override
    View make() {
        LinearLayout page = Ui.column(activity);
        page.addView(top(text(R.string.log), true, Ui.iconButton(activity, R.drawable.ic_copy, R.string.copy_all, () -> {
            StringBuilder all = new StringBuilder();
            for (Line line : lines) all.append(line.time).append(' ').append(line.type).append(' ').append(line.text).append('\n');
            // More than that doesn't fit into the clipboard
            Ui.copy(activity, all.length() > 200_000 ? all.substring(all.length() - 200_000) : all);
        })));
        chips = Ui.row(activity);
        chips.setPadding(dp(12), 0, dp(12), dp(8));
        page.addView(Ui.strip(activity, chips));
        list = new ListView(activity);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        list.setStackFromBottom(true);
        rows = new Rows<>(lines, this::row);
        list.setAdapter(rows);
        page.addView(list, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        return page;
    }

    private View row(Line line, View old) {
        TextView view = old instanceof TextView ? (TextView) old : Ui.mono(Ui.text(activity, "", 11.5f, R.color.ink));
        view.setPadding(dp(12), dp(2), dp(12), dp(2));
        view.setTextIsSelectable(true);
        view.setText(text(R.string.log_line, line.time.length() > 11 ? line.time.substring(11, Math.min(19, line.time.length())) : line.time, line.text));
        Integer color = colors.get(line.type);
        view.setTextColor(line.type.equals("Error") ? activity.getColor(R.color.bad) : line.type.equals("Warning") ? activity.getColor(R.color.warn_ink) : color != null && type.length() == 0 ? color : activity.getColor(R.color.ink));
        return view;
    }

    private void fillTypes() {
        chips.removeAllViews();
        for (JSONObject one : types) {
            String name = Json.text(one, "name", "");
            Ui.addChip(chips, Ui.chip(activity, name, name.equals(type), () -> {
                type = name;
                lines.clear();
                rows.notifyDataSetChanged();
                last = -1;
                turn++;
                asking = false;
                fillTypes();
                ask();
            }));
        }
    }

    private final Runnable again = this::ask;

    private void ask() {
        Work.MAIN.removeCallbacks(again);
        Api api = swarm.api;
        if (!there || asking || api == null) return;
        asking = true;
        int mine = turn;
        String wanted = type;
        Work.run(() -> api.call("ListRecentLogMessages", Json.of("types", new JSONArray().put(wanted), "last_sequence_ids", Json.of(wanted, last)), Http.READ, null), o -> {
            if (mine != turn) return;
            asking = false;
            if (types.isEmpty()) {
                types.addAll(Json.objects(o.optJSONArray("types_available")));
                fillTypes();
            }
            JSONObject data = o.optJSONObject("data");
            for (JSONObject one : Json.objects(data == null ? null : data.optJSONArray(wanted))) {
                long number = (long) Json.number(one, "sequence_id", 0);
                lines.add(new Line(number, wanted, Json.text(one, "time", Json.text(one, "timestamp", "")), Json.text(one, "message", "")));
                last = Math.max(last, number);
            }
            while (lines.size() > MOST) lines.remove(0);
            rows.notifyDataSetChanged();
            Work.MAIN.postDelayed(again, 1500);
        }, e -> {
            if (mine != turn) return;
            asking = false;
            Ui.say(activity, TroubleWords.title(activity, e));
            Work.MAIN.postDelayed(again, 6000);
        });
    }

    @Override
    void shown() {
        there = true;
        ask();
    }

    @Override
    void hidden() {
        there = false;
        Work.MAIN.removeCallbacks(again);
    }
}
