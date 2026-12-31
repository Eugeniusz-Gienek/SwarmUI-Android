package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

/** Something that comes up from the bottom edge, where the thumb is: menus, choices, questions. */
final class Sheet {
    final Dialog dialog;
    final LinearLayout content;
    private final Context c;
    private final TextView heading;
    /** Those that somebody hasn't closed yet. */
    private static final List<Sheet> OPEN = new ArrayList<>();

    Sheet(Context context) {
        this(context, true);
    }

    private Sheet(Context context, boolean scrolls) {
        c = context;
        dialog = new Dialog(context, R.style.Theme_SwarmUI_Sheet);
        dialog.setOnDismissListener(d -> OPEN.remove(this));
        content = Ui.column(context);
        content.setPadding(0, 0, 0, Ui.dp(c, 14));
        View inside = content;
        if (scrolls) {
            ScrollView scroll = new ScrollView(context);
            scroll.addView(content);
            inside = scroll;
        }
        LinearLayout frame = Ui.column(context);
        frame.setBackground(Ui.shape(context, R.color.card, 24));
        Ui.rounded(frame, 24);
        // The top stays where it is while the rest scrolls, so there's always a way out
        LinearLayout top = Ui.column(context);
        View handle = new View(context);
        handle.setBackground(Ui.shape(context, R.color.faint, 2));
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 4));
        small.gravity = Gravity.CENTER_HORIZONTAL;
        small.topMargin = Ui.dp(c, 8);
        top.addView(handle, small);
        LinearLayout row = Ui.row(context);
        row.setPadding(Ui.dp(c, 20), 0, Ui.dp(c, 6), 0);
        heading = Ui.bold(context, "", 19);
        heading.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 6));
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        row.addView(heading, Ui.rest());
        row.addView(Ui.iconButton(context, R.drawable.ic_close, R.string.close, dialog::dismiss));
        top.addView(row);
        frame.addView(top, Ui.wide());
        pull(top, frame);
        frame.addView(inside, new LinearLayout.LayoutParams(Ui.FULL, scrolls ? Ui.WRAP : 0, scrolls ? 0 : 1));
        // Above the keyboard and the navigation bar, and with a bit of air around it
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(Ui.FULL, scrolls ? Ui.WRAP : Ui.FULL);
        LinearLayout air = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // Each time, because the phone can be turned while this is open
                params.width = Math.min(Ui.dp(c, 560), MeasureSpec.getSize(widthSpec) - Ui.dp(c, 16));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        air.setOrientation(LinearLayout.VERTICAL);
        air.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        air.addView(frame, params);
        air.setOnClickListener(v -> dialog.dismiss());
        frame.setClickable(true);
        // Before Android 11 the window keeps away from the bars and the keyboard itself, and nobody hears about them
        air.setPadding(0, Ui.dp(c, context.getResources().getConfiguration().screenHeightDp < 480 ? 12 : 80), 0, Ui.dp(c, 8));
        air.setOnApplyWindowInsetsListener((view, insets) -> {
            int[] edges = edges(insets);
            // However much there is to show, above it there's always something of the page left to tap on. The keyboard needs that room
            boolean tight = edges[3] > Ui.dp(c, 120) || context.getResources().getConfiguration().screenHeightDp < 480;
            view.setPadding(0, edges[1] + Ui.dp(c, tight ? 12 : 80), 0, edges[3] + Ui.dp(c, 8));
            return insets;
        });
        dialog.setContentView(air);
        Window window = dialog.getWindow();
        window.setLayout(Ui.FULL, Ui.FULL);
        window.setGravity(Gravity.BOTTOM);
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setDimAmount(0.45f);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        else window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    /** Pulling the top down closes it. */
    @SuppressLint("ClickableViewAccessibility") // The button next to it does the same
    private void pull(View top, View frame) {
        float[] from = {0};
        top.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    from[0] = event.getRawY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    frame.setTranslationY(Math.max(0, event.getRawY() - from[0]));
                    break;
                case MotionEvent.ACTION_UP:
                    if (frame.getTranslationY() > Ui.dp(c, 72)) {
                        dialog.dismiss();
                        break;
                    }
                    frame.animate().translationY(0).setDuration(150);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    frame.animate().translationY(0).setDuration(150);
                    break;
                default:
                    break;
            }
            return true;
        });
    }

    /** What the bars and the keyboard take from the screen: left, top, right, bottom. */
    @SuppressWarnings("deprecation") // The old way is the only one before Android 11
    static int[] edges(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets all = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            return new int[]{all.left, all.top, all.right, all.bottom};
        }
        return new int[]{insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()};
    }

    Sheet title(CharSequence title) {
        heading.setText(title);
        return this;
    }

    Sheet words(CharSequence words) {
        TextView view = Ui.text(c, words, 15, R.color.quiet);
        view.setPadding(Ui.dp(c, 20), Ui.dp(c, 2), Ui.dp(c, 20), Ui.dp(c, 10));
        content.addView(view);
        return this;
    }

    Sheet item(int icon, CharSequence title, CharSequence about, Runnable tap) {
        content.addView(Ui.item(c, icon, title, about, () -> {
            dialog.dismiss();
            tap.run();
        }));
        return this;
    }

    Sheet item(int icon, int title, Runnable tap) {
        return item(icon, c.getString(title), null, tap);
    }

    Sheet view(View view) {
        LinearLayout.LayoutParams params = Ui.wide();
        params.setMargins(Ui.dp(c, 20), Ui.dp(c, 6), Ui.dp(c, 20), Ui.dp(c, 6));
        content.addView(view, params);
        return this;
    }

    /** Two buttons next to each other, the important one on the right. */
    Sheet buttons(CharSequence no, CharSequence yes, Runnable then) {
        LinearLayout row = Ui.row(c);
        row.setPadding(Ui.dp(c, 20), Ui.dp(c, 12), Ui.dp(c, 20), Ui.dp(c, 6));
        row.addView(Ui.button(c, no, false, dialog::dismiss), Ui.rest());
        LinearLayout.LayoutParams params = Ui.rest();
        params.setMarginStart(Ui.dp(c, 12));
        row.addView(Ui.button(c, yes, true, () -> {
            dialog.dismiss();
            then.run();
        }), params);
        content.addView(row);
        return this;
    }

    Sheet show() {
        if (heading.length() == 0) heading.setText(R.string.more_actions);
        if (!OPEN.contains(this)) OPEN.add(this);
        // Something shared from another app can arrive while the app is locked. It waits until it's open
        if (!(c instanceof MainActivity) || !((MainActivity) c).locked()) appear();
        return this;
    }

    private void appear() {
        try {
            dialog.show();
        } catch (WindowManager.BadTokenException e) {
            // The app has been closed in the meantime
            OPEN.remove(this);
        }
    }

    /** While the app is locked, nothing of this can be seen or tapped, and afterwards it's there again. */
    static void cover(Context activity, boolean on) {
        for (Sheet sheet : new ArrayList<>(OPEN)) {
            if (sheet.c != activity) continue;
            if (!on) sheet.appear();
            else if (sheet.dialog.isShowing()) sheet.dialog.hide();
        }
    }

    /** The window they belong to is gone. */
    static void forget(Context activity) {
        for (Sheet sheet : new ArrayList<>(OPEN)) {
            if (sheet.c != activity) continue;
            OPEN.remove(sheet);
            sheet.dialog.dismiss();
        }
    }

    // ---- Ready-made ones ----

    static void ask(Context c, CharSequence title, CharSequence words, CharSequence yes, Runnable then) {
        Sheet sheet = new Sheet(c).title(title);
        if (words != null) sheet.words(words);
        sheet.buttons(c.getString(R.string.cancel), yes, then).show();
    }

    static void type(Context c, CharSequence title, CharSequence hint, String text, int type, CharSequence yes, Consumer<String> then) {
        EditText input = Ui.input(c, hint, text, type);
        input.setSelection(input.length());
        Sheet sheet = new Sheet(c).title(title).view(input);
        sheet.buttons(c.getString(R.string.cancel), yes, () -> then.accept(input.getText().toString().trim())).show();
        Ui.keyboard(input, true);
    }

    /**
     * Lets one of many be chosen. With more than a few there's a search field.
     *
     * @param about a few words about each, or null
     */
    static void choose(Context c, CharSequence title, Collection<String> values, Function<String, String> name, Function<String, String> about, String current, Consumer<String> then) {
        List<String> all = new ArrayList<>(values);
        if (all.size() <= 9) {
            Sheet sheet = new Sheet(c).title(title);
            for (String value : all) sheet.item(value.equals(current) ? R.drawable.ic_check : R.drawable.ic_none, name.apply(value), about == null ? null : about.apply(value), () -> then.accept(value));
            sheet.show();
            return;
        }
        Sheet sheet = new Sheet(c, false).title(title);
        EditText search = Ui.input(c, c.getString(R.string.search), "", Ui.NAME);
        sheet.view(search);
        ListView list = new ListView(c);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        List<String> found = new ArrayList<>(all);
        Rows<String> rows = new Rows<>(found, (value, old) -> Ui.item(c, value.equals(current) ? R.drawable.ic_check : R.drawable.ic_none, name.apply(value), about == null ? null : about.apply(value), () -> {
            sheet.dialog.dismiss();
            then.accept(value);
        }));
        list.setAdapter(rows);
        sheet.content.addView(list, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        int at = all.indexOf(current);
        if (at > 3) list.setSelection(at - 3);
        Ui.typed(search, text -> {
            found.clear();
            String wanted = text.trim().toLowerCase(Locale.ROOT);
            for (String value : all) if ((value + " " + name.apply(value)).toLowerCase(Locale.ROOT).contains(wanted)) found.add(value);
            rows.notifyDataSetChanged();
        });
        sheet.show();
    }
}
