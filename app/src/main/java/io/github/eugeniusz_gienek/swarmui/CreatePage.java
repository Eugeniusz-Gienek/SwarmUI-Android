package io.github.eugeniusz_gienek.swarmui;

import android.text.Editable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Lora;
import io.github.eugeniusz_gienek.swarmui.swarm.Media;
import io.github.eugeniusz_gienek.swarmui.swarm.Meta;
import io.github.eugeniusz_gienek.swarmui.swarm.Param;
import io.github.eugeniusz_gienek.swarmui.swarm.Scale;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Where pictures are made: the prompt, the model, all the fields, and what comes out of it. */
final class CreatePage extends Page implements FieldViews.Changes {
    private static final int MOST_THUMBS = 40;

    private FieldViews views;
    private TextView server;
    private View dot;
    /** So long can a prompt get before one has to scroll in it, or tap to see it whole. */
    private static final int LINES = 12;
    private TextView more, tokens;
    private boolean whole;
    private LinearLayout notes, content, promptCard, modelCard, loraCard, fieldsBox, bottom, attached;
    private ScrollView scroll;
    private Part promptPart, restPart;
    private StageView stage;
    private LinearLayout thumbs;
    private HorizontalScrollView thumbStrip;
    private EditText prompt, negative, filter;
    private LinearLayout suggestions;
    private View suggestionStrip;
    private TextView go;
    private View stop;
    private TextView minus, negativeOff;
    private View unlocked;
    private boolean filtering, filling;
    /** Null leaves it to whether there's something in it. */
    private Boolean showNegative;
    private boolean drawing;
    private final Map<String, TextView> counts = new HashMap<>();
    private final Map<String, ImageView> thumbViews = new HashMap<>();

    CreatePage(MainActivity activity) {
        super(activity);
    }

    // ---- Building ----

