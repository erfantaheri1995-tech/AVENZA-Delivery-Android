package com.avanza.delivery;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReceiptValidatorTest {
    @Test
    public void acceptsPartialReceiptForConfirmation() {
        ReceiptValidator.Validation result = ReceiptValidator.validate(receipt(3, 1, "Neda", "data:image/png;base64,abc"));
        assertTrue(result.valid);
        assertTrue(result.partial);
    }

    @Test
    public void acceptsCompleteReceipt() {
        ReceiptValidator.Validation result = ReceiptValidator.validate(receipt(1, 1, "Neda", "data:image/png;base64,abc"));
        assertTrue(result.valid);
        assertFalse(result.partial);
    }

    @Test
    public void requiresRecipientAndSignatureAndDeliveredItem() {
        assertFalse(ReceiptValidator.validate(receipt(1, 1, "", "signature")).valid);
        assertFalse(ReceiptValidator.validate(receipt(1, 1, "Neda", "")).valid);
        assertFalse(ReceiptValidator.validate(receipt(1, 0, "Neda", "signature")).valid);
    }

    @Test
    public void rejectsReceiptWithInconsistentCounters() {
        String inconsistent = receipt(3, 1, "Neda", "data:image/png;base64,abc")
                .replace("\\"remaining\\":2", "\\"remaining\\":0");
        assertFalse(ReceiptValidator.validate(inconsistent).valid);
    }

    @Test
    public void rejectsReceiptMissingOrderFingerprint() {
        String incomplete = receipt(1, 1, "Neda", "data:image/png;base64,abc")
                .replace("\\"order_fingerprint\\":\\"fp\\",", "");
        assertFalse(ReceiptValidator.validate(incomplete).valid);
    }

    @Test
    public void rejectsDeliveredItemWithoutScanMetadata() {
        String incomplete = receipt(1, 1, "Neda", "data:image/png;base64,abc")
                .replace("\\"scan\\":{\\"at\\":\\"2026-01-01T10:00:00Z\\",\\"method\\":\\"android-mlkit\\"}", "");
        assertFalse(ReceiptValidator.validate(incomplete).valid);
    }

    @Test
    public void rejectsUnknownSchema() {
        assertFalse(ReceiptValidator.validate(receipt(1, 1, "Neda", "signature")
                .replace("cutflow.delivery.v2", "other")).valid);
    }

    private String receipt(int total, int delivered, String recipient, String signature) {
        return "{\"schema\":\"cutflow.delivery.v2\",\"receipt_id\":\"R-1\","
                + "\"order_fingerprint\":\"fp\",\"order\":{\"order_number\":\"ORD-2\"},"
                + "\"created_at\":\"2026-01-01T10:00:00Z\",\"updated_at\":\"2026-01-01T10:00:00Z\","
                + "\"recipient\":\"" + recipient + "\",\"recipient_code\":\"E1\",\"note\":\"\","
                + "\"total\":" + total + ",\"delivered\":" + delivered + ",\"remaining\":"
                + (total - delivered) + ",\"complete\":" + (total == delivered)
                + ",\"items\":[{\"id\":\"P-1\",\"qr\":\"payload\",\"delivered\":true,"
                + "\"scan\":{\"at\":\"2026-01-01T10:00:00Z\",\"method\":\"android-mlkit\"}}],"
                + "\"signature_png\":\"" + signature + "\",\"device_saved\":true}";
    }
}
