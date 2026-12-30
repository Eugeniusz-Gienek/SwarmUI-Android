package io.github.eugeniusz_gienek.swarmui;

import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Facts;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Param;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The presets that are kept in SwarmUI. They're the same ones as in the browser. */
final class PresetsPage extends Page {
    private LinearLayout inside;

    PresetsPage(MainActivity activity) {
        super(activity);
    }

    @Override
    View make() {
        inside = Ui.column(activity);
        fill();
        return scrolling(top(text(R.string.presets), true, Ui.iconButton(activity, R.drawable.ic_add, R.string.save_preset, () -> save(activity))), inside);
    }

    private void fill() {
        inside.removeAllViews();
        if (swarm.presets.isEmpty()) {
            inside.addView(Ui.body(activity, text(R.string.no_presets)));
            inside.addView(Ui.button(activity, text(R.string.save_preset), true, () -> save(activity)), Ui.below(activity, 14));
            return;
        }
        inside.addView(Ui.quiet(activity, text(R.string.presets_words)));
        List<JSONObject> presets = new ArrayList<>(swarm.presets);
        presets.sort((a, b) -> {
            boolean first = a.optBoolean("is_starred"), second = b.optBoolean("is_starred");
            return first != second ? (first ? -1 : 1) : Json.text(a, "title", "").compareToIgnoreCase(Json.text(b, "title", ""));
        });
        for (JSONObject preset : presets) inside.addView(row(preset), Ui.below(activity, 8));
    }

    private View row(JSONObject preset) {
        String title = Json.text(preset, "title", "");
        LinearLayout row = Ui.row(activity);
        row.setBackground(Ui.tappable(activity, R.color.card, 16));
        row.setPadding(dp(10), dp(8), dp(4), dp(8));
        String picture = Json.text(preset, "preview_image", "");
        if (!picture.isEmpty() && !picture.contains("placeholder") && swarm.api != null) {
            ImageView view = new ImageView(activity);
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.rounded(view, 10);
            Pictures.get(activity).show(view, swarm.api, Pictures.address(swarm.api, picture), dp(64), null);
            LinearLayout.LayoutParams params = Ui.square(activity, 52);
            params.setMarginEnd(dp(12));
            row.addView(view, params);
        }
        LinearLayout words = Ui.column(activity);
        words.addView(Ui.oneLine(Ui.bold(activity, (preset.optBoolean("is_starred") ? "★ " : "") + title, 15.5f)));
        String about = Json.text(preset, "description", "");
        words.addView(Ui.oneLine(Ui.quiet(activity, about.isEmpty() ? contents(preset) : about)));
        row.addView(words, Ui.rest());
        // The quick way. The whole one, with what's in there, is a tap on the row
        CheckBox check = new CheckBox(activity);
        check.setMinHeight(dp(48));
        check.setMinWidth(dp(48));
        check.setChecked(swarm.choice.presets.contains(title));
        check.setContentDescription(title + ": " + text(R.string.preset_always));
        check.setOnCheckedChangeListener((v, now) -> always(title, now));
        row.addView(check);
        row.setOnClickListener(v -> open(preset, title));
        Ui.role(row);
        row.setContentDescription(title);
        return row;
    }

    private void always(String title, boolean now) {
        swarm.choice.presets.remove(title);
        if (now) swarm.choice.presets.add(title);
        swarm.changed();
    }

    /** What's in there, in a line. */
    private String contents(JSONObject preset) {
        JSONObject values = preset.optJSONObject("param_map");
        List<String> all = new ArrayList<>();
        if (values != null) for (Facts.Fact fact : Facts.of(swarm.fields, values)) all.add(FactRows.name(activity, fact) + ": " + fact.value);
        return String.join(", ", all);
    }

    private void open(JSONObject preset, String title) {
        Sheet sheet = new Sheet(activity).title(title);
        String about = Json.text(preset, "description", "");
        if (!about.isEmpty()) sheet.words(about);
        JSONObject values = preset.optJSONObject("param_map");
        if (values != null) sheet.view(FactRows.view(activity, Facts.of(swarm.fields, values), values));
        sheet.item(R.drawable.ic_reuse, text(R.string.apply_preset), text(R.string.apply_preset_words), () -> activity.create().apply(preset, title));
        boolean on = swarm.choice.presets.contains(title);
        if (on) sheet.item(R.drawable.ic_close, R.string.preset_no_more, () -> {
            always(title, false);
            fill();
        });
        else sheet.item(R.drawable.ic_check, text(R.string.preset_always), text(R.string.preset_always_words), () -> {
            always(title, true);
            fill();
        });
        if (swarm.may("manage_presets")) {
            sheet.item(preset.optBoolean("is_starred") ? R.drawable.ic_star_on : R.drawable.ic_star, preset.optBoolean("is_starred") ? R.string.unstar : R.string.star, () -> send(Json.of(
                    "title", title, "description", about, "param_map", preset.optJSONObject("param_map"), "is_edit", true, "editing", title, "is_starred", !preset.optBoolean("is_starred"))));
            sheet.item(R.drawable.ic_delete, R.string.delete, () -> Sheet.ask(activity, text(R.string.delete_preset, title), null, text(R.string.delete), () -> {
                Api api = swarm.api;
                if (api == null) return;
                swarm.choice.presets.remove(title);
                Work.run(() -> api.call("DeletePreset", "preset", title), o -> swarm.refreshUser(), e -> Ui.say(activity, TroubleWords.title(activity, e)));
            }));
        }
        sheet.show();
    }

