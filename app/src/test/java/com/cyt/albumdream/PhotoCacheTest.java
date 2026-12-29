package com.cyt.albumdream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class PhotoCacheTest {
    private static File put(PhotoCache c, String base, long age) throws Exception {
        File f = c.fileFor(base);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(new byte[]{1, 2, 3}); }
        f.setLastModified(System.currentTimeMillis() - age * 1000);
        return f;
    }

    @Test public void keepsAtMostTenFilesDroppingTheLeastRecentlyUsed() throws Exception {
        File dir = Files.createTempDirectory("cache").toFile();
        PhotoCache c = new PhotoCache(dir, 1280, 720);
        for (int i = 0; i < 14; i++) put(c, "https://lh3.googleusercontent.com/pw/p" + i, 1000 - i * 10);   // p13 is the newest
        c.trim(new HashSet<>());
        assertEquals(10, c.cached().size());
        assertTrue(c.has("https://lh3.googleusercontent.com/pw/p13"));
        assertFalse(c.has("https://lh3.googleusercontent.com/pw/p0"));
        assertFalse(c.has("https://lh3.googleusercontent.com/pw/p3"));
        assertTrue(c.has("https://lh3.googleusercontent.com/pw/p4"));
    }

    @Test public void neverDropsTheUpcomingPictures() throws Exception {
        File dir = Files.createTempDirectory("cache").toFile();
        PhotoCache c = new PhotoCache(dir, 1280, 720);
        File oldest = put(c, "https://lh3.googleusercontent.com/pw/keepme", 5000);
        for (int i = 0; i < 12; i++) put(c, "https://lh3.googleusercontent.com/pw/p" + i, 100 - i);
        Set<String> protect = new HashSet<>();
        protect.add(oldest.getName());
        c.trim(protect);
        assertTrue(c.has("https://lh3.googleusercontent.com/pw/keepme"));
        assertTrue(c.cached().size() <= 11);
    }

    @Test public void fileNamesFollowThePictureAndSize() throws Exception {
        File dir = Files.createTempDirectory("cache").toFile();
        PhotoCache a = new PhotoCache(dir, 1280, 720), b = new PhotoCache(dir, 1920, 1080);
        assertFalse(a.fileFor("https://lh3.googleusercontent.com/pw/x").equals(b.fileFor("https://lh3.googleusercontent.com/pw/x")));
        assertFalse(a.has("https://lh3.googleusercontent.com/pw/x"));
    }
}
