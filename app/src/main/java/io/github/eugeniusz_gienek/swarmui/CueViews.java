package io.github.eugeniusz_gienek.swarmui;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Cues;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.util.List;

/** The words that a model or a LoRA listens to, each of them one tap away from the prompt. And whether it fits at all. */
final class CueViews {
    /** Some have a hundred of them. */
    private static final int FEW = 8;

    private CueViews() {
    }

    /**
     * @param empty also says so when there are none, and how to change that
     * @return shows again what's in the prompt already
     */
    static Runnable fill(MainActivity activity, LinearLayout into, String type, JSONObject model, boolean empty) {
        into.removeAllViews();
        Cues cues = Cues.of(model);
        Swarm swarm = Swarm.get(activity);
        if (cues.none()) {
            if (empty) into.addView(none(activity, type, model));
            return () -> { };
        }
        Line plus = cues.positive.isEmpty() ? null : new Line(activity, into, cues.positive, false, cues.guessed);
        Line minus = cues.negative.isEmpty() ? null : new Line(activity, into, cues.negative, true, cues.negativeGuessed);
        Runnable update = () -> {
            if (swarm.fields == null) return;
            if (plus != null) plus.update();
            if (minus != null) minus.update();
        };
        update.run();
        return update;
    }

    private static View none(MainActivity activity, String type, JSONObject model) {
        boolean may = Swarm.get(activity).may("edit_model_metadata") && Json.flag(model, "local", true);
        TextView words = Ui.text(activity, activity.getString(may ? R.string.cues_none_add : R.string.cues_none), 13, R.color.quiet);
        words.setGravity(Gravity.CENTER_VERTICAL);
        if (!may) return words;
        words.setMinHeight(Ui.dp(activity, 44));
        words.setBackground(Ui.tappable(activity, 0, 12));
        words.setOnClickListener(v -> activity.open(new ModelEditPage(activity, type, model, () -> { })));
        Ui.role(words);
        return words;
    }

    /** All that belongs into one of the two prompts. */
    private static final class Line {
        private final MainActivity activity;
        private final Swarm swarm;
        private final List<String> words;
        private final boolean minus;
        private final Flow flow;
        private final TextView off;
        private String shown = "";
        private boolean all;

        Line(MainActivity activity, LinearLayout into, List<String> words, boolean minus, boolean guessed) {
            this.activity = activity;
            this.words = words;
            this.minus = minus;
            swarm = Swarm.get(activity);
            all = words.size() <= FEW + 1;
            String title = activity.getString(minus ? R.string.negative_words : R.string.trigger);
            into.addView(Ui.text(activity, guessed ? title + " · " + activity.getString(R.string.cues_guessed) : title, 13, R.color.quiet), Ui.below(activity, 8));
            flow = new Flow(activity, 8);
            into.addView(flow, Ui.below(activity, 6));
            off = Ui.text(activity, "", 13, R.color.quiet);
            into.addView(off, Ui.below(activity, 4));
        }

        void update() {
            String prompt = swarm.choice.get(swarm.fields, minus ? "negativeprompt" : "prompt");
            boolean counts = !minus || activity.create().negativeCounts();
            StringBuilder now = new StringBuilder().append(counts).append(all);
            int missing = 0;
            for (String word : words) {
                boolean in = Cues.in(prompt, word);
                if (!in) missing++;
                now.append(in ? '1' : '0');
            }
            // It's called with every letter that's typed
            if (shown.contentEquals(now)) return;
            shown = now.toString();
            flow.removeAllViews();
            if (words.size() > 1 && missing > 0) add(Ui.withIcon(chip(activity.getString(R.string.all), false, () -> put(words)), R.drawable.ic_add, R.color.ink), counts, false);
            for (String word : all ? words : words.subList(0, FEW)) {
                boolean in = Cues.in(prompt, word);
                TextView chip = Ui.withIcon(chip(word, in, () -> tap(word)), in ? R.drawable.ic_check : R.drawable.ic_add, in ? R.color.on_accent : R.color.ink);
                chip.setContentDescription(activity.getString(in ? (minus ? R.string.cue_out_negative : R.string.cue_out) : minus ? R.string.cue_in_negative : R.string.cue_in, word));
                chip.setOnLongClickListener(v -> {
                    Ui.copy(activity, word);
                    return true;
                });
                add(chip, counts, true);
            }
            if (!all) add(chip(activity.getString(R.string.show_all) + " (" + words.size() + ")", false, () -> {
                all = true;
                update();
            }), true, false);
            Ui.show(off, !counts);
            if (!counts) off.setText(activity.getString(R.string.negative_off, activity.create().cfg()));
        }

