package io.github.eugeniusz_gienek.swarmui;

import android.net.Uri;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.net.Http;
import io.github.eugeniusz_gienek.swarmui.net.Names;
import io.github.eugeniusz_gienek.swarmui.net.Site;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.net.Trust;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.cert.X509Certificate;
import java.util.List;

/** Asks where SwarmUI is, and helps until it's found: passwords, one's own root CA, certificates with other names. */
final class ConnectPage extends Page {
    private final boolean fresh;
    private final Server draft;
    private Trouble trouble;
    /** What was in the address field when the trouble came up. */
    private String tried = "";
    /** An address without encryption that's fine for somebody, but there was no talk of a password yet. */
    private String quiet = "";
    private boolean more;
    private Http.Call call;
    private int turn;

    private EditText address;
    private LinearLayout help, details;
    private TextView connect;
    private View connectRow;
    private View waiting;

    /** server is null for a new one. trouble is what has just happened with it, or null. */
    ConnectPage(MainActivity activity, Server server, Trouble trouble) {
        super(activity);
        fresh = server == null;
        draft = fresh ? Store.fresh() : server.copy();
        this.trouble = trouble;
        more = !fresh;
    }

    @Override
    View make() {
        LinearLayout page = Ui.column(activity);
        boolean first = swarm.store.servers().isEmpty();
        if (first) {
            android.widget.ImageView logo = new android.widget.ImageView(activity);
            logo.setImageResource(R.mipmap.ic_launcher);
            LinearLayout.LayoutParams params = Ui.square(activity, 84);
            params.topMargin = dp(28);
            page.addView(logo, params);
            page.addView(Ui.bold(activity, text(R.string.welcome), 26), Ui.below(activity, 14));
        }
        if (!fresh) {
            // Kept while it's typed. Everything else here has to be tried out first
            page.addView(Ui.quiet(activity, text(R.string.name_heading)));
            EditText name = field(R.string.name_hint, draft.name, Ui.NAME, text -> {
                draft.name = text.trim();
                swarm.rename(draft.id, text);
            });
            name.setBackground(Ui.shape(activity, R.color.card, 14));
            page.addView(name, Ui.below(activity, 6));
        }
        page.addView(Ui.text(activity, text(R.string.where), 15, R.color.quiet), Ui.below(activity, first ? 6 : fresh ? 0 : 16));
        address = Ui.input(activity, "https://swarm.home", draft.base, Ui.ADDRESS);
        address.setContentDescription(text(R.string.address));
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        Ui.entered(address, this::go);
        Ui.typed(address, text -> {
            if (connectRow != null) Ui.show(connectRow, true);
        });
        page.addView(address, Ui.below(activity, 12));
        help = Ui.column(activity);
        page.addView(help, Ui.wide());
        details = Ui.column(activity);
        page.addView(details, Ui.wide());
        LinearLayout row = Ui.row(activity);
        connectRow = row;
        connect = Ui.button(activity, text(R.string.connect), true, () -> {
            if (call != null) stop();
            else go();
        });
        row.addView(connect, Ui.rest());
        ProgressBar bar = new ProgressBar(activity);
        bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.accent)));
        waiting = bar;
        LinearLayout.LayoutParams params = Ui.square(activity, 32);
        params.setMarginStart(dp(14));
        row.addView(bar, params);
        Ui.show(bar, false);
        page.addView(row, Ui.below(activity, 18));
        if (!fresh) {
            page.addView(Ui.button(activity, text(R.string.forget_server), false, () -> Sheet.ask(activity, text(R.string.forget_server_ask, draft.title()), text(R.string.forget_server_words), text(R.string.forget), () -> {
                swarm.forget(draft);
                activity.close(this);
                if (swarm.store.servers().isEmpty()) activity.open(new ConnectPage(activity, null, null));
            })), Ui.below(activity, 12));
        }
        fill();
        // Whoever can't read this page has no way to the settings yet
        View[] language = first ? new View[]{Ui.iconButton(activity, R.drawable.ic_language, R.string.language, () -> SettingsPage.chooseLanguage(activity))} : new View[0];
        return scrolling(top(first ? "" : text(fresh ? R.string.new_server : R.string.connection), !first, language), page);
    }

    @Override
    void shown() {
        if (fresh && address.length() == 0) Ui.keyboard(address, true);
    }

    @Override
    void hidden() {
        stop();
    }

    @Override
    boolean back() {
        // Without a server there's nothing else to see
        if (!swarm.store.servers().isEmpty()) return false;
        activity.finish();
        return true;
    }

    private void fill() {
        fillHelp();
        fillDetails();
    }

    // ---- What it takes to get in ----

    private void fillDetails() {
        details.removeAllViews();
        if (!more) {
            TextView open = Ui.text(activity, text(R.string.more_connection), 15, R.color.accent_ink);
            open.setMinHeight(dp(48));
            open.setGravity(android.view.Gravity.CENTER_VERTICAL);
            open.setBackground(Ui.tappable(activity, 0, 12));
            open.setOnClickListener(v -> {
                more = true;
                fillDetails();
            });
            Ui.role(open);
            details.addView(open, Ui.below(activity, 8));
            return;
        }
        LinearLayout card = Ui.card(activity);
        details.addView(card, Ui.below(activity, 16));
        card.addView(Ui.heading(activity, text(R.string.proxy_lock)));
        LinearLayout chips = Ui.row(activity);
        String[] locks = {Server.OPEN, Server.BASIC, Server.KEY};
        int[] names = {R.string.lock_open, R.string.lock_basic, R.string.lock_key};
        for (int i = 0; i < 3; i++) {
            String lock = locks[i];
            Ui.addChip(chips, Ui.chip(activity, text(names[i]), draft.lock.equals(lock), () -> {
                draft.lock = lock;
                fillDetails();
            }));
        }
        card.addView(Ui.strip(activity, chips), Ui.below(activity, 8));
        if (draft.lock.equals(Server.BASIC)) {
            card.addView(field(R.string.user, draft.user, Ui.NAME, text -> draft.user = text), Ui.below(activity, 10));
            card.addView(field(R.string.password, draft.password, Ui.SECRET, text -> draft.password = text), Ui.below(activity, 10));
        } else if (draft.lock.equals(Server.KEY)) {
            card.addView(field(R.string.key_hint, draft.key, Ui.SECRET, text -> draft.key = text), Ui.below(activity, 10));
        }

        card = Ui.card(activity);
        details.addView(card, Ui.below(activity, 12));
        card.addView(Ui.heading(activity, text(R.string.certificates)));
        card.addView(Ui.quiet(activity, text(R.string.certificates_words)), Ui.below(activity, 4));
        for (X509Certificate one : draft.roots) card.addView(certificate(one, false));
        for (X509Certificate one : draft.exact) card.addView(certificate(one, true));
        card.addView(Ui.withIcon(Ui.button(activity, text(R.string.add_ca), false, this::pickCa), R.drawable.ic_add, R.color.ink), Ui.below(activity, 10));

        if (!fresh && draft.token.isEmpty()) return;
        card = Ui.card(activity);
        details.addView(card, Ui.below(activity, 12));
        if (fresh) {
            card.addView(Ui.heading(activity, text(R.string.name_heading)));
            card.addView(field(R.string.name_hint, draft.name, Ui.NAME, text -> draft.name = text.trim()), Ui.below(activity, 8));
        }
        if (!draft.token.isEmpty()) {
            card.addView(Ui.item(activity, R.drawable.ic_lock, draft.account.isEmpty() ? text(R.string.logged_in) : text(R.string.logged_in_as, draft.account), text(R.string.tap_to_log_out), () -> {
                draft.token = "";
                draft.account = "";
                fillDetails();
            }), Ui.below(activity, 8));
        }
    }

    private EditText field(int hint, String text, int type, java.util.function.Consumer<String> then) {
        EditText input = Ui.input(activity, text(hint), text, type);
        input.setContentDescription(text(hint));
        Ui.typed(input, then);
        return input;
    }

    private View certificate(X509Certificate one, boolean exact) {
        String name = Trust.shortName(one.getSubjectX500Principal());
        String about = text(exact ? R.string.only_this_certificate : R.string.root_ca) + " · " + text(R.string.valid_until, Ui.when(activity, one.getNotAfter().getTime()));
        LinearLayout row = Ui.item(activity, R.drawable.ic_lock, name, about, () -> new Sheet(activity).title(name).view(facts(one)).item(R.drawable.ic_delete, R.string.remove, () -> {
            draft.roots.remove(one);
            draft.exact.remove(one);
            draft.trustChanged();
            fillDetails();
        }).show());
        row.setPadding(0, dp(8), 0, dp(8));
        return row;
    }

    private LinearLayout facts(X509Certificate one) {
        LinearLayout facts = Ui.column(activity);
        fact(facts, R.string.cert_for, String.join(", ", Names.of(one)));
        fact(facts, R.string.cert_by, Trust.shortName(one.getIssuerX500Principal()));
        fact(facts, R.string.cert_until, Ui.when(activity, one.getNotAfter().getTime()));
        fact(facts, R.string.cert_print, Trust.fingerprint(one));
        return facts;
    }

    private void fact(LinearLayout to, int name, String value) {
        if (value.isEmpty()) return;
        to.addView(Ui.quiet(activity, text(name)), Ui.below(activity, 8));
        TextView view = name == R.string.cert_print ? Ui.mono(Ui.text(activity, value, 12.5f, R.color.ink)) : Ui.body(activity, value);
        Ui.selectable(view);
        to.addView(view);
    }

    private void pickCa() {
        // Files with certificates have no type that all apps agree on
        activity.pick("*/*", this::readCa);
    }

    private void readCa(Uri uri) {
        Work.run(() -> {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("Nothing there");
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0 && all.size() < 1 << 20; ) all.write(buffer, 0, n);
            }
            return Trust.read(all.toByteArray());
        }, this::addCa, e -> Ui.say(activity, R.string.cant_read_file));
    }

    void addCa(List<X509Certificate> found) {
        if (found.isEmpty()) {
            new Sheet(activity).title(text(R.string.no_certificate)).words(text(R.string.no_certificate_words)).buttons(text(R.string.cancel), text(R.string.another_file), this::pickCa).show();
            return;
        }
        for (X509Certificate one : found) if (!draft.roots.contains(one)) draft.roots.add(one);
        draft.trustChanged();
        Ui.say(activity, text(R.string.ca_added, Trust.shortName(found.get(0).getSubjectX500Principal())));
        // That was most likely what was missing
        boolean waitedFor = trouble != null && (trouble.kind == Trouble.Kind.UNKNOWN_CA || trouble.kind == Trouble.Kind.EXPIRED);
        fill();
        if (waitedFor) go();
    }

    // ---- What's wrong, and what helps ----

    private void fillHelp() {
        help.removeAllViews();
        if (trouble == null) return;
        LinearLayout card = TroubleWords.card(activity, trouble);
        X509Certificate shown = trouble.chain.isEmpty() ? null : trouble.chain.get(0);
        switch (trouble.kind) {
            case PASSWORD:
            case WRONG_PASSWORD:
                openly(card);
                if (trouble.basic || draft.lock.equals(Server.BASIC)) {
                    draft.lock = Server.BASIC;
                    EditText user = field(R.string.user, draft.user, Ui.NAME, text -> draft.user = text);
                    EditText password = field(R.string.password, draft.password, Ui.SECRET, text -> draft.password = text);
                    onGo(password);
                    card.addView(user, Ui.below(activity, 12));
                    card.addView(password, Ui.below(activity, 10));
                } else {
                    draft.lock = Server.KEY;
                    EditText key = field(R.string.key_hint, draft.key, Ui.SECRET, text -> draft.key = text);
                    onGo(key);
                    card.addView(key, Ui.below(activity, 12));
                }
                TroubleWords.add(card, Ui.button(activity, text(trouble.open != null ? R.string.open_send : R.string.get_in), true, this::goThere));
                break;
            case LOGIN:
                openly(card);
                EditText account = field(R.string.account, draft.account, Ui.NAME, text -> draft.account = text.trim());
                EditText secret = field(R.string.password, "", Ui.SECRET, text -> { });
                card.addView(account, Ui.below(activity, 12));
                card.addView(secret, Ui.below(activity, 10));
                TroubleWords.add(card, Ui.button(activity, text(trouble.open != null ? R.string.open_send : R.string.log_in), true, () -> login(secret.getText().toString())));
                TroubleWords.add(card, Ui.button(activity, text(R.string.use_token), false, () -> Sheet.type(activity, text(R.string.use_token), text(R.string.token_hint), "", Ui.SECRET, text(R.string.log_in), token -> {
                    draft.token = token;
                    goThere();
                })));
                break;
            case UNKNOWN_CA:
            case EXPIRED:
                if (shown != null) card.addView(facts(shown), Ui.below(activity, 4));
                if (trouble.kind == Trouble.Kind.UNKNOWN_CA) {
                    X509Certificate last = trouble.chain.isEmpty() ? null : trouble.chain.get(trouble.chain.size() - 1);
                    if (last != null && last != shown && Trust.selfSigned(last)) {
                        TroubleWords.add(card, Ui.button(activity, text(R.string.trust_root, Trust.shortName(last.getSubjectX500Principal())), true, () -> {
                            draft.roots.add(last);
                            draft.trustChanged();
                            go();
                        }));
                    }
                    TroubleWords.add(card, Ui.button(activity, text(R.string.choose_ca), true, this::pickCa));
                }
                exactly(card, shown);
                break;
            case WRONG_NAME:
                if (shown != null) {
                    int offered = 0;
                    for (String name : Names.of(shown)) {
                        if (name.contains("*") || offered++ >= 4) continue;
                        TroubleWords.add(card, Ui.button(activity, text(R.string.use_name, name), true, () -> useHost(name)));
                    }
                    if (Names.of(shown).isEmpty()) card.addView(Ui.body(activity, text(R.string.no_names)), Ui.below(activity, 8));
                    card.addView(facts(shown), Ui.below(activity, 4));
                }
                exactly(card, shown);
                break;
            case WANTS_TLS:
                TroubleWords.add(card, Ui.button(activity, text(R.string.use_https), true, () -> useScheme("https://")));
                break;
            case PLAIN:
                TroubleWords.add(card, Ui.button(activity, text(R.string.use_http), true, () -> useScheme("http://")));
                break;
            default:
                if (trouble.passing()) TroubleWords.add(card, Ui.button(activity, text(R.string.try_again), true, this::go));
        }
        if (trouble.open != null && trouble.kind != Trouble.Kind.PASSWORD && trouble.kind != Trouble.Kind.LOGIN) {
            if (trouble.kind != Trouble.Kind.DOWNGRADE) card.addView(Ui.body(activity, text(R.string.open_other, trouble.open)), Ui.below(activity, 14));
            TroubleWords.add(card, Ui.button(activity, text(R.string.open_use), false, this::goThere));
        }
        help.addView(card, Ui.below(activity, 16));
    }

    /** Says what it means to type a password now, if there's no encryption and nobody has asked for that. */
    private void openly(LinearLayout card) {
        if (trouble.open == null) return;
        TextView words = Ui.withIcon(Ui.body(activity, text(R.string.open_secret, trouble.open)), R.drawable.ic_warn, R.color.warn);
        words.setPadding(dp(14), dp(12), dp(14), dp(12));
        words.setBackground(Ui.shape(activity, R.color.raised, 14));
        card.addView(words, Ui.below(activity, 12));
    }

    /** Goes on where the trouble came up. If that's an address without encryption, it's written down now, so it's clear what is meant. */
    private void goThere() {
        agreed();
        go();
    }

    private void agreed() {
        if (trouble != null && trouble.open != null && address.getText().toString().equals(tried)) {
            // Only where the server has asked for a password was that the question
            quiet = trouble.kind == Trouble.Kind.PASSWORD || trouble.kind == Trouble.Kind.LOGIN ? "" : trouble.open;
            address.setText(trouble.open);
        }
    }

    private void onGo(EditText input) {
        input.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        Ui.entered(input, this::goThere);
    }

    private void exactly(LinearLayout card, X509Certificate shown) {
        if (shown == null) return;
        TroubleWords.add(card, Ui.button(activity, text(R.string.trust_exactly), false, () -> Sheet.ask(activity, text(R.string.trust_exactly), text(R.string.trust_exactly_words), text(R.string.trust_it), () -> {
            draft.exact.add(shown);
            draft.trustChanged();
            go();
        })));
    }

    private void useHost(String name) {
        try {
            Site old = new Site(Site.read(address.getText().toString()).bases.get(0), null, null, null);
            String host = name.indexOf(':') >= 0 ? "[" + name + "]" : name;
            address.setText((old.secure() ? "https://" : "http://") + host + (old.port() == (old.secure() ? 443 : 80) ? "" : ":" + old.port()) + old.folder());
            go();
        } catch (Trouble e) {
            wrong(e);
        }
    }

    private void useScheme(String scheme) {
        address.setText(scheme + address.getText().toString().trim().replaceAll("^\\w+://", ""));
        go();
    }

    // ---- Connecting ----

    private void login(String password) {
        agreed();
        busy(true);
        int mine = ++turn;
        Site site = draft.site().as(null);
        String account = draft.account;
        Work.run(() -> Api.login(site, account, password), token -> {
            if (mine != turn) return;
            draft.token = token;
            go();
        }, e -> {
            if (mine != turn) return;
            Trouble shown = e;
            boolean often = "ratelimit".equals(e.id);
            if (often || "invalid_login".equals(e.id) || e.kind == Trouble.Kind.LOGIN) {
                shown = new Trouble(Trouble.Kind.LOGIN, "");
                shown.id = often ? e.id : "invalid_login";
            }
            wrong(shown);
        });
    }

    private void go() {
        Ui.keyboard(address, false);
        Site.Typed typed;
        try {
            typed = Site.read(address.getText().toString());
        } catch (Trouble e) {
            wrong(e);
            return;
        }
        if (typed.user != null) {
            draft.lock = Server.BASIC;
            draft.user = typed.user;
            draft.password = typed.password;
        }
        busy(true);
        int mine = ++turn;
        Http.Call now = new Http.Call();
        call = now;
        // The address isn't known for sure yet, so the first guess stands in
        draft.base = typed.bases.get(0);
        Site site = draft.site();
        boolean unsaid = typed.bases.size() > 1 || address.getText().toString().equals(quiet);
        Work.run(() -> {
            Api api = Api.connect(typed.bases, site, unsaid, now);
            JSONObject list = api.call("ListT2IParams"), me = api.call("GetMyUserData"), status = api.call("GetCurrentStatus");
            return new Object[]{api, new Fields(list), me, status};
        }, all -> {
            if (mine != turn) return;
            busy(false);
            Api api = (Api) all[0];
            draft.base = api.site.base;
            boolean open = unsaid && !api.site.secure();
            if (open) {
                // It let the app in without any of this, and from now on it would be sent along without encryption
                draft.lock = Server.OPEN;
                draft.token = "";
            }
            swarm.store.keep(draft);
            swarm.welcome(draft, api, (Fields) all[1], (JSONObject) all[2], (JSONObject) all[3]);
            trouble = null;
            activity.go(MainActivity.CREATE);
            if (open) Ui.say(activity, text(R.string.open_connected, draft.base));
        }, e -> {
            if (mine == turn) wrong(e);
        });
    }

    private void stop() {
        turn++;
        if (call != null) {
            Http.Call now = call;
            // Closing a connection can take a moment, and it may not do that on the main thread
            Work.quietly(now::cancel);
        }
        if (waiting != null) busy(false);
    }

    private void busy(boolean now) {
        if (!now) call = null;
        Ui.show(waiting, now);
        if (now) Ui.show(connectRow, true);
        connect.setText(now && call != null ? R.string.cancel : now ? R.string.connecting : R.string.connect);
        if (now) connect.post(() -> connect.setText(call != null ? R.string.cancel : R.string.connecting));
    }

    private void wrong(Trouble e) {
        busy(false);
        if (e.kind == Trouble.Kind.CANCELLED) return;
        trouble = e;
        tried = address.getText().toString();
        // Logging in has to go to the address that asked for it
        if (e.base != null) draft.base = e.base;
        // What was found out about the address stays, what was typed isn't thrown away
        fill();
        // The button that goes on is next to the password then, and one of them is enough
        Ui.show(connectRow, e.kind != Trouble.Kind.PASSWORD && e.kind != Trouble.Kind.WRONG_PASSWORD && e.kind != Trouble.Kind.LOGIN);
        help.requestFocus();
        help.post(() -> help.requestRectangleOnScreen(new android.graphics.Rect(0, 0, help.getWidth(), Math.min(help.getHeight(), dp(420))), false));
        help.announceForAccessibility(TroubleWords.title(activity, e));
    }
}
