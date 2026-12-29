package io.github.eugeniusz_gienek.swarmui.net;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A websocket (RFC 6455), as much of it as SwarmUI needs: text both ways, in as many pieces as the other side likes. It goes
 * through the same doors as {@link Http}: the same certificates, the same password.
 *
 * <p>One thread reads, any thread may send.
 */
public final class WebSocket implements AutoCloseable {
    /** Every so often something has to go over the line, or a proxy in between takes it for dead. nginx waits for 60 seconds. */
    private static final int BEAT = 20_000;
    /** After so long without even an answer to those it is dead. */
    private static final int DEAD = 75_000;
    private static final int LARGEST = 256 << 20;
    private static final int CONTINUE = 0, TEXT = 1, BINARY = 2, CLOSE = 8, PING = 9, PONG = 10;

    private final Socket socket;
    private final InputStream in;
    private final OutputStream out;
    private final SecureRandom random = new SecureRandom();
    private volatile boolean closing;
    private volatile boolean closed;

    private WebSocket(Socket socket, InputStream in, OutputStream out) {
        this.socket = socket;
        this.in = in;
        this.out = out;
        Thread heart = new Thread(() -> {
            try {
                while (open()) {
                    Thread.sleep(BEAT);
                    if (open()) frame(PING, new byte[0]);
                }
            } catch (InterruptedException | IOException ignored) {
                // Whoever reads will notice, too
            }
        }, "heartbeat");
        heart.setDaemon(true);
        heart.start();
    }

    public static WebSocket open(Site site, String path) throws Trouble {
        Socket socket = null;
        try {
            socket = new Socket();
            socket.setTcpNoDelay(true);
            String host = site.host();
            // Each of a name's addresses gets its try, like in a browser
            IOException failed = null;
            java.net.InetAddress[] addresses = java.net.InetAddress.getAllByName(host);
            for (java.net.InetAddress address : addresses) {
                try {
                    socket.connect(new InetSocketAddress(address, site.port()), Http.CONNECT);
                    failed = null;
                    break;
                } catch (IOException e) {
                    failed = e;
                    socket.close();
                    socket = new Socket();
                    socket.setTcpNoDelay(true);
                }
            }
            if (failed != null) throw failed;
            socket.setSoTimeout(Http.READ);
            if (site.secure()) {
                SSLSocketFactory factory = site.trust != null ? site.trust.factory() : (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket secured = (SSLSocket) factory.createSocket(socket, host, site.port(), true);
                secured.startHandshake();
                if (site.trust != null && !site.trust.verify(host, secured.getSession())) {
                    java.util.List<java.security.cert.X509Certificate> shown = site.trust.wrongName();
                    secured.close();
                    throw new Trouble(Trouble.Kind.WRONG_NAME, host, null, shown);
                }
                socket = secured;
            }
            InputStream in = new BufferedInputStream(socket.getInputStream(), 64 * 1024);
            OutputStream out = new BufferedOutputStream(socket.getOutputStream(), 64 * 1024);
            shake(site, path, in, out);
            socket.setSoTimeout(DEAD);
            return new WebSocket(socket, in, out);
        } catch (IOException | RuntimeException e) {
            if (socket != null) {
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // It's no use anyway
                }
            }
            throw Trouble.from(e, site.trust);
        }
    }

