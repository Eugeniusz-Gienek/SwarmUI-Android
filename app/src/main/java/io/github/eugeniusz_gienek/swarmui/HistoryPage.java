package io.github.eugeniusz_gienek.swarmui;

import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What was generated with before. A tap takes it over, and there's a way back. */
final class HistoryPage extends Page {
    private static final long DAY = 24 * 60 * 60_000L;
    /** With only a few there's nothing to search. */
    private static final int MANY = 6;

    private LinearLayout notes;
    private EditText search;
    private View clean;
    private ListView list;
    private Rows<History.One> rows;
    private final List<History.One> all = new ArrayList<>(), found = new ArrayList<>();
    private String wanted = "";

    HistoryPage(MainActivity activity) {
        super(activity);
    }

    @Override
    View make() {
        LinearLayout page = new Middle(activity, 760);
        clean = Ui.iconButton(activity, R.drawable.ic_delete, R.string.history_clean, () -> clean(activity, this::read));
        page.addView(top(text(R.string.history), true, clean));
        search = Ui.input(activity, text(R.string.search), "", Ui.NAME);
        Ui.typed(search, text -> {
            wanted = text.trim().toLowerCase(Locale.ROOT);
            filter();
        });
        LinearLayout box = Ui.column(activity);
        box.setPadding(dp(16), 0, dp(16), dp(8));
        box.addView(search, Ui.wide());
        page.addView(box);
        notes = Ui.column(activity);
        notes.setPadding(dp(16), dp(4), dp(16), 0);
        page.addView(notes);
        list = new ListView(activity);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setClipToPadding(false);
        list.setPadding(dp(12), 0, dp(12), dp(16));
        rows = new Rows<>(found, this::row);
        list.setAdapter(rows);
        page.addView(list, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        filter();
        read();
        return page;
    }

    @Override
    void shown() {
        read();
    }

    private void read() {
        History.get(activity).read(now -> {
            all.clear();
            all.addAll(now);
            filter();
        });
    }

    private void filter() {
        found.clear();
        for (History.One one : all) if ((one.prompt + "\n" + one.negative).toLowerCase(Locale.ROOT).contains(wanted)) found.add(one);
        rows.notifyDataSetChanged();
        Ui.show(search, all.size() > MANY || !wanted.isEmpty());
        Ui.show(clean, !all.isEmpty());
        notes.removeAllViews();
        if (!swarm.store.is(Store.HISTORY, false)) {
            notes.addView(Ui.body(activity, text(R.string.history_off)));
            notes.addView(Ui.button(activity, text(R.string.history_on), true, () -> on(activity, this::filter)), Ui.below(activity, 14));
        } else if (all.isEmpty()) {
            notes.addView(Ui.body(activity, text(R.string.history_empty)));
        } else if (found.isEmpty()) {
            notes.addView(Ui.quiet(activity, text(R.string.nothing_found)));
        }
    }

    private View row(History.One one, View old) {
        LinearLayout row = Ui.row(activity);
        row.setBackground(Ui.tappable(activity, R.color.card, 16));
        row.setPadding(dp(14), dp(10), dp(2), dp(10));
        LinearLayout words = Ui.column(activity);
        if (!one.prompt.isEmpty()) words.addView(cut(Ui.body(activity, one.prompt), 3));
        if (!one.negative.isEmpty()) words.addView(cut(Ui.quiet(activity, text(R.string.negative_short) + ": " + one.negative), 2), Ui.below(activity, one.prompt.isEmpty() ? 0 : 4));
        words.addView(Ui.text(activity, Ui.when(activity, one.time), 12.5f, R.color.faint), Ui.below(activity, 4));
        row.addView(words, Ui.rest());
        row.addView(Ui.iconButton(activity, R.drawable.ic_more, R.string.more_actions, () -> more(one)));
        row.setOnClickListener(v -> use(one.prompt, one.negative));
        Ui.role(row);
        // A list has no gaps of its own
        LinearLayout box = Ui.column(activity);
        box.setPadding(0, dp(4), 0, dp(4));
        box.addView(row, Ui.wide());
        return box;
    }

    private static TextView cut(TextView view, int lines) {
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /** Null leaves what's there. */
    private void use(String prompt, String negative) {
        Ui.keyboard(search, false);
        activity.go(MainActivity.CREATE);
        activity.create().ideas(prompt, negative);
    }

    private void more(History.One one) {
        Sheet sheet = new Sheet(activity).title(Ui.when(activity, one.time));
        boolean both = !one.prompt.isEmpty() && !one.negative.isEmpty();
        LinearLayout words = Ui.column(activity);
        for (String text : new String[]{one.prompt, one.negative}) {
            if (text.isEmpty()) continue;
            words.addView(Ui.quiet(activity, text(text.equals(one.prompt) ? R.string.prompt : R.string.negative_prompt)), Ui.below(activity, words.getChildCount() == 0 ? 0 : 10));
            TextView view = Ui.body(activity, text);
            Ui.selectable(view);
            words.addView(view, Ui.wide());
        }
        sheet.view(words);
        sheet.item(R.drawable.ic_reuse, both ? R.string.history_both : R.string.history_use, () -> use(one.prompt, one.negative));
        if (both) {
            sheet.item(R.drawable.ic_reuse, R.string.history_prompt, () -> use(one.prompt, null));
            sheet.item(R.drawable.ic_reuse, R.string.history_negative, () -> use(null, one.negative));
        }
        sheet.item(R.drawable.ic_copy, R.string.copy_all, () -> Ui.copy(activity, both ? one.prompt + "\n\n" + text(R.string.negative_prompt) + ": " + one.negative : one.prompt + one.negative));
        sheet.item(R.drawable.ic_delete, R.string.delete, () -> History.get(activity).remove(other -> other.same(one.prompt, one.negative), this::read));
        sheet.show();
    }

    // ---- For the settings, too ----

    /** On, and since it's about ideas, the lock is worth a question. */
    static void on(MainActivity activity, Runnable then) {
        Store store = Store.get(activity);
        store.set(Store.HISTORY, true);
        then.run();
        if (!store.is(Store.LOCK, false) && Lock.possible(activity)) {
            Sheet.ask(activity, activity.getText(R.string.lock_too), activity.getText(R.string.lock_too_words), activity.getText(R.string.lock_yes), () -> activity.lock(true, then));
        }
    }

    /** Off means off, so nothing of it stays. But nobody loses it by a wrong tap. */
    static void off(MainActivity activity, Runnable then) {
        Runnable off = () -> {
            Store.get(activity).set(Store.HISTORY, false);
            History.get(activity).remove(one -> true, then);
        };
        History.get(activity).read(all -> {
            if (all.isEmpty()) off.run();
            else Sheet.ask(activity, activity.getText(R.string.history_off_ask), activity.getResources().getQuantityString(R.plurals.prompts, all.size(), all.size()), activity.getText(R.string.delete), off);
        });
    }

    /** Everything, or only what's old. */
    static void clean(MainActivity activity, Runnable then) {
        History.get(activity).read(all -> {
            long now = System.currentTimeMillis();
            Sheet sheet = new Sheet(activity).title(activity.getText(R.string.history_clean));
            int[] names = {R.string.history_month, R.string.history_week, R.string.history_all};
            long[] ages = {30 * DAY, 7 * DAY, 0};
            for (int i = 0; i < names.length; i++) {
                long before = ages[i] == 0 ? Long.MAX_VALUE : now - ages[i];
                int count = 0;
                for (History.One one : all) if (one.time < before) count++;
                if (count == 0) continue;
                sheet.item(R.drawable.ic_delete, activity.getText(names[i]), activity.getResources().getQuantityString(R.plurals.prompts, count, count), () -> History.get(activity).remove(one -> one.time < before, () -> {
                    Ui.say(activity, R.string.cleared);
                    then.run();
                }));
            }
            sheet.show();
        });
    }
}
