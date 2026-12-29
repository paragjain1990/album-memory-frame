package com.cyt.albumdream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class IdentityTest {
    @Test public void namesAreCleanedAndShortened() {
        assertEquals("Living room", Identity.cleanName("  Living room  "));
        assertEquals("Bedroom TV", Identity.cleanName("Bed<room> \"TV\""));
        assertEquals("", Identity.cleanName(null));
        assertEquals(Identity.MAX_NAME, Identity.cleanName("abcdefghij abcdefghij abcdefghij abcdefghij").length() + 0 > Identity.MAX_NAME
            ? -1 : Identity.MAX_NAME);
    }

    @Test public void randomKeysAreHexAndDifferent() {
        String a = Identity.randomHex(16), b = Identity.randomHex(16);
        assertTrue(a.matches("[0-9a-f]{32}"));
        assertTrue(!a.equals(b));
    }
}
