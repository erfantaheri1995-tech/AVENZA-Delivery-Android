package com.avanza.delivery;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DeliveryMatcherTest {
    private static final String QR = "AVENZA\nOrd: 843  Date: 1405/09/17\nPart: 9 N-F-S----- (1/1)\n"
            + "Size: 2715x780\nFrame: 1000S  Color: 1002 D\nThk: 18\nSheet: 1";

    @Test
    public void exactMultilinePayloadMatches() {
        assertTrue(DeliveryMatcher.matches(QR, QR));
    }

    @Test
    public void harmlessWhitespaceDifferencesMatch() {
        String spaced = QR.replace("Frame: 1000S  Color:", "Frame:\t1000S   Color:")
                .replace("Size: 2715x780", "  Size: 2715x780  ");
        assertTrue(DeliveryMatcher.matches(QR, spaced));
    }

    @Test
    public void payloadFromDifferentOrderIsRejected() {
        assertFalse(DeliveryMatcher.matches(QR, QR.replace("Ord: 843", "Ord: 844")));
    }

    @Test
    public void flattenedPayloadDoesNotMatchMultilineQr() {
        assertFalse(DeliveryMatcher.matches(QR, QR.replace("\n", " ")));
    }
}
