package io.github.eugeniusz_gienek.swarmui;

import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

/** A wildcard: a list of lines, one of which gets into the prompt. */
final class WildcardPage extends Page {
    private final String name;
    private final String start;
    private EditText lines;
    private LinearLayout notes;

    /** start is the text of a new one, or null to get it from the server. */
    WildcardPage(MainActivity activity, String name, String start) {
        super(activity);
        this.name = name;
        this.start = start;
    }

    @Override
    View make() {
        LinearLayout inside = Ui.column(activity);
        notes = Ui.column(activity);
        inside.addView(notes);
        inside.addView(Ui.quiet(activity, text(R.string.wildcard_words)));
        lines = Ui.input(activity, "", start == null ? "" : start, Ui.LINES);
        lines.setMinLines(8);
        lines.setGravity(android.view.Gravity.TOP);
        lines.setContentDescription(name);
        boolean may = swarm.may("edit_wildcards");
        lines.setEnabled(may);
        inside.addView(lines, Ui.below(activity, 10));
        inside.addView(Ui.button(activity, text(R.string.add_to_prompt), !may, () -> {
            String prompt = swarm.fields == null ? "" : swarm.choice.get(swarm.fields, "prompt");
            activity.go(MainActivity.CREATE);
            activity.create().prompt((prompt.isEmpty() ? "" : prompt.trim() + " ") + "<wildcard:" + name + ">");
        }), Ui.below(activity, 12));
        if (may) {
            inside.addView(Ui.button(activity, text(R.string.save), true, this::save), Ui.below(activity, 8));
            if (start == null) inside.addView(Ui.button(activity, text(R.string.delete), false, () -> Sheet.ask(activity, text(R.string.delete_wildcard, name), null, text(R.string.delete), () -> {
                Api api = swarm.api;
                if (api != null) Work.run(() -> api.call("DeleteWildcard", "card", name), o -> done(), e -> Ui.say(activity, TroubleWords.title(activity, e)));
            })), Ui.below(activity, 8));
        }
        Api api = swarm.api;
        if (start == null && api != null) {
            // This one doesn't wrap its answer in "model" like it does for the others
            Work.run(() -> api.call("DescribeModel", "modelName", name, "subtype", "Wildcards"), o -> lines.setText(Json.text(o, "raw", "")),
                    e -> notes.addView(TroubleWords.helpful(activity, e, null)));
        }
        return scrolling(top(name, true), inside);
    }

    private void save() {
        Api api = swarm.api;
        if (api == null) return;
        String text = lines.getText().toString();
        Work.run(() -> api.call("EditWildcard", "card", name, "options", text), o -> done(), e -> {
            notes.removeAllViews();
            notes.addView(TroubleWords.helpful(activity, e, null));
        });
    }

    private void done() {
        Ui.say(activity, R.string.saved_server);
        activity.close(this);
        swarm.refresh(false, changes -> { });
    }
}
