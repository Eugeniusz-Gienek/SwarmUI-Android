package io.github.eugeniusz_gienek.swarmui.net;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.SSLException;

/** Something between the phone and SwarmUI doesn't work. The kind says what, so that the app can say what to do. */
public final class Trouble extends IOException {
    public enum Kind {
        /** What was typed isn't an address. */
        ADDRESS,
        /** No computer with this name. */
        NO_HOST,
        /** The computer is there, but nothing listens on this port. */
        REFUSED,
        TIMEOUT,
        /** No way there: no network, no VPN. */
        UNREACHABLE,
        /** Nobody the phone knows vouches for the certificate. A root CA of one's own looks like that. */
        UNKNOWN_CA,
        /** The certificate is for another name. */
        WRONG_NAME,
        EXPIRED,
        /** Any other trouble with https. */
        TLS,
        /** https:// where the server speaks plain http. */
        PLAIN,
        /** http:// where the server wants https. */
        WANTS_TLS,
        /** An https:// address that points to one with http://. */
        DOWNGRADE,
        /** The proxy asks for a user name and a password. */
        PASSWORD,
        /** It has got some, and they are wrong. */
        WRONG_PASSWORD,
        /** SwarmUI has accounts, and nobody is logged in. */
        LOGIN,
        FORBIDDEN,
        /** Somebody answers there, but it's not SwarmUI. */
        NOT_SWARM,
        /** The proxy answers, SwarmUI behind it doesn't. */
        GATEWAY,
        /** The proxy gave up waiting for SwarmUI. */
        GATEWAY_TIMEOUT,
        /** The proxy doesn't let websockets through. */
        NO_SOCKET,
        /** The proxy finds what was sent too big. */
        TOO_BIG,
        NOT_FOUND,
        /** SwarmUI itself says what's wrong, in its own words. */
        SWARM,
        CANCELLED,
        /** The connection broke in the middle. */
        BROKEN
    }

    public final Kind kind;
    /** What the server showed, if it's about certificates: the server's own first, then who signed it. */
    public final List<X509Certificate> chain;
    /** For {@link Kind#PASSWORD}: true for a user name and password, false if it's another kind of key. */
    public boolean basic = true;
    /** Which address it's about, if several were tried. */
    public String base;
    /** An address without encryption where it could go on. Nobody has asked for that one, so nothing secret has been sent there. Or null. */
    public String open;
    /** The status that came over http, or 0. */
    public int status;
    /** SwarmUI's short name for an error, or null. */
    public String id;

    public Trouble(Kind kind, String message) {
        this(kind, message, null, null);
    }

    public Trouble(Kind kind, String message, Throwable cause) {
        this(kind, message, cause, null);
    }

    public Trouble(Kind kind, String message, Throwable cause, List<X509Certificate> chain) {
        super(message, cause);
        this.kind = kind;
        this.chain = chain == null ? new ArrayList<>() : chain;
    }

    /** Notes where it happened, unless that's known already. */
    public Trouble at(String base) {
        if (this.base == null) this.base = base;
        return this;
    }

    public Trouble status(int status) {
        this.status = status;
        return this;
    }

    /** Whether it might work a moment later without anybody doing anything. */
    public boolean passing() {
        switch (kind) {
            case TIMEOUT:
            case UNREACHABLE:
            case REFUSED:
            case GATEWAY:
            case GATEWAY_TIMEOUT:
            case BROKEN:
            case NO_HOST:
                return true;
            default:
                return false;
        }
    }

    /** Finds out what an exception from Java's network code is about. */
    public static Trouble from(Throwable e, Trust trust) {
        if (e instanceof Trouble) return (Trouble) e;
        for (Throwable at = e; at != null; at = at.getCause()) {
            if (at instanceof Trouble) return (Trouble) at;
            if (at instanceof Trust.Refused) {
                Trust.Refused refused = (Trust.Refused) at;
                return new Trouble(refused.expired ? Kind.EXPIRED : Kind.UNKNOWN_CA, refused.getMessage(), e, refused.chain);
            }
            if (at instanceof CertificateExpiredException || at instanceof CertificateNotYetValidException) {
                return new Trouble(Kind.EXPIRED, at.getMessage(), e);
            }
            if (at.getCause() == at) break;
        }
        String message = String.valueOf(e.getMessage());
        if (e instanceof UnknownHostException) return new Trouble(Kind.NO_HOST, message, e);
        if (e instanceof SocketTimeoutException) return new Trouble(Kind.TIMEOUT, message, e);
        if (e instanceof InterruptedIOException) return new Trouble(Kind.CANCELLED, message, e);
        if (e instanceof NoRouteToHostException) return new Trouble(Kind.UNREACHABLE, message, e);
        if (e instanceof ConnectException) {
            String why = message.toLowerCase(Locale.ROOT);
            if (why.contains("unreachable") || why.contains("no route")) return new Trouble(Kind.UNREACHABLE, message, e);
            if (why.contains("timed out") || why.contains("etimedout")) return new Trouble(Kind.TIMEOUT, message, e);
            return new Trouble(Kind.REFUSED, message, e);
        }
        String low = message.toLowerCase(Locale.ROOT);
        if (e instanceof SSLException || low.contains("hostname")) {
            // What the libraries say when plain http comes back instead of a handshake
            if (low.contains("wrong_version_number") || low.contains("wrong version number") || low.contains("unable to parse tls packet header")
                    || low.contains("unsupported or unrecognized") || low.contains("plaintext connection") || low.contains("http_request")) {
                return new Trouble(Kind.PLAIN, message, e);
            }
            if (low.contains("not verified") || low.contains("hostname")) return new Trouble(Kind.WRONG_NAME, message, e, trust == null ? null : trust.wrongName());
            if (low.contains("connection closed") || low.contains("connection reset") || low.contains("broken pipe")) return new Trouble(Kind.BROKEN, message, e);
            return new Trouble(Kind.TLS, message, e);
        }
        if (e instanceof SocketException && low.contains("unreachable")) {
            return new Trouble(Kind.UNREACHABLE, message, e);
        }
        return new Trouble(Kind.BROKEN, message, e);
    }
}
