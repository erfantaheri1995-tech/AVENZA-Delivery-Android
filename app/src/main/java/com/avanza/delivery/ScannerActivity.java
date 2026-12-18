package com.avanza.delivery;

import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.common.moduleinstall.InstallStatusListener;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

public final class ScannerActivity extends AppCompatActivity {
    private static final String TAG = "AvenzaQrScanner";
    public static final String EXTRA_RAW_QR = "com.avanza.delivery.RAW_QR";

    private GmsBarcodeScanner scanner;
    private ModuleInstallClient moduleInstallClient;
    private InstallStatusListener installStatusListener;
    private ToneGenerator toneGenerator;
    private TextView status;
    private Button retryButton;

    private boolean busy;
    private boolean installPending;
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
        status.setText("در حال آماده‌سازی اسکنر گوگل...");
        status.setTextColor(Color.WHITE);
        status.setTextSize(17);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 12, 0, 24);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        retryButton = new Button(this);
        retryButton.setText("تلاش مجدد");
        retryButton.setOnClickListener(v -> startScan());
        retryButton.setVisibility(View.GONE);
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
        moduleInstallClient = ModuleInstall.getClient(this);
    }

    private void startScan() {
        if (busy || scanStarted || resultSent || isFinishing() || isDestroyed()) return;

        busy = true;
        retryButton.setVisibility(View.GONE);

        int playServicesStatus = GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(this);
        if (playServicesStatus != com.google.android.gms.common.ConnectionResult.SUCCESS) {
            busy = false;
            String detail = GoogleApiAvailability.getInstance().getErrorString(playServicesStatus);
            showScannerError("Google Play services آماده نیست (کد "
                    + playServicesStatus + "): " + detail
                    + "\nآن را به‌روزرسانی یا فعال کنید و دوباره تلاش کنید.");
            return;
        }

        status.setText("در حال بررسی آماده‌بودن ماژول اسکن...");
        moduleInstallClient.areModulesAvailable(scanner)
                .addOnSuccessListener(availability -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (availability.areModulesAvailable()) {
                        busy = false;
                        launchGoogleScanner();
                    } else {
                        requestScannerModuleInstall();
                    }
                })
                .addOnFailureListener(error -> {
                    if (isFinishing() || isDestroyed()) return;
                    Log.w(TAG, "Module availability check failed; requesting install", error);
                    requestScannerModuleInstall();
                });
    }

    private void requestScannerModuleInstall() {
        if (isFinishing() || isDestroyed() || installPending) return;

        status.setText("ماژول اسکن گوگل روی گوشی نصب نیست؛ در حال دانلود و آماده‌سازی...");
        installPending = true;

        installStatusListener = update -> {
            if (isFinishing() || isDestroyed()) return;

            int state = update.getInstallState();
            ModuleInstallStatusUpdate.ProgressInfo progress = update.getProgressInfo();

            if (state == ModuleInstallStatusUpdate.InstallState.STATE_PENDING) {
                status.setText("درخواست دانلود ماژول اسکن ثبت شد...");
            } else if (state == ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOADING) {
                if (progress != null && progress.getTotalBytesToDownload() > 0) {
                    int percent = (int) (progress.getBytesDownloaded() * 100L
                            / progress.getTotalBytesToDownload());
                    status.setText("در حال دانلود ماژول اسکن گوگل: " + percent + "٪");
                } else {
                    status.setText("در حال دانلود ماژول اسکن گوگل...");
                }
            } else if (state == ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOAD_PAUSED) {
                status.setText("دانلود ماژول اسکن موقتاً متوقف شده؛ اتصال اینترنت را بررسی کنید.");
            } else if (state == ModuleInstallStatusUpdate.InstallState.STATE_INSTALLING) {
                status.setText("دانلود کامل شد؛ در حال نصب ماژول اسکن...");
            } else if (state == ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED) {
                installPending = false;
                unregisterInstallListener();
                busy = false;
                launchGoogleScanner();
            } else if (state == ModuleInstallStatusUpdate.InstallState.STATE_FAILED) {
                installPending = false;
                unregisterInstallListener();
                busy = false;
                showScannerError("نصب ماژول اسکن گوگل ناموفق بود. کد خطا: "
                        + update.getErrorCode()
                        + "\nاتصال اینترنت و فضای خالی دستگاه را بررسی کنید.");
            } else if (state == ModuleInstallStatusUpdate.InstallState.STATE_CANCELED) {
                installPending = false;
                unregisterInstallListener();
                busy = false;
                showScannerError("دانلود ماژول اسکن گوگل لغو شد. برای تلاش دوباره دکمهٔ تلاش مجدد را بزنید.");
            }
        };

        ModuleInstallRequest request = ModuleInstallRequest.newBuilder()
                .addApi(scanner)
                .setListener(installStatusListener)
                .build();

        moduleInstallClient.installModules(request)
                .addOnSuccessListener(response -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (response.areModulesAlreadyInstalled()) {
                        installPending = false;
                        unregisterInstallListener();
                        busy = false;
                        launchGoogleScanner();
                    } else {
                        status.setText("درخواست نصب ثبت شد؛ منتظر تکمیل دانلود ماژول اسکن گوگل هستیم...");
                        // installModules() only acknowledges the request. The listener above
                        // starts the scanner only after STATE_COMPLETED.
                    }
                })
                .addOnFailureListener(error -> {
                    installPending = false;
                    unregisterInstallListener();
                    busy = false;
                    Log.e(TAG, "Unable to install Google Code Scanner module", error);
                    showScannerError(formatGoogleError("دریافت ماژول اسکن گوگل ناموفق بود", error));
                });
    }

    private void launchGoogleScanner() {
        if (scanStarted || resultSent || isFinishing() || isDestroyed()) return;

        busy = false;
        scanStarted = true;
        retryButton.setVisibility(View.GONE);
        status.setText("اسکنر آماده است؛ QR قطعه را مقابل دوربین بگیرید.");

        try {
            scanner.startScan()
                    .addOnSuccessListener(barcode -> {
                        scanStarted = false;
                        String raw = barcode == null ? null : barcode.getRawValue();
                        if (raw == null || raw.trim().isEmpty()) {
                            raw = barcode == null ? null : barcode.getDisplayValue();
                        }
                        if (raw == null || raw.trim().isEmpty()) {
                            showScannerError("اسکنر باز شد، اما متن QR دریافت نشد. دوباره تلاش کنید.");
                            return;
                        }
                        onQrFound(raw);
                    })
                    .addOnCanceledListener(() -> {
                        scanStarted = false;
                        if (!resultSent && !isFinishing() && !isDestroyed()) {
                            setResult(RESULT_CANCELED);
                            finish();
                        }
                    })
                    .addOnFailureListener(error -> {
                        scanStarted = false;
                        Log.e(TAG, "Google Code Scanner startScan failed", error);
                        showScannerError(formatGoogleError("اجرای اسکنر گوگل ناموفق بود", error));
                    });
        } catch (RuntimeException error) {
            scanStarted = false;
            Log.e(TAG, "Google Code Scanner threw while starting", error);
            showScannerError(formatGoogleError("باز کردن اسکنر گوگل ناموفق بود", error));
        }
    }

    private String formatGoogleError(String prefix, Exception error) {
        StringBuilder message = new StringBuilder(prefix);
        if (error instanceof MlKitException) {
            int code = ((MlKitException) error).getErrorCode();
            message.append("\nکد ML Kit: ").append(code);
            if (code == MlKitException.CODE_SCANNER_UNAVAILABLE) {
                message.append(" — ماژول رابط اسکن هنوز در دسترس نیست؛ دانلود آن کامل نشده است.");
            } else if (code == MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD) {
                message.append(" — نسخهٔ Google Play services قدیمی است.");
            } else if (code == MlKitException.CODE_SCANNER_CAMERA_PERMISSION_NOT_GRANTED) {
                message.append(" — مجوز دوربین برای Google Play services فراهم نیست.");
            } else if (code == MlKitException.CODE_SCANNER_PIPELINE_INITIALIZATION_ERROR) {
                message.append(" — راه‌اندازی موتور تشخیص ناموفق بود.");
            } else if (code == MlKitException.CODE_SCANNER_PIPELINE_INFERENCE_ERROR) {
                message.append(" — پردازش تصویر برای تشخیص QR ناموفق بود.");
            }
        } else {
            message.append("\n").append(error.getClass().getSimpleName());
            String detail = error.getLocalizedMessage();
            if (detail != null && !detail.trim().isEmpty()) {
                message.append(": ").append(detail.trim());
            }
        }
        return message.toString();
    }

    private void showScannerError(String message) {
        if (isFinishing() || isDestroyed()) return;
        busy = false;
        installPending = false;
        scanStarted = false;
        status.setText(message);
        retryButton.setVisibility(View.VISIBLE);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void unregisterInstallListener() {
        if (moduleInstallClient != null && installStatusListener != null) {
            moduleInstallClient.unregisterListener(installStatusListener);
            installStatusListener = null;
        }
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
        unregisterInstallListener();
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
        super.onDestroy();
    }
}
