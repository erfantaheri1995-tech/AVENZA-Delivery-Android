package com.avanza.delivery;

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
            if (receipt.optString("recipient").trim().isEmpty()) {
                return Validation.invalid("نام تحویل‌گیرنده الزامی است.");
            }
            if (receipt.optString("signature_png").trim().isEmpty()) {
                return Validation.invalid("ثبت امضای تحویل‌گیرنده الزامی است.");
            }
            if (receipt.optInt("delivered", 0) < 1) {
                return Validation.invalid("برای ثبت رسید، حداقل یک قطعه باید تحویل شده باشد.");
            }
            if (receipt.optJSONArray("items") == null || !receipt.has("order")) {
                return Validation.invalid("اطلاعات سفارش یا اقلام رسید ناقص است.");
            }
            return Validation.valid(receipt.optInt("remaining", 0) > 0);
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
