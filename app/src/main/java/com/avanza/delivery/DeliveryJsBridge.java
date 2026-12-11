package com.avanza.delivery;

import android.webkit.JavascriptInterface;

public final class DeliveryJsBridge {
    public interface Host {
        void onReceiptRequested(String json);
        void onScanFeedback(String message, boolean success);
    }

    private final Host host;

    DeliveryJsBridge(Host host) {
        this.host = host;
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
