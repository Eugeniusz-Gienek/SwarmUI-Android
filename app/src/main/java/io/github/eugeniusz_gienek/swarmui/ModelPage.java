package io.github.eugeniusz_gienek.swarmui;

import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Cues;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.util.Set;

/** One model, LoRA or whatever: what it is, what its maker says about it, and what can be done with it. */
final class ModelPage extends Page {
    private final String type, name;
    private LinearLayout inside;
    private JSONObject model;
    private boolean loading;

    ModelPage(MainActivity activity, String type, String name) {
        super(activity);
        this.type = type;
        this.name = name;
    }

    @Override
    View make() {
        inside = Ui.column(activity);
        inside.addView(Ui.quiet(activity, text(R.string.loading)));
        load();
        return scrolling(top(Fields.last(name), true), inside);
    }

    private void load() {
        Api api = swarm.api;
        if (api == null) return;
        Work.run(() -> {
            JSONObject o = api.call("DescribeModel", "modelName", name, "subtype", type).optJSONObject("model");
            if (type.equals("Stable-Diffusion") && api.loaded().contains(Fields.clean(name))) Json.put(o, "loaded", true);
            return o;
        }, o -> {
            model = o;
            fill();
        }, e -> {
            inside.removeAllViews();
            if (e.kind == Trouble.Kind.SWARM && (swarm.fields == null || !swarm.fields.has(type, name) || String.valueOf(e.getMessage()).contains("not found"))) {
                inside.addView(Ui.bold(activity, text(R.string.gone_title), 18));
                inside.addView(Ui.quiet(activity, name));
                inside.addView(Ui.body(activity, text(R.string.gone_words)), Ui.below(activity, 8));
                inside.addView(Ui.button(activity, text(R.string.look_again), false, () -> {
                    Ui.say(activity, R.string.refreshing);
                    swarm.refresh(true, changes -> load());
                }), Ui.below(activity, 12));
                return;
            }
            inside.addView(TroubleWords.helpful(activity, e, this::load));
        });
    }

