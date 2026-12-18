package com.avanza.delivery;

import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.tasks.Task;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

public final class ScannerActivity extends AppCompatActivity {
    public static final String EXTRA_RAW_QR = "com.avanza.delivery.RAW_QR";

    private GmsBarcodeScanner scanner;
    private ToneGenerator toneGenerator;
    private TextView status;
    private Button retryButton;
    private boolean scanStarted;
    private boolean resultSent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createContent();
        configureScanner();
        startScan();
    }

    private void createContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(32, 32, 32, 32);
        root.setBackgroundColor(Color.rgb(17, 24, 39));

        TextView title = new TextView(this);
        title.setText("اسکن خودکار QR قطعه");
        title.setTextColor(Color.WHITE);
        title.setTextSize(23);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 20);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setText("اسکنر هوشمند گوگل در حال آماده‌سازی است...");
        status.setTextColor(Color.WHITE);
        status.setTextSize(17);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 12, 0, 24);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        retryButton = new Button(this);
        retryButton.setText("تلاش مجدد برای باز کردن اسکنر");
        retryButton.setOnClickListener(v -> startScan());
        retryButton.setVisibility(android.view.View.GONE);
        root.addView(retryButton, new LinearLayout.LayoutParams(-1, -2));

        Button stop = new Button(this);
        stop.setText("توقف اسکن و بازگشت");
        stop.setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        root.addView(stop, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
    }

    private void configureScanner() {
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build();
        scanner = GmsBarcodeScanning.getClient(this, options);
    }

    private void startScan() {
        if (scanStarted || resultSent || isFinishing() || isDestroyed()) return;
        scanStarted = true;
        retryButton.setVisibility(android.view.View.GONE);
        status.setText("اسکنر گوگل باز می‌شود؛ QR را مقابل دوربین بگیرید.");
        try {
            Task<Barcode> task = scanner.startScan();
            task.addOnSuccessListener(this, barcode -> {
                scanStarted = false;
                String raw = barcode == null ? null : barcode.getRawValue();
                if (raw == null || raw.trim().isEmpty()) {
                    raw = barcode == null ? null : barcode.getDisplayValue();
                }
                if (raw == null || raw.trim().isEmpty()) {
                    showScannerError("کد پیدا شد، اما محتوای قابل‌خواندن دریافت نشد. دوباره اسکن کنید.");
                    return;
                }
                onQrFound(raw);
            });
            task.addOnCanceledListener(this, () -> {
                scanStarted = false;
                if (!resultSent) {
                    setResult(RESULT_CANCELED);
                    finish();
                }
            });
            task.addOnFailureListener(this, error -> {
                scanStarted = false;
                showScannerError("اسکنر گوگل اجرا نشد. اتصال و به‌روز بودن Google Play services را بررسی کنید.");
            });
        } catch (RuntimeException error) {
            scanStarted = false;
            showScannerError("باز کردن اسکنر گوگل ناموفق بود. Google Play services باید فعال و به‌روز باشد.");
        }
    }

    private void showScannerError(String message) {
        if (isFinishing() || isDestroyed()) return;
        status.setText(message);
        retryButton.setVisibility(android.view.View.VISIBLE);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void onQrFound(String rawValue) {
        if (resultSent || isFinishing() || isDestroyed()) return;
        resultSent = true;
        playScanBeep();

        Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(
                        90, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(90);
            }
        }

        status.setText("QR خوانده شد؛ مشخصات قطعه در حال بررسی است...");
        setResult(RESULT_OK, getIntent().putExtra(EXTRA_RAW_QR, rawValue));
        finish();
    }

    private void playScanBeep() {
        try {
            if (toneGenerator == null) {
                toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 100);
            }
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 190);
        } catch (RuntimeException ignored) {
            // The haptic and confirmation flow remain available if audio is unavailable.
        }
    }

    @Override
    protected void onDestroy() {
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
        super.onDestroy();
    }
}
