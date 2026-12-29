package com.cyt.albumdream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class AlbumParserTest {
    private static final String A = "AF1QipPaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String B = "AF1QipPbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

    @Test public void acceptsOnlyGooglePhotosHttpsLinks() {
        assertTrue(AlbumParser.isAllowedLink("https://photos.app.goo.gl/AbCdEf123"));
        assertTrue(AlbumParser.isAllowedLink("https://photos.google.com/share/AF1Q?key=abc"));
        assertFalse(AlbumParser.isAllowedLink("http://photos.app.goo.gl/AbCdEf123"));
        assertFalse(AlbumParser.isAllowedLink("https://evil.example/photos.google.com"));
        assertFalse(AlbumParser.isAllowedLink("https://photos.google.com.evil.example/x"));
        assertFalse(AlbumParser.isAllowedLink("file:///sdcard/x"));
        assertFalse(AlbumParser.isAllowedLink(""));
        assertFalse(AlbumParser.isAllowedLink(null));
    }

    @Test public void findsDistinctPicturesInPageOrder() {
        String html = "<script>data:[\"https:\\/\\/lh3.googleusercontent.com\\/pw\\/" + A + "\\u003dw100\","
            + "\"https://lh3.googleusercontent.com/pw/" + B + "\",\"https://lh3.googleusercontent.com/pw/" + A + "\"]</script>"
            + "<img src=\"https://lh3.googleusercontent.com/a/avatar123456789012345678901\">";
        List<String> p = AlbumParser.photoBases(html);
        assertEquals(2, p.size());
        assertEquals("https://lh3.googleusercontent.com/pw/" + A, p.get(0));
        assertEquals("https://lh3.googleusercontent.com/pw/" + B, p.get(1));
    }

    @Test public void emptyOrMissingPageGivesNoPictures() {
        assertTrue(AlbumParser.photoBases("").isEmpty());
        assertTrue(AlbumParser.photoBases(null).isEmpty());
    }

    @Test public void readsTitleAndSizesPictures() {
        assertEquals("Trip &\"1\"", AlbumParser.title("<meta property=\"og:title\" content=\"Trip &amp;&quot;1&quot;\">"));
        assertEquals("", AlbumParser.title("<html></html>"));
        assertEquals("https://x/pw/Q=w1920-h1080", AlbumParser.sized("https://x/pw/Q", 1920, 1080));
    }

    @Test public void redirectHostsAreGoogleOnly() {
        assertTrue(AlbumParser.isGoogleHost("photos.google.com"));
        assertFalse(AlbumParser.isGoogleHost("accounts.google.com"));
        assertFalse(AlbumParser.isGoogleHost(null));
    }

    @Test public void itemListWinsOverCoverAndThumbnails() {
        String html = "<meta property=\"og:image\" content=\"https://lh3.googleusercontent.com/pw/" + B + "=w600-h315-p-k\">"
            + "<img src=\"https://lh3.googleusercontent.com/pw/" + A + "=w54-h72-no\">"
            + "data:[null,[[\"AF1QipItemOneaaaaaaaaaa\",[\"https://lh3.googleusercontent.com/pw/" + A + "\",3072,4096,null],1],"
            + "[\"AF1QipItemTwobbbbbbbbbb\",[\"https://lh3.googleusercontent.com/pw/" + B + "\",4000,3000,null],2]]]";
        List<AlbumParser.Photo> p = AlbumParser.photos(html);
        assertEquals(2, p.size());
        assertEquals(3072, p.get(0).width);
        assertEquals(4096, p.get(0).height);
        assertEquals("https://lh3.googleusercontent.com/pw/" + B, p.get(1).base);
    }
}
