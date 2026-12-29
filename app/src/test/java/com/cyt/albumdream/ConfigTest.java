package com.cyt.albumdream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ConfigTest {
    private static final String K1 = "0123456789abcdef0123";

    @Test public void readsTheNewFormat() {
        Config c = Config.parse("{\"albums\":[{\"url\":\"https://photos.app.goo.gl/a\",\"enabled\":false,\"excluded\":[\"" + K1 + "\",\"junk\"]},"
            + "{\"url\":\"https://photos.google.com/share/x?key=k\"}],\"seconds\":30,\"shuffle\":false}");
        assertEquals(2, c.albums.size());
        assertFalse(c.albums.get(0).enabled);
        assertTrue(c.albums.get(0).excluded.contains(K1));
        assertEquals(1, c.albums.get(0).excluded.size());   // "junk" is not a picture key
        assertTrue(c.albums.get(1).enabled);
        assertEquals(30, c.seconds);
        assertFalse(c.shuffle);
    }

    @Test public void convertsTheFirstVersionsThreeSlots() {
        Config c = Config.parse("{\"albums\":[\"https://photos.app.goo.gl/a\",\"\",\"https://photos.app.goo.gl/c\"],\"active\":3,\"seconds\":8}");
        assertEquals(2, c.albums.size());
        assertFalse(c.albums.get(0).enabled);   // active=3 plays the third slot only
        assertTrue(c.albums.get(1).enabled);
        assertEquals(8 < 5 ? 5 : 8, c.seconds);
        Config all = Config.parse("{\"albums\":[\"https://photos.app.goo.gl/a\",\"https://photos.app.goo.gl/b\"],\"active\":0}");
        assertTrue(all.albums.get(0).enabled && all.albums.get(1).enabled);
    }

    @Test public void dropsBadLinksDuplicatesAndClampsNumbers() {
        Config c = Config.parse("{\"albums\":[{\"url\":\"https://evil.example/x\"},{\"url\":\"https://photos.app.goo.gl/a\"},"
            + "{\"url\":\"https://photos.app.goo.gl/a\"}],\"seconds\":1}");
        assertEquals(1, c.albums.size());
        assertEquals(5, c.seconds);
    }

    @Test public void brokenJsonIsNothingConfigured() {
        Config c = Config.parse("not json");
        assertFalse(c.any());
        assertEquals(20, c.seconds);
        assertTrue(c.shuffle);
    }

    @Test public void addRemoveAndLimits() {
        Config c = new Config();
        Config.Album a = c.add("https://photos.app.goo.gl/one");
        assertNotNull(a);
        assertNull(c.add("https://photos.app.goo.gl/one"));
        assertEquals("That album is already in the list.", c.lastError);
        assertNull(c.add("http://photos.app.goo.gl/two"));
        assertNull(c.add(""));
        assertTrue(c.remove(a.id));
        assertFalse(c.remove(a.id));
        for (int i = 0; i < Config.MAX_ALBUMS; i++) assertNotNull(c.add("https://photos.app.goo.gl/a" + i));
        assertNull(c.add("https://photos.app.goo.gl/one-too-many"));
        assertTrue(c.lastError.contains("full"));
    }

    @Test public void roundTrips() {
        Config c = new Config();
        Config.Album a = c.add("https://photos.app.goo.gl/zz");
        a.enabled = false;
        a.excluded.add(K1);
        c.seconds = 45;
        c.shuffle = false;
        Config d = Config.parse(c.toJson());
        assertEquals(1, d.albums.size());
        assertFalse(d.albums.get(0).enabled);
        assertTrue(d.albums.get(0).excluded.contains(K1));
        assertEquals(45, d.seconds);
        assertFalse(d.shuffle);
        assertEquals(a.id, d.albums.get(0).id);
    }

    @Test public void idsAndKeysAreStableAndShaped() {
        assertEquals(Config.idOf("https://photos.app.goo.gl/a"), Config.idOf("https://photos.app.goo.gl/a"));
        assertEquals(12, Config.idOf("x").length());
        assertTrue(Config.key("https://lh3.googleusercontent.com/pw/abc").matches("[0-9a-f]{20}"));
    }

    @Test public void autoRefreshDefaultsToTwoHoursAndOnlyAllowsOneTwoOrFour() {
        assertEquals(2, Config.parse("{}").refreshHours);
        assertEquals(1, Config.parse("{\"refreshHours\":1}").refreshHours);
        assertEquals(4, Config.parse("{\"refreshHours\":4}").refreshHours);
        assertEquals(2, Config.parse("{\"refreshHours\":3}").refreshHours);    // not a choice: back to the default
        assertEquals(2, Config.parse("{\"refreshHours\":0}").refreshHours);
        Config c = new Config();
        c.refreshHours = 4;
        assertEquals(4, Config.parse(c.toJson()).refreshHours);                 // survives a save and load
    }
}
