package io.github.eugeniusz_gienek.swarmui;

import android.content.res.ColorStateList;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Param;

import java.util.ArrayList;
import java.util.List;

/** The downloads as cards: how far they are, and what to do when they're there or didn't work. */
final class DownloadCards {
    final LinearLayout view;
    private final MainActivity activity;
    private final Swarm swarm;
    private final List<Card> cards = new ArrayList<>();

    DownloadCards(MainActivity activity) {
        this.activity = activity;
        swarm = Swarm.get(activity);
        view = Ui.column(activity);
        update();
    }

    /** Only what has changed gets a new look, so that a button doesn't vanish under the finger. */
    void update() {
        List<Downloads.One> now = swarm.downloads.here();
        boolean same = now.size() == cards.size();
        for (int i = 0; same && i < now.size(); i++) same = cards.get(i).one == now.get(i);
        if (!same) {
            view.removeAllViews();
            cards.clear();
            for (Downloads.One one : now) {
                Card card = new Card(one);
                cards.add(card);
                view.addView(card.box, Ui.below(activity, 10));
            }
        }
        for (Card card : cards) card.update();
        Ui.show(view, !cards.isEmpty());
    }

    private final class Card {
        final Downloads.One one;
        final LinearLayout box = Ui.card(activity);
        private Downloads.State shown;
        private ProgressBar bar;
        private TextView words;

        Card(Downloads.One one) {
            this.one = one;
        }

        void update() {
            if (shown != one.state) build();
            if (one.state == Downloads.State.FINISHING) bar.setIndeterminate(true);
            if (one.state != Downloads.State.RUNNING) return;
            bar.setIndeterminate(one.part < 0);
            bar.setProgress((int) (Math.max(0, one.part) * 1000));
            words.setText(one.part < 0 ? text(R.string.starting) : text(R.string.download_state, (int) (one.part * 100), Ui.size(activity, one.speed)));
        }

        private String text(int id, Object... with) {
            return activity.getString(id, with);
        }

        private void build() {
            shown = one.state;
            box.removeAllViews();
            LinearLayout row = Ui.row(activity);
            if (one.picture != null) {
                ImageView picture = new ImageView(activity);
                picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                picture.setImageBitmap(one.picture);
                Ui.rounded(picture, 10);
                LinearLayout.LayoutParams params = Ui.square(activity, 48);
                params.setMarginEnd(Ui.dp(activity, 12));
                row.addView(picture, params);
            }
            LinearLayout names = Ui.column(activity);
            names.addView(Ui.oneLine(Ui.bold(activity, Fields.last(one.model), 15.5f)));
            names.addView(Ui.oneLine(Ui.quiet(activity, ModelsPage.nameOf(activity, one.type))));
            row.addView(names, Ui.rest());
            if (one.state != Downloads.State.RUNNING && one.state != Downloads.State.FINISHING) row.addView(Ui.iconButton(activity, R.drawable.ic_close, R.string.remove, () -> swarm.downloads.remove(one)));
            box.addView(row);
            words = Ui.quiet(activity, "");
            LinearLayout buttons = Ui.row(activity);
            switch (one.state) {
                case RUNNING:
                    bar = bar();
                    box.addView(bar, Ui.below(activity, 6));
                    box.addView(words, Ui.below(activity, 2));
                    box.addView(Ui.quiet(activity, text(R.string.download_alone_fine)), Ui.below(activity, 2));
                    button(buttons, R.string.cancel, false, () -> swarm.downloads.stop(one));
                    break;
                case FINISHING:
                    bar = bar();
                    box.addView(bar, Ui.below(activity, 6));
                    words.setText(R.string.download_finishing);
                    box.addView(words, Ui.below(activity, 2));
                    break;
                case DONE:
                    words.setText(R.string.download_done);
                    words.setTextColor(activity.getColor(R.color.good));
                    box.addView(words, Ui.below(activity, 4));
                    // Then ComfyUI can't be told about it from here
                    if (!swarm.may("control_model_refresh")) box.addView(Ui.quiet(activity, text(R.string.backend_behind) + " " + text(R.string.no_refresh_right)), Ui.below(activity, 4));
                    if (usable()) button(buttons, R.string.use, true, this::use);
                    button(buttons, R.string.details, false, () -> activity.open(new ModelPage(activity, one.list(), one.model)));
                    break;
                case ALONE:
                    words.setText(R.string.download_alone);
                    box.addView(words, Ui.below(activity, 4));
                    button(buttons, R.string.look_again, false, () -> {
                        Ui.say(activity, R.string.refreshing);
                        swarm.downloads.look();
                    });
                    break;
                default:
                    words.setText(one.taken() ? text(R.string.download_taken) : one.needsKey() ? text(R.string.download_needs_key) + "\n\n" + one.error : one.error);
                    words.setTextColor(activity.getColor(R.color.bad));
                    box.addView(words, Ui.below(activity, 4));
                    String key = Keys.of(one.url);
                    if (one.needsKey() && key != null) button(buttons, R.string.enter_key, true, () -> Keys.show(activity, key, () -> swarm.downloads.start(one)));
                    if (one.taken()) button(buttons, R.string.change_name, true, () -> {
                        swarm.downloads.remove(one);
                        activity.open(new DownloadPage(activity, one.type, one.url));
                    });
                    else button(buttons, R.string.try_again, false, () -> swarm.downloads.start(one));
            }
            box.addView(buttons, Ui.below(activity, 8));
        }

        private ProgressBar bar() {
            ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgressTintList(ColorStateList.valueOf(activity.getColor(R.color.accent)));
            bar.setIndeterminateTintList(ColorStateList.valueOf(activity.getColor(R.color.accent)));
            return bar;
        }

        private void button(LinearLayout to, int name, boolean main, Runnable tap) {
            LinearLayout.LayoutParams params = Ui.rest();
            if (to.getChildCount() > 0) params.setMarginStart(Ui.dp(activity, 10));
            to.addView(Ui.button(activity, text(name), main, tap), params);
        }

        private boolean usable() {
            return one.list().equals("Stable-Diffusion") || one.type.equals("LoRA") || one.type.equals("Embedding") || one.type.equals("VAE") && swarm.param("vae") != null;
        }

        private void use() {
            if (swarm.fields == null) return;
            switch (one.list()) {
                case "Stable-Diffusion":
                    swarm.chooseModel(one.model);
                    activity.go(MainActivity.CREATE);
                    break;
                case "LoRA":
                    activity.go(MainActivity.CREATE);
                    activity.create().addLora(one.model);
                    break;
                case "Embedding":
                    String prompt = swarm.choice.get(swarm.fields, "prompt");
                    activity.go(MainActivity.CREATE);
                    activity.create().prompt((prompt.isEmpty() ? "" : prompt.replaceAll("[,\\s]+$", "") + ", ") + "<embed:" + Fields.clean(one.model) + ">");
                    break;
                default:
                    Param vae = swarm.param("vae");
                    swarm.choice.set(vae, one.model);
                    swarm.choice.touch(vae);
                    swarm.changed();
                    activity.go(MainActivity.CREATE);
                    swarm.tell(Swarm.CHOICE | Swarm.FIELDS);
            }
            Ui.say(activity, text(R.string.field_taken, Fields.last(one.model)));
        }
    }
}
