package io.github.eugeniusz_gienek.swarmui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Civitai;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Generator;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Source;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.TreeSet;

/**
 * Gets a model from a link: CivitAI, Hugging Face, or a file somewhere. All of it is done by the server, also asking CivitAI what it is. The phone
 * itself talks to nobody but SwarmUI.
 */
final class DownloadPage extends Page {
    private static final List<String> KINDS = Arrays.asList("Stable-Diffusion", Downloads.PARTS, "LoRA", "VAE", "Embedding", "ControlNet");
    /** So many pixels has the little picture that goes into the model's file. SwarmUI takes the same. */
    private static final int SMALL = 256 * 256;

    private final String first;
    private String type;
    private EditText link, name;
    private LinearLayout about, form, notes, keys;
    private TextView kindBox, folderBox;
    private DownloadCards cards;
    private String folder = "";
    private Source source;
    private Civitai found;
    private Civitai.Version version;
    private Civitai.File file;
    /** The example that goes with the model, its address, and as it's going to be sent. */
    private Bitmap picture;
    private String pictureData;
    private int pictureAt, turn;
    private boolean waiting;

    /** @param type what it's going to be, or null if it isn't known. link can be null, too */
    DownloadPage(MainActivity activity, String type, String link) {
        super(activity);
        this.type = type != null && KINDS.contains(type) ? type : "Stable-Diffusion";
        first = link == null ? "" : link;
    }

    @Override
    View make() {
        LinearLayout inside = Ui.column(activity);
        inside.addView(Ui.quiet(activity, text(R.string.download_from)));
        link = Ui.input(activity, "https://civitai.com/models/…", "", Ui.ADDRESS);
        link.setContentDescription(text(R.string.link));
        link.setBackground(Ui.shape(activity, R.color.card, 14));
        inside.addView(link, Ui.below(activity, 10));
        TextView paste = Ui.withIcon(Ui.button(activity, text(R.string.paste), false, this::paste), R.drawable.ic_copy, R.color.ink);
        LinearLayout row = Ui.row(activity);
        row.addView(paste, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
        inside.addView(row, Ui.below(activity, 8));
        notes = Ui.column(activity);
        inside.addView(notes, Ui.wide());
        about = Ui.column(activity);
        inside.addView(about, Ui.wide());
        form = Ui.column(activity);
        inside.addView(form, Ui.wide());
        cards = new DownloadCards(activity);
        inside.addView(cards.view, Ui.below(activity, 8));
        keys = Ui.card(activity);
        keys.setPadding(0, dp(6), 0, dp(6));
        inside.addView(keys, Ui.below(activity, 20));
        fillKeys();
        Ui.typed(link, text -> later());
        // Other apps like to share a title together with the link
        Source shared = Source.read(first);
        link.setText(shared.kind == Source.Kind.NOTHING ? first : shared.url);
        read();
        return scrolling(top(text(R.string.download_model), true), inside);
    }

    @Override
    void shown() {
        cards.update();
        swarm.downloads.look();
        if (first.isEmpty() && link.length() == 0) Ui.keyboard(link, true);
    }

    @Override
    public void news(int what) {
        if ((what & (Swarm.DOWNLOADS | Swarm.STATE)) != 0) cards.update();
        if ((what & Swarm.STATE) != 0) {
            fillKeys();
            if (waiting && swarm.api != null) read();
        }
    }

    private void paste() {
        ClipData clip = activity.getSystemService(ClipboardManager.class).getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(activity);
        if (text == null || Source.read(text.toString()).kind == Source.Kind.NOTHING) {
            Ui.say(activity, R.string.nothing_to_paste);
            return;
        }
        link.setText(text.toString().trim());
        Ui.keyboard(link, false);
        read();
    }

    // ---- What's behind the link ----

    private final Runnable reading = this::read;

    private void later() {
        Work.MAIN.removeCallbacks(reading);
        Work.MAIN.postDelayed(reading, 600);
    }

    private void read() {
        Work.MAIN.removeCallbacks(reading);
        Source now = Source.read(link.getText().toString());
        if (source != null && found != null && now.kind == Source.Kind.CIVITAI && now.url.equals(source.url)) return;
        turn++;
        source = now;
        found = null;
        version = null;
        file = null;
        picture = null;
        pictureData = null;
        waiting = false;
        notes.removeAllViews();
        about.removeAllViews();
        form.removeAllViews();
        if (now.kind == Source.Kind.NOTHING) {
            if (link.length() > 0) note(text(R.string.no_link), null, 0, null);
            return;
        }
        if (swarm.api == null) {
            waiting = true;
            note(text(R.string.connecting), null, 0, null);
            return;
        }
        if (!swarm.may("download_models")) {
            note(text(R.string.no_download_right), null, 0, null);
            return;
        }
        switch (now.kind) {
            case FILE:
                fillForm(now.name);
                break;
            case CIVITAI:
                ask();
                break;
            case PICKLE:
                note(text(R.string.pickle), null, 0, null);
                break;
            case REPO:
                note(text(R.string.repo_only), null, R.string.open_page, () -> Ui.browse(activity, now.url));
                break;
            default:
                note(text(R.string.not_a_model), null, R.string.open_page, () -> Ui.browse(activity, "https://civitai.com/models"));
        }
    }

    private void note(String words, String more, int button, Runnable tap) {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.body(activity, words));
        if (more != null && !more.isEmpty()) card.addView(Ui.quiet(activity, more), Ui.below(activity, 6));
        if (button != 0) card.addView(Ui.button(activity, text(button), false, tap), Ui.below(activity, 10));
        notes.addView(card, Ui.below(activity, 12));
    }

