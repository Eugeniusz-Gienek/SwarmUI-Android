package io.github.eugeniusz_gienek.swarmui;

import android.Manifest;
import android.os.Build;
import android.os.LocaleList;
import android.view.View;
import android.widget.LinearLayout;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Param;
import io.github.eugeniusz_gienek.swarmui.swarm.Words;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** What can be set about the app itself. Everything about pictures is among the fields. */
final class SettingsPage extends Page {
    /** Every language the app speaks, in the order in which they're offered. */
    static final List<String> LANGUAGES = Arrays.asList("", "en", "pl", "uk", "de", "es", "fr", "pt", "fi");
    private LinearLayout inside;

    SettingsPage(MainActivity activity) {
        super(activity);
    }

    @Override
    View make() {
        inside = Ui.column(activity);
        fill();
        return scrolling(top(text(R.string.settings), true), inside);
    }

    @Override
    public void news(int what) {
        // Some of it is only known while there's a connection
        if ((what & Swarm.STATE) != 0) fill();
    }

    private void fill() {
        inside.removeAllViews();
        Store store = swarm.store;
        inside.addView(Ui.quiet(activity, text(R.string.for_app)));
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.heading(activity, text(R.string.look)));
        String theme = store.text(Store.THEME, "");
        List<String> themes = Arrays.asList("", "light", "dark", "black");
        card.addView(pick(R.string.theme, themeName(theme), () -> Sheet.choose(activity, text(R.string.theme), themes, this::themeName, null, theme, now -> {
            store.set(Store.THEME, now);
            activity.recreate();
        })));
        card.addView(pick(R.string.language, languageName(activity, language(activity)), () -> chooseLanguage(activity)));
        if (MainActivity.fields(activity) != Words.NONE) {
            card.addView(Ui.switchRow(activity, text(R.string.translate_fields), text(R.string.translate_fields_words), !store.is(Store.ENGLISH_FIELDS, false), now -> {
                store.set(Store.ENGLISH_FIELDS, !now);
                activity.speak();
                swarm.tell(Swarm.FIELDS | Swarm.CHOICE);
            }));
        }
        int dreams = Dreams.all(activity).size();
        card.addView(pick(R.string.screensaver, dreams == 0 ? text(R.string.dream_none) : activity.getResources().getQuantityString(R.plurals.pictures, dreams, dreams), this::screensaver));
        inside.addView(card);

