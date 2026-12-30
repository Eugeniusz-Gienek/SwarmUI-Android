package io.github.eugeniusz_gienek.swarmui;

import android.text.Html;
import android.text.InputType;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.swarm.Aspect;
import io.github.eugeniusz_gienek.swarmui.swarm.Choice;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;
import io.github.eugeniusz_gienek.swarmui.swarm.Media;
import io.github.eugeniusz_gienek.swarmui.swarm.Param;
import io.github.eugeniusz_gienek.swarmui.swarm.Scale;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Makes something to touch out of a field's description. Which fields there are is the server's business. */
final class FieldViews {
    interface Changes {
        /** A value is different now. */
        void value(Param param);

        /** A number is where somebody wants it to be, and nobody is moving it any more. */
        void settled(Param param);

        /** Other fields may have to come or go. */
        void structure();
    }

    private final MainActivity activity;
    private final Swarm swarm;
    private final Changes changes;

    FieldViews(MainActivity activity, Changes changes) {
        this.activity = activity;
        this.changes = changes;
        swarm = Swarm.get(activity);
    }

    private Choice choice() {
        return swarm.choice;
    }

    private String text(int id, Object... with) {
        return activity.getString(id, with);
    }

    private int dp(float dp) {
        return Ui.dp(activity, dp);
    }

    View make(Param param) {
        LinearLayout field = Ui.column(activity);
        field.setPadding(0, dp(4), 0, dp(4));
        LinearLayout head = Ui.row(activity);
        head.setMinimumHeight(dp(44));
        TextView name = Ui.body(activity, param.name);
        name.setPadding(0, dp(6), dp(8), dp(6));
        name.setMinHeight(dp(44));
        name.setGravity(android.view.Gravity.CENTER_VERTICAL);
        name.setOnClickListener(v -> explain(param));
        head.addView(name, Ui.rest());
        field.addView(head);
        LinearLayout control = Ui.column(activity);
        boolean on = choice().on(param);
        // What needs a line of its own comes below, the rest next to the name
        View beside = control(param, control);
        LinearLayout value = Ui.row(activity);
        if (beside != null) value.addView(beside);
        head.addView(value);
        field.addView(control);
        if (param.toggleable) {
            Switch toggle = Ui.toggle(activity, on, now -> {
                choice().turn(param, now);
                if (now) choice().touch(param);
                Ui.show(value, now);
                Ui.show(control, now);
                changes.value(param);
                changes.structure();
            });
            toggle.setContentDescription(param.name);
            head.addView(toggle, Ui.after(activity, 8));
            Ui.show(value, on);
            Ui.show(control, on);
        }
        return field;
    }

    private void set(Param param, String value) {
        choice().set(param, value);
        choice().touch(param);
        changes.value(param);
    }

    private View control(Param param, LinearLayout below) {
        switch (param.type) {
            case BOOLEAN: return flag(param);
            case DROPDOWN: return dropdown(param);
            case MODEL: return model(param, below);
            case INTEGER:
            case DECIMAL:
                if (param.view == Param.View.SEED) return seed(param);
                return param.slider() ? slider(param, below) : number(param, below);
            case LIST:
                if (param.values != null) return list(param, below);
                return words(param, below);
            case TEXT:
                if (param.values != null && !param.values.isEmpty()) return dropdown(param);
                return words(param, below);
            case IMAGE:
            case IMAGE_LIST:
            case AUDIO:
            case AUDIO_LIST:
            case VIDEO:
            case VIDEO_LIST: return media(param, below);
            default: return Ui.quiet(activity, text(R.string.unknown_field));
        }
    }

    // ---- The different kinds ----

    private View flag(Param param) {
        Switch toggle = Ui.toggle(activity, choice().get(param).equals("true"), now -> {
            set(param, String.valueOf(now));
            changes.structure();
        });
        toggle.setContentDescription(param.name);
        return toggle;
    }

    private TextView box(CharSequence text, Runnable tap) {
        TextView box = Ui.oneLine(Ui.bold(activity, text, 15));
        box.setGravity(Gravity.CENTER);
        box.setMinWidth(dp(60));
        box.setMaxWidth(dp(220));
        box.setMinHeight(dp(40));
        box.setPadding(dp(12), 0, dp(12), 0);
        box.setBackground(Ui.tappable(activity, R.color.raised, 12));
        box.setOnClickListener(v -> tap.run());
        Ui.role(box);
        return box;
    }

