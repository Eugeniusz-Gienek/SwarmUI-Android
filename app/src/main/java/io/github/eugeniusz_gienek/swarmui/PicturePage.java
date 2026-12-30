package io.github.eugeniusz_gienek.swarmui;

import android.Manifest;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Facts;
import io.github.eugeniusz_gienek.swarmui.swarm.Media;
import io.github.eugeniusz_gienek.swarmui.swarm.Meta;
import io.github.eugeniusz_gienek.swarmui.swarm.Param;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** One picture on the whole screen, with everything that can be done with it. Swiping leads to the next ones. */
final class PicturePage extends Page {
    private final List<Shot> shots;
    private int at;
    private final Runnable changed;

    private FrameLayout root;
    private ZoomView picture;
    private VideoView video;
    private LinearLayout top, bottom;
    private TextView title, words;
    private ImageView star;
    private boolean bars = true;
    private Http.Call loading;

    /** changed is told when one has been deleted or starred, or null. */
    PicturePage(MainActivity activity, List<Shot> shots, int at, Runnable changed) {
        super(activity);
        this.shots = shots;
        this.at = at;
        this.changed = changed;
    }

    @Override
    boolean whole() {
        return true;
    }

    @Override
    boolean dark() {
        return true;
    }

    Shot shot() {
        return shots.get(at);
    }