    private void send(JSONObject preset) {
        send(activity, preset);
    }

    private static void send(MainActivity activity, JSONObject preset) {
        Swarm swarm = Swarm.get(activity);
        Api api = swarm.api;
        if (api == null) return;
        Work.run(() -> api.call("AddNewPreset", preset, Http.READ, null), o -> {
            String failed = Json.text(o, "preset_fail");
            if (failed != null) new Sheet(activity).title(activity.getString(R.string.preset_not_saved)).words(failed).show();
            else Ui.say(activity, R.string.saved_server);
            swarm.refreshUser();
        }, e -> new Sheet(activity).title(TroubleWords.title(activity, e)).words(TroubleWords.advice(activity, e)).show());
    }

    @Override
    void shown() {
        // Somebody may have made one in the browser in the meantime
        swarm.refreshUser();
    }

    @Override
    public void news(int what) {
        if ((what & (Swarm.USER | Swarm.STATE)) != 0) fill();
    }

    /** Asks for a name and what should go into the new preset, then keeps it in SwarmUI. */
    static void save(MainActivity activity) {
        Swarm swarm = Swarm.get(activity);
        if (swarm.fields == null) return;
        EditText name = Ui.input(activity, activity.getString(R.string.name), "", Ui.NAME), about = Ui.input(activity, activity.getString(R.string.description), "", Ui.LINES);
        Sheet sheet = new Sheet(activity).title(activity.getString(R.string.save_preset)).view(name).view(about);
        sheet.words(activity.getString(R.string.preset_what));
        Set<String> chosen = new HashSet<>();
        List<Param> candidates = new ArrayList<>();
        for (String id : new String[]{"model", "prompt", "negativeprompt"}) {
            Param param = swarm.fields.get(id);
            if (param != null && !swarm.choice.get(param).isEmpty()) candidates.add(param);
        }
        boolean sized = false;
        for (Param param : swarm.fields.all) {
            if (!param.visible || param.media() || candidates.contains(param) || !swarm.choice.altered(param) || param.id.startsWith("lora")) continue;
            if (Facts.size(param.id)) sized = true;
            else candidates.add(param);
        }
        for (Param param : candidates) {
            // What one usually wants to keep is on from the start. The prompt isn't, and a seed only makes the same picture again
            boolean on = !param.id.equals("prompt") && !param.id.equals("negativeprompt") && !param.id.equals("model") && !param.id.equals("seed");
            if (on) chosen.add(param.id);
            String value = param.nameOf(swarm.choice.get(param));
            sheet.view(Ui.switchRow(activity, param.name, value.length() > 80 ? value.substring(0, 80) + "…" : value, on, now -> {
                if (now) chosen.add(param.id);
                else chosen.remove(param.id);
            }));
        }
        if (sized) {
            // One thing and not four, because one without the others makes no sense
            int[] size = swarm.choice.size(swarm.fields);
            chosen.add(Facts.SIZE);
            sheet.view(Ui.switchRow(activity, FactRows.resolution(activity), size[0] + "×" + size[1], true, now -> {
                if (now) chosen.add(Facts.SIZE);
                else chosen.remove(Facts.SIZE);
            }));
        }
        if (!swarm.choice.loras.isEmpty()) {
            chosen.add("loras");
            sheet.view(Ui.switchRow(activity, "LoRA", String.valueOf(swarm.choice.loras.size()), true, now -> {
                if (now) chosen.add("loras");
                else chosen.remove("loras");
            }));
        }
        sheet.buttons(activity.getString(R.string.cancel), activity.getString(R.string.save), () -> {
            String title = name.getText().toString().trim();
            if (title.isEmpty()) {
                Ui.say(activity, R.string.needs_name);
                return;
            }
            send(activity, Json.of("title", title, "description", about.getText().toString().trim(), "param_map", swarm.choice.preset(swarm.fields, chosen)));
        }).show();
        Ui.keyboard(name, true);
    }
}
