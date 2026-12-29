package io.github.eugeniusz_gienek.swarmui;

import android.Manifest;
import android.os.Build;
import android.os.LocaleList;
import android.view.View;
import android.widget.LinearLayout;

import io.github.eugeniusz_gienek.swarmui.swarm.Param;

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

    private void fill() {
        inside.removeAllViews();
        Store store = swarm.store;
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.heading(activity, text(R.string.look)));
        String theme = store.text(Store.THEME, "");
        List<String> themes = Arrays.asList("", "light", "dark", "black");
        card.addView(pick(R.string.theme, themeName(theme), () -> Sheet.choose(activity, text(R.string.theme), themes, this::themeName, null, theme, now -> {
            store.set(Store.THEME, now);
            activity.recreate();
        })));
        String language = language();
        card.addView(pick(R.string.language, languageName(language), () -> Sheet.choose(activity, text(R.string.language), LANGUAGES, this::languageName, null, language, now -> activity.language(now))));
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
            store.set(Store.LOCK, now);
            activity.hide();
        }));
        card.addView(Ui.switchRow(activity, text(R.string.remember), text(R.string.remember_words), store.is(Store.REMEMBER, false), now -> {
            store.set(Store.REMEMBER, now);
            // Off means off: what was kept so far goes right away
            swarm.save();
            if (now && !store.is(Store.LOCK, false) && Lock.possible(activity)) Sheet.ask(activity, text(R.string.lock_too), text(R.string.lock_too_words), text(R.string.lock_yes), () -> {
                store.set(Store.LOCK, true);
                activity.hide();
                fill();
            });
        }));
        card.addView(Ui.switchRow(activity, text(R.string.keep_pictures), text(R.string.keep_pictures_words), store.is(Store.KEEP_PICTURES, false), now -> store.set(Store.KEEP_PICTURES, now)));
        card.addView(Ui.switchRow(activity, text(R.string.save_bare), text(R.string.save_bare_words), store.is(Store.SAVE_BARE, false), now -> store.set(Store.SAVE_BARE, now)));
        Param silent = swarm.param("donotsave");
        if (silent != null) {
            card.addView(Ui.switchRow(activity, text(R.string.not_on_server), text(R.string.not_on_server_words), swarm.choice.get(silent).equals("true"), now -> {
                swarm.choice.set(silent, String.valueOf(now));
                swarm.changed();
            }));
        }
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

    private View pick(int name, String now, Runnable tap) {
        LinearLayout row = Ui.item(activity, 0, text(name), now, tap);
        row.setPadding(0, dp(6), 0, dp(6));
        row.addView(Ui.icon(activity, R.drawable.ic_next, R.color.quiet), Ui.square(activity, 24));
        return row;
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
    private String language() {
        String tag = swarm.store.text(Store.LANGUAGE, "");
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleList set = activity.getSystemService(android.app.LocaleManager.class).getApplicationLocales();
            tag = set.isEmpty() ? "" : set.get(0).getLanguage();
        }
        return tag;
    }

    private String languageName(String tag) {
        if (tag.isEmpty()) return text(R.string.like_phone);
        Locale locale = Locale.forLanguageTag(tag);
        String name = locale.getDisplayLanguage(locale);
        return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }
}