    @Override
    View make() {
        root = new FrameLayout(activity);
        root.setBackgroundColor(Color.BLACK);
        root.setClickable(true);
        picture = new ZoomView(activity);
        root.addView(picture, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
        picture.moves(new ZoomView.Moves() {
            @Override
            public void tapped() {
                bars(!bars);
            }

            @Override
            public boolean turn(int way) {
                if (at + way < 0 || at + way >= shots.size()) return false;
                slide(way);
                return true;
            }

            @Override
            public void down() {
                activity.back();
            }
        });
        words = Ui.text(activity, "", 15, R.color.on_dark);
        words.setGravity(Gravity.CENTER);
        words.setPadding(dp(32), 0, dp(32), 0);
        root.addView(words, new FrameLayout.LayoutParams(Ui.FULL, Ui.WRAP, Gravity.CENTER));

        top = Ui.row(activity);
        top.setBackgroundColor(activity.getColor(R.color.shade));
        top.addView(light(Ui.iconButton(activity, R.drawable.ic_back, R.string.back, activity::back)));
        title = Ui.oneLine(Ui.text(activity, "", 15, R.color.on_dark));
        top.addView(title, Ui.rest());
        star = light(Ui.iconButton(activity, R.drawable.ic_star, R.string.star, this::star));
        top.addView(star);
        top.addView(light(Ui.iconButton(activity, R.drawable.ic_info, R.string.details, this::info)));
        root.addView(top, new FrameLayout.LayoutParams(Ui.FULL, Ui.WRAP, Gravity.TOP));

        bottom = Ui.row(activity);
        bottom.setBackgroundColor(activity.getColor(R.color.shade));
        action(R.drawable.ic_reuse, R.string.reuse_short, () -> activity.create().reuse(shot().meta()));
        action(R.drawable.ic_image, R.string.as_init_short, () -> media(activity.create()::init));
        action(R.drawable.ic_cut_out, R.string.cut_out_short, this::cutOut);
        action(R.drawable.ic_save, R.string.save, this::save);
        action(R.drawable.ic_share, R.string.share, this::share);
        action(R.drawable.ic_more, R.string.more_short, this::more);
        root.addView(bottom, new FrameLayout.LayoutParams(Ui.FULL, Ui.WRAP, Gravity.BOTTOM));
        load();
        return root;
    }

    private ImageView light(ImageView button) {
        button.setImageTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.on_dark)));
        return button;
    }

    private void action(int icon, int name, Runnable tap) {
        LinearLayout button = Ui.column(activity);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(60));
        button.addView(Ui.icon(activity, icon, R.color.on_dark), Ui.square(activity, 26));
        TextView words = Ui.oneLine(Ui.text(activity, text(name), 12, R.color.on_dark));
        words.setGravity(Gravity.CENTER);
        button.addView(words, Ui.wide());
        button.setBackground(Ui.tappable(activity, 0, 12));
        button.setOnClickListener(v -> tap.run());
        Ui.role(button);
        bottom.addView(button, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
    }

    private void bars(boolean show) {
        bars = show;
        Ui.show(top, show);
        Ui.show(bottom, show);
        activity.bars(show);
    }

    @Override
    void shown() {
        activity.bars(bars);
        edged();
    }

    @Override
    void edged() {
        int[] edges = activity.edges();
        top.setPadding(edges[0], edges[1], edges[2], 0);
        bottom.setPadding(edges[0], 0, edges[2], edges[3]);
    }

    @Override
    void resized() {
        root.post(this::shown);
    }

    @Override
    void hidden() {
        activity.bars(true);
        stopVideo();
        if (loading != null) Work.quietly(loading::cancel);
    }

    private void slide(int way) {
        float width = root.getWidth();
        picture.animate().translationX(-way * width).setDuration(140).withEndAction(() -> {
            at += way;
            picture.setImageDrawable(null);
            load();
            picture.setTranslationX(way * width);
            picture.animate().translationX(0).setDuration(160).start();
        }).start();
    }

    // ---- Looking ----

    private void load() {
        Shot now = shot();
        Api api = swarm.api;
        stopVideo();
        words.setText("");
        title.setText(shots.size() > 1 ? (at + 1) + " / " + shots.size() : "");
        fillStar();
        if (api == null) return;
        String sort = now.sort();
        if (sort.equals("image")) {
            // The small one is mostly there already, so there's something to see at once
            Pictures.get(activity).show(picture, api, Pictures.small(api, now.src), dp(72), good -> picture.fresh());
        } else {
            picture.setTag(R.id.picture, null);
            picture.setImageDrawable(null);
        }
        if (sort.equals("html")) {
            words.setText(R.string.html_file);
            return;
        }
        Http.Call call = new Http.Call();
        loading = call;
        Work.run(() -> {
            File file = Pictures.get(activity).fetch(api, Pictures.address(api, now.src), call, sort.equals("image") ? null : (done, total) -> {
                if (total > 0) Work.MAIN.post(() -> {
                    if (shot() == now && video == null) words.setText(text(R.string.loading_percent, 100 * done / total));
                });
            });
            return new Object[]{file, sort.equals("image") ? open(file) : null};
        }, got -> {
            if (shot() != now || activity.current() != this) return;
            words.setText("");
            if (sort.equals("image")) {
                picture.setTag(R.id.picture, null);
                if (got[1] == null) {
                    words.setText(R.string.no_preview);
                    return;
                }
                picture.setImageDrawable((Drawable) got[1]);
                picture.fresh();
                if (Build.VERSION.SDK_INT >= 28 && got[1] instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) got[1]).start();
            } else {
                play((File) got[0], sort.equals("audio"));
            }
        }, e -> {
            if (shot() == now && e.kind != Trouble.Kind.CANCELLED) words.setText(TroubleWords.title(activity, e) + "\n" + TroubleWords.advice(activity, e));
        });
    }

    /** Large pictures in full, but not larger than the phone can draw. */
    private Drawable open(File file) throws IOException {
        int most = 4096;
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return ImageDecoder.decodeDrawable(ImageDecoder.createSource(file), (decoder, info, source) -> {
                    int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    if (longest > most) decoder.setTargetSampleSize((int) Math.ceil((double) longest / most));
                });
            } catch (OutOfMemoryError e) {
                throw new IOException(e);
            }
        }
        Bitmap bitmap = Pictures.decode(file, most);
        return bitmap == null ? null : new BitmapDrawable(activity.getResources(), bitmap);
    }

    private void play(File file, boolean sound) {
        video = new VideoView(activity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL, Gravity.CENTER);
        root.addView(video, 1, params);
        MediaController controls = new MediaController(activity);
        controls.setAnchorView(video);
        video.setMediaController(controls);
        video.setOnPreparedListener(player -> {
            player.setLooping(!sound);
            video.start();
            if (sound) controls.show(0);
        });
        video.setOnErrorListener((MediaPlayer player, int what, int extra) -> {
            words.setText(R.string.cant_play);
            return true;
        });
        // Videos of AI models come in sizes and codecs of all kinds
        video.setVideoPath(file.getPath());
    }

    private void stopVideo() {
        if (video == null) return;
        video.stopPlayback();
        root.removeView(video);
        video = null;
    }

    // ---- Doing something with it ----

    private void fillStar() {
        boolean on = shot().starred();
        star.setImageResource(on ? R.drawable.ic_star_on : R.drawable.ic_star);
        star.setContentDescription(text(on ? R.string.unstar : R.string.star));
        Ui.show(star, shot().path != null && swarm.may("user_star_images"));
    }

    private void star() {
        Shot now = shot();
        Api api = swarm.api;
        if (now.path == null || api == null) return;
        Ui.tick(star);
        Work.run(() -> api.call("ToggleImageStarred", "path", now.path), o -> {
            now.starred(o.optBoolean("new_state"));
            // Starred ones are copied to a folder of their own, and a starred one that loses its star goes away there
            if (!now.starred() && now.path.startsWith("Starred/")) now.path = now.path.substring("Starred/".length());
            if (shot() == now) fillStar();
            if (changed != null) changed.run();
        }, e -> Ui.say(activity, TroubleWords.title(activity, e)));
    }

    private void file(Consumer<File> then) {
        Shot now = shot();
        Api api = swarm.api;
        if (api == null) return;
        Work.run(() -> Pictures.get(activity).fetch(api, Pictures.address(api, now.src), null, null), then, e -> Ui.say(activity, TroubleWords.title(activity, e)));
    }

    /** As something that can go into a generation. The server has it already, so nothing needs to be sent. */
    private void media(Consumer<Media> then) {
        Shot now = shot();
        if (!now.sort().equals("image")) {
            Ui.say(activity, R.string.only_pictures);
            return;
        }
        file(file -> {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            String name = Saved.name(now.src);
            if (now.path != null && Media.usable(now.path)) {
                then.accept(new Media(null, now.path, options.outMimeType, name, options.outWidth, options.outHeight));
                return;
            }
            Work.run(() -> {
                File copy = Inputs.fresh(activity, "in");
                java.nio.file.Files.copy(file.toPath(), copy.toPath());
                return Inputs.picture(activity, copy, name);
            }, then, e -> Ui.say(activity, R.string.cant_read_file));
        });
    }

    private void save() {
        Shot now = shot();
        if (!Saved.allowed(activity)) {
            activity.ask(Manifest.permission.WRITE_EXTERNAL_STORAGE, granted -> {
                if (granted) save();
                else Ui.say(activity, R.string.save_not_allowed);
            });
            return;
        }
        save(now, swarm.store.is(Store.SAVE_BARE, false));
    }

    private void save(Shot now, boolean bare) {
        file(file -> Work.run(() -> Saved.save(activity, file, Saved.name(now.src), bare), uri -> Ui.say(activity, R.string.saved), e -> failed(e, () -> save(now, false))));
    }

    private void failed(Trouble e, Runnable whole) {
        if (!Saved.STAYS.equals(e.id)) {
            Ui.say(activity, text(R.string.not_saved, e.getMessage()));
            return;
        }
        new Sheet(activity).title(text(R.string.cant_strip)).words(text(R.string.cant_strip_words)).buttons(text(R.string.cancel), text(R.string.share_full), whole).show();
    }

    private void share() {
        Shot now = shot();
        boolean telling = !now.sort().equals("html") && !now.meta().empty();
        if (!telling) {
            send(false);
            return;
        }
        // Not everybody knows that the prompt travels with the picture
        new Sheet(activity).title(text(R.string.share))
                .item(R.drawable.ic_image, text(now.sort().equals("image") ? R.string.share_bare : R.string.share_bare_other), text(R.string.share_bare_words), () -> send(true))
                .item(R.drawable.ic_reuse, text(R.string.share_full), text(R.string.share_full_words), () -> send(false)).show();
    }

    private void send(boolean bare) {
        Shot now = shot();
        file(file -> Work.run(() -> Saved.forOthers(activity, file, Saved.name(now.src), bare), uri -> hand(uri), e -> failed(e, () -> send(false))));
    }

    private void hand(Uri uri) {
        Intent send = new Intent(Intent.ACTION_SEND).setType(Saved.mime(String.valueOf(uri.getLastPathSegment()))).putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, uri));
        activity.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private void more() {
        Shot now = shot();
        Sheet sheet = new Sheet(activity);
        boolean image = now.sort().equals("image");
        if (image && swarm.fields != null) {
            sheet.item(R.drawable.ic_upscale, text(R.string.upscale), text(R.string.upscale_words), this::upscale);
            if (swarm.fields.get("refinercontrolpercentage") != null && swarm.features.contains("refiners")) {
                sheet.item(R.drawable.ic_create, text(R.string.refine), text(R.string.refine_words, swarm.fields.groups.containsKey("refineupscale") ? swarm.fields.groups.get("refineupscale").name : "Refine / Upscale"), this::refine);
            }
            sheet.item(R.drawable.ic_attach, text(R.string.use_in_prompt), text(R.string.in_prompt_words), () -> media(activity.create()::attach));
        }
        if (image) {
            sheet.item(R.drawable.ic_wallpaper, text(R.string.set_wallpaper), text(R.string.set_wallpaper_words), this::wallpaper);
            sheet.item(R.drawable.ic_screensaver, text(R.string.set_screensaver), text(R.string.set_screensaver_words), this::screensaver);
        }
        if (!now.meta().prompt().isEmpty()) sheet.item(R.drawable.ic_copy, R.string.copy_prompt, () -> Ui.copySecret(activity, now.meta().prompt()));
        if (now.path != null && swarm.may("user_delete_image")) sheet.item(R.drawable.ic_delete, R.string.delete_from_server, this::delete);
        sheet.show();
    }

    private void wallpaper() {
        android.app.WallpaperManager manager = activity.getSystemService(android.app.WallpaperManager.class);
        if (manager == null || !manager.isWallpaperSupported() || !manager.isSetWallpaperAllowed()) {
            new Sheet(activity).title(text(R.string.no_wallpaper)).words(text(R.string.no_wallpaper_words)).buttons(text(R.string.cancel), text(R.string.save), this::save).show();
            return;
        }
        file(file -> activity.open(new WallpaperPage(activity, file)));
    }

    private void screensaver() {
        int there = Dreams.all(activity).size();
        if (there == 0) {
            dream(true);
            return;
        }
        new Sheet(activity).title(text(R.string.set_screensaver))
                .item(R.drawable.ic_add, text(R.string.dream_add), activity.getResources().getQuantityString(R.plurals.dream_there, there, there), () -> dream(false))
                .item(R.drawable.ic_image, R.string.dream_alone, () -> dream(true)).show();
    }

    private void dream(boolean alone) {
        Shot now = shot();
        file(file -> Work.run(() -> {
            Dreams.add(activity, file, Saved.name(now.src), alone);
            return Dreams.chosen(activity);
        }, chosen -> {
            if (chosen) Ui.say(activity, R.string.dream_set);
            else new Sheet(activity).title(text(R.string.dream_step)).words(text(R.string.dream_step_words)).buttons(text(R.string.later), text(R.string.open_phone_settings), () -> Dreams.settings(activity)).show();
        }, e -> Ui.say(activity, text(R.string.not_saved, e.getMessage()))));
    }

    /** The same as "Upscale 2x" in SwarmUI. */
    private void upscale() {
        media(media -> {
            Map<String, Object> with = new HashMap<>();
            with.put("images", 1);
            with.put("aspectratio", "Custom");
            with.put("width", media.width * 2);
            with.put("height", media.height * 2);
            with.put("sidelength", null);
            Param creativity = swarm.fields.get("initimagecreativity");
            if (creativity != null && !swarm.choice.enabled(creativity, swarm.features)) with.put("initimagecreativity", "0.4");
            again(media, with);
        });
    }

    /** The same as "Refine Image": only the second half of the work, with what's set under Refine / Upscale. */
    private void refine() {
        media(media -> {
            Map<String, Object> with = new HashMap<>();
            with.put("images", 1);
            with.put("aspectratio", "Custom");
            with.put("width", media.width);
            with.put("height", media.height);
            with.put("sidelength", null);
            with.put("initimagecreativity", 0);
            JSONObject params = shot().meta().params;
            if (params.has("seed") && !params.has("refinercontrolpercentage")) with.put("seed", params.opt("seed"));
            for (String id : new String[]{"refinercontrolpercentage", "refinermethod", "refinerupscale", "refinerupscalemethod"}) {
                Param param = swarm.fields.get(id);
                if (param != null) with.put(id, swarm.choice.get(param));
            }
            again(media, with);
        });
    }

    /** What SwarmUI does with "Remove Background", but for a picture that's there already. No model paints on it, so what stays is exactly as it was. */
    private void cutOut() {
        if (!shot().sort().equals("image")) {
            Ui.say(activity, R.string.only_pictures);
            return;
        }
        Api api = swarm.api;
        if (api == null || swarm.fields == null) {
            Ui.say(activity, R.string.connecting);
            return;
        }
        if (swarm.fields.get("removebackground") == null) {
            new Sheet(activity).title(text(R.string.cut_out)).words(text(R.string.cant_cut_out)).show();
            return;
        }
        // SwarmUI wants to know a model, although nothing is done with it. One that's loaded already costs no time
        media(media -> Work.run(api::loaded, loaded -> cutOut(media, loaded), e -> cutOut(media, java.util.Collections.emptySet())));
    }

    private void cutOut(Media media, java.util.Set<String> loaded) {
        String model = swarm.choice.get(swarm.fields, "model");
        if (!loaded.contains(model)) for (String one : loaded) {
            io.github.eugeniusz_gienek.swarmui.swarm.Fields.Kind kind = swarm.fields.kindOf("Stable-Diffusion", one);
            if (kind == null || kind.compat == null || !kind.compat.textToVideo) model = one;
        }
        if (model.isEmpty()) {
            Ui.say(activity, R.string.choose_model_first);
            return;
        }
        // Only this and nothing of what's set: no refiner, no LoRAs, no parts of the prompt that paint something
        io.github.eugeniusz_gienek.swarmui.swarm.Choice what = new io.github.eugeniusz_gienek.swarmui.swarm.Choice();
        what.set(swarm.fields, "model", model);
        what.set(swarm.fields, "prompt", shot().meta().prompt().replaceAll("<[^<>]*>", " ").trim());
        Param silent = swarm.fields.get("donotsave"), init = swarm.fields.get("initimage");
        if (silent != null) what.set(silent, swarm.choice.get(silent));
        what.set(init, media);
        what.touch(init);
        Map<String, Object> with = new HashMap<>();
        with.put("images", 1);
        with.put("aspectratio", "Custom");
        with.put("width", media.width);
        with.put("height", media.height);
        with.put("sidelength", null);
        with.put("initimagecreativity", 0);
        with.put("removebackground", true);
        // Others can't be transparent
        if (swarm.fields.get("imageformat") != null) with.put("imageformat", "PNG");
        JSONObject params = shot().meta().params;
        if (params.has("seed")) with.put("seed", params.opt("seed"));
        activity.askForNotifications();
        activity.go(MainActivity.CREATE);
        swarm.generate(what, with);
        Ui.say(activity, R.string.cutting_out);
    }

    private void again(Media media, Map<String, Object> with) {
        if (swarm.choice.get(swarm.fields, "model").isEmpty()) {
            Ui.say(activity, R.string.choose_model_first);
            return;
        }
        io.github.eugeniusz_gienek.swarmui.swarm.Choice what = swarm.choice.copy();
        // The words and the model that made it know best what it should look like
        String prompt = shot().meta().prompt();
        if (!prompt.isEmpty()) what.set(swarm.fields, "prompt", prompt);
        Param init = swarm.fields.get("initimage"), mask = swarm.fields.get("maskimage");
        what.set(init, media);
        what.touch(init);
        if (mask != null) what.set(mask, (Media) null);
        activity.askForNotifications();
        activity.go(MainActivity.CREATE);
        swarm.generate(what, with);
    }

    private void delete() {
        Shot now = shot();
        Sheet.ask(activity, text(R.string.delete_ask), text(R.string.delete_words), text(R.string.delete), () -> {
            Api api = swarm.api;
            if (api == null) return;
            Work.run(() -> api.call("DeleteImage", "path", now.path), o -> gone(now), e -> Ui.say(activity, TroubleWords.title(activity, e) + ": " + e.getMessage()));
        });
    }

    private void gone(Shot now) {
        int was = shots.indexOf(now);
        shots.remove(now);
        swarm.items.removeIf(item -> now.src.equals(item.src));
        if (swarm.shown != null && now.src.equals(swarm.shown.src)) swarm.shown = null;
        swarm.tell(Swarm.ITEMS);
        if (changed != null) changed.run();
        if (activity.current() != this) return;
        if (shots.isEmpty()) {
            activity.close(this);
            return;
        }
        if (was < at || at >= shots.size()) at--;
        at = Math.max(0, at);
        load();
    }

    // ---- How it was made ----

    private void info() {
        Shot now = shot();
        Sheet sheet = new Sheet(activity).title(text(R.string.details));
        Meta meta = now.meta();
        List<Facts.Fact> facts = Facts.of(swarm.fields, meta.params), more = Facts.more(meta.extra);
        if (!facts.isEmpty()) sheet.view(FactRows.view(activity, facts, meta.typed()));
        LinearLayout rest = Ui.column(activity);
        for (Facts.Fact one : more) fact(rest, one.name, one.value);
        if (now.path != null) fact(rest, text(R.string.path), now.path);
        if (facts.isEmpty() && more.isEmpty()) rest.addView(Ui.quiet(activity, text(R.string.no_details)), 0);
        sheet.view(rest);
        if (now.metadata != null && !now.metadata.isEmpty()) sheet.item(R.drawable.ic_copy, text(R.string.copy_json), text(R.string.copy_json_words), () -> Ui.copySecret(activity, now.metadata));
        sheet.show();
    }

    private void fact(LinearLayout to, String name, String value) {
        if (value.isEmpty()) return;
        to.addView(Ui.quiet(activity, name), Ui.below(activity, 8));
        TextView view = Ui.body(activity, value);
        Ui.selectable(view);
        to.addView(view);
    }
}
