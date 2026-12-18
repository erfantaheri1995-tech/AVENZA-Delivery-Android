package com.avanza.delivery;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.annotation.OptIn;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@OptIn(markerClass = ExperimentalGetImage.class)
public final class ScannerActivity extends AppCompatActivity {
    public static final String EXTRA_RAW_QR = "com.avanza.delivery.RAW_QR";
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean resultSent = new AtomicBoolean(false);
    private PreviewView previewView;
    private TextView status;
    private BarcodeScanner scanner;
    private ToneGenerator toneGenerator;
    private ActivityResultLauncher<String> permissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        permissionLauncher = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) startCamera();
                    else showPermissionDenied();
                });
        createContent();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestCameraPermission();
        }
    }

    private void createContent() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        previewView = new PreviewView(this);
        previewView.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        root.addView(previewView, new FrameLayout.LayoutParams(-1, -1));

        View scanFrame = new View(this);
        scanFrame.setBackgroundResource(R.drawable.scan_frame);
        FrameLayout.LayoutParams frameParams = new FrameLayout.LayoutParams(
                (int) (getResources().getDisplayMetrics().widthPixels * 0.76f),
                (int) (getResources().getDisplayMetrics().widthPixels * 0.76f),
                Gravity.CENTER);
        root.addView(scanFrame, frameParams);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(24, 20, 24, 24);
        panel.setBackgroundColor(0xCC111827);
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(17);
        status.setGravity(Gravity.CENTER);
        status.setText("کد QR قطعه را داخل قاب قرار دهید.");
        panel.addView(status);
        Button stop = new Button(this);
        stop.setText("توقف اسکن و بازگشت");
        stop.setOnClickListener(v -> finish());
        panel.addView(stop);
        root.addView(panel, panelParams);
        setContentView(root);
    }

    private void requestCameraPermission() {
        if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            new AlertDialog.Builder(this)
                    .setTitle("اجازه استفاده از دوربین")
                    .setMessage("برای خواندن QR قطعات، دسترسی دوربین لازم است. تصویر در دستگاه پردازش می‌شود.")
                    .setNegativeButton("بازگشت", (dialog, which) -> finish())
                    .setPositiveButton("ادامه", (dialog, which) ->
                            permissionLauncher.launch(Manifest.permission.CAMERA))
                    .show();
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void showPermissionDenied() {
        status.setText("دسترسی دوربین رد شد. برای اسکن، مجوز دوربین را در تنظیمات فعال کنید.");
        Toast.makeText(this, "اجازه دسترسی به دوربین داده نشد.", Toast.LENGTH_LONG).show();
    }

    private void startCamera() {
        status.setText("در حال آماده‌سازی دوربین...");
        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build();
        scanner = BarcodeScanning.getClient(options);
        ListenableFuture<ProcessCameraProvider> providerFuture = ProcessCameraProvider.getInstance(this);
        providerFuture.addListener(() -> {
            try {
                ProcessCameraProvider provider = providerFuture.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor, this::analyze);
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
                status.setText("کد QR قطعه را داخل قاب قرار دهید.");
            } catch (Exception exception) {
                status.setText("دوربین در دسترس نیست یا راه‌اندازی نشد.");
                Toast.makeText(this, "دوربین در دسترس نیست.", Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyze(ImageProxy proxy) {
        if (resultSent.get()) {
            proxy.close();
            return;
        }
        android.media.Image mediaImage = proxy.getImage();
        if (mediaImage == null) {
            proxy.close();
            return;
        }
        InputImage image = InputImage.fromMediaImage(mediaImage, proxy.getImageInfo().getRotationDegrees());
        scanner.process(image)
                .addOnSuccessListener(barcodes -> {
                    for (Barcode barcode : barcodes) {
                        String rawValue = barcode.getRawValue();
                        if (rawValue != null && !rawValue.isEmpty() && resultSent.compareAndSet(false, true)) {
                            onQrFound(rawValue);
                            break;
                        }
                    }
                })
                .addOnFailureListener(error -> runOnUiThread(() ->
                        status.setText("خواندن QR ناموفق بود؛ دوربین را روی کد ثابت نگه دارید.")))
                .addOnCompleteListener(task -> proxy.close());
    }

    private void onQrFound(String rawValue) {
        runOnUiThread(() -> {
            status.setText("QR خوانده شد؛ صدای تأیید پخش شد.");
            playScanBeep();
            Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(90, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(90);
                }
            }
            setResult(RESULT_OK, getIntent().putExtra(EXTRA_RAW_QR, rawValue));
            previewView.postDelayed(this::finish, 500);
        });
    }

    private void playScanBeep() {
        try {
            if (toneGenerator == null) {
                toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 100);
            }
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 190);
        } catch (RuntimeException ignored) {
            // Haptics and the on-screen confirmation remain available if audio is unavailable.
        }
    }

    @Override
    protected void onDestroy() {
        if (scanner != null) scanner.close();
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
        cameraExecutor.shutdown();
        super.onDestroy();
    }
}