        /** Unlike other chips it shows everything, because one has to know what goes into the prompt. */
        private TextView chip(String text, boolean on, Runnable tap) {
            TextView chip = Ui.chip(activity, text, on, tap);
            chip.setSingleLine(false);
            chip.setMaxLines(4);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMaxWidth(Integer.MAX_VALUE);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6), Ui.dp(activity, 14), Ui.dp(activity, 6));
            return chip;
        }

        private void add(View chip, boolean counts, boolean word) {
            chip.setAlpha(counts ? 1 : 0.45f);
            // At CFG 1 nobody looks at the negative prompt. Then a tap says why, and what to do about it
            if (!counts) chip.setOnClickListener(v -> activity.create().explainNegative());
            ViewGroup.MarginLayoutParams params = new ViewGroup.MarginLayoutParams(Ui.WRAP, Ui.WRAP);
            params.setMarginEnd(Ui.dp(activity, 8));
            flow.addView(chip, params);
        }

        private void tap(String word) {
            String prompt = swarm.choice.get(swarm.fields, minus ? "negativeprompt" : "prompt");
            activity.create().write(minus, Cues.in(prompt, word) ? Cues.without(prompt, word) : Cues.with(prompt, word));
            update();
        }

        private void put(List<String> words) {
            String prompt = swarm.choice.get(swarm.fields, minus ? "negativeprompt" : "prompt");
            for (String word : words) prompt = Cues.with(prompt, word);
            activity.create().write(minus, prompt);
            update();
        }
    }

    // ---- Whether it fits ----

    /** A line that says it doesn't fit, or null if it does. */
    static View misfit(MainActivity activity, String type, String name, Runnable remove) {
        if (Swarm.get(activity).fits(type, name)) return null;
        TextView words = Ui.withIcon(Ui.text(activity, activity.getString(R.string.no_fit), 13.5f, R.color.warn_ink), R.drawable.ic_warn, R.color.warn_ink);
        words.setGravity(Gravity.CENTER_VERTICAL);
        words.setMinHeight(Ui.dp(activity, 44));
        words.setBackground(Ui.tappable(activity, 0, 12));
        words.setOnClickListener(v -> explain(activity, type, name, remove));
        Ui.role(words);
        return words;
    }

    static void explain(MainActivity activity, String type, String name, Runnable remove) {
        Swarm swarm = Swarm.get(activity);
        if (swarm.fields == null) return;
        Fields.Kind its = swarm.fields.kindOf(type, name), main = swarm.fields.kindOf("Stable-Diffusion", swarm.choice.get(swarm.fields, "model"));
        if (its == null || main == null) return;
        // The short names say more here: "Flux" and "SDXL"
        String one = its.compat == null ? "" : its.compat.code, other = main.compat == null ? "" : main.compat.code;
        boolean brief = !one.isEmpty() && !other.isEmpty() && !one.equals(other);
        Sheet sheet = new Sheet(activity).title(activity.getString(R.string.no_fit)).words(activity.getString(R.string.no_fit_words, Fields.last(name), brief ? one : its.name, brief ? other : main.name));
        sheet.item(R.drawable.ic_models, R.string.choose_other_model, () -> activity.create().chooseModel());
        if (remove != null) sheet.item(R.drawable.ic_delete, R.string.remove, remove);
        sheet.show();
    }
}
