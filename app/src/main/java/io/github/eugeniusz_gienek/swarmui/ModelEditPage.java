package io.github.eugeniusz_gienek.swarmui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Cues;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;

/** What's known about a model, to be changed. SwarmUI writes it into the model's file or next to it. */
final class ModelEditPage extends Page {
    private static final List<String> PREDICTIONS = Arrays.asList("", "v", "epsilon", "x0", "lcm", "v-zsnr", "sd3"),
            PREDICTION_NAMES = Arrays.asList("", "V-Prediction", "Epsilon", "x0", "LCM", "VPred ZSNR", "SD3 (Rectified Flow)"),
            PARTS = Arrays.asList("", "0", "5", "1", "2", "3"), PART_NAMES = Arrays.asList("", "Global", "Base", "Refiner", "Video", "VideoSwap");

    private final String type;
    /** SwarmUI has no such field. They go into the hint, where the browser shows them as well. */
    private static final String NEGATIVE = "negative";
    private final JSONObject model;
    private final Runnable saved;
    private final Map<String, EditText> texts = new LinkedHashMap<>();
    private final Map<String, String> chosen = new LinkedHashMap<>();
    /** The new preview picture as a data: URL, "clear" to take it away, or "" if it stays. */
    private String preview = "";
    private JSONObject before;
    private LinearLayout notes;
    private ImageView picture;
    private TextView save;
    private boolean busy;

    ModelEditPage(MainActivity activity, String type, JSONObject model, Runnable saved) {
        super(activity);
        this.type = type;
        this.model = model;
        this.saved = saved;
    }