        card = Ui.card(activity);
        card.addView(Ui.heading(activity, text(R.string.generating_heading)));
        card.addView(Ui.switchRow(activity, text(R.string.auto_save), text(R.string.auto_save_words), store.is(Store.AUTO_SAVE, false), now -> {
            store.set(Store.AUTO_SAVE, now);
            if (now && !Saved.allowed(activity)) activity.ask(Manifest.permission.WRITE_EXTERNAL_STORAGE, granted -> {
                if (granted) return;
                store.set(Store.AUTO_SAVE, false);
                Ui.say(activity, R.string.save_not_allowed);
                fill();
            });
        }));
        card.addView(Ui.switchRow(activity, text(R.string.keep_on), text(R.string.keep_on_words), store.is(Store.KEEP_ON, false), now -> store.set(Store.KEEP_ON, now)));
        card.addView(Ui.switchRow(activity, text(R.string.notify), text(R.string.notify_words), store.is(Store.NOTIFY, true), now -> {
            store.set(Store.NOTIFY, now);
            if (now && Build.VERSION.SDK_INT >= 33) activity.ask(Manifest.permission.POST_NOTIFICATIONS, granted -> {
                if (!granted) new Sheet(activity).title(text(R.string.no_notifications)).words(text(R.string.no_notifications_words)).buttons(text(R.string.cancel), text(R.string.open_phone_settings), () ->
                        activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, activity.getPackageName()))).show();
            });
        }));
        card.addView(Ui.switchRow(activity, text(R.string.notify_picture), text(R.string.notify_picture_words), store.is(Store.NOTIFY_PICTURE, false), now -> store.set(Store.NOTIFY_PICTURE, now)));
        inside.addView(card, Ui.below(activity, 12));

        inside.addView(privacy(), Ui.below(activity, 12));
        if (swarm.server != null) inside.addView(server(), Ui.below(activity, 12));

        card = Ui.card(activity);
        card.addView(Ui.heading(activity, text(R.string.about)));
        card.addView(Ui.body(activity, "SwarmUI Android " + BuildConfig.VERSION_NAME), Ui.below(activity, 6));
        card.addView(Ui.quiet(activity, text(R.string.about_words)), Ui.below(activity, 4));
        card.addView(pick(R.string.source, "GitHub", () -> Ui.browse(activity, "https://github.com/Eugeniusz-Gienek/SwarmUI-Android")));
        card.addView(pick(R.string.report, "", () -> Ui.browse(activity, "https://github.com/Eugeniusz-Gienek/SwarmUI-Android/issues")));
        card.addView(pick(R.string.swarm_project, "", () -> Ui.browse(activity, "https://github.com/mcmonkeyprojects/SwarmUI")));
        card.addView(pick(R.string.license, "GPL-3.0", () -> Ui.browse(activity, "https://www.gnu.org/licenses/gpl-3.0.html")));
        inside.addView(card, Ui.below(activity, 12));
    }

    /** Prompts are ideas, and many don't want them to lie around anywhere. So all of this is off until somebody wants it. */
    private View privacy() {
        Store store = swarm.store;
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.heading(activity, text(R.string.privacy)));
        card.addView(Ui.quiet(activity, text(R.string.privacy_words)), Ui.below(activity, 4));
        card.addView(Ui.switchRow(activity, text(R.string.lock), text(R.string.lock_words), store.is(Store.LOCK, false), now -> {
            if (now && !Lock.possible(activity)) {
                new Sheet(activity).title(text(R.string.no_phone_lock)).words(text(R.string.no_phone_lock_words)).buttons(text(R.string.cancel), text(R.string.open_phone_settings), () ->
                        activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS))).show();
                fill();
                return;
            }
            activity.lock(now, this::fill);
        }));
        if (store.is(Store.LOCK, false)) {
            card.addView(pick(R.string.lock_after, lockAfter(String.valueOf(Lock.after(activity))), () -> Sheet.choose(activity, text(R.string.lock_after), Lock.CHOICES, this::lockAfter, null, String.valueOf(Lock.after(activity)), after -> {
                store.set(Lock.AFTER, after);
                fill();
            })));
            card.addView(Ui.quiet(activity, text(R.string.lock_after_words)), Ui.below(activity, 2));
        }
        card.addView(Ui.switchRow(activity, text(R.string.remember), text(R.string.remember_words), store.is(Store.REMEMBER, false), now -> {
            store.set(Store.REMEMBER, now);
            // Off means off: what was kept so far goes right away
            swarm.save();
            if (now && !store.is(Store.LOCK, false) && Lock.possible(activity)) Sheet.ask(activity, text(R.string.lock_too), text(R.string.lock_too_words), text(R.string.lock_yes), () -> activity.lock(true, this::fill));
        }));
        card.addView(Ui.switchRow(activity, text(R.string.history), text(R.string.history_words, History.MOST), store.is(Store.HISTORY, false), now -> {
            if (now) {
                HistoryPage.on(activity, this::fill);
                return;
            }
            HistoryPage.off(activity, this::fill);
            // Until that's answered it's still on
            if (store.is(Store.HISTORY, false)) fill();
        }));
        LinearLayout history = Ui.column(activity);
        card.addView(history);
        if (store.is(Store.HISTORY, false)) History.get(activity).read(all -> {
            history.removeAllViews();
            if (!all.isEmpty()) history.addView(pick(R.string.history_clean, activity.getResources().getQuantityString(R.plurals.prompts, all.size(), all.size()), () -> HistoryPage.clean(activity, this::fill)));
        });
        card.addView(Ui.switchRow(activity, text(R.string.keep_pictures), text(R.string.keep_pictures_words), store.is(Store.KEEP_PICTURES, false), now -> store.set(Store.KEEP_PICTURES, now)));
        card.addView(Ui.switchRow(activity, text(R.string.save_bare), text(R.string.save_bare_words), store.is(Store.SAVE_BARE, false), now -> store.set(Store.SAVE_BARE, now)));
        LinearLayout stored = Ui.column(activity);
        card.addView(stored);
        Work.run(() -> Pictures.get(activity).size(), size -> {
            stored.removeAllViews();
            if (size > 0) stored.addView(pick(R.string.clear_now, Ui.size(activity, size), () -> Work.run(() -> {
                Pictures.get(activity).clear();
                return true;
            }, o -> {
                Ui.say(activity, R.string.cleared);
                fill();
            }, e -> { })));
        }, e -> { });
        return card;
    }

    /** What's different from server to server. Everything else on this page is for all of them, and that has to be clear. */
    private View server() {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.heading(activity, text(R.string.for_server, swarm.server.title())));
        card.addView(Ui.quiet(activity, text(R.string.for_server_words)), Ui.below(activity, 4));
        Param silent = swarm.param("donotsave");
        if (silent != null) {
            LinearLayout saving = Ui.column(activity);
            card.addView(saving, Ui.wide());
            fillSaving(saving, silent, null);
            Api api = swarm.api;
            if (api != null && api.may("read_user_settings")) Work.run(api::saves, saves -> {
                if (api == swarm.api && saves != null) fillSaving(saving, silent, saves);
            }, e -> { });
        } else if (swarm.fields == null) {
            card.addView(Ui.quiet(activity, text(R.string.connecting)), Ui.below(activity, 8));
        }
        if (Open.is(swarm)) card.addView(Ui.switchRow(activity, text(R.string.open_sign), text(R.string.open_sign_words), Open.shown(swarm), now -> Open.show(swarm, now)));
        card.addView(pick(R.string.open_connection, swarm.server.base, () -> activity.open(new ConnectPage(activity, swarm.server, swarm.trouble))));
        return card;
    }

    /**
     * SwarmUI keeps a picture only if both want that: its own setting, and what comes with the picture. So this can switch it off, but not on.
     *
     * @param saves what the server does by itself, or null if that isn't known
     */
    private void fillSaving(LinearLayout to, Param silent, Boolean saves) {
        String name = swarm.server == null ? "SwarmUI" : swarm.server.title();
        boolean never = saves != null && !saves;
        LinearLayout row = Ui.switchRow(activity, text(R.string.not_on_server), never ? text(R.string.never_on_server_words, name) : saves == null ? text(R.string.maybe_on_server_words) : text(R.string.not_on_server_words, name),
                never || swarm.choice.get(silent).equals("true"), now -> {
                    swarm.choice.set(silent, String.valueOf(now));
                    swarm.changed();
                });
        // Nothing to switch, but it's worth knowing
        if (never) Ui.off(row);
        to.removeAllViews();
        to.addView(row);
    }

    private View pick(int name, String now, Runnable tap) {
        LinearLayout row = Ui.item(activity, 0, text(name), now, tap);
        row.setPadding(0, dp(6), 0, dp(6));
        row.addView(Ui.icon(activity, R.drawable.ic_next, R.color.quiet), Ui.square(activity, 24));
        return row;
    }

    private String lockAfter(String seconds) {
        return text(seconds.equals("0") ? R.string.lock_now : seconds.equals("60") ? R.string.lock_minute : R.string.lock_minutes);
    }

    private String themeName(String theme) {
        switch (theme) {
            case "light": return text(R.string.theme_light);
            case "dark": return text(R.string.theme_dark);
            case "black": return text(R.string.theme_black);
            default: return text(R.string.theme_phone);
        }
    }

    /** The one that's set for this app, or "" if it follows the phone. */
    private static String language(MainActivity activity) {
        String tag = Store.get(activity).text(Store.LANGUAGE, "");
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleList set = activity.getSystemService(android.app.LocaleManager.class).getApplicationLocales();
            tag = set.isEmpty() ? "" : set.get(0).getLanguage();
        }
        return tag;
    }

    private void screensaver() {
        boolean none = Dreams.all(activity).isEmpty();
        Sheet sheet = new Sheet(activity).title(text(R.string.screensaver)).words(text(none ? R.string.dream_none_words : R.string.dream_words));
        sheet.item(R.drawable.ic_settings, R.string.dream_settings, () -> Dreams.settings(activity));
        if (!none) sheet.item(R.drawable.ic_delete, R.string.dream_clear, () -> Work.run(() -> {
            Dreams.clear(activity);
            return true;
        }, o -> {
            Ui.say(activity, R.string.cleared);
            fill();
        }, e -> { }));
        sheet.show();
    }

    static void chooseLanguage(MainActivity activity) {
        Sheet.choose(activity, activity.getString(R.string.language), LANGUAGES, tag -> languageName(activity, tag), null, language(activity), activity::language);
    }

    private static String languageName(MainActivity activity, String tag) {
        if (tag.isEmpty()) return activity.getString(R.string.like_phone);
        Locale locale = Locale.forLanguageTag(tag);
        String name = locale.getDisplayLanguage(locale);
        return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }
}
