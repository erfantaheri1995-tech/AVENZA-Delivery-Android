package com.avanza.delivery;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ReceiptValidator {
    private ReceiptValidator() {}

    public static Validation validate(String json) {
        try {
            JSONObject receipt = new JSONObject(json);
            if (!"cutflow.delivery.v2".equals(receipt.optString("schema"))) {
                return Validation.invalid("قالب رسید با AVENZA سازگار نیست.");
            }

            String receiptId = receipt.optString("receipt_id").trim();
            String fingerprint = receipt.optString("order_fingerprint").trim();
            if (receiptId.isEmpty() || !fingerprint.matches("(?i)[0-9a-f]{64}")) {
                return Validation.invalid("شناسه رسید یا اثر انگشت SHA-256 سفارش معتبر نیست.");
            }
            if (receipt.optString("created_at").trim().isEmpty()
                    || receipt.optString("updated_at").trim().isEmpty()) {
                return Validation.invalid("زمان ایجاد یا به‌روزرسانی رسید ثبت نشده است.");
            }
            if (receipt.optString("recipient").trim().isEmpty()) {
                return Validation.invalid("نام تحویل‌گیرنده الزامی است.");
            }
            String signature = receipt.optString("signature_png");
            if (!signature.startsWith("data:image/png;base64,") || signature.length() >= 8_000_000) {
                return Validation.invalid("تصویر امضای PNG معتبر نیست یا بیش از حد بزرگ است.");
            }

            JSONObject order = receipt.optJSONObject("order");
            JSONArray items = receipt.optJSONArray("items");
            if (order == null || items == null || items.length() == 0) {
                return Validation.invalid("اطلاعات سفارش یا فهرست اقلام رسید ناقص است.");
            }

            int total = receipt.optInt("total", -1);
            int delivered = receipt.optInt("delivered", -1);
            int remaining = receipt.optInt("remaining", -1);
            if (total < 1 || total != items.length()
                    || delivered < 1 || remaining < 0 || delivered + remaining != total) {
                return Validation.invalid("شمارنده‌های کل، تحویل‌شده و باقی‌مانده با فهرست قطعات سازگار نیستند.");
            }

            boolean complete = receipt.optBoolean("complete", false);
            if (!receipt.has("complete") || complete != (remaining == 0)) {
                return Validation.invalid("وضعیت تکمیل رسید با تعداد قطعات باقی‌مانده سازگار نیست.");
            }

            java.util.HashSet<String> seenIds = new java.util.HashSet<>();
            int actualDelivered = 0;
            for (int index = 0; index < items.length(); index++) {
                JSONObject item = items.optJSONObject(index);
                if (item == null || !item.has("delivered")) {
                    return Validation.invalid("اطلاعات قطعه شماره " + (index + 1) + " ناقص است.");
                }
                String id = item.optString("id").trim();
                String qr = item.optString("qr").trim();
                if (id.isEmpty() || qr.isEmpty() || !id.equals(qr)) {
                    return Validation.invalid("شناسه و متن QR قطعه شماره " + (index + 1) + " یکسان یا کامل نیست.");
                }
                if (!seenIds.add(id)) {
                    return Validation.invalid("شناسهٔ تکراری در فهرست قطعات رسید وجود دارد.");
                }
                if (item.optBoolean("delivered", false)) {
                    actualDelivered++;
                    JSONObject scan = item.optJSONObject("scan");
                    String scanMethod = scan == null ? "" : scan.optString("method").trim();
                    String scannedAt = scan == null ? "" : scan.optString("at").trim();
                    // ERP may mark a previously delivered item when the historic receipt
                    // timestamp is unavailable; its explicit method is "previous-receipt".
                    if (scan == null || scanMethod.isEmpty()
                            || (scannedAt.isEmpty() && !"previous-receipt".equals(scanMethod))) {
                        return Validation.invalid("اطلاعات زمان یا روش اسکن قطعه شماره "
                                + (index + 1) + " ثبت نشده است.");
                    }
                }
            }
            if (actualDelivered != delivered) {
                return Validation.invalid("تعداد قطعات تحویل‌شده با شمارندهٔ رسید برابر نیست.");
            }

            return Validation.valid(remaining > 0);
        } catch (JSONException ex) {
            return Validation.invalid("اطلاعات رسید معتبر نیست.");
        }
    }

    public static final class Validation {
        public final boolean valid;
        public final boolean partial;
        public final String message;

        private Validation(boolean valid, boolean partial, String message) {
            this.valid = valid;
            this.partial = partial;
            this.message = message;
        }

        static Validation valid(boolean partial) {
            return new Validation(true, partial, "");
        }

        static Validation invalid(String message) {
            return new Validation(false, false, message);
        }
    }
}
