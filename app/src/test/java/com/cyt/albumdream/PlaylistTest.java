package com.cyt.albumdream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.Test;

public class PlaylistTest {
    private static String b(String n) { return "https://lh3.googleusercontent.com/pw/" + n; }

    private Config two() {
        Config c = new Config();
        c.add("https://photos.app.goo.gl/one");
        c.add("https://photos.app.goo.gl/two");
        return c;
    }

    @Test public void playsEnabledAlbumsInOrderSkippingSwitchedOffPictures() {
        Config c = two();
        Config.Album a1 = c.albums.get(0), a2 = c.albums.get(1);
        Map<String, List<String>> by = new HashMap<>();
        by.put(a1.id, Arrays.asList(b("p1"), b("p2"), b("p3")));
        by.put(a2.id, Arrays.asList(b("q1"), b("q2")));
        a1.excluded.add(Config.key(b("p2")));
        List<Playlist.Item> pl = Playlist.build(c, by);
        assertEquals(4, pl.size());
        assertEquals(b("p1"), pl.get(0).base);
        assertEquals(b("p3"), pl.get(1).base);
        assertEquals(b("q1"), pl.get(2).base);

        a2.enabled = false;
        assertEquals(2, Playlist.build(c, by).size());
        a1.enabled = false;
        assertEquals(0, Playlist.build(c, by).size());
    }

    @Test public void anAlbumWithNoListYetAddsNothing() {
        Config c = two();
        assertEquals(0, Playlist.build(c, new HashMap<>()).size());
    }

    @Test public void shuffleKeepsEveryPictureAndAvoidsRepeatingTheLastOne() {
        Config c = two();
        Map<String, List<String>> by = new HashMap<>();
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) many.add(b("p" + i));
        by.put(c.albums.get(0).id, many);
        List<Playlist.Item> pl = Playlist.build(c, by);
        for (int seed = 0; seed < 50; seed++) {
            List<Playlist.Item> o = Playlist.order(pl, true, new Random(seed), pl.get(3));
            assertEquals(20, o.size());
            assertEquals(20, new HashSet<>(Arrays.asList(o.stream().map(x -> x.key).toArray())).size());
            assertNotEquals(pl.get(3).key, o.get(0).key);
        }
        List<Playlist.Item> plain = Playlist.order(pl, false, new Random(1), null);
        assertEquals(pl.get(0).key, plain.get(0).key);
        assertEquals(pl.get(19).key, plain.get(19).key);
    }
}
