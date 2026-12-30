package io.github.eugeniusz_gienek.swarmui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.util.List;

/** Into which pieces CLIP cuts a prompt, the same as "CLIP Tokenization" in SwarmUI. */
final class TokensPage extends Page {
    /** What CLIP reads in one go. */
    static final int ONCE = 75;
    private final String first;
    private EditText input;
    private TextView count;
    private LinearLayout notes;
    private Flow flow;
    private int turn;

    TokensPage(MainActivity activity, String first) {
        super(activity);
        this.first = first;
    }

    @Override
    View make() {
        LinearLayout inside = Ui.column(activity);
        input = Ui.input(activity, text(R.string.prompt_hint), first, Ui.LINES);
        input.setContentDescription(text(R.string.prompt));
        input.setBackground(Ui.shape(activity, R.color.card, 14));
        input.setMinLines(2);
        input.setMaxLines(8);
        input.setGravity(Gravity.TOP);
        Ui.typed(input, text -> later());
        inside.addView(input, Ui.wide());
        count = Ui.bold(activity, "", 18);
        inside.addView(count, Ui.below(activity, 14));
        flow = new Flow(activity, 6);
        inside.addView(flow, Ui.below(activity, 8));
        notes = Ui.column(activity);
        inside.addView(notes, Ui.wide());
        inside.addView(Ui.quiet(activity, text(R.string.tokens_words)), Ui.below(activity, 16));
        inside.addView(Ui.button(activity, text(R.string.into_prompt), false, () -> {
            activity.go(MainActivity.CREATE);
            activity.create().prompt(input.getText().toString());
        }), Ui.below(activity, 16));
        ask();
        return scrolling(top(text(R.string.tokens), true), inside);
    }

    private final Runnable asking = this::ask;

    /** Not for every letter. */
    private void later() {
        Work.MAIN.removeCallbacks(asking);
        Work.MAIN.postDelayed(asking, 350);
    }

    private void ask() {
        Api api = swarm.api;
        String text = input.getText().toString();
        int mine = ++turn;
        if (api == null) return;
        Work.run(() -> Json.objects(api.call("TokenizeInDetail", "text", text, "skipPromptSyntax", true).optJSONArray("tokens")), tokens -> {
            if (mine == turn) fill(tokens);
        }, e -> {
            if (mine != turn) return;
            notes.removeAllViews();
            notes.addView(TroubleWords.helpful(activity, e, this::ask), Ui.below(activity, 8));
        });
    }

    private void fill(List<JSONObject> tokens) {
        notes.removeAllViews();
        flow.removeAllViews();
        count.setText(says(tokens.size()));
        for (JSONObject token : tokens) {
            String text = Json.text(token, "text", "");
            // Without this mark the next piece belongs to the same word
            boolean end = text.endsWith("</w>");
            if (end) text = text.substring(0, text.length() - 4);
            double weight = Json.number(token, "weight", 1);
            LinearLayout piece = Ui.column(activity);
            piece.setGravity(Gravity.CENTER_HORIZONTAL);
            piece.setPadding(dp(8), dp(4), dp(8), dp(4));
            piece.setBackground(Ui.shape(activity, end ? R.color.raised : R.color.card, 8));
            piece.addView(Ui.body(activity, text));
            piece.addView(Ui.text(activity, Json.text(token, "id", "") + (Math.abs(weight - 1) < 0.005 ? "" : " · " + String.format(Ui.locale(activity), "%.2f", weight)), 11, Math.abs(weight - 1) < 0.005 ? R.color.quiet : R.color.accent_ink));
            ViewGroup.MarginLayoutParams params = new ViewGroup.MarginLayoutParams(Ui.WRAP, Ui.WRAP);
            params.setMarginEnd(dp(end ? 8 : 1));
            flow.addView(piece, params);
        }
    }

    /** "23/75": how much of the piece that CLIP reads at once is full. */
    private String says(int tokens) {
        return text(R.string.token_count, tokens, room(tokens));
    }

    static int room(int tokens) {
        return Math.max(1, (tokens + ONCE - 1) / ONCE) * ONCE;
    }
}
