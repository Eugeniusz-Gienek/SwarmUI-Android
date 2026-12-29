package io.github.eugeniusz_gienek.swarmui.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;

import javax.net.ssl.HttpsURLConnection;

/** One request, one answer. */
public final class Http {
    public static final int CONNECT = 12_000, READ = 60_000;
    /** Set by the app, so that it's seen in the server's logs who that is. */
    public static volatile String agent = "SwarmUI-Android";

    private Http() {
    }

    /** What came back, whatever the status. */
    public static final class Answer {
        public int status;
        public String type = "";
        /** Where a redirect points to, or null. */
        public String location;
        /** "Basic realm=..." if the proxy asks for a password, or null. */
        public String asks;
        public String server = "";
        public Map<String, List<String>> headers;
        public byte[] body = new byte[0];

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }

        public boolean json() {
            return type.contains("json");
        }
    }

    /** Lets somebody else stop a request. */
    public static final class Call {
        private volatile boolean cancelled;
        private volatile HttpURLConnection connection;

        public void cancel() {
            cancelled = true;
            HttpURLConnection now = connection;
            if (now != null) now.disconnect();
        }

        public boolean cancelled() {
            return cancelled;
        }

        private void on(HttpURLConnection now) {
            connection = now;
            if (cancelled) throw new CancellationException();
        }
    }

    /** Gets told how far a download is. total is -1 if the server doesn't say. */
    public interface Progress {
        void at(long done, long total);
    }

    public static Answer post(Site site, String path, byte[] json, int timeout, Call call) throws Trouble {
        return run(site, "POST", path, json, timeout, call, null, null);
    }

    public static Answer get(Site site, String path, Call call) throws Trouble {
        return run(site, "GET", path, null, READ, call, null, null);
    }

    /** Writes a good answer (200) into out as it comes, instead of keeping it in memory. */
    public static Answer get(Site site, String path, Call call, OutputStream out, Progress progress) throws Trouble {
        return run(site, "GET", path, null, READ, call, out, progress);
    }

    private static Answer run(Site site, String method, String path, byte[] body, int timeout, Call call, OutputStream out, Progress progress) throws Trouble {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(site.base + path).openConnection();
            if (call != null) call.on(connection);
            if (connection instanceof HttpsURLConnection && site.trust != null) {
                ((HttpsURLConnection) connection).setSSLSocketFactory(site.trust.factory());
                ((HttpsURLConnection) connection).setHostnameVerifier(site.trust);
            }
            connection.setConnectTimeout(CONNECT);
            connection.setReadTimeout(timeout);
            // The passwords go to this one server and to nobody it points to
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("User-Agent", agent);
            connection.setRequestProperty("Accept", "*/*");
            if (site.authorization != null) connection.setRequestProperty("Authorization", site.authorization);
            if (site.token != null) connection.setRequestProperty("Cookie", "swarm_token=" + site.token);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                // Large ones without a second copy in memory
                if (body.length > 1 << 20) connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream to = connection.getOutputStream()) {
                    to.write(body);
                }
            }
            Answer answer = new Answer();
            answer.status = connection.getResponseCode();
            if (connection.getContentType() != null) answer.type = connection.getContentType().toLowerCase(Locale.ROOT);
            answer.location = connection.getHeaderField("Location");
            answer.asks = connection.getHeaderField("WWW-Authenticate");
            answer.headers = connection.getHeaderFields();
            if (connection.getHeaderField("Server") != null) answer.server = connection.getHeaderField("Server");
            InputStream in = answer.status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (in == null) return answer;
            try (InputStream from = in) {
                boolean stream = out != null && answer.status == 200;
                long total = connection.getContentLengthLong(), done = 0;
                ByteArrayOutputStream memory = stream ? null : new ByteArrayOutputStream((int) Math.min(1 << 20, Math.max(1024, total)));
                byte[] buffer = new byte[32 * 1024];
                for (int n; (n = from.read(buffer)) > 0; ) {
                    if (call != null && call.cancelled()) throw new CancellationException();
                    if (stream) out.write(buffer, 0, n);
                    else memory.write(buffer, 0, n);
                    done += n;
                    if (progress != null) progress.at(done, total);
                }
                if (total >= 0 && done < total && !"HEAD".equals(method)) throw new Trouble(Trouble.Kind.BROKEN, done + " of " + total + " bytes");
                if (!stream) answer.body = memory.toByteArray();
            }
            return answer;
        } catch (CancellationException e) {
            throw new Trouble(Trouble.Kind.CANCELLED, "Cancelled", e);
        } catch (IOException | RuntimeException e) {
            // HttpURLConnection lets some of its own mistakes through as runtime exceptions when it's stopped half way
            if (call != null && call.cancelled()) throw new Trouble(Trouble.Kind.CANCELLED, "Cancelled", e);
            throw Trouble.from(e, site.trust);
        } finally {
            if (call != null) call.connection = null;
        }
    }

    /** What an answer means that isn't a good one. Null if there's nothing wrong with it. */
    public static Trouble judge(Site site, Answer answer) {
        int status = answer.status;
        if (status >= 200 && status < 300) return null;
        String said = answer.type.contains("html") ? title(answer.text()) : cut(answer.text().trim());
        if (said.isEmpty()) said = "HTTP " + status;
        if (status == 401 || status == 407) {
            // SwarmUI can ask for a header of its own. It doesn't say so in WWW-Authenticate, nginx and the others do
            Trouble trouble = new Trouble(site.authorization == null ? Trouble.Kind.PASSWORD : Trouble.Kind.WRONG_PASSWORD, said);
            trouble.basic = answer.asks != null && answer.asks.toLowerCase(Locale.ROOT).contains("basic");
            return trouble.status(status);
        }
        if (status == 403) return new Trouble(Trouble.Kind.FORBIDDEN, said).status(status);
        if (status == 404) return new Trouble(Trouble.Kind.NOT_FOUND, said).status(status);
        if (status == 413) return new Trouble(Trouble.Kind.TOO_BIG, said).status(status);
        if (status == 504) return new Trouble(Trouble.Kind.GATEWAY_TIMEOUT, said).status(status);
        if (status == 502 || status == 503) return new Trouble(Trouble.Kind.GATEWAY, said).status(status);
        // nginx, when plain http comes to a port with https
        if (status == 400 && answer.text().contains("HTTP request was sent to HTTPS port")) return new Trouble(Trouble.Kind.WANTS_TLS, said).status(status);
        return new Trouble(Trouble.Kind.NOT_SWARM, said).status(status);
    }

    static String title(String html) {
        int from = html.toLowerCase(Locale.ROOT).indexOf("<title>");
        int to = html.toLowerCase(Locale.ROOT).indexOf("</title>");
        return from >= 0 && to > from ? cut(html.substring(from + 7, to).trim()) : "";
    }

    static String cut(String text) {
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }
}
