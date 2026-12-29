package io.github.eugeniusz_gienek.swarmui.net;

import java.io.UnsupportedEncodingException;
import java.net.IDN;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Where a SwarmUI is and what it takes to be let in. */
public final class Site {
    /** SwarmUI's own port, for when somebody types just a name. */
    private static final int OWN_PORT = 7801;

    /** https://name:port/path, without a slash at the end. */
    public final String base;
    /** What goes into the Authorization header, or null. */
    public final String authorization;
    /** SwarmUI's own login, or null. */
    public final String token;
    public final Trust trust;

    public Site(String base, String authorization, String token, Trust trust) {
        this.base = base;
        this.authorization = authorization == null || authorization.isEmpty() ? null : authorization;
        this.token = token == null || token.isEmpty() ? null : token;
        this.trust = trust;
    }

    public Site at(String otherBase) {
        return new Site(otherBase, authorization, token, trust);
    }

    public Site as(String otherToken) {
        return new Site(base, authorization, otherToken, trust);
    }

    /** The same without any password. */
    public Site bare() {
        return new Site(base, null, null, trust);
    }

    /** Whether somebody on the way could read along. Not on the phone itself, and Tailscale encrypts everything by itself. */
    public boolean exposed() {
        if (secure()) return false;
        String host = host().toLowerCase(Locale.ROOT);
        if (host.equals("localhost") || host.equals("::1") || host.endsWith(".ts.net") || host.startsWith("fd7a:115c:a1e0:")) return false;
        String[] parts = host.split("\\.");
        if (parts.length != 4 || !host.matches("[0-9.]+")) return true;
        int second = Integer.parseInt(parts[1]);
        return !parts[0].equals("127") && !(parts[0].equals("100") && second >= 64 && second < 128);
    }

    public boolean secure() {
        return base.startsWith("https://");
    }

    // By hand, because java.net.URI doesn't like names with an underscore, and at home there are plenty of those

    /** The name with its port, if it's not the usual one: what goes into the Host header. */
    public String place() {
        String rest = base.substring(base.indexOf("://") + 3);
        int slash = rest.indexOf('/');
        return slash < 0 ? rest : rest.substring(0, slash);
    }

    /** The name alone. An IPv6 address comes without its brackets. */
    public String host() {
        String place = place();
        if (place.startsWith("[")) return place.substring(1, place.indexOf(']'));
        int colon = place.indexOf(':');
        return colon < 0 ? place : place.substring(0, colon);
    }

    public int port() {
        String place = place();
        int colon = place.lastIndexOf(':');
        if (colon > place.lastIndexOf(']') && colon >= 0) return Integer.parseInt(place.substring(colon + 1));
        return secure() ? 443 : 80;
    }

    /** The part after the name, for proxies that have SwarmUI in a folder. Empty or /something. */
    public String folder() {
        return base.substring(base.indexOf("://") + 3 + place().length());
    }

    /** "Basic ..." the way every proxy understands it. */
    public static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    /** What somebody typed, taken apart. */
    public static final class Typed {
        /** Addresses to try, the likeliest first. */
        public final List<String> bases = new ArrayList<>();
        /** From https://user:password@..., or null. */
        public String user, password;
    }

    /**
     * Makes an address out of what people type or paste: "aiserver", "192.168.0.5:7801", "https://swarm.home/Text2Image#x".
     * Without http:// or https:// in front of it there are several to try.
     */
    public static Typed read(String text) throws Trouble {
        Typed typed = new Typed();
        // Keyboards like to put a space behind a dot
        String rest = text.trim().replaceAll("\\s*([.:/])\\s*", "$1");
        if (rest.isEmpty() || rest.matches("(?s).*\\s.*")) throw new Trouble(Trouble.Kind.ADDRESS, text);
        String scheme = null;
        int colon = rest.indexOf("://");
        if (colon >= 0) {
            scheme = rest.substring(0, colon).toLowerCase(Locale.ROOT);
            if (scheme.equals("ws")) scheme = "http";
            if (scheme.equals("wss")) scheme = "https";
            if (!scheme.equals("http") && !scheme.equals("https")) throw new Trouble(Trouble.Kind.ADDRESS, text);
            rest = rest.substring(colon + 3);
        }
        rest = rest.replaceAll("[?#].*$", "");
        int slash = rest.indexOf('/');
        String place = slash < 0 ? rest : rest.substring(0, slash);
        String path = slash < 0 ? "" : rest.substring(slash);
        int at = place.lastIndexOf('@');
        if (at >= 0) {
            String[] who = place.substring(0, at).split(":", 2);
            typed.user = decode(who[0]);
            typed.password = who.length > 1 ? decode(who[1]) : "";
            place = place.substring(at + 1);
        }
        // An IPv6 address without its brackets
        if (!place.startsWith("[") && place.indexOf(':') != place.lastIndexOf(':')) place = "[" + place + "]";
        // The pages of the web interface aren't part of the address
        path = path.replaceAll("(?i)/(Text2Image|Install|Login|LoginPage|API|Error)(/.*)?$", "").replaceAll("/+$", "");
        boolean port = place.matches(".*:\\d+$") && !place.endsWith("]");
        if (scheme != null) {
            add(typed, scheme + "://" + place + path, text);
        } else if (port) {
            // SwarmUI alone speaks http, so with its own port that's the likelier one
            boolean own = place.endsWith(":" + OWN_PORT);
            add(typed, (own ? "http://" : "https://") + place + path, text);
            add(typed, (own ? "https://" : "http://") + place + path, text);
        } else {
            add(typed, "https://" + place + path, text);
            add(typed, "http://" + place + path, text);
            add(typed, "http://" + place + ":" + OWN_PORT + path, text);
        }
        return typed;
    }

    private static final Pattern PLACE = Pattern.compile("(\\[[0-9A-Fa-f:.%]+\\]|[\\p{L}\\p{N}._-]+)(?::(\\d{1,5}))?");

    private static void add(Typed typed, String address, String text) throws Trouble {
        boolean secure = address.startsWith("https://");
        String rest = address.substring(address.indexOf("://") + 3);
        int slash = rest.indexOf('/');
        Matcher place = PLACE.matcher(slash < 0 ? rest : rest.substring(0, slash));
        if (!place.matches()) throw new Trouble(Trouble.Kind.ADDRESS, text);
        String host = place.group(1).toLowerCase(Locale.ROOT);
        try {
            if (!host.startsWith("[")) host = IDN.toASCII(host);
        } catch (IllegalArgumentException e) {
            throw new Trouble(Trouble.Kind.ADDRESS, text, e);
        }
        String port = "";
        if (place.group(2) != null) {
            int number = Integer.parseInt(place.group(2));
            if (number < 1 || number > 65535) throw new Trouble(Trouble.Kind.ADDRESS, text);
            if (number != (secure ? 443 : 80)) port = ":" + number;
        }
        typed.bases.add((secure ? "https://" : "http://") + host + port + (slash < 0 ? "" : rest.substring(slash)));
    }

    private static String decode(String text) {
        try {
            return URLDecoder.decode(text.replace("+", "%2B"), "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return text;
        }
    }
}