    private void fill() {
        inside.removeAllViews();
        if (model == null) return;
        String picture = Json.text(model, "preview_image", "");
        if (!picture.isEmpty() && !picture.contains("placeholder") && swarm.api != null) {
            ImageView view = new ImageView(activity);
            view.setAdjustViewBounds(true);
            view.setMaxHeight(dp(320));
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Pictures.get(activity).show(view, swarm.api, Pictures.address(swarm.api, picture), dp(400), null);
            LinearLayout.LayoutParams params = Ui.wide();
            params.bottomMargin = dp(12);
            inside.addView(view, params);
        }
        String title = Json.text(model, "title", "");
        if (!title.isEmpty()) inside.addView(Ui.bold(activity, title, 18));
        inside.addView(Ui.quiet(activity, name));
        LinearLayout buttons = Ui.column(activity);
        if (type.equals("Stable-Diffusion")) {
            boolean used = swarm.fields != null && Fields.clean(name).equals(swarm.choice.get(swarm.fields, "model"));
            if (!used) buttons.addView(Ui.button(activity, text(R.string.use_model), true, () -> {
                swarm.chooseModel(name);
                activity.go(MainActivity.CREATE);
            }), Ui.below(activity, 12));
            if (swarm.may("load_models_now") && !model.optBoolean("loaded")) {
                buttons.addView(Ui.button(activity, text(loading ? R.string.loading_model : R.string.load_now), false, this::loadNow), Ui.below(activity, 8));
            }
        } else if (type.equals("LoRA")) {
            buttons.addView(Ui.button(activity, text(R.string.use_lora), true, () -> {
                activity.go(MainActivity.CREATE);
                activity.create().addLora(name);
            }), Ui.below(activity, 12));
        } else if (type.equals("Embedding")) {
            boolean minus = Json.flag(model, "is_negative_embedding", false);
            // Its maker says where it belongs, but both can make sense
            for (boolean to : new boolean[]{minus, !minus}) {
                buttons.addView(Ui.button(activity, text(to ? R.string.add_to_negative : R.string.add_to_prompt), to == minus, () -> add(to, "<embed:" + Fields.clean(name) + ">")), Ui.below(activity, to == minus ? 12 : 8));
            }
        }
        inside.addView(buttons);

        View misfit = type.equals("Stable-Diffusion") ? null : CueViews.misfit(activity, type, name, null);
        if (misfit != null) inside.addView(misfit, Ui.below(activity, 8));
        if (!Cues.of(model).none()) {
            LinearLayout card = Ui.card(activity), words = Ui.column(activity);
            card.setPadding(card.getPaddingLeft(), dp(8), card.getPaddingRight(), dp(14));
            card.addView(words);
            cues = CueViews.fill(activity, words, type, model, false);
            inside.addView(card, Ui.below(activity, 12));
        }
        LinearLayout facts = Ui.card(activity);
        fact(facts, R.string.m_kind, Json.text(model, "class", ""));
        fact(facts, R.string.m_size, model.optInt("standard_width") > 0 ? model.optInt("standard_width") + "×" + model.optInt("standard_height") : "");
        fact(facts, R.string.m_weight, type.equals("LoRA") ? Json.text(model, "lora_default_weight", "") : "");
        fact(facts, R.string.m_hint, Json.text(model, "usage_hint", ""));
        fact(facts, R.string.m_author, Json.text(model, "author", ""));
        fact(facts, R.string.m_date, Json.text(model, "date", ""));
        fact(facts, R.string.m_license, Json.text(model, "license", ""));
        fact(facts, R.string.m_tags, String.join(", ", Json.texts(model, "tags")));
        fact(facts, R.string.m_merged, Json.text(model, "merged_from", ""));
        long changed = (long) Json.number(model, "time_modified", 0);
        fact(facts, R.string.m_changed, changed > 0 ? Ui.when(activity, changed) : "");
        if (facts.getChildCount() > 0) inside.addView(facts, Ui.below(activity, 12));
        if (swarm.may("edit_model_metadata") && Json.flag(model, "local", true)) {
            inside.addView(Ui.button(activity, text(R.string.edit_details), false, () -> activity.open(new ModelEditPage(activity, type, model, this::load))), Ui.below(activity, 12));
        } else {
            inside.addView(Ui.quiet(activity, text(swarm.may("edit_model_metadata") ? R.string.not_local : R.string.no_edit_right)), Ui.below(activity, 12));
        }
        String description = Json.text(model, "description", "");
        if (!description.isEmpty()) {
            LinearLayout card = Ui.card(activity);
            card.addView(Ui.heading(activity, text(R.string.description)));
            TextView words = Ui.body(activity, FieldViews.html(description));
            words.setMovementMethod(LinkMovementMethod.getInstance());
            words.setLinkTextColor(activity.getColor(R.color.accent_ink));
            card.addView(words, Ui.below(activity, 4));
            inside.addView(card, Ui.below(activity, 12));
        }
        Set<String> stars = swarm.starred.get(type);
        boolean on = stars != null && stars.contains(name);
        inside.addView(Ui.withIcon(Ui.button(activity, text(on ? R.string.unstar : R.string.star), false, () -> {
            swarm.star(type, name);
            fill();
        }), on ? R.drawable.ic_star_on : R.drawable.ic_star, R.color.accent_ink), Ui.below(activity, 12));
        if (swarm.may("delete_models")) {
            inside.addView(Ui.button(activity, text(R.string.delete_model), false, () -> Sheet.ask(activity, text(R.string.delete_model_ask, Fields.last(name)), text(R.string.delete_model_words), text(R.string.delete), () -> {
                Api api = swarm.api;
                Work.run(() -> api.call("DeleteModel", "modelName", name, "subtype", type), o -> {
                    activity.close(this);
                    swarm.refresh(false, changes -> { });
                }, this::say);
            })), Ui.below(activity, 8));
        }
    }

    private void fact(LinearLayout to, int title, String value) {
        if (value.trim().isEmpty()) return;
        to.addView(Ui.quiet(activity, text(title)), Ui.below(activity, to.getChildCount() == 0 ? 0 : 8));
        TextView view = Ui.body(activity, value);
        Ui.selectable(view);
        to.addView(view);
    }

    private Runnable cues = () -> { };

    @Override
    void shown() {
        cues.run();
    }

    private void add(boolean minus, String words) {
        if (swarm.fields == null) return;
        String prompt = Cues.with(swarm.choice.get(swarm.fields, minus ? "negativeprompt" : "prompt"), words);
        activity.go(MainActivity.CREATE);
        activity.create().write(minus, prompt);
    }

    private void loadNow() {
        Api api = swarm.api;
        if (loading || api == null) return;
        loading = true;
        fill();
        Work.run(() -> {
            // Over a websocket, since large models take longer than a proxy likes to wait
            try (Api.Line line = api.line("SelectModelWS", Json.of("model", name))) {
                for (JSONObject o; (o = line.next()) != null; ) {
                    if (o.has("error")) throw new Trouble(Trouble.Kind.SWARM, Json.text(o, "error"));
                    if (o.has("success")) return true;
                }
            }
            return true;
        }, o -> {
            loading = false;
            Ui.say(activity, R.string.model_loaded);
            load();
        }, e -> {
            loading = false;
            fill();
            say(e);
        });
    }

    private void say(Trouble e) {
        new Sheet(activity).title(TroubleWords.title(activity, e)).words(TroubleWords.advice(activity, e)).show();
    }
}
