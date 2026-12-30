package io.github.eugeniusz_gienek.swarmui;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** A small proxy on the phone itself, in front of the real SwarmUI. A test can let it say that nobody is behind it, or take it away. */
final class Door {
    final int port;
    /** How often somebody has knocked while SwarmUI was "off". */
    final AtomicInteger knocks = new AtomicInteger();
    private final String host;
    private final int to;
    private final Set<Socket> open = ConcurrentHashMap.newKeySet();
    private volatile boolean off;
    private volatile ServerSocket listening;

    Door(String host, int to) throws IOException {
        this.host = host;
        this.to = to;
        listening = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        port = listening.getLocalPort();
        listen(listening);
    }

    /** SwarmUI is off, the proxy isn't. */
    void off() {
        off = true;
        hangUp();
    }

    void on() {
        off = false;
        hangUp();
    }

    /** Not even the proxy is there. */
    void close() throws IOException {
        listening.close();
        hangUp();
    }

    private void hangUp() {
        for (Socket one : open) shut(one);
    }

    private void shut(Socket one) {
        open.remove(one);
        try {
            one.close();
        } catch (IOException e) {
            // Closed is closed
        }
    }

    private void listen(ServerSocket at) {
        run(() -> {
            while (true) {
                Socket in = at.accept();
                open.add(in);
                run(() -> serve(in), in);
            }
        }, null);
    }

    private void serve(Socket in) throws IOException {
        if (off) {
            read(in.getInputStream());
            knocks.incrementAndGet();
            String page = "<html><head><title>502 Bad Gateway</title></head></html>";
            in.getOutputStream().write(("HTTP/1.1 502 Bad Gateway\r\nContent-Type: text/html\r\nContent-Length: " + page.length() + "\r\nConnection: close\r\n\r\n" + page).getBytes(StandardCharsets.US_ASCII));
            in.getOutputStream().flush();
            return;
        }
        try (Socket out = new Socket(host, to)) {
            open.add(out);
            run(() -> pour(out.getInputStream(), in.getOutputStream()), in);
            pour(in.getInputStream(), out.getOutputStream());
            open.remove(out);
        }
    }

    private static void pour(InputStream from, OutputStream into) throws IOException {
        byte[] some = new byte[16384];
        for (int n; (n = from.read(some)) >= 0; ) {
            into.write(some, 0, n);
            into.flush();
        }
    }

    /** One whole request. Closing in the middle of it would look like a broken connection. */
    private static void read(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        String text = "";
        while (!text.endsWith("\r\n\r\n")) {
            int b = in.read();
            if (b < 0) return;
            head.write(b);
            text = head.toString("US-ASCII");
        }
        int left = 0;
        for (String line : text.toLowerCase(Locale.ROOT).split("\r\n")) if (line.startsWith("content-length:")) left = Integer.parseInt(line.substring(15).trim());
        while (left-- > 0) if (in.read() < 0) return;
    }

    private interface Job {
        void run() throws IOException;
    }

    private void run(Job job, Socket after) {
        Thread thread = new Thread(() -> {
            try {
                job.run();
            } catch (IOException e) {
                // Somebody has hung up
            } finally {
                if (after != null) shut(after);
            }
        }, "door");
        thread.setDaemon(true);
        thread.start();
    }
}