    @Override
    View make() {
        LinearLayout inside = Ui.column(activity);
        inside.addView(Ui.quiet(activity, text(R.string.edit_model_words)));
        picture = new ImageView(activity);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackground(Ui.shape(activity, R.color.raised, 14));
        picture.setClipToOutline(true);
        picture.setContentDescription(text(R.string.preview_picture));
        LinearLayout row = Ui.row(activity);
        row.addView(picture, Ui.square(activity, 96));
        LinearLayout beside = Ui.column(activity);
        beside.setPadding(dp(14), 0, 0, 0);
        beside.addView(Ui.quiet(activity, text(R.string.preview_picture)));
        beside.addView(Ui.button(activity, text(R.string.preview_change), false, this::choosePicture), Ui.below(activity, 6));
        row.addView(beside, Ui.rest());
        inside.addView(row, Ui.below(activity, 14));
        if (has() && swarm.api != null) Pictures.get(activity).show(picture, swarm.api, Pictures.address(swarm.api, Json.text(model, "preview_image", "")), dp(200), null);

        line(inside, R.string.m_title, "title", Json.text(model, "title", ""), Ui.NAME);
        choice(inside, R.string.m_kind, "type", Json.text(model, "architecture", ""), kinds(), this::kindName);
        LinearLayout size = Ui.row(activity);
        size.addView(number("standard_width"), Ui.rest());
        TextView by = Ui.body(activity, "×");
        by.setGravity(Gravity.CENTER);
        size.addView(by, new LinearLayout.LayoutParams(dp(28), Ui.WRAP));
        size.addView(number("standard_height"), Ui.rest());
        label(inside, R.string.m_size);
        inside.addView(size, Ui.below(activity, 4));
        line(inside, R.string.trigger, "trigger_phrase", Json.text(model, "trigger_phrase", ""), Ui.LINES);
        inside.addView(Ui.quiet(activity, text(R.string.trigger_about)), Ui.below(activity, 4));
        String hint = Json.text(model, "usage_hint", "");
        line(inside, R.string.negative_words, NEGATIVE, Cues.negativeOnly(hint), Ui.LINES);
        inside.addView(Ui.quiet(activity, text(R.string.negative_words_about)), Ui.below(activity, 4));
        if (type.equals("LoRA")) {
            line(inside, R.string.m_weight, "lora_default_weight", Json.text(model, "lora_default_weight", ""), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
            choice(inside, R.string.m_confinement, "lora_default_confinement", Json.text(model, "lora_default_confinement", ""), PARTS, value -> named(value, PARTS, PART_NAMES));
        } else if (type.equals("Stable-Diffusion")) {
            choice(inside, R.string.m_prediction, "prediction_type", Json.text(model, "prediction_type", ""), PREDICTIONS, value -> named(value, PREDICTIONS, PREDICTION_NAMES));
        }
        line(inside, R.string.m_hint, "usage_hint", Cues.hintOnly(hint), Ui.LINES);
        line(inside, R.string.description, "description", Json.text(model, "description", ""), Ui.LINES);
        line(inside, R.string.m_tags, "tags", String.join(", ", Json.texts(model, "tags")), Ui.NAME);
        line(inside, R.string.m_author, "author", Json.text(model, "author", ""), Ui.NAME);
        line(inside, R.string.m_date, "date", Json.text(model, "date", ""), Ui.NAME);
        line(inside, R.string.m_license, "license", Json.text(model, "license", ""), Ui.NAME);
        notes = Ui.column(activity);
        inside.addView(notes);
        save = Ui.button(activity, text(R.string.save), true, this::save);
        inside.addView(save, Ui.below(activity, 16));
        before = all();
        LinearLayout top = top(text(R.string.edit_details), true);
        // Not away with everything only because of a tap at the wrong place
        ((ViewGroup) top).getChildAt(0).setOnClickListener(v -> {
            if (!back()) activity.back();
        });
        return scrolling(top, inside);
    }

    @Override
    boolean back() {
        if (before == null || busy || before.toString().equals(all().toString()) && preview.isEmpty()) return false;
        Sheet.ask(activity, text(R.string.discard_ask), text(R.string.discard_words), text(R.string.discard), () -> activity.close(this));
        return true;
    }

    // ---- The fields ----

    private void label(LinearLayout to, int name) {
        to.addView(Ui.quiet(activity, text(name)), Ui.below(activity, 14));
    }

    private void line(LinearLayout to, int name, String key, String now, int kind) {
        label(to, name);
        EditText input = Ui.input(activity, "", now, kind);
        input.setContentDescription(text(name));
        if (kind == Ui.LINES) input.setMaxLines(12);
        texts.put(key, input);
        to.addView(input, Ui.below(activity, 4));
    }

    private EditText number(String key) {
        int now = model.optInt(key);
        EditText input = Ui.input(activity, "", now > 0 ? String.valueOf(now) : "", InputType.TYPE_CLASS_NUMBER);
        input.setContentDescription(text(R.string.m_size));
        texts.put(key, input);
        return input;
    }

    private void choice(LinearLayout to, int name, String key, String now, List<String> all, Function<String, String> called) {
        label(to, name);
        chosen.put(key, now);
        TextView box = Ui.body(activity, called.apply(now));
        box.setMinHeight(dp(48));
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), dp(8), dp(14), dp(8));
        box.setBackground(Ui.tappable(activity, R.color.raised, 14));
        box.setContentDescription(text(name) + ": " + box.getText());
        Ui.role(box);
        List<String> values = new ArrayList<>(all);
        if (!values.contains(now)) values.add(0, now);
        box.setOnClickListener(v -> Sheet.choose(activity, text(name), values, called, null, chosen.get(key), value -> {
            chosen.put(key, value);
            box.setText(called.apply(value));
            box.setContentDescription(text(name) + ": " + box.getText());
        }));
        to.addView(box, Ui.below(activity, 4));
    }

    private String named(String value, List<String> values, List<String> names) {
        int at = values.indexOf(value);
        return value.isEmpty() ? text(R.string.m_not_known) : at < 0 ? value : names.get(at);
    }

    private String kindName(String id) {
        Fields.Kind kind = swarm.fields == null ? null : swarm.fields.kinds.get(id);
        return id.isEmpty() ? text(R.string.m_not_known) : kind == null ? id : kind.name;
    }

    /** What this could be. A LoRA is never a VAE, and the ids say what belongs where: "krea-2/lora". */
    private List<String> kinds() {
        List<String> all = new ArrayList<>();
        if (swarm.fields == null) return all;
        for (String id : swarm.fields.kinds.keySet()) {
            String sort = id.contains("/") ? id.substring(id.indexOf('/') + 1) : "";
            boolean fits;
            switch (type) {
                case "LoRA": fits = sort.contains("lora") && !sort.equals("control-lora"); break;
                case "VAE": fits = sort.contains("vae"); break;
                case "ControlNet": fits = sort.contains("control"); break;
                case "Embedding": fits = sort.equals("textual-inversion") || sort.equals("embedding"); break;
                case "Stable-Diffusion": fits = !sort.contains("lora") && !sort.contains("vae") && !sort.contains("control") && !sort.equals("textual-inversion") && !sort.equals("embedding"); break;
                default: fits = true;
            }
            if (fits) all.add(id);
        }
        all.sort((a, b) -> kindName(a).compareToIgnoreCase(kindName(b)));
        return all;
    }

    // ---- The picture ----

    private boolean has() {
        String now = Json.text(model, "preview_image", "");
        return !now.isEmpty() && !now.contains("placeholder");
    }

    private void choosePicture() {
        Sheet sheet = new Sheet(activity).title(text(R.string.preview_picture));
        Generator.Item made = activity.create().current();
        Api api = swarm.api;
        if (made != null && made.done() && api != null && Api.sort(made.src).equals("image")) {
            sheet.item(R.drawable.ic_create, R.string.from_create, () -> take(() -> Pictures.get(activity).fetch(api, Pictures.address(api, made.src), null, null)));
        }
        sheet.item(R.drawable.ic_image, R.string.from_phone, () -> activity.pick("image/*", uri -> take(() -> Inputs.take(activity, uri).file)));
        if (preview.isEmpty() ? has() : !preview.equals("clear")) sheet.item(R.drawable.ic_delete, R.string.remove, () -> {
            preview = "clear";
            picture.setTag(R.id.picture, null);
            picture.setImageDrawable(null);
        });
        sheet.show();
    }

    private void take(Callable<File> from) {
        Work.run(() -> {
            // It's shown small everywhere, and like this there's no prompt and no place inside
            Bitmap bitmap = Pictures.decode(from.call(), 768);
            if (bitmap == null) throw new IOException("Not a picture");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out);
            return out.toByteArray();
        }, bytes -> {
            preview = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes);
            picture.setTag(R.id.picture, null);
            picture.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.length));
        }, e -> Ui.say(activity, R.string.cant_read_file));
    }

    // ---- Saving ----

    /** Everything, also what isn't shown here: SwarmUI forgets whatever is missing. */
    private JSONObject all() {
        JSONObject all = Json.of("model", Json.text(model, "name", ""), "subtype", type, "is_negative_embedding", Json.flag(model, "is_negative_embedding", false));
        for (String key : new String[]{"prediction_type", "lora_default_weight", "lora_default_confinement"}) Json.put(all, key, Json.text(model, key, ""));
        for (Map.Entry<String, EditText> one : texts.entrySet()) Json.put(all, one.getKey(), one.getValue().getText().toString().trim());
        for (Map.Entry<String, String> one : chosen.entrySet()) Json.put(all, one.getKey(), one.getValue());
        for (String key : new String[]{"standard_width", "standard_height"}) {
            String typed = Json.text(all, key, "");
            Json.put(all, key, typed.matches("\\d{1,5}") ? Integer.parseInt(typed) : 0);
        }
        Json.put(all, "usage_hint", Cues.hint(Json.text(all, "usage_hint", ""), Json.text(all, NEGATIVE, "")));
        all.remove(NEGATIVE);
        Json.put(all, "lora_default_weight", Json.text(all, "lora_default_weight", "").replace(',', '.'));
        return all;
    }

    private void save() {
        Api api = swarm.api;
        if (api == null || busy) return;
        JSONObject all = all();
        Json.put(all, "preview_image", preview);
        busy = true;
        save.setText(R.string.one_moment);
        notes.removeAllViews();
        // The server may have to wait until nobody uses the file any more
        Work.run(() -> api.call("EditModelMetadata", all, 180_000, null), o -> {
            Ui.say(activity, R.string.saved_server);
            swarm.edits++;
            swarm.forgetModels();
            activity.close(this);
            saved.run();
            swarm.refresh(false, changes -> { });
        }, e -> {
            busy = false;
            save.setText(R.string.save);
            notes.addView(TroubleWords.helpful(activity, e, null), Ui.below(activity, 12));
        });
    }
}