    /** SwarmUI asks CivitAI, and hands on what it says. */
    private void ask() {
        Api api = swarm.api;
        Source asked = source;
        int mine = turn;
        notes.addView(Ui.quiet(activity, text(R.string.asking_civitai)), Ui.below(activity, 12));
        Work.run(() -> {
            String model = asked.model;
            if (model == null) model = Json.text(forward(api, "api/v1/model-versions/" + asked.version), "modelId", "");
            return new Civitai(forward(api, "api/v1/models/" + model));
        }, got -> {
            if (mine == turn) found(got);
        }, e -> {
            if (mine != turn) return;
            notes.removeAllViews();
            String said = e.kind == Trouble.Kind.SWARM ? e.getMessage() : TroubleWords.title(activity, e) + ". " + TroubleWords.advice(activity, e);
            note(text(asked.version == null ? R.string.civitai_silent : R.string.civitai_silent_but), said, R.string.try_again, () -> {
                notes.removeAllViews();
                turn++;
                ask();
            });
            // With the number of the version it can be downloaded anyway, only its name isn't known
            if (asked.version != null) fillForm("");
        });
    }

    private static JSONObject forward(Api api, String path) throws Trouble {
        JSONObject answer = api.call("ForwardMetadataRequest", Json.of("url", Source.CIVITAI + path), 60_000, null).optJSONObject("response");
        String error = Json.text(answer, "error");
        if (answer == null || error != null) throw new Trouble(Trouble.Kind.SWARM, error == null ? "CivitAI: ?" : "CivitAI: " + error);
        return answer;
    }

    void found(Civitai got) {
        notes.removeAllViews();
        found = got;
        version = got.version(source == null ? null : source.version);
        choose(version);
    }

    private void choose(Civitai.Version now) {
        version = now;
        file = now == null || now.files.isEmpty() ? null : now.files.get(0);
        pictureAt = 0;
        picture = null;
        pictureData = null;
        String kind = found.kind(file);
        if (kind != null) type = kind;
        fillAbout();
        form.removeAllViews();
        if (file != null && kind != null) fillForm(found.file(version));
        getPicture();
    }

