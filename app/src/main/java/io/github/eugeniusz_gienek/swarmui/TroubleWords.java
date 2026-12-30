package io.github.eugeniusz_gienek.swarmui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;

/** Says what's wrong, why, and above all what to do about it. */
final class TroubleWords {
    /** What nginx needs so that websockets get through. */
    static final String NGINX_SOCKET = "proxy_http_version 1.1;\nproxy_set_header Upgrade $http_upgrade;\nproxy_set_header Connection \"upgrade\";\nproxy_set_header Host $host;\nproxy_read_timeout 3600s;\n";
    static final String NGINX_SIZE = "client_max_body_size 500m;\n";
    static final String NGINX_TIME = "proxy_read_timeout 3600s;\n";

    private TroubleWords() {
    }

    static String title(Context c, Trouble trouble) {
        switch (trouble.kind) {
            case ADDRESS: return c.getString(R.string.t_address);
            case NO_HOST: return c.getString(R.string.t_no_host);
            case REFUSED: return c.getString(R.string.t_refused);
            case TIMEOUT: return c.getString(R.string.t_timeout);
            case UNREACHABLE: return c.getString(R.string.t_unreachable);
            case UNKNOWN_CA: return c.getString(R.string.t_unknown_ca);
            case WRONG_NAME: return c.getString(R.string.t_wrong_name);
            case EXPIRED: return c.getString(R.string.t_expired);
            case TLS: return c.getString(R.string.t_tls);
            case PLAIN: return c.getString(R.string.t_plain);
            case WANTS_TLS: return c.getString(R.string.t_wants_tls);
            case DOWNGRADE: return c.getString(R.string.t_downgrade);
            case PASSWORD: return c.getString(trouble.basic ? R.string.t_password : R.string.t_key);
            case WRONG_PASSWORD: return c.getString(R.string.t_wrong_password);
            case LOGIN: return c.getString("ratelimit".equals(trouble.id) ? R.string.t_too_often : "invalid_login".equals(trouble.id) ? R.string.t_wrong_login : R.string.t_login);
            case FORBIDDEN: return c.getString(R.string.t_forbidden);
            case NOT_SWARM: return c.getString(R.string.t_not_swarm);
            case GATEWAY: return c.getString(R.string.t_gateway);
            case GATEWAY_TIMEOUT: return c.getString(R.string.t_gateway_timeout);
            case NO_SOCKET: return c.getString(R.string.t_no_socket);
            case TOO_BIG: return c.getString(R.string.t_too_big);
            case NOT_FOUND: return c.getString(R.string.t_not_found);
            case SWARM: return c.getString(R.string.t_swarm);
            case CANCELLED: return c.getString(R.string.t_cancelled);
            default: return c.getString(R.string.t_broken);
        }
    }

    static String advice(Context c, Trouble trouble) {
        switch (trouble.kind) {
            case ADDRESS: return c.getString(R.string.a_address);
            case NO_HOST: return c.getString(R.string.a_no_host);
            case REFUSED: return c.getString(R.string.a_refused);
            case TIMEOUT: return c.getString(R.string.a_timeout);
            case UNREACHABLE: return c.getString(R.string.a_unreachable);
            case UNKNOWN_CA: return c.getString(R.string.a_unknown_ca);
            case WRONG_NAME: return c.getString(R.string.a_wrong_name);
            case EXPIRED: return c.getString(R.string.a_expired);
            case TLS: return c.getString(R.string.a_tls);
            case PLAIN: return c.getString(R.string.a_plain);
            case WANTS_TLS: return c.getString(R.string.a_wants_tls);
            case DOWNGRADE: return c.getString(R.string.a_downgrade);
            case PASSWORD: return c.getString(trouble.basic ? R.string.a_password : R.string.a_key);
            case WRONG_PASSWORD: return c.getString(R.string.a_wrong_password);
            case LOGIN: return c.getString("ratelimit".equals(trouble.id) ? R.string.a_too_often : R.string.a_login);
            case FORBIDDEN: return c.getString(R.string.a_forbidden);
            case NOT_SWARM: return c.getString(R.string.a_not_swarm);
            case GATEWAY: return c.getString(R.string.a_gateway);
            case GATEWAY_TIMEOUT: return c.getString(R.string.a_gateway_timeout);
            case NO_SOCKET: return c.getString(R.string.a_no_socket);
            case TOO_BIG: return c.getString(R.string.a_too_big);
            case NOT_FOUND: return c.getString(R.string.a_not_found);
            case SWARM: return trouble.getMessage();
            case CANCELLED: return "";
            default: return c.getString(R.string.a_broken);
        }
    }

    /** What the other side said in its own words, if that's worth anything. */
    static String details(Trouble trouble) {
        switch (trouble.kind) {
            case TLS:
            case BROKEN:
            case NOT_SWARM:
            case DOWNGRADE:
            case FORBIDDEN:
            case GATEWAY:
                return trouble.getMessage();
            default:
                return null;
        }
    }