    @Override
    View make() {
        views = new FieldViews(activity, this);
        android.content.res.Configuration screen = activity.getResources().getConfiguration();
        // A tablet that stands has enough room for a big picture on top. Next to it there would only be a hole below it
        boolean wide = screen.screenWidthDp >= 720 && screen.screenWidthDp > screen.screenHeightDp;
        LinearLayout page = wide ? Ui.column(activity) : new Middle(activity, 760);
        page.addView(header());
        content = Ui.column(activity);
        content.setPadding(dp(12), dp(2), dp(12), dp(16));
        scroll = new ScrollView(activity);
        scroll.addView(content);
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) v.post(this::fitPrompt);
        });
        notes = Ui.column(activity);
        LinearLayout stageBox = Ui.column(activity), under = page;
        stage = new StageView(activity);
        stage.setOnClickListener(v -> openShown());
        stageBox.addView(stage, Ui.wide());
        thumbs = Ui.row(activity);
        thumbs.setPadding(0, dp(8), 0, 0);
        thumbStrip = Ui.strip(activity, thumbs);
        stageBox.addView(thumbStrip, Ui.wide());
        if (wide) {
            // Next to each other on tablets and phones that lie on their side
            LinearLayout both = Ui.row(activity);
            both.setGravity(Gravity.TOP);
            stageBox.setPadding(dp(12), 0, 0, dp(12));
            both.addView(stageBox, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
            LinearLayout right = Ui.column(activity);
            right.addView(scroll, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
            both.addView(right, new LinearLayout.LayoutParams(0, Ui.FULL, 1));
            under = right;
            page.addView(both, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
            content.addView(notes);
        } else {
            content.addView(notes);
            content.addView(stageBox, Ui.wide());
            page.addView(scroll, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        }
        promptCard = Ui.card(activity);
        promptCard.setPadding(dp(8), dp(8), dp(8), dp(4));
        promptPart = new Part(Store.SHOW_PROMPT, R.string.prompt);
        promptPart.inside.addView(promptCard, Ui.wide());
        promptPart.extra = Ui.iconButton(activity, R.drawable.ic_history, R.string.history, () -> activity.open(new HistoryPage(activity)));
        promptPart.head.addView(promptPart.extra, 1);
        fillPrompt();
        restPart = new Part(Store.SHOW_REST, R.string.model_and_fields);
        modelCard = Ui.column(activity);
        restPart.inside.addView(modelCard, Ui.wide());
        loraCard = Ui.column(activity);
        restPart.inside.addView(loraCard, Ui.wide());
        fieldsBox = Ui.column(activity);
        restPart.inside.addView(fieldsBox, Ui.wide());
        bottom = Ui.row(activity);
        bottom.setPadding(dp(12), dp(8), dp(12), dp(8));
        go = Ui.button(activity, "", true, this::generate);
        go.setMinHeight(dp(52));
        go.setTextSize(16.5f);
        bottom.addView(go, Ui.rest());
        View stopButton = Ui.iconButton(activity, R.drawable.ic_stop, R.string.stop, () -> {
            Ui.tick(stop);
            swarm.interrupt();
        });
        stopButton.setBackground(Ui.tappable(activity, R.color.bad_soft, 26));
        LinearLayout.LayoutParams params = Ui.square(activity, 52);
        params.setMarginStart(dp(10));
        bottom.addView(stopButton, params);
        stop = stopButton;
        under.addView(bottom);
        fillAll();
        return page;
    }

    // ---- Folding ----

    /**
     * A part of the page that folds up to its name and what's set in there. Then nothing in it can be changed by accident, and there's more room
     * for the pictures.
     */
    private final class Part {
        /** Something to tap next to the title, or null. */
        View extra;
        final LinearLayout inside = Ui.column(activity);
        private final LinearLayout head = Ui.row(activity);
        private final TextView name, about = Ui.quiet(activity, "");
        private final ImageView arrow = Ui.icon(activity, R.drawable.ic_up, R.color.quiet);
        private final String key;
        private final int title;

        Part(String key, int title) {
            this.key = key;
            this.title = title;
            LinearLayout words = Ui.column(activity);
            name = Ui.heading(activity, text(title));
            words.addView(name);
            about.setMaxLines(2);
            about.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(about);
            head.addView(words, Ui.rest());
            head.addView(arrow, Ui.square(activity, 28));
            head.setOnClickListener(v -> {
                swarm.store.set(key, !open());
                if (!open()) Ui.keyboard(head, false);
                fillParts();
            });
            Ui.role(head);
            content.addView(head, Ui.below(activity, 8));
            content.addView(inside, Ui.wide());
        }

        boolean open() {
            return swarm.store.is(key, true);
        }

        void fill(boolean there, String says) {
            boolean open = open();
            Ui.show(head, there);
            Ui.show(inside, there && open);
            if (extra != null) Ui.show(extra, swarm.store.is(Store.HISTORY, false));
            about.setText(open ? "" : says);
            Ui.show(about, !open);
            name.setTextSize(open ? 13 : 15.5f);
            name.setTextColor(activity.getColor(open ? R.color.accent_ink : R.color.ink));
            arrow.setImageResource(open ? R.drawable.ic_up : R.drawable.ic_down);
            head.setMinimumHeight(dp(open ? 44 : 54));
            head.setBackground(Ui.tappable(activity, open ? 0 : R.color.card, open ? 14 : 18));
            head.setPadding(dp(open ? 4 : 16), open ? 0 : dp(8), dp(12), open ? 0 : dp(8));
            head.setContentDescription(text(title) + ", " + text(open ? R.string.opened : R.string.closed));
        }
    }

    private void fillParts() {
        boolean there = swarm.fields != null;
        String written = there ? swarm.choice.get(swarm.fields, "prompt").trim().replace('\n', ' ') : "";
        promptPart.fill(there, written.isEmpty() ? text(R.string.prompt_hint) : written);
        restPart.fill(there, there && !restPart.open() ? summary() : "");
    }

    /** What's most important about the settings, as short as it gets. */
    private String summary() {
        Choice choice = swarm.choice;
        List<String> says = new ArrayList<>();
        String model = choice.get(swarm.fields, "model");
        says.add(model.isEmpty() ? text(R.string.choose_model) : Fields.last(model));
        int[] size = choice.size(swarm.fields);
        says.add(size[0] + "×" + size[1]);
        for (String id : new String[]{"steps", "cfgscale"}) {
            Param param = swarm.fields.get(id);
            if (param != null) says.add(param.name + " " + views.shown(param, choice.get(param)));
        }
        for (Lora lora : choice.loras) says.add(Fields.last(lora.name));
        says.addAll(choice.presets);
        switchedOn(swarm.fields.sections, says);
        return String.join("  ·  ", says);
    }

    private void switchedOn(List<Fields.Section> sections, List<String> to) {
        for (Fields.Section section : sections) {
            if (section.group != null && section.group.toggles && !swarm.choice.on(section.group)) continue;
            if (section.group != null && section.group.toggles) to.add(section.group.name);
            switchedOn(section.inside, to);
        }
    }

    private View header() {
        LinearLayout title = Ui.row(activity);
        title.setMinimumHeight(dp(48));
        title.setPadding(dp(8), 0, dp(8), 0);
        title.setBackground(Ui.tappable(activity, 0, 14));
        dot = new View(activity);
        LinearLayout.LayoutParams params = Ui.square(activity, 10);
        params.setMarginEnd(dp(10));
        title.addView(dot, params);
        server = Ui.oneLine(Ui.bold(activity, "", 18));
        title.addView(server, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP, 1));
        title.addView(Ui.icon(activity, R.drawable.ic_down, R.color.quiet), Ui.square(activity, 24));
        title.setOnClickListener(v -> chooseServer());
        title.setContentDescription(text(R.string.servers));
        Ui.role(title);
        LinearLayout row = Ui.row(activity);
        row.setPadding(dp(8), dp(4), dp(4), dp(2));
        LinearLayout left = Ui.row(activity);
        left.addView(title, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP, 1));
        android.widget.ImageButton open = Ui.iconButton(activity, R.drawable.ic_unlocked, R.string.not_encrypted, () -> Open.explain(activity, this::fillOpen));
        open.setImageTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.warn)));
        open.setLayoutParams(Ui.square(activity, 44));
        unlocked = open;
        left.addView(open);
        row.addView(left, Ui.rest());
        row.addView(Ui.iconButton(activity, R.drawable.ic_preset, R.string.presets, () -> activity.open(new PresetsPage(activity))));
        row.addView(Ui.iconButton(activity, R.drawable.ic_more, R.string.more_actions, this::menu));
        return row;
    }

    private void fillOpen() {
        Ui.show(unlocked, Open.shown(swarm));
    }

    private void chooseServer() {
        Sheet sheet = new Sheet(activity).title(text(R.string.servers));
        for (Server one : swarm.store.servers()) {
            boolean current = swarm.server != null && one.id.equals(swarm.server.id);
            sheet.item(current ? R.drawable.ic_check : R.drawable.ic_server, one.title(), one.base, () -> {
                if (!current || swarm.state != Swarm.State.READY) swarm.connect(one);
            });
        }
        if (swarm.server != null) sheet.item(R.drawable.ic_edit, text(R.string.rename_server), text(R.string.rename_server_words),
                () -> Sheet.type(activity, text(R.string.rename_server), text(R.string.name_hint), swarm.server.name, Ui.NAME, text(R.string.save), name -> swarm.rename(swarm.server.id, name)));
        if (swarm.server != null) sheet.item(R.drawable.ic_settings, R.string.open_connection, () -> activity.open(new ConnectPage(activity, swarm.server, swarm.trouble)));
        sheet.item(R.drawable.ic_add, R.string.new_server, () -> activity.open(new ConnectPage(activity, null, null)));
        sheet.show();
    }

    private void menu() {
        Sheet sheet = new Sheet(activity);
        if (swarm.fields != null) {
            sheet.item(R.drawable.ic_undo, text(R.string.reset), text(R.string.reset_words), () -> {
                Map<String, Object> before = before();
                swarm.choice.reset(swarm.fields);
                swarm.changed();
                refill();
                undo(before, R.string.reset_done);
            });
            sheet.item(R.drawable.ic_preset, text(R.string.presets), text(R.string.presets_menu), () -> activity.open(new PresetsPage(activity)));
            sheet.item(R.drawable.ic_history, text(R.string.history), text(R.string.history_menu), () -> activity.open(new HistoryPage(activity)));
            sheet.item(R.drawable.ic_refresh, text(R.string.refresh_lists), text(R.string.refresh_lists_words), () -> ModelsPage.lookFor(activity));
        }
        if (!swarm.items.isEmpty()) {
            sheet.item(R.drawable.ic_close, text(R.string.clear_session), text(R.string.clear_session_words), () -> {
                swarm.items.removeIf(item -> !item.busy());
                swarm.shown = null;
                swarm.tell(Swarm.ITEMS);
            });
        }
        sheet.item(R.drawable.ic_settings, R.string.settings, () -> activity.open(new SettingsPage(activity)));
        sheet.show();
    }

    // ---- The prompt ----

    private void fillPrompt() {
        filling = true;
        promptCard.removeAllViews();
        prompt = Ui.input(activity, text(R.string.prompt_hint), "", Ui.LINES);
        prompt.setContentDescription(text(R.string.prompt));
        prompt.setBackground(null);
        prompt.setTextSize(16.5f);
        prompt.setMinLines(3);
        prompt.setMaxLines(LINES);
        prompt.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(this::fillMore));
        prompt.setGravity(Gravity.TOP);
        Ui.typed(prompt, text -> {
            if (filling || swarm.fields == null) return;
            swarm.choice.set(swarm.fields, "prompt", text);
            swarm.changed();
            fillNegative();
            suggest(prompt);
            countLater();
            cued();
        });
        promptCard.addView(prompt, Ui.wide());
        more = Ui.text(activity, "", 14, R.color.accent_ink);
        more.setMinHeight(dp(44));
        more.setGravity(Gravity.CENTER_VERTICAL);
        more.setPadding(dp(14), 0, dp(14), 0);
        more.setBackground(Ui.tappable(activity, 0, 14));
        Ui.role(more);
        more.setOnClickListener(v -> {
            whole = !whole;
            fitPrompt();
            // It gets a lot shorter, and what's below shouldn't be where the prompt was
            if (!whole) scroll.post(() -> {
                android.graphics.Rect at = new android.graphics.Rect();
                scroll.offsetDescendantRectToMyCoords(promptCard, at);
                scroll.scrollTo(0, Math.max(0, at.top - dp(52)));
            });
        });
        Ui.show(more, false);
        tokens = Ui.quiet(activity, "");
        tokens.setMinHeight(dp(44));
        tokens.setGravity(Gravity.CENTER_VERTICAL);
        tokens.setPadding(dp(14), 0, dp(14), 0);
        tokens.setBackground(Ui.tappable(activity, 0, 14));
        tokens.setOnClickListener(v -> showTokens());
        Ui.role(tokens);
        Ui.show(tokens, false);
        LinearLayout under = Ui.row(activity);
        under.addView(more);
        under.addView(new View(activity), Ui.rest());
        under.addView(tokens);
        promptCard.addView(under, Ui.wide());
        attached = Ui.row(activity);
        attached.setPadding(dp(8), 0, dp(8), 0);
        promptCard.addView(Ui.strip(activity, attached));
        suggestions = Ui.row(activity);
        suggestions.setPadding(dp(4), dp(4), dp(4), dp(4));
        suggestionStrip = Ui.strip(activity, suggestions);
        promptCard.addView(suggestionStrip);
        Ui.show(suggestionStrip, false);
        negative = Ui.input(activity, text(R.string.negative_hint), "", Ui.LINES);
        negative.setContentDescription(text(R.string.negative_prompt));
        negative.setMaxLines(8);
        Ui.typed(negative, text -> {
            if (filling || swarm.fields == null) return;
            swarm.choice.set(swarm.fields, "negativeprompt", text);
            swarm.changed();
            suggest(negative);
            cued();
        });
        LinearLayout.LayoutParams params = Ui.wide();
        params.setMargins(dp(4), dp(4), dp(4), dp(4));
        promptCard.addView(negative, params);
        negativeOff = Ui.quiet(activity, "");
        negativeOff.setMinHeight(dp(44));
        negativeOff.setGravity(Gravity.CENTER_VERTICAL);
        negativeOff.setPadding(dp(18), 0, dp(12), 0);
        negativeOff.setBackground(Ui.tappable(activity, 0, 14));
        negativeOff.setOnClickListener(v -> explainNegative());
        Ui.role(negativeOff);
        promptCard.addView(negativeOff, Ui.wide());
        LinearLayout tools = Ui.row(activity);
        tools.addView(Ui.iconButton(activity, R.drawable.ic_image, R.string.add_picture, () -> addPicture()));
        tools.addView(Ui.iconButton(activity, R.drawable.ic_syntax, R.string.insert, this::insert));
        tools.addView(Ui.iconButton(activity, R.drawable.ic_weaker, R.string.weaker, () -> weigh(-0.1)));
        tools.addView(Ui.iconButton(activity, R.drawable.ic_stronger, R.string.stronger, () -> weigh(0.1)));
        tools.addView(new View(activity), Ui.rest());
        minus = Ui.text(activity, text(R.string.negative_short), 14, R.color.quiet);
        minus.setGravity(Gravity.CENTER);
        minus.setMinHeight(dp(48));
        minus.setPadding(dp(12), 0, dp(12), 0);
        minus.setBackground(Ui.tappable(activity, 0, 24));
        minus.setContentDescription(text(R.string.negative_prompt));
        Ui.role(minus);
        minus.setOnClickListener(v -> {
            if (!negativeCounts()) {
                explainNegative();
                return;
            }
            showNegative = negative.getVisibility() != View.VISIBLE;
            if (!showNegative) negative.clearFocus();
            fillNegative();
            if (showNegative) Ui.keyboard(negative, true);
        });
        tools.addView(minus);
        tools.addView(Ui.iconButton(activity, R.drawable.ic_close, R.string.clear_prompt, () -> {
            String old = prompt.getText().toString();
            if (old.isEmpty()) return;
            prompt.setText("");
            undo(() -> prompt.setText(old), R.string.prompt_cleared);
        }));
        promptCard.addView(tools);
        filling = false;
    }

    /** All of the field has to fit above the keyboard, or one would have to scroll twice to see its end. */
    private void fitPrompt() {
        int room = (scroll.getHeight() - dp(72)) / Math.max(1, prompt.getLineHeight()), most = scroll.getHeight() == 0 ? LINES : Math.max(4, Math.min(LINES, room));
        int lines = whole ? Integer.MAX_VALUE : most;
        if (prompt.getMaxLines() != lines) {
            prompt.setMaxLines(lines);
            if (prompt.hasFocus()) prompt.post(() -> prompt.bringPointIntoView(Math.max(0, prompt.getSelectionStart())));
        }
        if (negative.getMaxLines() != Math.min(8, most)) negative.setMaxLines(Math.min(8, most));
        prompt.post(this::fillMore);
    }

    private void fillMore() {
        // This comes after every layout, so it mustn't cause another one for nothing
        String says = text(whole ? R.string.prompt_less : R.string.prompt_all);
        if (!says.contentEquals(more.getText())) more.setText(says);
        Ui.show(more, prompt.getLineCount() > (whole ? LINES : prompt.getMaxLines()));
    }

    boolean negativeCounts() {
        List<JSONObject> chosen = new ArrayList<>();
        for (JSONObject preset : swarm.presets) {
            JSONObject values = preset.optJSONObject("param_map");
            if (values != null && swarm.choice.presets.contains(Json.text(preset, "title", ""))) chosen.add(values);
        }
        return swarm.fields == null || swarm.choice.negativeCounts(swarm.fields, swarm.features, chosen);
    }

    /** At CFG 1 it does nothing, so there's no point in writing one. What's written already stays, and says so. */
    private void fillNegative() {
        boolean counts = negativeCounts(), written = negative.length() > 0;
        boolean open = showNegative == null ? written : showNegative;
        minus.setAlpha(counts ? 1 : 0.45f);
        negative.setEnabled(counts);
        negative.setAlpha(counts ? 1 : 0.45f);
        Ui.show(negative, counts ? open || negative.hasFocus() : written);
        negativeOff.setText(text(R.string.negative_off, cfg()));
        Ui.show(negativeOff, !counts && written);
        cued();
    }

    /** They show which of their words are in the prompt already. */
    private final java.util.Map<View, Runnable> cues = new java.util.HashMap<>();

    private void cued() {
        for (Runnable one : cues.values()) one.run();
    }

    /** Below a model or a LoRA: the words it was taught with. */
    private void cues(LinearLayout into, String type, String name, boolean empty) {
        swarm.about(type, name, model -> cues.put(into, CueViews.fill(activity, into, type, model, empty)));
    }

    /** Puts something into the prompt or the negative prompt from elsewhere. */
    void write(boolean minus, String text) {
        view();
        if (swarm.fields == null) return;
        swarm.choice.set(swarm.fields, minus ? "negativeprompt" : "prompt", text);
        swarm.changed();
        EditText input = minus ? negative : prompt;
        filling = true;
        put(input, text);
        filling = false;
        input.setSelection(input.length());
        if (minus) showNegative = !text.isEmpty();
        fillNegative();
        countLater();
    }

    String cfg() {
        Param param = swarm.param("cfgscale");
        return param == null ? "CFG Scale" : param.name;
    }

    void explainNegative() {
        new Sheet(activity).title(text(R.string.negative_off_title)).words(text(R.string.negative_off_words, cfg()))
                .buttons(text(R.string.got_it), text(R.string.show_cfg, cfg()), () -> show(swarm.fields.get("cfgscale"))).show();
    }

    /** Opens everything around a field and scrolls to it. */
    private void show(Param param) {
        if (param == null) return;
        swarm.store.set(Store.SHOW_REST, true);
        filtering = false;
        for (io.github.eugeniusz_gienek.swarmui.swarm.Group group = param.home; group != null; group = group.parent) open(group.id, true, true);
        fillParts();
        fillFields();
        View view = fieldsBox.findViewWithTag(param.id);
        if (view == null) return;
        // It has no place yet
        scroll.postDelayed(() -> {
            if (!view.isAttachedToWindow()) return;
            android.graphics.Rect at = new android.graphics.Rect(0, 0, view.getWidth(), view.getHeight());
            scroll.offsetDescendantRectToMyCoords(view, at);
            scroll.smoothScrollTo(0, Math.max(0, at.top - scroll.getHeight() / 3));
        }, 80);
    }

    private void showTokens() {
        activity.open(new TokensPage(activity, prompt.getText().toString()));
    }

    private final Runnable counting = this::count;
    private String counted;

    private void countLater() {
        Work.MAIN.removeCallbacks(counting);
        Work.MAIN.postDelayed(counting, 700);
    }

    /** How long the prompt is for CLIP. Only the server can count that, so it isn't there while the server is away. */
    private void count() {
        Api api = swarm.api;
        String text = prompt.getText().toString();
        if (text.trim().isEmpty() || api == null || !swarm.may("use_tokenizer")) {
            counted = null;
            Ui.show(tokens, false);
            return;
        }
        if (text.equals(counted) && tokens.getVisibility() == View.VISIBLE) return;
        Work.run(() -> api.call("CountTokens", "text", text, "skipPromptSyntax", true).optInt("count", -1), count -> {
            if (!text.contentEquals(prompt.getText()) || count < 0) return;
            counted = text;
            tokens.setText(text(R.string.token_count, count, TokensPage.room(count)));
            Ui.show(tokens, true);
        }, e -> Ui.show(tokens, false));
    }

    private EditText typing() {
        return negative.hasFocus() ? negative : prompt;
    }

    private void type(String text) {
        EditText input = typing();
        int from = Math.max(0, input.getSelectionStart()), to = Math.max(from, input.getSelectionEnd());
        Editable all = input.getText();
        boolean space = from > 0 && !Character.isWhitespace(all.charAt(from - 1));
        all.replace(from, to, (space ? " " : "") + text);
    }

    private void insert() {
        if (swarm.fields == null) return;
        Sheet sheet = new Sheet(activity).title(text(R.string.insert));
        if (!swarm.fields.wildcards.isEmpty()) {
            sheet.item(R.drawable.ic_dice, text(R.string.wildcard), "<wildcard:…>", () -> Sheet.choose(activity, text(R.string.wildcard), swarm.fields.wildcards, name -> name, null, null, name -> type("<wildcard:" + name + ">")));
        }
        sheet.item(R.drawable.ic_dice, text(R.string.syntax_random), "<random:red|green|blue>", () -> type("<random:red|green|blue>"));
        sheet.item(R.drawable.ic_reuse, text(R.string.syntax_alternate), "<alternate:cat, dog>", () -> type("<alternate:cat, dog>"));
        sheet.item(R.drawable.ic_brush, text(R.string.syntax_segment), "<segment:face,0.6,0.5>", () -> type("<segment:face,0.6,0.5> "));
        sheet.item(R.drawable.ic_image, text(R.string.syntax_region), "<region:0,0,0.5,1>", () -> type("<region:0,0,0.5,1> "));
        sheet.item(R.drawable.ic_tokens, text(R.string.tokens), text(R.string.tokens_about), this::showTokens);
        sheet.item(R.drawable.ic_info, text(R.string.syntax_docs), null, () -> Ui.browse(activity, "https://github.com/mcmonkeyprojects/SwarmUI/blob/master/docs/Features/Prompt%20Syntax.md"));
        sheet.show();
    }

    /** (red hair:1.2) for what's selected, or for the word where the cursor is. */
    private void weigh(double by) {
        EditText input = typing();
        String all = input.getText().toString();
        int from = Math.min(input.getSelectionStart(), input.getSelectionEnd()), to = Math.max(input.getSelectionStart(), input.getSelectionEnd());
        if (from < 0) from = to = all.length();
        int[] result = new int[2];
        String now = Weights.change(all, from, to, by, result);
        if (now.equals(all)) {
            Ui.say(activity, R.string.select_words);
            return;
        }
        input.setText(now);
        input.setSelection(result[0], result[1]);
        input.requestFocus();
    }

    /** Words that fit what's being typed, from the list that's set in SwarmUI. */
    private void suggest(EditText input) {
        suggestions.removeAllViews();
        int at = input.getSelectionStart();
        String all = input.getText().toString();
        int start = at;
        while (start > 0 && ",\n<>|:()".indexOf(all.charAt(start - 1)) < 0) start--;
        String begun = at < 0 ? "" : all.substring(start, at).trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
        int from = start, found = 0;
        if (begun.length() >= 2) {
            for (String line : swarm.autocomplete) {
                String[] parts = line.split("\n");
                String plain = (parts.length > 1 ? parts[1] : parts[0]).toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
                if (!plain.startsWith(begun) || plain.equals(begun)) continue;
                Ui.addChip(suggestions, Ui.chip(activity, parts[0], false, () -> {
                    int lead = from;
                    while (lead < all.length() && all.charAt(lead) == ' ') lead++;
                    input.getText().replace(Math.min(lead, at), at, parts[0]);
                    Ui.show(suggestionStrip, false);
                }));
                if (++found >= 15) break;
            }
        }
        Ui.show(suggestionStrip, found > 0);
    }

    private void addPicture() {
        if (swarm.fields == null) return;
        Sheet sheet = new Sheet(activity).title(text(R.string.add_picture));
        sheet.item(R.drawable.ic_image, text(R.string.use_as_init), text(R.string.init_words), () -> pick(this::init));
        sheet.item(R.drawable.ic_attach, text(R.string.use_in_prompt), text(R.string.in_prompt_words), () -> pick(this::attach));
        sheet.item(R.drawable.ic_reuse, text(R.string.read_settings), text(R.string.read_settings_words), () -> activity.pick("image/*", uri -> Work.run(() -> {
            // Not through Inputs.take: that leaves out everything that's hidden in a picture
            return Meta.read(Inputs.metadata(activity, uri));
        }, meta -> {
            if (meta.empty()) new Sheet(activity).title(text(R.string.no_settings_inside)).words(text(R.string.no_settings_inside_words)).show();
            else reuse(meta);
        }, e -> Ui.say(activity, R.string.cant_read_file))));
        sheet.show();
    }

    private void pick(java.util.function.Consumer<Media> then) {
        activity.pick("image/*", uri -> Work.run(() -> Inputs.take(activity, uri), then, e -> Ui.say(activity, R.string.cant_read_file)));
    }

    private void fillAttached() {
        attached.removeAllViews();
        for (Media media : new ArrayList<>(swarm.choice.promptImages)) {
            FrameLayout frame = new FrameLayout(activity);
            ImageView view = new ImageView(activity);
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.rounded(view, 12);
            views.show(view, media);
            frame.addView(view, new FrameLayout.LayoutParams(dp(72), dp(72)));
            View remove = Ui.iconButton(activity, R.drawable.ic_close, R.string.remove, () -> {
                swarm.choice.promptImages.remove(media);
                swarm.changed();
                fillAttached();
            });
            remove.setBackground(Ui.tappable(activity, R.color.card, 20));
            frame.addView(remove, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP | Gravity.END));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(80), dp(80));
            params.setMarginEnd(dp(8));
            attached.addView(frame, params);
        }
    }

    // ---- Model and LoRAs ----

    private void fillModel() {
        cues.keySet().removeIf(one -> one.getParent() == modelCard);
        modelCard.removeAllViews();
        if (swarm.fields == null) return;
        String name = swarm.choice.get(swarm.fields, "model");
        Fields.Kind kind = swarm.fields.kindOf("Stable-Diffusion", name);
        boolean gone = !name.isEmpty() && !swarm.fields.has("Stable-Diffusion", name);
        LinearLayout row = Ui.row(activity);
        row.setBackground(Ui.tappable(activity, R.color.card, 18));
        row.setPadding(dp(10), dp(10), dp(14), dp(10));
        ImageView picture = new ImageView(activity);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackground(Ui.shape(activity, R.color.raised, 12));
        Ui.rounded(picture, 12);
        if (!name.isEmpty() && swarm.api != null) Pictures.get(activity).show(picture, swarm.api, swarm.api.address("ViewSpecial/Stable-Diffusion/" + name) + (swarm.edits > 0 ? "?edited=" + swarm.edits : ""), dp(64), null);
        row.addView(picture, Ui.square(activity, 52));
        LinearLayout words = Ui.column(activity);
        words.addView(Ui.oneLine(Ui.bold(activity, name.isEmpty() ? text(R.string.choose_model) : Fields.last(name), 16)));
        if (gone) words.addView(Ui.text(activity, text(R.string.gone_choose), 13, R.color.warn_ink));
        else words.addView(Ui.oneLine(Ui.quiet(activity, name.isEmpty() ? text(R.string.choose_model_words) : kind == null ? text(R.string.unknown_kind) : kind.name)));
        LinearLayout.LayoutParams params = Ui.rest();
        params.setMarginStart(dp(12));
        row.addView(words, params);
        row.addView(Ui.icon(activity, R.drawable.ic_next, R.color.quiet), Ui.square(activity, 24));
        row.setOnClickListener(v -> chooseModel());
        row.setContentDescription(text(R.string.model) + ": " + name + (gone ? ". " + text(R.string.gone_choose) : ""));
        Ui.role(row);
        modelCard.addView(row, Ui.wide());
        if (name.isEmpty() || gone) return;
        LinearLayout below = Ui.column(activity);
        below.setPadding(dp(4), 0, dp(4), 0);
        modelCard.addView(below, Ui.wide());
        cues(below, "Stable-Diffusion", name, false);
    }

    void chooseModel() {
        activity.open(new ModelsPage(activity, "Stable-Diffusion", model -> {
            swarm.chooseModel(model);
            activity.back();
        }));
    }

    private void fillLoras() {
        cues.keySet().removeIf(one -> one.getParent() != modelCard);
        loraCard.removeAllViews();
        if (swarm.fields == null) return;
        LinearLayout chips = Ui.row(activity);
        if (swarm.fields.get("loras") != null && !swarm.fields.modelsOf("LoRA").isEmpty()) {
            Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, "LoRA", false, () -> activity.open(new ModelsPage(activity, "LoRA", model -> {
                addLora(model);
                activity.back();
            }))), R.drawable.ic_add, R.color.ink));
        }
        Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, text(R.string.presets), false, () -> activity.open(new PresetsPage(activity))), R.drawable.ic_preset, R.color.ink));
        for (String preset : new ArrayList<>(swarm.choice.presets)) {
            Ui.addChip(chips, Ui.chip(activity, preset + "  ×", true, () -> {
                swarm.choice.presets.remove(preset);
                swarm.changed();
                fillNegative();
                fillLoras();
            }));
        }
        if (chips.getChildCount() > 0) loraCard.addView(Ui.strip(activity, chips), Ui.below(activity, 10));
        if (swarm.choice.loras.isEmpty()) return;
        LinearLayout card = Ui.card(activity);
        loraCard.addView(card, Ui.below(activity, 10));
        for (Lora lora : new ArrayList<>(swarm.choice.loras)) card.addView(lora(lora), Ui.below(activity, card.getChildCount() == 0 ? 0 : 18));
    }

    private View lora(Lora lora) {
        LinearLayout box = Ui.column(activity);
        String called = Fields.last(lora.name);
        // What it looks like, and next to it everything that can be set
        LinearLayout top = Ui.row(activity), beside = Ui.column(activity), title = Ui.row(activity), row = Ui.row(activity);
        ImageView picture = new ImageView(activity);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        android.graphics.drawable.LayerDrawable empty = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{Ui.shape(activity, R.color.raised, 14), activity.getDrawable(R.drawable.ic_models).mutate()});
        empty.getDrawable(1).setTint(activity.getColor(R.color.faint));
        empty.setLayerGravity(1, Gravity.CENTER);
        empty.setLayerSize(1, dp(28), dp(28));
        picture.setBackground(empty);
        Ui.rounded(picture, 14);
        picture.setContentDescription(text(R.string.preview_picture) + ": " + called);
        picture.setOnClickListener(v -> activity.open(new ModelPage(activity, "LoRA", lora.name)));
        top.addView(picture, Ui.square(activity, 88));
        LinearLayout.LayoutParams rest = Ui.rest();
        rest.setMarginStart(dp(12));
        top.addView(beside, rest);
        beside.addView(title, Ui.wide());
        TextView name = Ui.body(activity, called);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setMinHeight(dp(44));
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setOnClickListener(v -> activity.open(new ModelPage(activity, "LoRA", lora.name)));
        title.addView(name, Ui.rest());
        if (swarm.fields != null && !swarm.fields.has("LoRA", lora.name)) {
            // No weight for something that isn't there, just the way out
            title.addView(Ui.iconButton(activity, R.drawable.ic_delete, R.string.remove, () -> {
                swarm.choice.loras.remove(lora);
                swarm.changed();
                fillLoras();
            }));
            beside.addView(Ui.text(activity, text(R.string.gone_lora), 13, R.color.warn_ink));
            box.addView(top);
            return box;
        }
        swarm.about("LoRA", lora.name, model -> {
            String source = Json.text(model, "preview_image", "");
            // The server's placeholder says nothing
            if (swarm.api != null && !source.isEmpty() && !source.contains("placeholder")) Pictures.get(activity).show(picture, swarm.api, Pictures.address(swarm.api, source) + (swarm.edits > 0 && !source.startsWith("data:") ? (source.contains("?") ? "&" : "?") + "edited=" + swarm.edits : ""), dp(120), null);
        });
        Runnable remove = () -> {
            swarm.choice.loras.remove(lora);
            swarm.changed();
            fillLoras();
        };
        TextView weight = Ui.bold(activity, weight(lora.weight), 15);
        weight.setGravity(Gravity.CENTER);
        weight.setMinWidth(dp(56));
        weight.setMinHeight(dp(40));
        weight.setBackground(Ui.tappable(activity, R.color.raised, 12));
        // Most are used between -1 and 2. That's only what the slider starts with, some models want a lot more
        Param weights = swarm.fields == null ? null : swarm.fields.get("loraweights");
        boolean told = weights != null && weights.max < 9999999;
        Scale scale = new Scale(told ? weights.min : -10, told ? weights.max : 10, -1, 2, 0.05);
        Slider bar = new Slider(activity, scale, lora.weight, now -> {
            lora.weight = now;
            weight.setText(weight(now));
            swarm.changed();
        }, () -> { });
        bar.setContentDescription(called);
        java.util.function.DoublePredicate set = now -> {
            if (now == lora.weight) return false;
            lora.weight = now;
            weight.setText(weight(now));
            bar.to(now);
            swarm.changed();
            return true;
        };
        weight.setOnClickListener(v -> Sheet.type(activity, called, Json.plain(scale.min) + " – " + Json.plain(scale.max), Json.plain(lora.weight),
                android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED, text(R.string.ok), typed -> {
                    try {
                        set.test(Math.max(scale.min, Math.min(scale.max, Double.parseDouble(typed.replace(',', '.')))));
                    } catch (NumberFormatException e) {
                        // Nothing typed, nothing changed
                    }
                }));
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        row.addView(new Stepper(activity, -1, called, times -> set.test(scale.next(lora.weight, -1, times * scale.step)), () -> { }));
        row.addView(weight);
        row.addView(new Stepper(activity, 1, called, times -> set.test(scale.next(lora.weight, 1, times * scale.step)), () -> { }));
        title.addView(Ui.iconButton(activity, R.drawable.ic_more, R.string.more_actions, () -> {
            Sheet sheet = new Sheet(activity).title(Fields.last(lora.name));
            sheet.item(R.drawable.ic_info, R.string.details, () -> activity.open(new ModelPage(activity, "LoRA", lora.name)));
            sheet.item(R.drawable.ic_models, text(R.string.lora_where), text(place(lora.confinement)), () -> {
                List<String> places = new ArrayList<>();
                for (int place : Lora.PLACES) places.add(String.valueOf(place));
                Sheet.choose(activity, text(R.string.lora_where), places, place -> text(place(Integer.parseInt(place))), null, String.valueOf(lora.confinement), place -> {
                    lora.confinement = Integer.parseInt(place);
                    swarm.changed();
                });
            });
            sheet.item(R.drawable.ic_delete, R.string.remove, remove);
            sheet.show();
        }));
        beside.addView(row, Ui.wide());
        box.addView(top);
        box.addView(bar, Ui.wide());
        View misfit = CueViews.misfit(activity, "LoRA", lora.name, remove);
        if (misfit != null) box.addView(misfit, Ui.wide());
        LinearLayout words = Ui.column(activity);
        box.addView(words, Ui.wide());
        cues(words, "LoRA", lora.name, true);
        return box;
    }

    private String weight(double weight) {
        return String.format(Ui.locale(activity), "%.2f", weight);
    }

    private static int place(int confinement) {
        switch (confinement) {
            case 5: return R.string.lora_base;
            case 1: return R.string.lora_refiner;
            case 2: return R.string.lora_video;
            case 3: return R.string.lora_swap;
            default: return R.string.lora_everywhere;
        }
    }

    void addLora(String name) {
        String clean = Fields.clean(name);
        for (Lora lora : swarm.choice.loras) if (lora.name.equals(clean)) return;
        Lora lora = new Lora(clean, 1, 0);
        swarm.choice.loras.add(lora);
        swarm.changed();
        if (loraCard != null) fillLoras();
        // Whoever made it may have written down how strong it should be
        swarm.about("LoRA", name, model -> {
            double weight = Json.number(model, "lora_default_weight", 0);
            int place = (int) Json.number(model, "lora_default_confinement", 0);
            if (weight == 0 && place == 0 || lora.weight != 1) return;
            if (weight != 0) lora.weight = weight;
            lora.confinement = place;
            swarm.changed();
            if (loraCard != null) fillLoras();
        });
    }

    // ---- The fields ----

    private void fillFields() {
        fieldsBox.removeAllViews();
        counts.clear();
        if (swarm.fields == null) return;
        LinearLayout head = Ui.row(activity);
        head.setPadding(dp(4), 0, 0, 0);
        TextView title = Ui.heading(activity, text(R.string.fields));
        head.addView(title, Ui.rest());
        boolean advanced = swarm.store.is(Store.ADVANCED, false);
        TextView label = Ui.quiet(activity, text(R.string.advanced));
        label.setMinHeight(dp(44));
        label.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label);
        Switch toggle = Ui.toggle(activity, advanced, now -> {
            swarm.store.set(Store.ADVANCED, now);
            fillFields();
        });
        toggle.setContentDescription(text(R.string.advanced));
        label.setOnClickListener(v -> toggle.toggle());
        head.addView(toggle, Ui.after(activity, 6));
        head.addView(Ui.iconButton(activity, filtering ? R.drawable.ic_close : R.drawable.ic_search, filtering ? R.string.close_search : R.string.search, () -> {
            filtering = !filtering;
            fillFields();
            if (filtering) Ui.keyboard(filter, true);
        }));
        fieldsBox.addView(head, Ui.below(activity, 10));
        LinearLayout list = Ui.column(activity);
        if (filtering) {
            filter = Ui.input(activity, text(R.string.search_fields), "", Ui.NAME);
            filter.setBackground(Ui.shape(activity, R.color.card, 14));
            Ui.typed(filter, text -> fillSections(list, text.trim().toLowerCase(java.util.Locale.ROOT)));
            fieldsBox.addView(filter, Ui.wide());
        }
        fieldsBox.addView(list);
        fillSections(list, "");
    }

    private void fillSections(LinearLayout list, String wanted) {
        list.removeAllViews();
        counts.clear();
        built.clear();
        this.wanted = wanted;
        boolean advanced = swarm.store.is(Store.ADVANCED, false);
        for (Fields.Section section : swarm.fields.sections) {
            LinearLayout card = Ui.card(activity);
            card.setPadding(0, 0, 0, 0);
            if (section(card, section, advanced, wanted)) list.addView(card, Ui.below(activity, 8));
        }
    }

    /** What has places of its own on this page. */
    private static final Set<String> ELSEWHERE = new HashSet<>(java.util.Arrays.asList("prompt", "negativeprompt", "model", "loras", "loraweights", "loratencweights",
            "lorasectionconfinement", "promptimages", "promptaudios", "promptvideos"));

    /** Which fields there are at the moment, and what they were filtered by. */
    private final Set<String> built = new HashSet<>();
    private String wanted = "";

    /** What there is to set in this section. Null if there's no point in the whole section. */
    private List<Param> shown(Fields.Section section, boolean advanced, String wanted) {
        // Like in the browser: without a picture in the prompt there's nothing to set about it
        if (section.group != null && section.group.id.equals("imageprompting") && swarm.choice.promptImages.isEmpty() && wanted.isEmpty() && !swarm.choice.on(section.group)) return null;
        List<Param> shown = new ArrayList<>();
        for (Param param : section.params) if (!ELSEWHERE.contains(param.id) && swarm.choice.shown(swarm.fields, param, swarm.features, advanced, wanted)) shown.add(param);
        return shown;
    }

    private void names(List<Fields.Section> sections, Set<String> to) {
        for (Fields.Section section : sections) {
            List<Param> shown = shown(section, swarm.store.is(Store.ADVANCED, false), wanted);
            if (shown == null) continue;
            for (Param param : shown) to.add(param.id);
            names(section.inside, to);
        }
    }

    private boolean section(LinearLayout to, Fields.Section section, boolean advanced, String wanted) {
        List<Param> shown = shown(section, advanced, wanted);
        if (shown == null) return false;
        for (Param param : shown) built.add(param.id);
        LinearLayout inside = Ui.column(activity);
        inside.setPadding(dp(16), 0, dp(12), dp(10));
        boolean open = section.group == null || !wanted.isEmpty() || !section.group.canShrink || open(section.group.id, section.group.open);
        boolean any = !shown.isEmpty();
        if (open) for (Param param : shown) {
            View view = views.make(param);
            view.setTag(param.id);
            inside.addView(view);
        }
        for (Fields.Section child : section.inside) {
            LinearLayout box = Ui.column(activity);
            if (section(box, child, advanced, wanted)) {
                any = true;
                if (open) {
                    box.setBackground(Ui.shape(activity, R.color.raised_soft, 14));
                    inside.addView(box, Ui.below(activity, 6));
                }
            }
        }
        if (!any) return false;
        if (section.group != null) to.addView(groupHead(section, open));
        else inside.setPadding(dp(16), dp(10), dp(12), dp(10));
        if (open) to.addView(inside);
        return true;
    }

    private View groupHead(Fields.Section section, boolean open) {
        LinearLayout head = Ui.row(activity);
        head.setMinimumHeight(dp(54));
        head.setPadding(dp(16), 0, dp(12), 0);
        head.setBackground(Ui.tappable(activity, 0, 18));
        LinearLayout words = Ui.column(activity);
        words.addView(Ui.bold(activity, section.group.name, 15.5f));
        TextView count = Ui.quiet(activity, "");
        words.addView(count);
        counts.put(section.group.id, count);
        count(section, count);
        head.addView(words, Ui.rest());
        if (open && !(section.group.description.isEmpty() && section.group.about == null)) {
            head.addView(Ui.iconButton(activity, R.drawable.ic_info, R.string.about_group, () -> {
                Sheet sheet = new Sheet(activity).title(section.group.name);
                FieldViews.about(activity, sheet, section.group.name, section.group.english, section.group.about, section.group.description);
                sheet.show();
            }));
        }
        if (section.group.toggles) {
            Switch toggle = Ui.toggle(activity, swarm.choice.on(section.group), now -> {
                swarm.choice.turn(section.group, now);
                // Whoever switches it on wants to see what's in there
                if (now) open(section.group.id, true, true);
                swarm.changed();
                structure();
            });
            toggle.setContentDescription(section.group.name);
            head.addView(toggle);
        }
        if (section.group.canShrink) {
            head.addView(Ui.icon(activity, open ? R.drawable.ic_up : R.drawable.ic_down, R.color.quiet), Ui.square(activity, 28));
            head.setOnClickListener(v -> {
                open(section.group.id, !open, true);
                fillFields();
            });
            head.setContentDescription(section.group.name + ", " + text(open ? R.string.opened : R.string.closed));
        }
        return head;
    }

    /** Under the name of a group: what's different in there, or the size that will come out. */
    private void count(Fields.Section section, TextView view) {
        String says = "";
        if (section.group.id.equals("resolution")) {
            int[] size = swarm.choice.size(swarm.fields);
            says = size[0] + "×" + size[1];
        } else {
            int altered = altered(section);
            if (altered > 0) says = activity.getResources().getQuantityString(R.plurals.altered, altered, altered);
        }
        view.setText(says);
        Ui.show(view, !says.isEmpty());
    }

    private int altered(Fields.Section section) {
        int altered = 0;
        for (Param param : section.params) if (param.visible && Choice.supported(param, swarm.features) && swarm.choice.altered(param)) altered++;
        for (Fields.Section child : section.inside) altered += altered(child);
        return altered;
    }

    private boolean open(String group, boolean otherwise) {
        return swarm.store.is("open " + group, otherwise);
    }

    private void open(String group, boolean now, boolean keep) {
        if (keep) swarm.store.set("open " + group, now);
    }

    @Override
    public void value(Param param) {
        swarm.changed();
        recount(swarm.fields.sections);
        fillNegative();
        fillGo();
    }

    private void recount(List<Fields.Section> sections) {
        for (Fields.Section section : sections) {
            if (section.group != null && counts.containsKey(section.group.id)) count(section, counts.get(section.group.id));
            recount(section.inside);
        }
    }

    /** Most numbers change nothing around them. Then everything stays where it is, so that + can be tapped again and again. */
    @Override
    public void settled(Param param) {
        if (swarm.fields == null) return;
        Set<String> now = new HashSet<>();
        names(swarm.fields.sections, now);
        // How many seconds the frames make is written next to them
        if (!now.equals(built) || param.id.equals("videofps")) structure();
    }

    private boolean restructuring;

    @Override
    public void structure() {
        if (restructuring) return;
        restructuring = true;
        // Not while a finger is still on it
        fieldsBox.post(() -> {
            restructuring = false;
            fillNegative();
            if (filtering && filter != null && filter.length() > 0) {
                String text = filter.getText().toString();
                filter.setText(text);
            } else {
                fillFields();
            }
        });
    }

    // ---- Everything again ----

    private void fillAll() {
        refill();
        fillState();
        fillItems();
    }

    private void refill() {
        filling = true;
        if (swarm.fields != null) {
            put(prompt, swarm.choice.get(swarm.fields, "prompt"));
            put(negative, swarm.choice.get(swarm.fields, "negativeprompt"));
        }
        filling = false;
        countLater();
        if (Boolean.FALSE.equals(showNegative)) showNegative = null;
        fillNegative();
        fillParts();
        fillAttached();
        fillModel();
        fillLoras();
        fillFields();
        fillGo();
    }

    private static void put(EditText input, String text) {
        if (!input.getText().toString().equals(text)) input.setText(text);
    }

    /** What the notes were made from. */
    private Object[] said;

    private void fillState() {
        server.setText(swarm.server == null ? "SwarmUI" : swarm.server.title());
        fillOpen();
        int color = R.color.faint;
        if (swarm.state == Swarm.State.READY) {
            String kind = Json.text(swarm.backend, "class", "");
            color = kind.equals("error") ? R.color.bad : kind.isEmpty() ? R.color.good : R.color.warn;
        } else if (swarm.state == Swarm.State.TROUBLE) {
            color = swarm.trouble != null && swarm.trouble.passing() ? R.color.warn : R.color.bad;
        } else if (swarm.state == Swarm.State.CONNECTING) {
            color = R.color.warn;
        }
        dot.setBackground(Ui.shape(activity, color, 5));
        // Only if it says something else now. Whoever reads or marks something there doesn't want it to be taken away
        Object[] says = {swarm.state, swarm.trouble, swarm.generating(), swarm.fields == null, String.valueOf(swarm.backend), swarm.recovering, swarm.problem, server.getText().toString()};
        if (java.util.Arrays.equals(says, said)) {
            fillGo();
            return;
        }
        said = says;
        notes.removeAllViews();
        if (swarm.state == Swarm.State.TROUBLE && swarm.trouble != null && !swarm.generating()) {
            notes.addView(TroubleWords.connection(activity), note());
        } else if (swarm.state == Swarm.State.CONNECTING && swarm.fields == null) {
            notes.addView(Ui.quiet(activity, text(R.string.connecting_to, swarm.server.title())), note());
        } else if (swarm.state == Swarm.State.READY && swarm.backend != null && !Json.text(swarm.backend, "class", "").isEmpty() && !Json.text(swarm.backend, "message", "").isEmpty()) {
            // SwarmUI's own words about its backends
            LinearLayout card = Ui.card(activity);
            card.addView(Ui.withIcon(Ui.body(activity, Json.text(swarm.backend, "message")), R.drawable.ic_info, R.color.accent_ink));
            if (!swarm.backend.optBoolean("any_loading")) TroubleWords.add(card, Ui.button(activity, text(R.string.look_at_server), false, () -> activity.go(MainActivity.SERVER)));
            notes.addView(card, note());
        }
        if (swarm.recovering) {
            LinearLayout card = Ui.card(activity);
            card.addView(Ui.bold(activity, text(R.string.recovering), 16));
            card.addView(Ui.quiet(activity, text(R.string.recovering_words)), Ui.below(activity, 4));
            notes.addView(card, note());
        } else if (swarm.problem != null && !(swarm.gone() && !swarm.generating() && Swarm.away(swarm.problem))) {
            LinearLayout card = TroubleWords.helpful(activity, swarm.problem, null);
            if (String.valueOf(swarm.problem.getMessage()).contains("but the backend does not have that")) {
                // SwarmUI has it in its list, but ComfyUI got its own list before the file was there
                card.addView(Ui.body(activity, text(R.string.backend_behind)), Ui.below(activity, 8));
                TroubleWords.add(card, Ui.button(activity, text(R.string.refresh_lists), true, () -> {
                    swarm.problem = null;
                    fillState();
                    ModelsPage.lookFor(activity);
                }));
            }
            TroubleWords.add(card, Ui.button(activity, text(R.string.got_it), false, () -> {
                swarm.problem = null;
                fillState();
            }));
            notes.addView(card, note());
        }
        fillGo();
    }

    private LinearLayout.LayoutParams note() {
        LinearLayout.LayoutParams params = Ui.wide();
        params.bottomMargin = dp(10);
        return params;
    }

    private void fillGo() {
        boolean ready = swarm.state == Swarm.State.READY && swarm.fields != null;
        int images = 1;
        if (swarm.fields != null) {
            try {
                images = Integer.parseInt(swarm.choice.get(swarm.fields, "images"));
            } catch (NumberFormatException e) {
                // One then
            }
        }
        boolean busy = swarm.generating();
        int left = busy ? swarm.left() : 0;
        String text = text(busy ? R.string.generate_more : R.string.generate) + (images > 1 ? "  ×" + images : "");
        if (left > 0) text += "  ·  " + activity.getResources().getQuantityString(R.plurals.still_to_come, left, left);
        go.setText(text);
        go.setAlpha(ready ? 1 : 0.45f);
        Ui.show(stop, busy);
    }

    // ---- What comes out ----

    Generator.Item current() {
        if (swarm.shown != null) return swarm.shown;
        // The one that's furthest is the one to look at, then the newest finished one
        Generator.Item best = null;
        for (Generator.Item item : swarm.items) if (item.busy() && (best == null || item.overall > best.overall)) best = item;
        if (best != null) return best;
        for (Generator.Item item : swarm.items) if (item.done()) return item;
        return null;
    }

    private void fillItems() {
        Generator.Item now = current();
        if (now == null) {
            stage.empty(swarm.generating() ? waiting() : text(R.string.stage_empty));
        } else {
            int[] size = swarm.fields == null ? new int[]{1, 1} : swarm.choice.size(swarm.fields);
            if (swarm.api != null) stage.show(swarm.api, now, (float) size[0] / Math.max(1, size[1]), waiting());
        }
        List<Generator.Item> list = new ArrayList<>(swarm.items.subList(0, Math.min(MOST_THUMBS, swarm.items.size())));
        Ui.show(thumbStrip, list.size() > 1);
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            Generator.Item item = list.get(i);
            keys.add(item.key);
            ImageView view = thumbViews.get(item.key);
            if (view == null) {
                view = new ImageView(activity);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                view.setBackground(Ui.shape(activity, R.color.card, 12));
                Ui.rounded(view, 12);
                view.setOnClickListener(v -> {
                    // A second tap on the one that's shown opens it
                    if (swarm.shown == item || current() == item) {
                        swarm.shown = item;
                        openShown();
                        return;
                    }
                    swarm.shown = item;
                    fillItems();
                });
                thumbViews.put(item.key, view);
            }
            if (thumbs.indexOfChild(view) != i) {
                if (view.getParent() != null) ((ViewGroup) view.getParent()).removeView(view);
                LinearLayout.LayoutParams params = Ui.square(activity, 60);
                params.setMarginEnd(dp(8));
                thumbs.addView(view, i, params);
            }
            view.setContentDescription(text(item.done() ? R.string.finished_picture : R.string.generating));
            view.setForeground(item == now ? ring() : null);
            thumb(view, item);
        }
        for (String key : new ArrayList<>(thumbViews.keySet())) {
            if (keys.contains(key)) continue;
            thumbs.removeView(thumbViews.remove(key));
        }
        fillGo();
    }

    private android.graphics.drawable.Drawable ring() {
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setCornerRadius(dp(12));
        ring.setStroke(dp(3), activity.getColor(R.color.accent));
        return ring;
    }

    private void thumb(ImageView view, Generator.Item item) {
        if (item.done()) {
            if (swarm.api != null) Pictures.get(activity).show(view, swarm.api, Pictures.small(swarm.api, item.src), dp(72), null);
            return;
        }
        byte[] preview = item.preview;
        Object tag = view.getTag(R.id.change);
        if (preview == null || preview == tag) return;
        view.setTag(R.id.change, preview);
        Work.run(() -> {
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = 2;
            return android.graphics.BitmapFactory.decodeByteArray(preview, 0, preview.length, options);
        }, bitmap -> {
            if (!item.done()) view.setImageBitmap(bitmap);
        }, e -> { });
    }

    private String waiting() {
        if (swarm.recovering) return text(R.string.recovering);
        if (swarm.loading > 0) return text(R.string.loading_model);
        if (swarm.live == 0 && swarm.waiting > 0) return text(R.string.in_queue);
        return text(R.string.starting);
    }

    private void openShown() {
        Generator.Item now = current();
        if (now == null || !now.done() || swarm.api == null) return;
        List<Shot> shots = new ArrayList<>();
        int at = 0;
        for (Generator.Item item : swarm.items) {
            if (!item.done()) continue;
            if (item == now) at = shots.size();
            shots.add(new Shot(item.src, swarm.api.path(item.src), item.metadata));
        }
        activity.open(new PicturePage(activity, shots, at, null));
    }

    private void generate() {
        if (swarm.state != Swarm.State.READY || swarm.fields == null) {
            if (swarm.server != null) swarm.connect(swarm.server);
            return;
        }
        if (swarm.choice.get(swarm.fields, "model").isEmpty()) {
            Ui.say(activity, R.string.choose_model_first);
            chooseModel();
            return;
        }
        List<String> gone = swarm.choice.gone(swarm.fields, swarm.features);
        if (!gone.isEmpty()) {
            gone(gone);
            return;
        }
        Ui.tick(go);
        Ui.keyboard(prompt, false);
        activity.askForNotifications();
        swarm.generate();
    }

    /** SwarmUI would only say that something is invalid. */
    private void gone(List<String> names) {
        Sheet sheet = new Sheet(activity).title(text(R.string.gone_title)).words(String.join("\n", names) + "\n\n" + text(R.string.gone_words));
        sheet.item(R.drawable.ic_refresh, R.string.look_again, () -> ModelsPage.lookFor(activity));
        if (names.contains(swarm.choice.get(swarm.fields, "model"))) sheet.item(R.drawable.ic_models, R.string.choose_another, this::chooseModel);
        else sheet.item(R.drawable.ic_create, R.string.go_without, () -> {
            swarm.choice.leaveOutGone(swarm.fields);
            swarm.changed();
            refill();
            generate();
        });
        sheet.show();
    }

    // ---- What other pages and apps bring ----

    void prompt(String text) {
        view();
        if (swarm.fields == null) {
            // It may still be connecting. The field keeps it until then
            waitingPrompt = text;
            return;
        }
        swarm.choice.set(swarm.fields, "prompt", text);
        swarm.changed();
        refill();
    }

    /** Takes over a prompt, a negative one or both. Null leaves what's there. */
    void ideas(String plus, String minus) {
        view();
        if (swarm.fields == null) {
            if (plus != null) waitingPrompt = plus;
            return;
        }
        Map<String, Object> before = before();
        if (plus != null) swarm.choice.set(swarm.fields, "prompt", plus);
        if (minus != null) swarm.choice.set(swarm.fields, "negativeprompt", minus);
        swarm.changed();
        if (minus != null) showNegative = null;
        refill();
        undo(before, R.string.history_taken);
        // The prompt is what this is about, so it should be in sight
        if (promptPart.open()) scroll.post(() -> {
            android.graphics.Rect at = new android.graphics.Rect();
            scroll.offsetDescendantRectToMyCoords(promptCard, at);
            scroll.scrollTo(0, Math.max(0, at.top - dp(52)));
        });
    }

    private String waitingPrompt;
    private Media waitingInit;

    void init(Media media) {
        activity.go(MainActivity.CREATE);
        if (swarm.fields == null) {
            waitingInit = media;
            return;
        }
        Param param = swarm.fields.get("initimage");
        if (param == null) return;
        swarm.choice.set(param, media);
        swarm.choice.touch(param);
        if (param.home != null) open(param.home.id, true, true);
        swarm.changed();
        refill();
        Ui.say(activity, R.string.init_taken);
    }

    /** Puts what's in a preset into the fields, so that it can be seen and changed. */
    void apply(JSONObject preset, String title) {
        JSONObject values = preset.optJSONObject("param_map");
        activity.go(MainActivity.CREATE);
        if (swarm.fields == null || values == null) return;
        Map<String, Object> before = before();
        swarm.choice.apply(swarm.fields, values);
        // Not a second time on top of it
        swarm.choice.presets.remove(title);
        swarm.chooseModel(swarm.choice.get(swarm.fields, "model"));
        swarm.changed();
        refill();
        undo(before, R.string.settings_taken);
    }

    /** A single thing from a picture or a preset. The rest stays as it is, and so does the page that shows it. */
    boolean take(JSONObject from, String id, String called) {
        if (swarm.fields == null) {
            Ui.say(activity, R.string.connecting);
            return false;
        }
        view();
        String gone = swarm.choice.take(swarm.fields, from, id);
        if (gone != null) {
            new Sheet(activity).title(text(R.string.gone_title)).words(gone + "\n\n" + text(R.string.gone_words)).item(R.drawable.ic_refresh, R.string.look_again, () -> ModelsPage.lookFor(activity)).show();
            return false;
        }
        if (id.equals("model")) swarm.chooseModel(swarm.choice.get(swarm.fields, "model"));
        swarm.changed();
        refill();
        Ui.say(activity, text(R.string.field_taken, called));
        return true;
    }

    void attach(Media media) {
        activity.go(MainActivity.CREATE);
        swarm.choice.promptImages.add(media);
        swarm.changed();
        fillAttached();
    }

    void reuse(Meta meta) {
        activity.go(MainActivity.CREATE);
        if (swarm.fields == null || meta.empty()) return;
        Map<String, Object> before = before();
        List<String> missing = swarm.choice.reuse(swarm.fields, meta);
        swarm.chooseModel(swarm.choice.get(swarm.fields, "model"));
        swarm.changed();
        refill();
        if (missing.isEmpty()) undo(before, R.string.settings_taken);
        else new Sheet(activity).title(text(R.string.settings_taken)).words(text(R.string.settings_missing, String.join("\n", missing))).buttons(text(R.string.undo), text(R.string.ok), () -> { }).show();
    }

    /** What a field had in the picture that's shown. */
    String lastValue(String param) {
        Generator.Item item = current();
        if (item == null || !item.done()) return null;
        return Json.text(Meta.read(item.metadata).params, param);
    }

    private Map<String, Object> before() {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("choice", swarm.choice.copy());
        return before;
    }

    private void undo(Map<String, Object> before, int says) {
        undo(() -> {
            swarm.choice = (Choice) before.get("choice");
            swarm.changed();
            swarm.tell(Swarm.FIELDS | Swarm.CHOICE);
        }, says);
    }

    /** Says what has happened, with a way back for a few seconds. */
    private void undo(Runnable back, int says) {
        LinearLayout bar = Ui.row(activity);
        bar.setBackground(Ui.shape(activity, R.color.raised, 16));
        bar.setPadding(dp(16), dp(4), dp(8), dp(4));
        bar.addView(Ui.body(activity, text(says)), Ui.rest());
        TextView undo = Ui.bold(activity, text(R.string.undo), 15);
        undo.setTextColor(activity.getColor(R.color.accent_ink));
        undo.setGravity(Gravity.CENTER);
        undo.setMinHeight(dp(48));
        undo.setPadding(dp(12), 0, dp(12), 0);
        Ui.role(undo);
        bar.addView(undo);
        LinearLayout page = (LinearLayout) view();
        LinearLayout.LayoutParams params = Ui.wide();
        params.setMargins(dp(12), dp(4), dp(12), 0);
        View old = page.findViewWithTag("undo");
        if (old != null) page.removeView(old);
        bar.setTag("undo");
        page.addView(bar, page.indexOfChild(bottom), params);
        undo.setOnClickListener(v -> {
            page.removeView(bar);
            back.run();
        });
        bar.postDelayed(() -> page.removeView(bar), 7000);
        bar.announceForAccessibility(text(says));
    }

    // ---- News ----

    private int pending;

    @Override
    public void news(int what) {
        pending |= what;
        if (drawing) return;
        drawing = true;
        // Progress comes many times a second, for several pictures at once
        Work.MAIN.postDelayed(() -> {
            drawing = false;
            int now = pending;
            pending = 0;
            if (activity.current() == this) update(now);
        }, 60);
    }

    private void update(int what) {
        if ((what & (Swarm.FIELDS | Swarm.CHOICE)) != 0) {
            // Nobody wants the field to vanish that they're typing into
            if (!(fieldsBox.findFocus() instanceof EditText)) refill();
            if (swarm.fields != null && waitingPrompt != null) {
                String text = waitingPrompt;
                waitingPrompt = null;
                prompt(text);
            }
            if (swarm.fields != null && waitingInit != null) {
                Media media = waitingInit;
                waitingInit = null;
                init(media);
            }
        }
        if ((what & (Swarm.STATE | Swarm.STATUS | Swarm.PROBLEM)) != 0) fillState();
        if ((what & (Swarm.ITEMS | Swarm.STATUS | Swarm.STATE)) != 0) fillItems();
    }

    @Override
    void shown() {
        pending = 0;
        refill();
        fillState();
        fillItems();
    }

    @Override
    void resized() {
        thumbViews.clear();
        remake();
    }
}
