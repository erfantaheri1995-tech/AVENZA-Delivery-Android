package com.avanza.delivery;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.ValueCallback;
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

    public void deliverQr(String rawValue, ValueCallback<String> callback) {
        evaluateJavascript("window.AVENZA_ANDROID_SCAN ? window.AVENZA_ANDROID_SCAN("
                + org.json.JSONObject.quote(rawValue) + ") : 'rejected';", callback);
    }

    public void requestReceiptExport() {
        evaluateJavascript("window.exportReceipt && window.exportReceipt();", null);
    }

    private static String bridgeScript() {
        return "(function(){"
                + "if(window.__avenzaAndroidInjected)return;window.__avenzaAndroidInjected=true;"
                + "var missing=[];"
                + "try{if(typeof META==='undefined'||!META)missing.push('META');}catch(e){missing.push('META');}"
                + "if(!Array.isArray(ITEMS))missing.push('ITEMS');"
                + "['processScan','findCode','renderItems','updateStats','receiptObject','exportReceipt','saveLocal'].forEach(function(name){"
                + "if(typeof window[name]!=='function'&&typeof eval(name)!=='function')missing.push(name);});"
                + "var itemCount=Array.isArray(ITEMS)?ITEMS.length:0;"
                + "if(itemCount===0)missing.push('ITEMS خالی است');"
                + "var itemFields=['id','qr','title','size','frame','color','thick','dual','seq','qty','sheet','already_delivered','previous_scan'];"
                + "if(Array.isArray(ITEMS)){ITEMS.forEach(function(item,index){"
                + "itemFields.forEach(function(field){if(!Object.prototype.hasOwnProperty.call(item,field)){"
                + "var key='ITEMS['+index+'].'+field;if(missing.indexOf(key)<0&&missing.length<30)missing.push(key);}});"
                + "if(!String(item.qr||'').trim()||!String(item.id||'').trim()){"
                + "var key='ITEMS['+index+'] شناسه یا QR خالی دارد';if(missing.indexOf(key)<0)missing.push(key);}"
                + "});}"
                + "var valid=missing.length===0;"
                + "try{AndroidDeliveryBridge.orderReady(JSON.stringify({valid:valid,total:itemCount,missing:missing}));}catch(e){}"
                + "window.AVENZA_ANDROID_SCAN=function(raw){"
                + "try{if(!valid){AndroidDeliveryBridge.scanFeedback('فایل سفارش ساختار معتبر ندارد.',false);return 'rejected';}"
                + "var before=ITEMS.map(function(x){return [!!x.delivered,!!x.already_delivered,JSON.stringify(x.previous_scan===undefined?null:x.previous_scan)].join('|');});"
                + "var result=processScan(raw,'android-mlkit');"
                + "var changed=ITEMS.some(function(x,index){return before[index]!==[!!x.delivered,!!x.already_delivered,JSON.stringify(x.previous_scan===undefined?null:x.previous_scan)].join('|');});"
                + "var accepted=result===true||changed;if(result===false)accepted=false;"
                + "if(accepted){try{saveLocal();}catch(e){}}"
                + "var remaining=ITEMS.filter(function(x){return !(x.delivered||x.already_delivered);}).length;"
                + "var complete=accepted&&remaining===0&&ITEMS.length>0;"
                + "AndroidDeliveryBridge.scanFeedback(accepted?(complete?'تمام قطعات سفارش تحویل شدند.':'قطعه با موفقیت تحویل شد.'):'کد اسکن‌شده پذیرفته نشد؛ سفارش و وضعیت قطعه بررسی شود.',accepted);"
                + "return complete?'complete':(accepted?'accepted':'rejected');"
                + "}catch(e){AndroidDeliveryBridge.scanFeedback('پردازش QR توسط منطق ERP ناموفق بود.',false);return 'rejected';}};"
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