    private static void shake(Site site, String path, InputStream in, OutputStream out) throws IOException {
        byte[] nonce = new byte[16];
        new SecureRandom().nextBytes(nonce);
        String key = Base64.getEncoder().encodeToString(nonce);
        StringBuilder ask = new StringBuilder();
        ask.append("GET ").append(site.folder()).append(path).append(" HTTP/1.1\r\n");
        ask.append("Host: ").append(site.place()).append("\r\n");
        ask.append("Upgrade: websocket\r\nConnection: Upgrade\r\n");
        ask.append("Sec-WebSocket-Key: ").append(key).append("\r\nSec-WebSocket-Version: 13\r\n");
        ask.append("Origin: ").append(site.secure() ? "https://" : "http://").append(site.place()).append("\r\n");
        ask.append("User-Agent: ").append(Http.agent).append("\r\n");
        if (site.authorization != null) ask.append("Authorization: ").append(site.authorization).append("\r\n");
        if (site.token != null) ask.append("Cookie: swarm_token=").append(site.token).append("\r\n");
        ask.append("\r\n");
        out.write(ask.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.flush();

        String first = line(in);
        String[] parts = first.split(" ", 3);
        if (parts.length < 2 || !parts[0].startsWith("HTTP/")) throw new Trouble(Trouble.Kind.NOT_SWARM, Http.cut(first));
        int status;
        try {
            status = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new Trouble(Trouble.Kind.NOT_SWARM, Http.cut(first));
        }
        Http.Answer answer = new Http.Answer();
        answer.status = status;
        String accept = null, upgrade = "";
        int length = 0;
        for (String header = line(in); !header.isEmpty(); header = line(in)) {
            int colon = header.indexOf(':');
            if (colon < 0) continue;
            String value = header.substring(colon + 1).trim();
            switch (header.substring(0, colon).trim().toLowerCase(Locale.ROOT)) {
                case "sec-websocket-accept": accept = value; break;
                case "upgrade": upgrade = value; break;
                case "content-type": answer.type = value.toLowerCase(Locale.ROOT); break;
                case "location": answer.location = value; break;
                case "www-authenticate": answer.asks = value; break;
                case "content-length":
                    try {
                        length = Integer.parseInt(value);
                    } catch (NumberFormatException ignored) {
                        // Then without the body
                    }
                    break;
                default:
            }
        }
        if (status != 101) {
            byte[] body = new byte[Math.min(Math.max(0, length), 8192)];
            int got = 0;
            for (int n; got < body.length && (n = in.read(body, got, body.length - got)) > 0; ) got += n;
            answer.body = java.util.Arrays.copyOf(body, got);
            Trouble trouble = Http.judge(site, answer);
            // SwarmUI has seen an ordinary request, or answered like to one. So the "Upgrade" got lost on the way
            if (trouble == null || trouble.kind == Trouble.Kind.NOT_SWARM || trouble.kind == Trouble.Kind.NOT_FOUND) {
                throw new Trouble(Trouble.Kind.NO_SOCKET, "HTTP " + status).status(status);
            }
            throw trouble;
        }
        if (!upgrade.equalsIgnoreCase("websocket") || !expected(key).equals(accept)) throw new Trouble(Trouble.Kind.NO_SOCKET, "Not a websocket");
    }

    static String expected(String key) {
        try {
            byte[] all = (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.ISO_8859_1);
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(all));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream(128);
        for (int b; (b = in.read()) != '\n'; ) {
            if (b < 0) throw new Trouble(Trouble.Kind.BROKEN, "Closed during the handshake");
            if (line.size() > 16 * 1024) throw new Trouble(Trouble.Kind.NOT_SWARM, "Endless header");
            if (b != '\r') line.write(b);
        }
        return line.toString("ISO-8859-1");
    }

    public void send(String text) throws Trouble {
        try {
            frame(TEXT, text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw broken(e);
        }
    }

    private void frame(int kind, byte[] data) throws IOException {
        synchronized (out) {
            out.write(0x80 | kind);
            int length = data.length;
            if (length < 126) {
                out.write(0x80 | length);
            } else if (length < 1 << 16) {
                out.write(0x80 | 126);
                out.write(length >>> 8);
                out.write(length);
            } else {
                out.write(0x80 | 127);
                for (int shift = 56; shift >= 0; shift -= 8) out.write((int) (((long) length) >>> shift));
            }
            byte[] mask = new byte[4];
            random.nextBytes(mask);
            out.write(mask);
            byte[] piece = new byte[Math.min(length, 16 * 1024)];
            for (int at = 0; at < length; ) {
                int n = Math.min(piece.length, length - at);
                for (int i = 0; i < n; i++) piece[i] = (byte) (data[at + i] ^ mask[(at + i) & 3]);
                out.write(piece, 0, n);
                at += n;
            }
            out.flush();
        }
    }

    /** Waits for the next message. Null when the other side is done. */
    public String next() throws Trouble {
        ByteArrayOutputStream whole = null;
        try {
            while (true) {
                int first = in.read();
                if (first < 0) {
                    if (closing) return null;
                    throw new EOFException("The connection ended");
                }
                int second = must();
                long length = second & 0x7f;
                if (length == 126) {
                    length = (long) must() << 8 | must();
                } else if (length == 127) {
                    length = 0;
                    for (int i = 0; i < 8; i++) length = length << 8 | must();
                }
                if (length < 0 || length > LARGEST) throw new IOException("A message of " + length + " bytes");
                byte[] mask = null;
                if ((second & 0x80) != 0) mask = new byte[]{(byte) must(), (byte) must(), (byte) must(), (byte) must()};
                byte[] data = exactly((int) length);
                if (mask != null) for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
                switch (first & 0x0f) {
                    case PING:
                        frame(PONG, data);
                        break;
                    case PONG:
                        break;
                    case CLOSE:
                        if (!closing) {
                            closing = true;
                            frame(CLOSE, data.length >= 2 ? new byte[]{data[0], data[1]} : new byte[0]);
                        }
                        return null;
                    case TEXT:
                    case BINARY:
                    case CONTINUE:
                        if ((first & 0x80) != 0 && whole == null) return new String(data, StandardCharsets.UTF_8);
                        if (whole == null) whole = new ByteArrayOutputStream(data.length * 2);
                        if (whole.size() + (long) data.length > LARGEST) throw new IOException("Endless message");
                        whole.write(data);
                        if ((first & 0x80) != 0) return new String(whole.toByteArray(), StandardCharsets.UTF_8);
                        break;
                    default:
                        throw new IOException("Unknown frame " + (first & 0x0f));
                }
            }
        } catch (IOException e) {
            if (closing || closed) return null;
            throw broken(e);
        }
    }

    private int must() throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException("The connection ended");
        return b;
    }

    private byte[] exactly(int length) throws IOException {
        byte[] data = new byte[length];
        for (int at = 0; at < length; ) {
            int n = in.read(data, at, length - at);
            if (n < 0) throw new EOFException("The connection ended");
            at += n;
        }
        return data;
    }

    private Trouble broken(IOException e) {
        if (closed) return new Trouble(Trouble.Kind.CANCELLED, "Closed", e);
        Trouble trouble = Trouble.from(e, null);
        return trouble.kind == Trouble.Kind.TIMEOUT || trouble.kind == Trouble.Kind.UNREACHABLE ? trouble : new Trouble(Trouble.Kind.BROKEN, e.getMessage(), e);
    }

    public boolean open() {
        return !closed && !closing;
    }

    /** Says goodbye if it still can. next() comes back with null then. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        boolean polite = !closing;
        closing = true;
        Thread goodbye = new Thread(() -> {
            try {
                if (polite) frame(CLOSE, new byte[]{0x03, (byte) 0xe8});
            } catch (IOException ignored) {
                // It has heard it, or it's gone
            }
            try {
                socket.close();
            } catch (IOException ignored) {
                // Closed enough
            }
        }, "goodbye");
        goodbye.setDaemon(true);
        goodbye.start();
    }
}