    /** A box with all that and the buttons that help. Whoever shows it can add more of them. */
    static LinearLayout card(MainActivity activity, Trouble trouble) {
        LinearLayout card = Ui.card(activity);
        card.setBackground(Ui.shape(activity, R.color.bad_soft, 18));
        card.addView(Ui.withIcon(Ui.bold(activity, title(activity, trouble), 16.5f), R.drawable.ic_warn, R.color.bad));
        String advice = advice(activity, trouble);
        if (!advice.isEmpty()) {
            android.widget.TextView words = Ui.body(activity, advice.length() > 1500 ? advice.substring(0, 1500) + "…" : advice);
            Ui.selectable(words);
            card.addView(words, Ui.below(activity, 6));
        }
        String details = details(trouble);
        if (details != null && !details.isEmpty()) card.addView(Ui.mono(Ui.quiet(activity, details)), Ui.below(activity, 6));
        switch (trouble.kind) {
            case NO_SOCKET: lines(card, NGINX_SOCKET); break;
            case TOO_BIG: lines(card, NGINX_SIZE); break;
            case GATEWAY_TIMEOUT: lines(card, NGINX_TIME); break;
            default:
        }
        return card;
    }

    private static void lines(LinearLayout card, String lines) {
        Context c = card.getContext();
        android.widget.TextView code = Ui.mono(Ui.text(c, lines.trim(), 12, R.color.ink));
        code.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        code.setBackground(Ui.shape(c, R.color.card, 12));
        code.setHorizontallyScrolling(false);
        card.addView(code, Ui.below(c, 10));
        add(card, Ui.button(c, c.getString(R.string.copy_lines), true, () -> Ui.copy(c, lines)));
    }

    static void add(LinearLayout card, View button) {
        card.addView(button, Ui.below(card.getContext(), 10));
    }

    /**
     * There's no connection to the server that's chosen. If it may come back by itself, the app keeps trying, and this stays as it is meanwhile. Most
     * of the time SwarmUI is just off or starting, and that's no reason for red.
     */
    static LinearLayout connection(MainActivity activity) {
        Swarm swarm = Swarm.get(activity);
        Trouble trouble = swarm.trouble;
        Runnable again = () -> swarm.connect(swarm.server);
        if (!trouble.passing()) return helpful(activity, trouble, again);
        // It has worked here before, so the port is right and there's only nobody behind it
        boolean off = trouble.kind == Trouble.Kind.REFUSED;
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.withIcon(Ui.bold(activity, off ? activity.getString(R.string.t_gateway) : title(activity, trouble), 16.5f), R.drawable.ic_info, R.color.warn));
        android.widget.TextView words = Ui.body(activity, off ? activity.getString(R.string.a_off) : advice(activity, trouble));
        Ui.selectable(words);
        card.addView(words, Ui.below(activity, 6));
        if (trouble.kind == Trouble.Kind.GATEWAY_TIMEOUT) lines(card, NGINX_TIME);
        card.addView(Ui.quiet(activity, activity.getString(R.string.keeps_trying)), Ui.below(activity, 8));
        card.addView(new Tries(activity), Ui.below(activity, 2));
        return buttons(activity, card, trouble, again);
    }

    /** The card with buttons for wherever the app is, not just while connecting. */
    static LinearLayout helpful(MainActivity activity, Trouble trouble, Runnable again) {
        return buttons(activity, card(activity, trouble), trouble, again);
    }

    private static LinearLayout buttons(MainActivity activity, LinearLayout card, Trouble trouble, Runnable again) {
        Swarm swarm = Swarm.get(activity);
        switch (trouble.kind) {
            case ADDRESS:
            case NO_HOST:
            case REFUSED:
            case UNKNOWN_CA:
            case WRONG_NAME:
            case EXPIRED:
            case TLS:
            case PLAIN:
            case WANTS_TLS:
            case DOWNGRADE:
            case PASSWORD:
            case WRONG_PASSWORD:
            case LOGIN:
            case NOT_SWARM:
                if (swarm.server != null) {
                    add(card, Ui.button(activity, activity.getString(R.string.open_connection), !trouble.passing(), () -> activity.open(new ConnectPage(activity, swarm.server, trouble))));
                }
                break;
            case SWARM:
                if (trouble.getMessage() != null && trouble.getMessage().toLowerCase(java.util.Locale.ROOT).contains("backend")) {
                    add(card, Ui.button(activity, activity.getString(R.string.look_at_server), true, () -> activity.go(MainActivity.SERVER)));
                }
                break;
            default:
        }
        if (again != null && trouble.kind != Trouble.Kind.NO_SOCKET) add(card, Ui.button(activity, activity.getString(R.string.try_again), trouble.passing(), again));
        return card;
    }
}
