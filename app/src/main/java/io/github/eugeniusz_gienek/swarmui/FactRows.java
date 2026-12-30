package io.github.eugeniusz_gienek.swarmui;

import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Facts;
import io.github.eugeniusz_gienek.swarmui.swarm.Group;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** What a picture was made with, or what's in a preset: to read, to copy, and to take over one by one. */
final class FactRows {
    private FactRows() {
    }

    /** @param from where the values come from when one is taken over */
    static View view(MainActivity activity, List<Facts.Fact> facts, JSONObject from) {
        LinearLayout all = Ui.column(activity);
        if (facts.isEmpty()) return all;
        LinearLayout chips = Ui.row(activity);
        String text = text(activity, facts);
        Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, activity.getString(R.string.copy_all), false, () -> Ui.copySecret(activity, text)), R.drawable.ic_copy, R.color.ink));
        Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, activity.getString(R.string.select_text), false, () -> select(activity, text)), R.drawable.ic_select, R.color.ink));
        all.addView(Ui.strip(activity, chips), Ui.below(activity, 4));
        boolean some = false;
        for (Facts.Fact fact : facts) some |= fact.id != null;
        for (Facts.Fact fact : facts) all.addView(row(activity, fact, from, some), Ui.below(activity, 6));
        return all;
    }

    private static View row(MainActivity activity, Facts.Fact fact, JSONObject from, boolean some) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(android.view.Gravity.TOP);
        String name = name(activity, fact);
        if (fact.id != null) {
            ImageButton[] take = new ImageButton[1];
            take[0] = Ui.iconButton(activity, R.drawable.ic_reuse, R.string.take_field, () -> {
                if (!activity.create().take(from, fact.id, name)) return;
                Ui.tick(take[0]);
                take[0].setImageResource(R.drawable.ic_check);
                take[0].setImageTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.good)));
            });
            take[0].setContentDescription(activity.getString(R.string.take_field_named, name));
            take[0].setImageTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.accent_ink)));
            LinearLayout.LayoutParams params = Ui.square(activity, 44);
            params.setMarginStart(-Ui.dp(activity, 10));
            row.addView(take[0], params);
        } else if (some) {
            // The words stay under each other
            row.addView(new View(activity), new LinearLayout.LayoutParams(Ui.dp(activity, 34), 1));
        }
        LinearLayout words = Ui.column(activity);
        words.setPadding(Ui.dp(activity, some ? 6 : 0), Ui.dp(activity, 2), 0, 0);
        words.addView(Ui.quiet(activity, name));
        TextView value = Ui.body(activity, fact.value);
        Ui.selectable(value);
        words.addView(value);
        row.addView(words, Ui.rest());
        return row;
    }

    static String name(MainActivity activity, Facts.Fact fact) {
        return fact.name != null ? fact.name : resolution(activity);
    }

    /** What the server calls the group with everything about the size. */
    static String resolution(MainActivity activity) {
        Swarm swarm = Swarm.get(activity);
        Group size = swarm.fields == null ? null : swarm.fields.groups.get("resolution");
        return size == null ? "Resolution" : size.name;
    }

    /** One thing in each line, for a note or a message. */
    private static String text(MainActivity activity, List<Facts.Fact> facts) {
        List<String> lines = new ArrayList<>();
        for (Facts.Fact fact : facts) lines.add(name(activity, fact) + ": " + fact.value);
        return String.join("\n", lines);
    }

    /** All in one piece, because one can't mark something across several fields. */
    private static void select(MainActivity activity, String text) {
        TextView all = Ui.body(activity, text);
        Ui.selectable(all);
        new Sheet(activity).title(activity.getString(R.string.select_text)).view(all).item(R.drawable.ic_copy, R.string.copy_all, () -> Ui.copySecret(activity, text)).show();
    }
}