    /** The size of the screen in pixels: the short side and the long one. */
    @SuppressWarnings("deprecation") // The new way is only there since Android 11
    private int[] screen() {
        int wide, high;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.graphics.Rect all = activity.getWindowManager().getMaximumWindowMetrics().getBounds();
            wide = all.width();
            high = all.height();
        } else {
            android.graphics.Point all = new android.graphics.Point();
            activity.getWindowManager().getDefaultDisplay().getRealSize(all);
            wide = all.x;
            high = all.y;
        }
        return new int[]{Math.min(wide, high), Math.max(wide, high)};
    }

    private static final String TALL = "phone tall", WIDE = "phone wide";

    /** A picture that fills this phone's screen, for a wallpaper for example. */
    private int[] phone(boolean tall) {
        int[] screen = screen();
        return tall ? choice().screen(swarm.fields, screen[0], screen[1]) : choice().screen(swarm.fields, screen[1], screen[0]);
    }

    private String shape(Param param, String value) {
        if (value.equals(TALL)) return text(R.string.phone_tall);
        if (value.equals(WIDE)) return text(R.string.phone_wide);
        return param.nameOf(value);
    }

    /** What the size is right now, as one of the things that can be chosen. */
    private String shape(Param param) {
        String now = choice().get(param);
        if (!now.equals(Aspect.CUSTOM)) return now;
        int[] size = choice().size(swarm.fields);
        if (java.util.Arrays.equals(size, phone(true))) return TALL;
        return java.util.Arrays.equals(size, phone(false)) ? WIDE : now;
    }

    /** The shapes that SwarmUI knows, and this phone. */
    private View shapes(Param param) {
        TextView box = box(shape(param, shape(param)), () -> { });
        box.setContentDescription(param.name + ": " + box.getText());
        List<String> all = new ArrayList<>(java.util.Arrays.asList(TALL, WIDE));
        all.addAll(param.values);
        box.setOnClickListener(v -> Sheet.choose(activity, param.name, all, value -> shape(param, value), value -> {
            if (!value.equals(TALL) && !value.equals(WIDE)) return null;
            int[] size = phone(value.equals(TALL));
            return size[0] + "×" + size[1];
        }, shape(param), value -> {
            if (value.equals(TALL) || value.equals(WIDE)) {
                int[] size = phone(value.equals(TALL));
                choice().exactly(swarm.fields, size[0], size[1]);
                changes.value(param);
            } else {
                set(param, value);
            }
            box.setText(shape(param, shape(param)));
            box.setContentDescription(param.name + ": " + box.getText());
            changes.structure();
        }));
        return box;
    }

    private View dropdown(Param param) {
        if (param.id.equals("aspectratio") && param.values.contains(Aspect.CUSTOM) && swarm.fields.get("width") != null) return shapes(param);
        TextView box = box(param.nameOf(choice().get(param)), () -> { });
        box.setContentDescription(param.name + ": " + box.getText());
        box.setOnClickListener(v -> Sheet.choose(activity, param.name, param.values, param::nameOf, null, choice().get(param), value -> {
            set(param, value);
            box.setText(param.nameOf(value));
            box.setContentDescription(param.name + ": " + box.getText());
            changes.structure();
        }));
        return box;
    }

    private View model(Param param, LinearLayout below) {
        String now = choice().get(param);
        TextView box = box(now.isEmpty() ? text(R.string.choose) : Fields.last(param.nameOf(now)), () -> { });
        box.setMaxWidth(dp(2000));
        box.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        box.setContentDescription(param.name + ": " + box.getText());
        box.setOnClickListener(v -> {
            List<String> values = new ArrayList<>(param.values != null && !param.values.isEmpty() ? param.values : swarm.fields.modelsOf(param.subtype));
            if (values.isEmpty()) {
                Ui.say(activity, text(R.string.no_models_of, param.subtype));
                return;
            }
            Sheet.choose(activity, param.name, values, value -> Fields.last(param.nameOf(value)), value -> about(param, value), choice().get(param), value -> {
                set(param, value);
                box.setText(Fields.last(param.nameOf(value)));
                changes.structure();
            });
        });
        below.addView(box, Ui.wide());
        return null;
    }

    private String about(Param param, String value) {
        Fields.Kind kind = swarm.fields.kindOf(param.subtype, value);
        int slash = value.lastIndexOf('/');
        String folder = slash > 0 ? value.substring(0, slash) : "";
        return kind == null ? folder : folder.isEmpty() ? kind.name : kind.name + " · " + folder;
    }

    private View slider(Param param, LinearLayout below) {
        TextView box = box("", () -> { });
        Slider bar = new Slider(activity, new Scale(param), number(choice().get(param), param.viewMin), now -> {
            String value = param.fit(Json.plain(now));
            set(param, value);
            box.setText(shown(param, value));
        }, () -> changes.settled(param));
        bar.setContentDescription(param.name);
        Runnable refresh = () -> {
            String value = choice().get(param);
            box.setText(shown(param, value));
            bar.to(number(value, param.viewMin));
        };
        below.addView(bar, Ui.wide());
        return stepped(param, box, refresh);
    }

    /** − value +. The value itself can be typed. */
    private LinearLayout stepped(Param param, TextView box, Runnable refresh) {
        LinearLayout row = Ui.row(activity);
        row.addView(step(param, -1, refresh));
        row.addView(box);
        row.addView(step(param, 1, refresh));
        box.setOnClickListener(v -> type(param, () -> {
            refresh.run();
            changes.settled(param);
        }));
        refresh.run();
        return row;
    }

    String shown(Param param, String value) {
        try {
            double number = Double.parseDouble(value);
            if (number == Math.rint(number)) return Json.plain(number);
            return java.text.NumberFormat.getInstance(Ui.locale(activity)).format(number);
        } catch (NumberFormatException e) {
            return value;
        }
    }

    private static double number(String text, double otherwise) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    private void type(Param param, Runnable then) {
        int type = InputType.TYPE_CLASS_NUMBER;
        if (param.type == Param.Type.DECIMAL) type |= InputType.TYPE_NUMBER_FLAG_DECIMAL;
        if (param.min < 0) type |= InputType.TYPE_NUMBER_FLAG_SIGNED;
        boolean limited = param.max < 9999999;
        Sheet.type(activity, param.name, limited ? Json.plain(param.min) + " – " + Json.plain(param.max) : "", choice().get(param), type, text(R.string.ok), typed -> {
            String value = param.fit(typed);
            if (value == null) return;
            set(param, value);
            then.run();
        });
    }

    private View number(Param param, LinearLayout below) {
        TextView box = box(shown(param, choice().get(param)), () -> { });
        TextView seconds = param.view == Param.View.VIDEO_FRAMES ? Ui.quiet(activity, "") : null;
        Runnable refresh = () -> {
            box.setText(shown(param, choice().get(param)));
            if (seconds != null) seconds.setText(seconds(param));
        };
        if (seconds != null) {
            seconds.setGravity(Gravity.END);
            below.addView(seconds, Ui.wide());
        }
        return stepped(param, box, refresh);
    }

    /** 81 frames say little, 3.4 seconds say a lot. */
    private String seconds(Param param) {
        Param rate = swarm.fields.get("videofps");
        double fps = rate != null && choice().on(rate) ? number(choice().get(rate), 24) : 24;
        return String.format(Ui.locale(activity), "%.1f s", number(choice().get(param), 0) / Math.max(1, fps));
    }

    private View step(Param param, int way, Runnable refresh) {
        Scale scale = new Scale(param);
        return new Stepper(activity, way, param.name, times -> {
            String before = choice().get(param), value = param.fit(Json.plain(scale.next(number(before, 0), way, times * param.step)));
            if (value == null || value.equals(before)) return false;
            set(param, value);
            refresh.run();
            return true;
        }, () -> changes.settled(param));
    }

    private View seed(Param param) {
        LinearLayout row = Ui.row(activity);
        TextView box = box("", () -> { });
        Runnable refresh = () -> {
            String value = choice().get(param);
            box.setText(value.equals("-1") ? text(R.string.random) : value);
        };
        box.setOnClickListener(v -> type(param, refresh));
        row.addView(box);
        row.addView(Ui.iconButton(activity, R.drawable.ic_reuse, R.string.last_seed, () -> {
            String last = activity.create().lastValue(param.id);
            if (last == null) {
                Ui.say(activity, R.string.no_last_seed);
                return;
            }
            set(param, last);
            refresh.run();
        }));
        row.addView(Ui.iconButton(activity, R.drawable.ic_dice, R.string.random_seed, () -> {
            set(param, "-1");
            refresh.run();
        }));
        refresh.run();
        return row;
    }

    private View words(Param param, LinearLayout below) {
        boolean large = param.view == Param.View.PROMPT || param.view == Param.View.BIG;
        EditText input = Ui.input(activity, param.examples.isEmpty() ? "" : param.examples.get(0), choice().get(param), large ? Ui.LINES : Ui.NAME);
        input.setContentDescription(param.name);
        if (large) input.setMinLines(2);
        Ui.typed(input, text -> set(param, text));
        below.addView(input, Ui.wide());
        return null;
    }

    private View list(Param param, LinearLayout below) {
        LinearLayout chips = Ui.row(activity);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            chips.removeAllViews();
            List<String> now = Choice.list(choice().get(param));
            for (String one : now) {
                Ui.addChip(chips, Ui.chip(activity, param.nameOf(one) + "  ×", true, () -> {
                    List<String> rest = new ArrayList<>(now);
                    rest.remove(one);
                    set(param, String.join(",", rest));
                    fill[0].run();
                }));
            }
            Ui.addChip(chips, Ui.chip(activity, "+", false, () -> {
                List<String> left = new ArrayList<>(param.values);
                left.removeAll(now);
                Sheet.choose(activity, param.name, left, param::nameOf, null, null, value -> {
                    List<String> more = new ArrayList<>(now);
                    more.add(value);
                    set(param, String.join(",", more));
                    fill[0].run();
                });
            }));
        };
        fill[0].run();
        below.addView(Ui.strip(activity, chips), Ui.wide());
        return null;
    }

    // ---- Pictures, sounds and videos ----

    private View media(Param param, LinearLayout below) {
        Media now = choice().media(param);
        boolean picture = param.type == Param.Type.IMAGE || param.type == Param.Type.IMAGE_LIST;
        String kind = picture ? "image/*" : param.type == Param.Type.AUDIO || param.type == Param.Type.AUDIO_LIST ? "audio/*" : "video/*";
        if (now != null) {
            LinearLayout row = Ui.row(activity);
            if (picture) {
                ImageView view = new ImageView(activity);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                view.setBackground(Ui.shape(activity, R.color.raised, 12));
                Ui.rounded(view, 12);
                show(view, now);
                row.addView(view, Ui.square(activity, 84));
            }
            LinearLayout words = Ui.column(activity);
            words.addView(Ui.oneLine(Ui.body(activity, now.name)));
            if (now.width > 0) words.addView(Ui.quiet(activity, now.width + "×" + now.height));
            LinearLayout.LayoutParams params = Ui.rest();
            params.setMarginStart(dp(12));
            row.addView(words, params);
            row.addView(Ui.iconButton(activity, R.drawable.ic_close, R.string.remove, () -> {
                choice().set(param, (Media) null);
                // Without a picture the group around it does nothing
                if (param.id.equals("initimage") && param.home != null) choice().turn(param.home, false);
                changes.value(param);
                changes.structure();
            }));
            below.addView(row, Ui.wide());
        }
        LinearLayout chips = Ui.row(activity);
        Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, text(now == null ? R.string.from_phone : R.string.another), false, () -> activity.pick(kind, uri -> take(uri, taken -> {
            choice().set(param, taken);
            choice().touch(param);
            changes.value(param);
            changes.structure();
        }))), picture ? R.drawable.ic_image : R.drawable.ic_attach, R.color.ink));
        if (param.id.equals("maskimage")) {
            Param base = swarm.fields.get("initimage");
            Media under = base == null ? null : choice().media(base);
            Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, text(R.string.paint_mask), false, () -> {
                if (under == null) Ui.say(activity, R.string.init_first);
                else activity.open(new MaskPage(activity, under, now, mask -> {
                    choice().set(param, mask);
                    if (mask != null) choice().touch(param);
                    changes.value(param);
                    changes.structure();
                }));
            }), R.drawable.ic_brush, R.color.ink));
        }
        if (param.id.equals("initimage") && now != null && now.width > 0) {
            Ui.addChip(chips, Ui.chip(activity, text(R.string.take_shape, Aspect.closest(now.width, now.height)), false, () -> {
                choice().set(swarm.fields, "aspectratio", Aspect.closest(now.width, now.height));
                changes.structure();
            }));
            Ui.addChip(chips, Ui.chip(activity, text(R.string.take_size), false, () -> {
                choice().set(swarm.fields, "aspectratio", Aspect.CUSTOM);
                choice().set(swarm.fields, "width", String.valueOf(Aspect.round(now.width, 32)));
                choice().set(swarm.fields, "height", String.valueOf(Aspect.round(now.height, 32)));
                changes.structure();
            }));
        }
        below.addView(Ui.strip(activity, chips), Ui.below(activity, now == null ? 0 : 8));
        return null;
    }

    /** Takes what was picked, without the place where it was recorded. If that's not possible, it's up to the user. */
    private void take(android.net.Uri uri, java.util.function.Consumer<Media> then) {
        Work.run(() -> Inputs.take(activity, uri), then, e -> {
            if (!(e.getCause() instanceof Inputs.Telling)) Ui.say(activity, R.string.cant_read_file);
            else Sheet.ask(activity, text(R.string.cant_bare), text(R.string.cant_bare_words), text(R.string.use_anyway), () -> then.accept(((Inputs.Telling) e.getCause()).media));
        });
    }

    /** Shows a picture that's on the phone or on the server. */
    void show(ImageView view, Media media) {
        if (media.file == null) {
            if (swarm.api != null) Pictures.get(activity).show(view, swarm.api, Pictures.small(swarm.api, swarm.api.view(media.path, true)), dp(96), null);
            return;
        }
        Work.run(() -> Pictures.decode(media.file, dp(96)), view::setImageBitmap, e -> { });
    }

    // ---- What a field is about ----

    void explain(Param param) {
        Sheet sheet = new Sheet(activity).title(param.name);
        about(activity, sheet, param.name, param.english, param.about, param.description);
        if (!param.examples.isEmpty() && !param.media()) {
            LinearLayout chips = Ui.row(activity);
            for (String example : param.examples) {
                if (example.equals("...")) continue;
                Ui.addChip(chips, Ui.chip(activity, example, false, () -> {
                    sheet.dialog.dismiss();
                    set(param, example);
                    changes.structure();
                }));
            }
            sheet.view(Ui.strip(activity, chips));
        }
        if (choice().altered(param) && !param.media()) {
            sheet.item(R.drawable.ic_undo, text(R.string.back_to_default), param.toggleable ? null : param.nameOf(param.def), () -> {
                choice().set(param, param.def);
                choice().turn(param, false);
                changes.value(param);
                changes.structure();
            });
        }
        sheet.show();
    }

    /** What a field or a group is for, in the best way there is: the app's own words, SwarmUI's in this language, or the English ones. */
    static void about(MainActivity activity, Sheet sheet, String name, String english, String own, String original) {
        TextView words = described(activity, own != null ? own : original);
        sheet.view(words);
        if (!english.equals(name)) sheet.view(Ui.quiet(activity, activity.getString(R.string.called_in_swarm, english)));
        String language = Ui.locale(activity).getLanguage();
        boolean foreign = !language.equals("en") && SettingsPage.LANGUAGES.contains(language);
        if (own != null) {
            if (!original.isEmpty()) sheet.item(R.drawable.ic_info, R.string.original_words, () -> {
                Sheet more = new Sheet(activity).title(english).view(described(activity, original));
                translate(activity, more, original);
                more.show();
            });
        } else if (foreign && !original.isEmpty()) {
            Swarm.get(activity).translated(original, language, text -> words.setText(html(text)));
            translate(activity, sheet, original);
        }
    }

    private static TextView described(MainActivity activity, String text) {
        TextView words = Ui.text(activity, html(text), 15, R.color.ink);
        words.setMovementMethod(LinkMovementMethod.getInstance());
        words.setLinkTextColor(activity.getColor(R.color.accent_ink));
        return words;
    }

    /** If there's an app that translates, it gets SwarmUI's text. That's the same for everybody and says nothing about a prompt. */
    private static void translate(MainActivity activity, Sheet sheet, String text) {
        if (Ui.locale(activity).getLanguage().equals("en") || android.os.Build.VERSION.SDK_INT < 29) return;
        android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_TRANSLATE).putExtra(android.content.Intent.EXTRA_TEXT, html(text).toString());
        if (activity.getPackageManager().queryIntentActivities(intent, 0).isEmpty()) return;
        sheet.item(R.drawable.ic_language, R.string.translate_with, () -> {
            try {
                activity.startActivity(intent);
            } catch (android.content.ActivityNotFoundException | SecurityException e) {
                Ui.say(activity, R.string.cant_translate);
            }
        });
    }

    /** SwarmUI's descriptions are half HTML and half plain text. */
    static CharSequence html(String text) {
        return Html.fromHtml(text.replace("\n", "<br>"), Html.FROM_HTML_MODE_COMPACT);
    }

    static String low(String text) {
        return text.toLowerCase(Locale.ROOT);
    }
}
