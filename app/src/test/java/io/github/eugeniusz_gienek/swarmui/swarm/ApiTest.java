package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import io.github.eugeniusz_gienek.swarmui.net.Site;
import io.github.eugeniusz_gienek.swarmui.net.Trouble;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Who gets to see a password. The other end is only a few lines here, and has no encryption. The rest is in RealServerTest. */
public class ApiTest {
    private static final Site SECRETS = new Site("", Site.basic("windy", "demo pass"), "token", null);
    private ServerSocket server;
    private String place;
    private volatile String answer;
    private final StringBuffer heard = new StringBuffer();

    @Before
    public void start() throws IOException {
        server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        place = "127.0.0.1:" + server.getLocalPort();
        Thread thread = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(3000);
                    InputStream in = socket.getInputStream();
                    int first = in.read();
                    // Somebody tries https
                    if (first == 0x16) continue;
                    StringBuilder request = new StringBuilder().append((char) first);
                    while (request.indexOf("\r\n\r\n") < 0 || !request.toString().endsWith("}")) request.append((char) in.read());
                    heard.append(request);
                    String now = answer != null ? answer : request.indexOf("Authorization") < 0 ? "401 No\r\nWWW-Authenticate: Basic realm=x|" : "200 OK|{\"session_id\": \"one\", \"user_id\": \"local\"}";
                    String body = now.substring(now.indexOf('|') + 1);
                    socket.getOutputStream().write(("HTTP/1.1 " + now.substring(0, now.indexOf('|')) + "\r\nConnection: close\r\nContent-Length: " + body.length() + "\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8));
                } catch (IOException e) {
                    // The next one
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    @After
    public void stop() throws IOException {
        server.close();
    }

    private Trouble trouble(List<String> bases) {
        try {
            Api.connect(bases, SECRETS, null);
            fail("No trouble");
            return null;
        } catch (Trouble e) {
            return e;
        }
    }

    @Test
    public void asksBeforeAPasswordGoesOpenly() throws Trouble {
        Trouble trouble = trouble(Site.read(place).bases);
        assertEquals(Trouble.Kind.PASSWORD, trouble.kind);
        assertEquals("http://" + place, trouble.open);
        assertEquals("http://" + place, trouble.base);
        assertTrue(heard.toString(), heard.indexOf("POST /API/GetNewSession") == 0);
        assertFalse(heard.toString(), heard.indexOf("Authorization") >= 0 || heard.indexOf("swarm_token") >= 0);
        // Written down like this, somebody wants it
        Api api = Api.connect(Collections.singletonList(trouble.open), SECRETS, null);
        assertTrue(heard.indexOf("Authorization: Basic") > 0);
        assertEquals("http://" + place, api.site.base);
    }

    /** To go on without encryption is one thing, to send a password there another one. */
    @Test
    public void waitsUntilTheServerAsks() throws Trouble {
        List<String> one = Collections.singletonList("http://" + place);
        try {
            Api.connect(one, SECRETS, true, null);
            fail("No trouble");
        } catch (Trouble e) {
            assertEquals(Trouble.Kind.PASSWORD, e.kind);
            assertEquals("http://" + place, e.open);
        }
        answer = "200 OK|{\"session_id\": \"one\"}";
        assertNull(Api.connect(one, SECRETS, true, null).site.authorization);
        assertFalse(heard.toString(), heard.indexOf("Authorization") >= 0 || heard.indexOf("swarm_token") >= 0);
    }

    @Test
    public void whatIsntNeededIsntSent() throws Trouble {
        answer = "200 OK|{\"session_id\": \"one\"}";
        Api api = Api.connect(Site.read(place).bases, SECRETS, null);
        assertNull(api.site.authorization);
        assertNull(api.site.token);
        assertFalse(heard.toString(), heard.indexOf("Authorization") >= 0 || heard.indexOf("swarm_token") >= 0);
    }

    @Test
    public void redirectsOnlyToTheSameComputer() {
        answer = "301 There\r\nLocation: http://somebody.else/API/GetNewSession|";
        assertEquals(Trouble.Kind.NOT_SWARM, trouble(Collections.singletonList("http://" + place)).kind);
        assertEquals(Trouble.Kind.NOT_SWARM, trouble(Arrays.asList("http://" + place, "https://" + place)).kind);
        assertFalse(heard.toString(), heard.indexOf("somebody.else") >= 0);
    }
}
