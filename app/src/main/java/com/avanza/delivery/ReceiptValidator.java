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
            if (receipt.optString("receipt_id").trim().isEmpty()
                    || receipt.optString("order_fingerprint").trim().isEmpty()) {
                return Validation.invalid("شناسه رسید یا شناسه یکتای سفارش وجود ندارد.");
            }
            if (receipt.optString("created_at").trim().isEmpty()
                    || receipt.optString("updated_at").trim().isEmpty()) {
                return Validation.invalid("زمان ایجاد یا به‌روزرسانی رسید ثبت نشده است.");
            }
            if (receipt.optString("recipient").trim().isEmpty()) {
                return Validation.invalid("نام تحویل‌گیرنده الزامی است.");
            }
            if (receipt.optString("signature_png").trim().isEmpty()) {
                return Validation.invalid("ثبت امضای تحویل‌گیرنده الزامی است.");
            }

            JSONObject order = receipt.optJSONObject("order");
            JSONArray items = receipt.optJSONArray("items");
            if (order == null || items == null || items.length() == 0) {
                return Validation.invalid("اطلاعات سفارش یا فهرست اقلام رسید ناقص است.");
            }

            int total = receipt.optInt("total", -1);
            int delivered = receipt.optInt("delivered", -1);
            int remaining = receipt.optInt("remaining", -1);
            if (total < 1 || delivered < 1 || remaining < 0 || delivered + remaining != total) {
                return Validation.invalid("شمارنده‌های کل، تحویل‌شده و باقی‌مانده در رسید ناسازگار هستند.");
            }

            boolean complete = receipt.optBoolean("complete", false);
            if (receipt.has("complete") && complete != (remaining == 0)) {
                return Validation.invalid("وضعیت تکمیل رسید با تعداد قطعات باقی‌مانده سازگار نیست.");
            }

            for (int index = 0; index < items.length(); index++) {
                JSONObject item = items.optJSONObject(index);
                if (item == null || item.optString("id").trim().isEmpty()
                        || item.optString("qr").trim().isEmpty() || !item.has("delivered")) {
                    return Validation.invalid("اطلاعات قطعه شماره " + (index + 1) + " ناقص است.");
                }
                if (item.optBoolean("delivered", false)) {
                    JSONObject scan = item.optJSONObject("scan");
                    if (scan == null || scan.optString("at").trim().isEmpty()
                            || scan.optString("method").trim().isEmpty()) {
                        return Validation.invalid("اطلاعات زمان یا روش اسکن قطعه شماره "
                                + (index + 1) + " ثبت نشده است.");
                    }
                }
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
