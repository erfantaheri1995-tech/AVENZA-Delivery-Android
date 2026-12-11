package com.avanza.delivery;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

public final class DeliveryWebView extends WebView {
    public static final String BASE_URL = "https://avenza.local/";

    public DeliveryWebView(Context context) {
        super(context);
        configure();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void configure() {
        setBackgroundColor(Color.WHITE);
        WebSettings settings = getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) settings.setSafeBrowsingEnabled(true);
        setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return new WebResourceResponse("text/plain", "UTF-8",
                        new ByteArrayInputStream(new byte[0]));
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (BASE_URL.equals(url) || url.startsWith(BASE_URL + "?")) {
                    view.evaluateJavascript(bridgeScript(), null);
                }
            }
        });
    }

    public void loadOrderHtml(String html) {
        String securedHtml = secureDocument(html);
        loadDataWithBaseURL(BASE_URL, securedHtml, "text/html", StandardCharsets.UTF_8.name(), null);
    }

    public void deliverQr(String rawValue) {
        evaluateJavascript("window.AVENZA_ANDROID_SCAN && window.AVENZA_ANDROID_SCAN("
                + org.json.JSONObject.quote(rawValue) + ");", null);
    }

    public void requestReceiptExport() {
        evaluateJavascript("window.exportReceipt && window.exportReceipt();", null);
    }

    private static String bridgeScript() {
        return "(function(){"
                + "if(window.__avenzaAndroidInjected)return;window.__avenzaAndroidInjected=true;"
                + "window.AVENZA_ANDROID_SCAN=function(raw){"
                + "try{if(typeof processScan!=='function'||!Array.isArray(ITEMS))"
                + "{AndroidDeliveryBridge.scanFeedback('اسکن انجام نشد؛ اطلاعات سفارش در دسترس نیست.',false);return false;}"
                + "var norm=function(s){return String(s||'').replace(/\\r\\n?/g,'\\n').split('\\n').map(function(x){return x.trim().replace(/[\\t\\x0B\\f ]+/g,' ')}).join('\\n').trim()};"
                + "var item=ITEMS.find(function(x){return norm(x.qr)===norm(raw)});"
                + "if(!item){AndroidDeliveryBridge.scanFeedback('QR به این سفارش تعلق ندارد.',false);return false;}"
                + "if(item.delivered||item.already_delivered||item.previous_scan){AndroidDeliveryBridge.scanFeedback('این قطعه قبلاً اسکن شده است.',false);return false;}"
                + "var result=processScan(raw,'android-mlkit');"
                + "var delivered=!!(item.delivered||item.already_delivered||result===true);"
                + "AndroidDeliveryBridge.scanFeedback(delivered?'قطعه با موفقیت تحویل شد.':'QR نامعتبر یا ناخوانا است.',delivered);return delivered;"
                + "}catch(e){AndroidDeliveryBridge.scanFeedback('پردازش QR ناموفق بود.',false);return false;}};"
                + "if(typeof receiptObject==='function')window.exportReceipt=function(){"
                + "try{AndroidDeliveryBridge.saveReceipt(JSON.stringify(receiptObject()));}"
                + "catch(e){AndroidDeliveryBridge.scanFeedback('ساخت رسید ناموفق بود.',false);}};"
                + "})();";
    }

    private static String secureDocument(String html) {
        String policy = "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; "
                + "script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; "
                + "font-src data:; connect-src 'none'; form-action 'none'; frame-src 'none'; "
                + "object-src 'none'; base-uri 'none'\">";
        int headEnd = html.toLowerCase(java.util.Locale.ROOT).indexOf("<head");
        if (headEnd >= 0) {
            int tagEnd = html.indexOf('>', headEnd);
            if (tagEnd >= 0) return html.substring(0, tagEnd + 1) + policy + html.substring(tagEnd + 1);
        }
        return "<!doctype html><html><head>" + policy + "</head><body>" + html + "</body></html>";
    }
}
