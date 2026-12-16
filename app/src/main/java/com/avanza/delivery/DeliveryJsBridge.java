package com.avanza.delivery;

import android.webkit.JavascriptInterface;

public final class DeliveryJsBridge {
    public interface Host {
        void onReceiptRequested(String json);
        void onScanFeedback(String message, boolean success);
        void onOrderReady(String validationJson);
    }

    private final Host host;

    DeliveryJsBridge(Host host) {
        this.host = host;
    }

    @JavascriptInterface
    public void orderReady(String validationJson) {
        if (validationJson == null || validationJson.length() > 16_384) {
            host.onOrderReady("{\\"valid\\":false,\\"total\\":0,\\"missing\\":[\\"گزارش اعتبارسنجی نامعتبر است\\"]}");
            return;
        }
        host.onOrderReady(validationJson);
    }

    @JavascriptInterface
    public void saveReceipt(String json) {
        if (json == null || json.length() > OrderFileParser.MAX_HTML_BYTES) {
            host.onScanFeedback("حجم یا محتوای رسید معتبر نیست.", false);
            return;
        }
        host.onReceiptRequested(json);
    }

    @JavascriptInterface
    public void scanFeedback(String message, boolean success) {
        host.onScanFeedback(message, success);
    }
}
