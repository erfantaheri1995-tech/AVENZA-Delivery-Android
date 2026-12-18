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

    public void previewQr(String rawValue, ValueCallback<String> callback) {
        evaluateJavascript("window.AVENZA_ANDROID_PREVIEW ? JSON.stringify(window.AVENZA_ANDROID_PREVIEW("
                + org.json.JSONObject.quote(rawValue) + ")) : JSON.stringify({found:false});", callback);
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
                + "var metaObject=typeof META!=='undefined'&&META&&typeof META==='object'?META:null;"
                + "if(!metaObject)missing.push('META');"
                + "var fingerprint=metaObject?String(metaObject.order_fingerprint||'').trim():'';"
                + "if(!/^[a-f0-9]{64}$/i.test(fingerprint))missing.push('META.order_fingerprint (SHA-256)');"
                + "if(!Array.isArray(ITEMS))missing.push('ITEMS');"
                + "['processScan','findCode','renderItems','updateStats','receiptObject','exportReceipt','saveLocal'].forEach(function(name){"
                + "if(typeof window[name]!=='function')missing.push(name);});"
                + "var itemCount=Array.isArray(ITEMS)?ITEMS.length:0;"
                + "if(itemCount===0)missing.push('ITEMS خالی است');"
                + "var itemFields=['id','qr','title','size','frame','color','thick','dual','seq','qty','sheet','already_delivered','previous_scan'];"
                + "var seen=Object.create(null);"
                + "if(Array.isArray(ITEMS)){ITEMS.forEach(function(item,index){"
                + "if(!item||typeof item!=='object'||Array.isArray(item)){if(missing.length<30)missing.push('ITEMS['+index+'] باید شیء باشد');return;}"
                + "itemFields.forEach(function(field){if(!Object.prototype.hasOwnProperty.call(item,field)){"
                + "var key='ITEMS['+index+'].'+field;if(missing.indexOf(key)<0&&missing.length<30)missing.push(key);}});"
                + "var id=String(item.id||'').trim(),qr=String(item.qr||'').trim();"
                + "if(!id||!qr){var key='ITEMS['+index+'] شناسه یا QR خالی دارد';if(missing.indexOf(key)<0)missing.push(key);}"
                + "else if(id!==qr){var key='ITEMS['+index+'] فیلدهای id و qr برابر نیستند';if(missing.indexOf(key)<0)missing.push(key);}"
                + "if(id&&seen[id]){var key='شناسهٔ تکراری در ITEMS: '+id;if(missing.indexOf(key)<0&&missing.length<30)missing.push(key);}seen[id]=true;"
                + "});}"
                + "var valid=missing.length===0;"
                + "document.querySelectorAll('.camera-actions,#video,#cameraInfo').forEach(function(el){el.style.display='none';});"
                + "try{AndroidDeliveryBridge.orderReady(JSON.stringify({valid:valid,total:itemCount,missing:missing}));}catch(e){}"
                + "window.AVENZA_ANDROID_PREVIEW=function(raw){"
                + "try{if(!valid)return {found:false,invalidOrder:true};"
                + "var item=findCode(raw);if(!item)return {found:false};"
                + "var prior=!!(item.already_delivered||(typeof delivered!=='undefined'&&delivered&&delivered[item.id]));"
                + "return {found:true,alreadyDelivered:prior,id:String(item.id||''),title:String(item.title||''),size:String(item.size||''),frame:String(item.frame||''),color:String(item.color||''),thick:String(item.thick||''),seq:String(item.seq||''),qty:String(item.qty||''),sheet:String(item.sheet||'')};"
                + "}catch(e){return {found:false,error:true};}};"
                + "window.AVENZA_ANDROID_SCAN=function(raw){"
                + "try{if(!valid){AndroidDeliveryBridge.scanFeedback('فایل سفارش ساختار معتبر ندارد.',false);return 'rejected';}"
                + "var result=processScan(raw,'android-mlkit');"
                + "var accepted=result===true;"
                + "if(accepted){try{saveLocal();}catch(e){}}"
                + "var receipt=accepted?receiptObject():null;"
                + "var complete=!!(receipt&&receipt.complete===true);"
                + "AndroidDeliveryBridge.scanFeedback(accepted?(complete?'تمام قطعات سفارش تحویل شدند.':'قطعه با موفقیت تحویل شد.'):'کد اسکن‌شده پذیرفته نشد؛ سفارش و وضعیت قطعه بررسی شود.',accepted);"
                + "return complete?'complete':(accepted?'accepted':'rejected');"
                + "}catch(e){AndroidDeliveryBridge.scanFeedback('پردازش QR توسط منطق ERP ناموفق بود.',false);return 'rejected';}};"
                + "if(typeof receiptObject==='function')window.exportReceipt=function(){"
                + "try{var receipt=receiptObject();"
                + "if(!receipt||receipt.schema!=='cutflow.delivery.v2'||receipt.order_fingerprint!==fingerprint){"
                + "AndroidDeliveryBridge.scanFeedback('رسید متعلق به همین نسخهٔ سفارش نیست؛ صفحه را دوباره بارگذاری کنید.',false);return;}"
                + "AndroidDeliveryBridge.saveReceipt(JSON.stringify(receipt));}"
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
