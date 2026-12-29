package com.cyt.albumdream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BackdropTest {
    @Test public void eachOpenMovesToTheNextPictureAndWrapsAround() {
        assertEquals(1, Backdrop.next(0, 7));
        assertEquals(6, Backdrop.next(5, 7));
        assertEquals(0, Backdrop.next(6, 7));
    }

    @Test public void aBadStoredNumberStillGivesAValidPicture() {
        assertEquals(0, Backdrop.next(-1, 7));
        int v = Backdrop.next(99, 7);
        assertTrue(v >= 0 && v < 7);
    }

    @Test public void goingRoundVisitsEveryPicture() {
        boolean[] seen = new boolean[7];
        int i = 0;
        for (int n = 0; n < 7; n++) { seen[i] = true; i = Backdrop.next(i, 7); }
        for (boolean s : seen) assertTrue(s);
        assertEquals(0, i);
    }
}