    private void fillAbout() {
        about.removeAllViews();
        if (found == null) return;
        LinearLayout card = Ui.card(activity);
        about.addView(card, Ui.below(activity, 12));
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.TOP);
        if (version != null && !(version.pictures.isEmpty() && version.videos.isEmpty())) {
            ImageView view = new ImageView(activity);
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.setBackground(Ui.shape(activity, R.color.raised, 14));
            view.setClipToOutline(true);
            view.setImageBitmap(picture);
            view.setContentDescription(text(R.string.preview_picture));
            if (version.pictures.size() > 1) view.setOnClickListener(v -> {
                pictureAt = (pictureAt + 1) % version.pictures.size();
                getPicture();
            });
            LinearLayout.LayoutParams params = Ui.square(activity, 96);
            params.setMarginEnd(dp(14));
            row.addView(view, params);
        }
        LinearLayout words = Ui.column(activity);
        words.addView(Ui.bold(activity, found.name, 17));
        if (!found.creator.isEmpty()) words.addView(Ui.quiet(activity, found.creator));
        if (version != null) {
            List<String> says = new ArrayList<>();
            says.add(found.type);
            if (!version.base.isEmpty()) says.add(version.base);
            words.addView(Ui.quiet(activity, String.join(" · ", says)));
        }
        row.addView(words, Ui.rest());
        card.addView(row);
        if (version != null && version.pictures.size() > 1) card.addView(Ui.quiet(activity, text(R.string.tap_other_picture)), Ui.below(activity, 6));
        if (version == null || file == null) {
            card.addView(Ui.body(activity, text(R.string.nothing_to_download)), Ui.below(activity, 10));
        } else if (found.kind(file) == null) {
            card.addView(Ui.body(activity, text(R.string.not_for_swarm, found.type)), Ui.below(activity, 10));
        }
        if (found.versions.size() > 1 && version != null) {
            List<String> ids = new ArrayList<>();
            for (Civitai.Version one : found.versions) ids.add(one.id);
            choice(card, R.string.version, version.name, () -> Sheet.choose(activity, text(R.string.version), ids, id -> found.version(id).name, id -> found.version(id).base, version.id, id -> choose(found.version(id))));
        }
        if (file != null && version.files.size() > 1) {
            List<String> ids = new ArrayList<>();
            for (Civitai.File one : version.files) ids.add(one.id);
            choice(card, R.string.file, says(file), () -> Sheet.choose(activity, text(R.string.file), ids, id -> file(id).name, id -> says(file(id)), file.id, id -> {
                file = file(id);
                if (found.kind(file) != null) type = found.kind(file);
                fillAbout();
                fillForm(name == null ? found.file(version) : name.getText().toString());
            }));
        } else if (file != null) {
            card.addView(Ui.quiet(activity, says(file)), Ui.below(activity, 8));
        }
        if (version != null && version.paid != null) card.addView(Ui.text(activity, text(R.string.costs_until, version.paid.replace('T', ' ').replaceAll("[.Z].*$", "")), 14, R.color.warn_ink), Ui.below(activity, 8));
        if (version != null && !version.words.isEmpty()) {
            card.addView(Ui.quiet(activity, text(R.string.trigger)), Ui.below(activity, 10));
            TextView trigger = Ui.body(activity, String.join("; ", version.words));
            Ui.selectable(trigger);
            card.addView(trigger);
        }
        if (version != null) card.addView(Ui.button(activity, text(R.string.open_page), false, () -> Ui.browse(activity, found.page(version))), Ui.below(activity, 12));
    }

    private Civitai.File file(String id) {
        for (Civitai.File one : version.files) if (one.id.equals(id)) return one;
        return file;
    }

    private String says(Civitai.File file) {
        List<String> says = new ArrayList<>();
        if (version.files.size() < 2) says.add(file.name);
        else if (file == this.file) says.add(file.name);
        if (!file.precision.isEmpty()) says.add(file.precision);
        if (file.size > 0) says.add(Formatter.formatShortFileSize(activity, file.size));
        return String.join(" · ", says);
    }

    /** An example for the list of models. It comes through the server as well. */
    private void getPicture() {
        if (version == null || version.pictures.isEmpty() && version.videos.isEmpty()) return;
        Api api = swarm.api;
        int mine = turn, at = pictureAt;
        Civitai.Version of = version;
        String url = version.pictures.isEmpty() ? version.videos.get(0) : version.pictures.get(at);
        if (api == null) return;
        Work.run(() -> {
            byte[] bytes = Generator.bytes(Json.text(api.call("ForwardImageRequest", Json.of("url", url), 60_000, null), "image", ""));
            if (bytes == null) throw new IOException("No picture");
            Bitmap large = version.pictures.isEmpty() ? frame(bytes) : BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (large == null) throw new IOException("Not a picture");
            double by = Math.min(1, Math.sqrt((double) SMALL / large.getWidth() / large.getHeight()));
            Bitmap small = Bitmap.createScaledBitmap(large, Math.max(1, (int) Math.round(large.getWidth() * by)), Math.max(1, (int) Math.round(large.getHeight() * by)), true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 90, out);
            return new Object[]{small, "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray())};
        }, got -> {
            if (mine != turn || of != version || at != pictureAt) return;
            picture = (Bitmap) got[0];
            pictureData = (String) got[1];
            fillAbout();
        }, e -> {
            // It's only an example. The model works without it, and gets one when somebody edits its details
        });
    }

    /** Some only have videos as examples. */
    private Bitmap frame(byte[] video) throws IOException {
        File file = File.createTempFile("example", ".mp4", activity.getCacheDir());
        MediaMetadataRetriever frames = new MediaMetadataRetriever();
        try {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(video);
            }
            frames.setDataSource(file.getPath());
            return frames.getFrameAtTime(0);
        } catch (RuntimeException e) {
            throw new IOException(e);
        } finally {
            frames.release();
            if (!file.delete()) file.deleteOnExit();
        }
    }

    // ---- Where it goes ----

    private void choice(LinearLayout to, int title, String now, Runnable tap) {
        to.addView(Ui.quiet(activity, text(title)), Ui.below(activity, 10));
        TextView box = box(title, now, tap);
        to.addView(box, Ui.below(activity, 4));
    }

    private TextView box(int title, String now, Runnable tap) {
        TextView box = Ui.body(activity, now);
        box.setMinHeight(dp(48));
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), dp(8), dp(14), dp(8));
        box.setBackground(Ui.tappable(activity, R.color.raised, 14));
        box.setContentDescription(text(title) + ": " + now);
        box.setOnClickListener(v -> tap.run());
        Ui.role(box);
        return box;
    }

    private void fillForm(String called) {
        form.removeAllViews();
        LinearLayout card = Ui.card(activity);
        form.addView(card, Ui.below(activity, 12));
        card.addView(Ui.quiet(activity, text(R.string.m_kind)));
        kindBox = box(R.string.m_kind, ModelsPage.nameOf(activity, type), () -> Sheet.choose(activity, text(R.string.m_kind), KINDS, kind -> ModelsPage.nameOf(activity, kind), kind -> kind.equals(Downloads.PARTS) ? text(R.string.parts_words) : null, type, kind -> {
            type = kind;
            kindBox.setText(ModelsPage.nameOf(activity, kind));
            kindBox.setContentDescription(text(R.string.m_kind) + ": " + kindBox.getText());
        }));
        card.addView(kindBox, Ui.below(activity, 4));
        card.addView(Ui.quiet(activity, text(R.string.folder)), Ui.below(activity, 10));
        folderBox = box(R.string.folder, folder.isEmpty() ? text(R.string.no_folder) : folder, this::chooseFolder);
        card.addView(folderBox, Ui.below(activity, 4));
        card.addView(Ui.quiet(activity, text(R.string.file_name)), Ui.below(activity, 10));
        name = Ui.input(activity, text(R.string.file_name), called, Ui.NAME);
        name.setContentDescription(text(R.string.file_name));
        card.addView(name, Ui.below(activity, 4));
        card.addView(Ui.withIcon(Ui.button(activity, text(R.string.download), true, this::start), R.drawable.ic_save, R.color.on_accent), Ui.below(activity, 14));
    }

    private void chooseFolder() {
        if (swarm.fields == null) return;
        TreeSet<String> folders = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String one : swarm.fields.modelsOf(type.equals(Downloads.PARTS) ? "Stable-Diffusion" : type)) {
            for (int at = one.lastIndexOf('/'); at > 0; at = one.lastIndexOf('/', at - 1)) folders.add(one.substring(0, at));
        }
        List<String> all = new ArrayList<>();
        all.add("");
        all.add("/");
        all.addAll(folders);
        Sheet.choose(activity, text(R.string.folder), all, one -> one.isEmpty() ? text(R.string.no_folder) : one.equals("/") ? text(R.string.new_folder) : one, null, folder, one -> {
            if (!one.equals("/")) {
                into(one);
                return;
            }
            Sheet.type(activity, text(R.string.new_folder), text(R.string.name), "", Ui.NAME, text(R.string.ok), typed -> into(typed.replace('\\', '/').replaceAll("/+", "/").replaceAll("^/|/$", "")));
        });
    }

    private void into(String folder) {
        this.folder = folder;
        folderBox.setText(folder.isEmpty() ? text(R.string.no_folder) : folder);
        folderBox.setContentDescription(text(R.string.folder) + ": " + folderBox.getText());
    }

    private void start() {
        String called = name.getText().toString().replace('\\', '/').trim();
        if (called.startsWith("/")) called = called.substring(1);
        List<String> parts = new ArrayList<>();
        for (String part : called.split("/")) if (!Source.clean(part).isEmpty()) parts.add(Source.clean(part));
        called = String.join("/", parts);
        if (called.isEmpty()) {
            Ui.say(activity, R.string.needs_name);
            name.requestFocus();
            return;
        }
        if (swarm.api == null || swarm.server == null) {
            Ui.say(activity, R.string.connecting);
            return;
        }
        String whole = folder.isEmpty() ? called : folder + "/" + called, url = file != null ? file.url : source.kind == Source.Kind.CIVITAI ? Source.CIVITAI + "api/download/models/" + source.version : source.url;
        String list = type.equals(Downloads.PARTS) ? "Stable-Diffusion" : type;
        Fields fields = swarm.fields;
        if (fields != null && fields.modelsOf(list).contains(whole)) {
            new Sheet(activity).title(text(R.string.download_taken)).words(whole).item(R.drawable.ic_info, R.string.details, () -> activity.open(new ModelPage(activity, list, whole))).show();
            return;
        }
        swarm.downloads.start(new Downloads.One(swarm.server.id, type, whole, url, found == null ? null : found.about(version, pictureData), picture));
        Ui.keyboard(name, false);
        // Room for the next one
        link.setText("");
        read();
    }

    // ---- Keys ----

    private void fillKeys() {
        keys.removeAllViews();
        for (String key : new String[]{Keys.CIVITAI, Keys.HUGGING_FACE}) {
            LinearLayout row = Ui.item(activity, R.drawable.ic_key, text(R.string.key_for, Keys.title(key)), text(R.string.loading), () -> Keys.show(activity, key, this::fillKeys));
            keys.addView(row);
            Keys.status(swarm, key, status -> {
                LinearLayout words = (LinearLayout) row.getChildAt(1);
                ((TextView) words.getChildAt(1)).setText(Keys.says(activity, status));
            });
        }
    }
}
