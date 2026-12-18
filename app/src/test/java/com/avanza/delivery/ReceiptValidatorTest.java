package com.avanza.delivery;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReceiptValidatorTest {
    private static final String SIGNATURE = "data:image/png;base64,abc";

    @Test
    public void acceptsPartialReceiptForConfirmation() {
        ReceiptValidator.Validation result = ReceiptValidator.validate(receipt(3, 1, "Neda", SIGNATURE));
        assertTrue(result.valid);
        assertTrue(result.partial);
    }

    @Test
    public void acceptsCompleteReceipt() {
        ReceiptValidator.Validation result = ReceiptValidator.validate(receipt(1, 1, "Neda", SIGNATURE));
        assertTrue(result.valid);
        assertFalse(result.partial);
    }

    @Test
    public void requiresRecipientSignatureAndAtLeastOneDeliveredItem() {
        assertFalse(ReceiptValidator.validate(receipt(1, 1, "", SIGNATURE)).valid);
        assertFalse(ReceiptValidator.validate(receipt(1, 1, "Neda", "")).valid);
        assertFalse(ReceiptValidator.validate(receipt(1, 0, "Neda", SIGNATURE)).valid);
    }

    @Test
    public void rejectsReceiptWithInconsistentCounters() {
        String inconsistent = receipt(3, 1, "Neda", SIGNATURE)
                .replace("\"remaining\":2", "\"remaining\":0");
        assertFalse(ReceiptValidator.validate(inconsistent).valid);
    }

    @Test
    public void rejectsReceiptMissingOrderFingerprint() {
        String incomplete = receipt(1, 1, "Neda", SIGNATURE)
                .replace("\"order_fingerprint\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\",", "");
        assertFalse(ReceiptValidator.validate(incomplete).valid);
    }

    @Test
    public void rejectsDeliveredItemWithoutScanMetadata() {
        String incomplete = receipt(1, 1, "Neda", SIGNATURE)
                .replace("\"scan\":{\"at\":\"2026-01-01T10:00:00Z\",\"method\":\"android-mlkit\"}", "\"scan\":null");
        assertFalse(ReceiptValidator.validate(incomplete).valid);
    }

    @Test
    public void rejectsReceiptWhenDeliveredCountDoesNotMatchItems() {
        String inconsistent = receipt(2, 1, "Neda", SIGNATURE)
                .replace("\"delivered\":1", "\"delivered\":2");
        assertFalse(ReceiptValidator.validate(inconsistent).valid);
    }

    @Test
    public void rejectsDuplicateItemIds() {
        String duplicate = receipt(2, 2, "Neda", SIGNATURE)
                .replace("\"id\":\"P-2\",\"qr\":\"P-2\",",
                         "\"id\":\"P-1\",\"qr\":\"P-1\",");
        assertFalse(ReceiptValidator.validate(duplicate).valid);
    }

    @Test
    public void acceptsPreviouslyDeliveredItemWithoutHistoricTimestamp() {
        String previous = receipt(1, 1, "Neda", SIGNATURE)
                .replace("\"at\":\"2026-01-01T10:00:00Z\",\"method\":\"android-mlkit\"",
                         "\"at\":\"\",\"method\":\"previous-receipt\"");
        ReceiptValidator.Validation result = ReceiptValidator.validate(previous);
        assertTrue(result.valid);
        assertFalse(result.partial);
    }

    @Test
    public void rejectsMismatchedItemQr() {
        String mismatched = receipt(1, 1, "Neda", SIGNATURE)
                .replace("\"qr\":\"P-1\"", "\"qr\":\"OTHER\"");
        assertFalse(ReceiptValidator.validate(mismatched).valid);
    }

    @Test
    public void rejectsUnknownSchema() {
        assertFalse(ReceiptValidator.validate(receipt(1, 1, "Neda", SIGNATURE)
                .replace("cutflow.delivery.v2", "other")).valid);
    }

    private static String receipt(int total, int delivered, String recipient, String signature) {
        StringBuilder items = new StringBuilder("[");
        for (int i = 0; i < total; i++) {
            if (i > 0) items.append(",");
            String id = "P-" + (i + 1);
            boolean isDelivered = i < delivered;
            items.append("{\"id\":\"").append(id).append("\",\"qr\":\"").append(id)
                    .append("\",\"delivered\":").append(isDelivered);
            if (isDelivered) {
                items.append(",\"scan\":{\"at\":\"2026-01-01T10:00:00Z\",\"method\":\"android-mlkit\"}");
            } else {
                items.append(",\"scan\":null");
            }
            items.append("}");
        }
        items.append("]");
        return "{\"schema\":\"cutflow.delivery.v2\",\"receipt_id\":\"R-1\","
                + "\"order_fingerprint\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\","
                + "\"order\":{\"order_no\":\"ORD-2\"},"
                + "\"created_at\":\"2026-01-01T10:00:00Z\",\"updated_at\":\"2026-01-01T10:00:00Z\","
                + "\"recipient\":\"" + recipient + "\",\"recipient_code\":\"E1\",\"note\":\"\","
                + "\"total\":" + total + ",\"delivered\":" + delivered + ",\"remaining\":"
                + (total - delivered) + ",\"complete\":" + (total == delivered)
                + ",\"items\":" + items + ","
                + "\"signature_png\":\"" + signature + "\",\"device_saved\":true}";
    }
}
