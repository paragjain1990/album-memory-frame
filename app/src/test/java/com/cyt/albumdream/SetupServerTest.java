package com.cyt.albumdream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.net.InetAddress;
import java.util.Map;
import org.junit.Test;

public class SetupServerTest {
    @Test public void onlyHomeNetworkClientsAreServed() throws Exception {
        assertTrue(SetupServer.privateClient(InetAddress.getByName("192.168.1.20")));
        assertTrue(SetupServer.privateClient(InetAddress.getByName("10.0.0.5")));
        assertTrue(SetupServer.privateClient(InetAddress.getByName("172.20.1.1")));
        assertTrue(SetupServer.privateClient(InetAddress.getByName("127.0.0.1")));
        assertTrue(SetupServer.privateClient(InetAddress.getByName("fd12:3456:789a::1")));
        assertFalse(SetupServer.privateClient(InetAddress.getByName("8.8.8.8")));
        assertFalse(SetupServer.privateClient(InetAddress.getByName("172.32.0.1")));
        assertFalse(SetupServer.privateClient(InetAddress.getByName("2001:4860:4860::8888")));
        assertFalse(SetupServer.privateClient(null));
    }

    @Test public void parsesFormsAndDecodesLinks() {
        Map<String, String> m = SetupServer.form("t=abc&a1=https%3A%2F%2Fphotos.app.goo.gl%2FXy1&seconds=15&shuffle=1&junk");
        assertEquals("abc", m.get("t"));
        assertEquals("https://photos.app.goo.gl/Xy1", m.get("a1"));
        assertEquals("15", m.get("seconds"));
        assertTrue(SetupServer.form("").isEmpty());
        assertTrue(SetupServer.form(null).isEmpty());
    }

    @Test public void escapesHtml() {
        assertEquals("&lt;b&gt;&quot;x&quot; &amp; &#39;y&#39;", SetupServer.esc("<b>\"x\" & 'y'"));
    }
}
