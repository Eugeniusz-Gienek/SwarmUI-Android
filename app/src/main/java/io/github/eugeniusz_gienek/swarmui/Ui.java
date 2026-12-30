package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.function.Consumer;

/** The building blocks that all pages are made of, so that everything looks and feels the same. */
final class Ui {
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, FULL = ViewGroup.LayoutParams.MATCH_PARENT;

    private Ui() {
    }

    static int dp(Context c, float dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    static Locale locale(Context c) {
        return c.getResources().getConfiguration().getLocales().get(0);
    }

    static String when(Context c, long time) {
        Locale locale = locale(c);
        String pattern = DateFormat.getBestDateTimePattern(locale, DateFormat.is24HourFormat(c) ? "dMMMyHHmm" : "dMMMyhmma");
        return new SimpleDateFormat(pattern, locale).format(new Date(time));
    }

    static String size(Context c, double bytes) {
        return android.text.format.Formatter.formatShortFileSize(c, (long) bytes);
    }

    // ---- Text ----

    static TextView text(Context c, CharSequence text, float size, int color) {
        TextView view = new TextView(c);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(c.getColor(color));
        view.setLineSpacing(0, 1.1f);
        return view;
    }

    static TextView body(Context c, CharSequence text) {
        return text(c, text, 15, R.color.ink);
    }

    static TextView quiet(Context c, CharSequence text) {
        return text(c, text, 13.5f, R.color.quiet);
    }

    static TextView bold(Context c, CharSequence text, float size) {
        TextView view = text(c, text, size, R.color.ink);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    /** Above a group of things. For TalkBack it's a heading. */
    static TextView heading(Context c, CharSequence text) {
        TextView view = text(c, text, 13, R.color.accent_ink);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        return view;
    }

    static TextView oneLine(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    static TextView mono(TextView view) {
        view.setTypeface(Typeface.MONOSPACE);
        return view;
    }

    // ---- Boxes ----

    static LinearLayout column(Context c) {
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    static LinearLayout row(Context c) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    static GradientDrawable shape(Context c, int color, float radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(c.getColor(color));
        shape.setCornerRadius(dp(c, radius));
        return shape;
    }

    static Drawable tappable(Context c, int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(c.getColor(R.color.ripple)), color == 0 ? null : shape(c, color, radius), shape(c, R.color.ink, radius));
    }

    static LinearLayout card(Context c) {
        LinearLayout card = column(c);
        card.setBackground(shape(c, R.color.card, 18));
        int pad = dp(c, 16);
        card.setPadding(pad, dp(c, 14), pad, dp(c, 14));
        return card;
    }

    static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(FULL, WRAP);
    }

    static LinearLayout.LayoutParams below(Context c, float dp) {
        LinearLayout.LayoutParams params = wide();
        params.topMargin = dp(c, dp);
        return params;
    }

    /** Takes the space that's left in a row. */
    static LinearLayout.LayoutParams rest() {
        return new LinearLayout.LayoutParams(0, WRAP, 1);
    }

    static LinearLayout.LayoutParams after(Context c, float dp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP, WRAP);
        params.setMarginStart(dp(c, dp));
        return params;
    }

    static LinearLayout.LayoutParams square(Context c, float dp) {
        return new LinearLayout.LayoutParams(dp(c, dp), dp(c, dp));
    }

    static View line(Context c) {
        View line = new View(c);
        line.setBackgroundColor(c.getColor(R.color.line));
        line.setLayoutParams(new LinearLayout.LayoutParams(FULL, Math.max(1, dp(c, 0.7f))));
        return line;
    }

    static void show(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    static void rounded(View view, float radius) {
        view.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(v.getContext(), radius));
            }
        });
        view.setClipToOutline(true);
    }

    // ---- Things to tap ----

    static ImageView icon(Context c, int icon, int color) {
        ImageView view = new ImageView(c);
        view.setImageResource(icon);
        view.setImageTintList(ColorStateList.valueOf(c.getColor(color)));
        view.setScaleType(ImageView.ScaleType.CENTER);
        return view;
    }

    /** Words that can be marked and copied, without Android painting them grey when they get the focus. */
    static void selectable(TextView view) {
        view.setTextIsSelectable(true);
        view.setDefaultFocusHighlightEnabled(false);
    }

    static ImageButton iconButton(Context c, int icon, int says, Runnable tap) {
        ImageButton button = new ImageButton(c);
        icon(button, icon, c.getString(says), 48);
        button.setOnClickListener(v -> tap.run());
        return button;
    }

    static void icon(ImageButton button, int icon, String says, float size) {
        Context c = button.getContext();
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(c.getColor(R.color.ink)));
        button.setBackground(tappable(c, 0, 24));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setContentDescription(says);
        button.setTooltipText(says);
        button.setLayoutParams(square(c, size));
    }

    static TextView button(Context c, CharSequence text, boolean main, Runnable tap) {
        TextView button = bold(c, text, 15);
        button.setTextColor(c.getColor(main ? R.color.on_accent : R.color.ink));
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(c, 48));
        button.setPadding(dp(c, 18), dp(c, 8), dp(c, 18), dp(c, 8));
        button.setBackground(tappable(c, main ? R.color.accent : R.color.raised, 24));
        button.setOnClickListener(v -> tap.run());
        role(button);
        return button;
    }

    /** So that TalkBack says "button". */
    static void role(View view) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
    }

    static TextView withIcon(TextView view, int icon, int color) {
        Context c = view.getContext();
        Drawable drawable = c.getDrawable(icon).mutate();
        drawable.setTint(c.getColor(color));
        int size = dp(c, 20);
        drawable.setBounds(0, 0, size, size);
        view.setCompoundDrawablesRelative(drawable, null, null, null);
        view.setCompoundDrawablePadding(dp(c, 8));
        return view;
    }

    static TextView chip(Context c, CharSequence text, boolean on, Runnable tap) {
        TextView chip = text(c, text, 14, on ? R.color.on_accent : R.color.ink);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        chip.setMaxWidth(dp(c, 260));
        chip.setMinHeight(dp(c, 40));
        chip.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        chip.setBackground(tappable(c, on ? R.color.accent : R.color.raised, 20));
        chip.setSelected(on);
        chip.setOnClickListener(v -> tap.run());
        role(chip);
        return chip;
    }

    /** Chips next to each other that can be pushed sideways. */
    static HorizontalScrollView strip(Context c, LinearLayout inside) {
        HorizontalScrollView strip = new HorizontalScrollView(c);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setClipToPadding(false);
        strip.addView(inside, new FrameLayout.LayoutParams(WRAP, WRAP));
        return strip;
    }

    static void addChip(LinearLayout row, TextView chip) {
        Context c = row.getContext();
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP, dp(c, 40));
        if (row.getChildCount() > 0) params.setMarginStart(dp(c, 8));
        row.addView(chip, params);
    }

    /** Little squares, as everybody draws "nothing" behind a transparent picture. */
    static Drawable checked(Context c) {
        int one = dp(c, 8);
        android.graphics.Bitmap tile = android.graphics.Bitmap.createBitmap(2 * one, 2 * one, android.graphics.Bitmap.Config.ARGB_8888);
        tile.eraseColor(0xFFB4B4B4);
        android.graphics.Canvas canvas = new android.graphics.Canvas(tile);
        android.graphics.Paint dark = new android.graphics.Paint();
        dark.setColor(0xFF8E8E8E);
        canvas.drawRect(0, 0, one, one, dark);
        canvas.drawRect(one, one, 2 * one, 2 * one, dark);
        android.graphics.drawable.BitmapDrawable all = new android.graphics.drawable.BitmapDrawable(c.getResources(), tile);
        all.setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT);
        return all;
    }

    /** A line in a list or a menu: an icon, what it is, and maybe a few words about it. */
    static LinearLayout item(Context c, int icon, CharSequence title, CharSequence about, Runnable tap) {
        LinearLayout row = row(c);
        row.setMinimumHeight(dp(c, 54));
        row.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        if (icon != 0) {
            LinearLayout.LayoutParams params = square(c, 24);
            params.setMarginEnd(dp(c, 16));
            row.addView(icon(c, icon, R.color.quiet), params);
        }
        LinearLayout words = column(c);
        words.addView(body(c, title));
        if (about != null && about.length() > 0) words.addView(quiet(c, about));
        row.addView(words, rest());
        if (tap != null) {
            row.setBackground(tappable(c, 0, 0));
            row.setOnClickListener(v -> tap.run());
        }
        return row;
    }

    static Switch toggle(Context c, boolean on, Consumer<Boolean> then) {
        Switch view = new Switch(c);
        view.setChecked(on);
        view.setMinHeight(dp(c, 48));
        view.setOnCheckedChangeListener((v, now) -> {
            tick(v);
            then.accept(now);
        });
        return view;
    }

    static LinearLayout switchRow(Context c, CharSequence title, CharSequence about, boolean on, Consumer<Boolean> then) {
        LinearLayout row = item(c, 0, title, about, null);
        row.setPadding(0, dp(c, 4), 0, dp(c, 4));
        Switch toggle = toggle(c, on, then);
        toggle.setContentDescription(title);
        row.addView(toggle, after(c, 12));
        row.setOnClickListener(v -> toggle.toggle());
        return row;
    }

    /** Shows a switch that can't be used, with the reason next to it. */
    static void off(LinearLayout switchRow) {
        switchRow.setOnClickListener(null);
        switchRow.setClickable(false);
        View toggle = switchRow.getChildAt(switchRow.getChildCount() - 1);
        toggle.setEnabled(false);
        toggle.setAlpha(0.5f);
    }

    /** A soft click under the finger. */
    static void tick(View view) {
        view.performHapticFeedback(Build.VERSION.SDK_INT >= 34 ? HapticFeedbackConstants.SEGMENT_TICK : HapticFeedbackConstants.CLOCK_TICK);
    }

    // ---- Typing ----

    static EditText input(Context c, CharSequence hint, CharSequence text, int type) {
        EditText input = (type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 ? new LongInput(c) : new EditText(c);
        input.setHint(hint);
        input.setText(text);
        input.setTextSize(15.5f);
        input.setTextColor(c.getColor(R.color.ink));
        input.setHintTextColor(c.getColor(R.color.faint));
        input.setBackground(shape(c, R.color.raised, 14));
        input.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        input.setMinHeight(dp(c, 48));
        if (type != 0) input.setInputType(type);
        // Prompts are nobody else's business: not the keyboard's dictionary, not autofill, not Android's "content capture"
        input.setImeOptions(input.getImeOptions() | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return input;
    }

    static final int ADDRESS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
    static final int SECRET = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    static final int NAME = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    static final int LINES = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;

    /** Enter, on the keyboard on the screen or on a real one. */
    static void entered(EditText input, Runnable then) {
        input.setOnEditorActionListener((view, action, event) -> {
            boolean key = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN;
            if (action != EditorInfo.IME_ACTION_GO && !key) return false;
            then.run();
            return true;
        });
    }

    static void typed(EditText input, Consumer<String> then) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                then.accept(s.toString());
            }
        });
    }

    static void keyboard(View view, boolean show) {
        InputMethodManager manager = view.getContext().getSystemService(InputMethodManager.class);
        if (show) {
            view.requestFocus();
            view.postDelayed(() -> manager.showSoftInput(view, 0), 120);
        } else {
            manager.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    // ---- The rest ----

    /** The last thing that was said, for the tests. */
    static CharSequence said;

    static void say(Context c, int text) {
        said = c.getText(text);
        Toast.makeText(c, text, Toast.LENGTH_SHORT).show();
    }

    static void say(Context c, CharSequence text) {
        said = text;
        Toast.makeText(c, text, Toast.LENGTH_LONG).show();
    }

    static void copy(Context c, CharSequence text) {
        c.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("SwarmUI", text));
        // Newer Androids say it themselves
        if (Build.VERSION.SDK_INT < 33) say(c, R.string.copied);
    }

    /** For prompts: Android then doesn't show it in the little preview, and keyboards shouldn't keep it. */
    static void copySecret(Context c, CharSequence text) {
        android.content.ClipData data = android.content.ClipData.newPlainText("SwarmUI", text);
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        // android.content.ClipDescription.EXTRA_IS_SENSITIVE, which is new in Android 13. Older ones just don't know it
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
        data.getDescription().setExtras(extras);
        c.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(data);
        if (Build.VERSION.SDK_INT < 33) say(c, R.string.copied);
    }

    static void browse(Context c, String address) {
        try {
            c.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(address)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (android.content.ActivityNotFoundException e) {
            copy(c, address);
            say(c, c.getString(R.string.no_browser, address));
        }
    }
}
