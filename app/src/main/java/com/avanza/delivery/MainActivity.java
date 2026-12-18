package com.avanza.delivery;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends AppCompatActivity implements DeliveryJsBridge.Host {
    private static final String ORDER_FILE = "current_order.html";
    private static final String ORDER_NAME = "current_order_name";

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private ActivityResultLauncher<Intent> filePicker;
    private ActivityResultLauncher<String> receiptPicker;
    private ActivityResultLauncher<Intent> scannerLauncher;
    private DeliveryWebView webView;
    private TextView status;
    private Button scanButton;
    private Button exportButton;
    private String pendingReceipt;
    private String pendingRawQr;
    private boolean orderReady;
    private boolean scanSessionActive;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        registerLaunchers();
        buildScreen();
        File savedOrder = new File(getFilesDir(), ORDER_FILE);
        if (savedOrder.isFile()) {
            loadSavedOrder(savedOrder);
        } else {
            status.setText(getString(com.avanza.delivery.R.string.empty_order));
        }
    }

    private void registerLaunchers() {
        filePicker = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null
                    && result.getData().getData() != null) {
                importUri(result.getData().getData());
            }
        });
        receiptPicker = registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"),
                this::writeReceipt);
        scannerLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                String raw = result.getData().getStringExtra(ScannerActivity.EXTRA_RAW_QR);
                if (raw != null && webView != null && scanSessionActive) {
                    status.setText("QR خوانده شد؛ مشخصات قطعه در حال بررسی است...");
                    webView.previewQr(raw, previewJson -> {
                        if (!scanSessionActive || isFinishing() || isDestroyed()) return;
                        try {
                            JSONObject preview = parseJavascriptObject(previewJson);
                            showScannedPieceConfirmation(raw, preview);
                        } catch (Exception exception) {
                            onScanFeedback("نتیجهٔ خواندن QR قابل نمایش نیست؛ دوباره اسکن کنید.", false);
                            launchNextScanner();
                        }
                    });
                } else {
                    stopScanSession();
                }
            } else {
                stopScanSession();
            }
        });
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Color.rgb(246, 248, 251));
        root.setPadding(16, 12, 16, 10);

        TextView title = new TextView(this);
        title.setText("AVENZA Delivery");
        title.setTextColor(Color.rgb(21, 47, 76));
        title.setTextSize(25);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText(getString(com.avanza.delivery.R.string.app_subtitle));
        subtitle.setTextColor(Color.rgb(82, 98, 117));
        subtitle.setTextSize(15);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 3, 0, 12);
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, -2));

        Button importButton = new Button(this);
        importButton.setText(getString(com.avanza.delivery.R.string.load_order));
        importButton.setOnClickListener(v -> openFilePicker());
        root.addView(importButton, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        scanButton = new Button(this);
        scanButton.setText(getString(com.avanza.delivery.R.string.scan));
        scanButton.setEnabled(false);
        scanButton.setText("شروع اسکن پیوسته");
        scanButton.setOnClickListener(v -> {
            if (scanSessionActive) {
                stopScanSession();
            } else if (orderReady) {
                startScanSession();
            }
        });
        exportButton = new Button(this);
        exportButton.setText(getString(com.avanza.delivery.R.string.export));
        exportButton.setEnabled(false);
        exportButton.setOnClickListener(v -> webView.requestReceiptExport());
        actions.addView(scanButton, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(exportButton, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(actions);

        status = new TextView(this);
        status.setTextColor(Color.rgb(38, 53, 69));
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(8, 8, 8, 8);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        webView = new DeliveryWebView(this);
        webView.addJavascriptInterface(new DeliveryJsBridge(this), "AndroidDeliveryBridge");
        root.addView(webView, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/html", "application/zip", "application/x-zip-compressed"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        filePicker.launch(intent);
    }

    private void importUri(Uri uri) {
        status.setText("در حال خواندن فایل سفارش...");
        ioExecutor.execute(() -> {
            try {
                List<OrderFileParser.HtmlCandidate> candidates = OrderFileImporter.importFile(this, uri);
                runOnUiThread(() -> selectCandidate(candidates));
            } catch (Exception exception) {
                runOnUiThread(() -> showError(exception.getMessage()));
            }
        });
    }

    private void selectCandidate(List<OrderFileParser.HtmlCandidate> candidates) {
        if (candidates.size() == 1) {
            saveAndLoad(candidates.get(0));
            return;
        }
        String[] names = new String[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) names[i] = candidates.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("فایل HTML سفارش را انتخاب کنید")
                .setItems(names, (dialog, which) -> saveAndLoad(candidates.get(which)))
                .setNegativeButton("انصراف", null)
                .show();
    }

    private void saveAndLoad(OrderFileParser.HtmlCandidate candidate) {
        try (FileOutputStream output = openFileOutput(ORDER_FILE, MODE_PRIVATE)) {
            output.write(candidate.html.getBytes(StandardCharsets.UTF_8));
            getPreferences(MODE_PRIVATE).edit().putString(ORDER_NAME, candidate.name).apply();
            orderReady = false;
            scanSessionActive = false;
            pendingRawQr = null;
            scanButton.setText("شروع اسکن پیوسته");
            scanButton.setEnabled(false);
            exportButton.setEnabled(false);
            status.setText("فایل انتخاب شد؛ در حال بررسی ساختار سفارش...");
            webView.loadOrderHtml(candidate.html);
        } catch (Exception exception) {
            showError("ذخیره فایل سفارش ناموفق بود.");
        }
    }

    private void loadSavedOrder(File file) {
        ioExecutor.execute(() -> {
            try {
                String html;
                try (java.io.FileInputStream input = new java.io.FileInputStream(file);
                     java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    html = new String(output.toByteArray(), StandardCharsets.UTF_8);
                }
                runOnUiThread(() -> {
                    orderReady = false;
                    scanSessionActive = false;
                    pendingRawQr = null;
                    scanButton.setText("شروع اسکن پیوسته");
                    scanButton.setEnabled(false);
                    exportButton.setEnabled(false);
                    status.setText("سفارش ذخیره‌شده؛ در حال بررسی ساختار...");
                    webView.loadOrderHtml(html);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> showError("فایل سفارش ذخیره‌شده قابل خواندن نیست."));
            }
        });
    }

    @Override
    public void onOrderReady(String validationJson) {
        runOnUiThread(() -> {
            try {
                JSONObject report = new JSONObject(validationJson);
                boolean valid = report.optBoolean("valid", false);
                int total = report.optInt("total", 0);
                orderReady = valid;
                scanSessionActive = false;
                scanButton.setText("شروع اسکن پیوسته");
                scanButton.setEnabled(valid);
                exportButton.setEnabled(valid);
                if (valid) {
                    status.setText("سفارش معتبر بارگذاری شد؛ " + total + " قطعه آماده بررسی است.");
                    status.setTextColor(Color.rgb(27, 119, 68));
                } else {
                    org.json.JSONArray missing = report.optJSONArray("missing");
                    String details = missing == null ? "ساختار فایل قابل تشخیص نیست." : missing.join("، ");
                    status.setText("این فایل خروجی معتبر AVENZA نیست: " + details
                            + " | فایل HTML اصلی سفارش را انتخاب کنید.");
                    status.setTextColor(Color.rgb(174, 45, 45));
                }
            } catch (Exception exception) {
                orderReady = false;
                scanSessionActive = false;
                scanButton.setEnabled(false);
                exportButton.setEnabled(false);
                status.setText("اعتبارسنجی فایل سفارش ناموفق بود؛ فایل HTML اصلی ERP را انتخاب کنید.");
                status.setTextColor(Color.rgb(174, 45, 45));
            }
        });
    }

    private void startScanSession() {
        if (!orderReady || scanSessionActive) return;
        scanSessionActive = true;
        launchNextScanner();
    }

    private void launchNextScanner() {
        if (!scanSessionActive || isFinishing() || isDestroyed()) return;
        pendingRawQr = null;
        scanButton.setText("اسکن پیوسته فعال است");
        status.setText("آمادهٔ اسکن قطعهٔ بعدی؛ QR را داخل قاب دوربین قرار دهید.");
        scannerLauncher.launch(new Intent(this, ScannerActivity.class));
    }

    private void stopScanSession() {
        scanSessionActive = false;
        pendingRawQr = null;
        if (scanButton != null) {
            scanButton.setText("شروع اسکن پیوسته");
            scanButton.setEnabled(orderReady);
        }
        if (status != null) {
            status.setText("اسکن متوقف شد. برای ادامه، «شروع اسکن پیوسته» را بزنید.");
            status.setTextColor(Color.rgb(82, 98, 117));
        }
    }

    private JSONObject parseJavascriptObject(String value) throws Exception {
        if (value == null || value.trim().isEmpty() || "null".equals(value)) {
            throw new IllegalArgumentException("پاسخ خالی از WebView");
        }
        Object decoded = new JSONTokener(value).nextValue();
        if (decoded instanceof JSONObject) return (JSONObject) decoded;
        if (decoded instanceof String) return new JSONObject((String) decoded);
        throw new IllegalArgumentException("پاسخ WebView از نوع JSON نیست");
    }

    private String parseJavascriptString(String value) {
        if (value == null || value.trim().isEmpty() || "null".equals(value)) return "";
        try {
            Object decoded = new JSONTokener(value).nextValue();
            return decoded == null ? "" : decoded.toString();
        } catch (Exception ignored) {
            return value.replace("\\\"", "").trim();
        }
    }

    private void showScannedPieceConfirmation(String raw, JSONObject piece) {
        pendingRawQr = raw;
        if (!piece.optBoolean("found", false)) {
            new AlertDialog.Builder(this)
                    .setTitle("QR در این سفارش پیدا نشد")
                    .setMessage("کد خوانده شد، اما با هیچ قطعه‌ای از سفارش فعلی تطبیق ندارد.\n\nکد خوانده‌شده:\n" + raw)
                    .setPositiveButton("اسکن مجدد", (dialog, which) -> launchNextScanner())
                    .setNegativeButton("توقف", (dialog, which) -> stopScanSession())
                    .setOnCancelListener(dialog -> launchNextScanner())
                    .show();
            status.setText("QR خوانده شد، اما در فهرست سفارش پیدا نشد.");
            return;
        }

        String details = pieceDetails(piece, raw);
        if (piece.optBoolean("alreadyDelivered", false)) {
            new AlertDialog.Builder(this)
                    .setTitle("این قطعه قبلاً تحویل شده است")
                    .setMessage(details + "\n\nاین قطعه دوباره ثبت نمی‌شود.")
                    .setPositiveButton("رفتن به قطعهٔ بعدی", (dialog, which) -> launchNextScanner())
                    .setNegativeButton("توقف", (dialog, which) -> stopScanSession())
                    .setOnCancelListener(dialog -> launchNextScanner())
                    .show();
            status.setText("قطعه قبلاً تحویل شده؛ منتظر انتخاب شما هستم.");
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("تأیید قطعهٔ شناسایی‌شده")
                .setMessage(details + "\n\nآیا این قطعه را تأیید و در فهرست تیک بزنم؟")
                .setPositiveButton("تأیید و ثبت تیک", (dialog, which) -> confirmScannedPiece(piece))
                .setNegativeButton("اسکن مجدد", (dialog, which) -> launchNextScanner())
                .setNeutralButton("توقف", (dialog, which) -> stopScanSession())
                .setOnCancelListener(dialog -> launchNextScanner())
                .show();
        status.setText("قطعه شناسایی شد؛ برای ثبت، تأیید شما لازم است.");
    }

    private String pieceDetails(JSONObject piece, String raw) {
        StringBuilder text = new StringBuilder();
        appendDetail(text, "نام قطعه", piece.optString("title"));
        appendDetail(text, "ابعاد", piece.optString("size") + " میلی‌متر");
        appendDetail(text, "کد قاب", piece.optString("frame"));
        appendDetail(text, "رنگ", piece.optString("color"));
        appendDetail(text, "ضخامت", piece.optString("thick"));
        String seq = piece.optString("seq");
        String qty = piece.optString("qty");
        if (!seq.isEmpty() || !qty.isEmpty()) appendDetail(text, "شماره قطعه", seq + " از " + qty);
        appendDetail(text, "شماره ورق", piece.optString("sheet"));
        text.append("\\nکد QR خوانده‌شده:\\n").append(raw);
        return text.toString();
    }

    private void appendDetail(StringBuilder text, String label, String value) {
        if (value == null || value.trim().isEmpty()) return;
        if (text.length() > 0) text.append('\\n');
        text.append(label).append(": ").append(value.trim());
    }

    private void confirmScannedPiece(JSONObject piece) {
        final String raw = pendingRawQr;
        if (raw == null || raw.trim().isEmpty() || !scanSessionActive || webView == null) {
            onScanFeedback("جلسهٔ اسکن فعال نیست؛ دوباره اسکن را شروع کنید.", false);
            stopScanSession();
            return;
        }
        status.setText("در حال ثبت قطعه در فهرست سفارش...");
        webView.deliverQr(raw, outcome -> {
            if (!scanSessionActive || isFinishing() || isDestroyed()) return;
            String result = parseJavascriptString(outcome);
            if ("complete".equals(result)) {
                stopScanSession();
                status.setText("تمام قطعات سفارش تحویل شده‌اند.");
                status.setTextColor(Color.rgb(27, 119, 68));
                new AlertDialog.Builder(this)
                        .setTitle("تحویل سفارش کامل شد")
                        .setMessage("آخرین قطعه تأیید و ثبت شد. تمام قطعات این سفارش تیک خورده‌اند.")
                        .setPositiveButton("باشه", null)
                        .show();
            } else if ("accepted".equals(result)) {
                String title = piece.optString("title", "قطعه");
                status.setText("✓ ثبت شد: " + title + " — اسکن قطعهٔ بعدی");
                status.setTextColor(Color.rgb(27, 119, 68));
                pendingRawQr = null;
                launchNextScanner();
            } else {
                status.setText("ثبت قطعه انجام نشد؛ QR نامعتبر یا قبلاً ثبت شده است.");
                status.setTextColor(Color.rgb(174, 45, 45));
                new AlertDialog.Builder(this)
                        .setTitle("قطعه ثبت نشد")
                        .setMessage("وضعیت سفارش تغییر نکرد. دوباره اسکن کنید یا اسکن پیوسته را متوقف کنید.")
                        .setPositiveButton("اسکن مجدد", (dialog, which) -> launchNextScanner())
                        .setNegativeButton("توقف", (dialog, which) -> stopScanSession())
                        .setOnCancelListener(dialog -> launchNextScanner())
                        .show();
            }
        });
    }

    @Override
    public void onReceiptRequested(String json) {
        runOnUiThread(() -> beginReceiptExport(json));
    }

    @Override
    public void onScanFeedback(String message, boolean success) {
        runOnUiThread(() -> {
            status.setText(message);
            status.setTextColor(success ? Color.rgb(27, 119, 68) : Color.rgb(174, 45, 45));
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        });
    }

    private void beginReceiptExport(String json) {
        ReceiptValidator.Validation validation = ReceiptValidator.validate(json);
        if (!validation.valid) {
            onScanFeedback(validation.message, false);
            return;
        }
        if (validation.partial) {
            new AlertDialog.Builder(this)
                    .setTitle("تحویل ناقص")
                    .setMessage("بخشی از قطعات هنوز تحویل نشده است. رسید تحویل ناقص ذخیره شود؟")
                    .setNegativeButton("بازگشت", null)
                    .setPositiveButton("ذخیره رسید", (dialog, which) -> chooseReceiptLocation(json))
                    .show();
        } else {
            chooseReceiptLocation(json);
        }
    }

    private void chooseReceiptLocation(String json) {
        pendingReceipt = json;
        String fileName = "AVENZA_ERP_Receipt_" + receiptOrderNumber(json) + "_"
                + receiptId(json) + ".json";
        receiptPicker.launch(fileName);
    }

    private String receiptOrderNumber(String json) {
        try {
            JSONObject order = new JSONObject(json).optJSONObject("order");
            if (order != null) {
                for (String key : new String[]{"order_number", "order_no", "number", "no", "id"}) {
                    String value = order.optString(key, "").trim();
                    if (!value.isEmpty()) return safeFilePart(value);
                }
            }
        } catch (Exception ignored) {
            // The receipt has already been validated; use a neutral filename if order metadata lacks a number.
        }
        return "ORDER";
    }

    private String receiptId(String json) {
        try {
            String id = new JSONObject(json).optString("receipt_id", "RECEIPT");
            return safeFilePart(id);
        } catch (Exception ignored) {
            return "RECEIPT";
        }
    }

    private String safeFilePart(String value) {
        String safe = value.replaceAll("[^A-Za-z0-9._-]", "_");
        return safe.isEmpty() ? "UNKNOWN" : safe;
    }

    private void writeReceipt(Uri uri) {
        if (uri == null) {
            pendingReceipt = null;
            return;
        }
        String json = pendingReceipt;
        pendingReceipt = null;
        status.setText("در حال ذخیره رسید...");
        ioExecutor.execute(() -> {
            try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IllegalStateException("Output stream unavailable");
                output.write(json.getBytes(StandardCharsets.UTF_8));
                runOnUiThread(() -> {
                    status.setText("رسید با موفقیت ذخیره شد.");
                    Toast.makeText(this, "رسید تحویل ذخیره شد.", Toast.LENGTH_LONG).show();
                });
            } catch (Exception exception) {
                runOnUiThread(() -> showError("ذخیره رسید ناموفق بود. محل دیگری انتخاب کنید."));
            }
        });
    }

    private void showError(String message) {
        String text = message == null || message.trim().isEmpty()
                ? "بارگذاری فایل ناموفق بود." : message;
        status.setText(text);
        new AlertDialog.Builder(this).setMessage(text).setPositiveButton("باشه", null).show();
    }

    @Override
    protected void onDestroy() {
        scanSessionActive = false;
        if (webView != null) {
            webView.removeJavascriptInterface("AndroidDeliveryBridge");
            webView.destroy();
        }
        ioExecutor.shutdown();
        super.onDestroy();
    }
}
