package io.github.eugeniusz_gienek.swarmui.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Arrays;

public class SiteTest {
    private static String bases(String typed) throws Trouble {
        return String.join(" ", Site.read(typed).bases);
    }

    @Test
    public void whatPeopleType() throws Trouble {
        assertEquals("https://aiserver http://aiserver http://aiserver:7801", bases("aiserver"));
        assertEquals("http://192.168.0.5:7801 https://192.168.0.5:7801", bases(" 192.168.0.5:7801 "));
        assertEquals("https://home:8443 http://home:8443", bases("home:8443"));
        assertEquals("https://swarm.home", bases("https://Swarm.home:443/Text2Image#x"));
        assertEquals("https://home/swarm", bases("https://home/swarm/Text2Image?a=b"));
        assertEquals("https://swarm.home", bases("https://swarm. home"));
        assertEquals("http://my_pc:8080", bases("http://my_pc:8080/"));
        assertEquals("http://[fe80::1]:7801", bases("http://[fe80::1]:7801"));
        assertEquals("https://[fe80::1] http://[fe80::1] http://[fe80::1]:7801", bases("fe80::1"));
        assertEquals("https://swarm.home", bases("wss://swarm.home/API/GenerateText2ImageWS"));
    }

    @Test
    public void passwordsInTheAddress() throws Trouble {
        Site.Typed typed = Site.read("https://windy:p%40ss:1+@swarm.home/");
        assertEquals("[https://swarm.home]", typed.bases.toString());
        assertEquals("windy", typed.user);
        assertEquals("p@ss:1+", typed.password);
    }

    @Test
    public void whatIsNoAddress() {
        for (String typed : Arrays.asList("", "  ", "ftp://home", "http://", "http://a:99999", "http://a:0", "what is this?!")) {
            try {
                Site.read(typed);
                fail(typed);
            } catch (Trouble e) {
                assertEquals(Trouble.Kind.ADDRESS, e.kind);
            }
        }
    }

    @Test
    public void takenApart() {
        Site site = new Site("https://[fe80::1]:8443/swarm", null, null, null);
        assertEquals("fe80::1", site.host());
        assertEquals("[fe80::1]:8443", site.place());
        assertEquals(8443, site.port());
        assertEquals("/swarm", site.folder());
        site = new Site("http://my_pc", null, null, null);
        assertEquals("my_pc", site.host());
        assertEquals(80, site.port());
        assertEquals("", site.folder());
        assertFalse(site.secure());
        assertTrue(new Site("https://a", null, null, null).secure());
    }

    @Test
    public void basic() {
        assertEquals("Basic d2luZHk6cMOkIHNzOjE=", Site.basic("windy", "pä ss:1"));
    }

    @Test
    public void whereSomebodyCouldReadAlong() {
        for (String base : new String[]{"http://192.168.0.5:7801", "http://swarm.home", "http://100.63.0.1", "http://100.128.0.1:7801", "http://8.8.8.8", "http://127.example.org"}) assertTrue(base, new Site(base, null, null, null).exposed());
        for (String base : new String[]{"https://swarm.home", "http://localhost:7801", "http://127.0.0.1:7801", "http://100.64.1.2:7801", "http://100.127.9.9", "http://swarm.tail1234.ts.net:7801"}) assertFalse(base, new Site(base, null, null, null).exposed());
    }
}
