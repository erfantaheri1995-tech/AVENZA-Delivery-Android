package com.avanza.delivery;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.camera2.CaptureRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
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
import androidx.camera.camera2.interop.Camera2CameraControl;
import androidx.camera.camera2.interop.ExperimentalCamera2Interop;
import androidx.camera.camera2.interop.CaptureRequestOptions;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.MeteringPoint;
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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@OptIn(markerClass = {ExperimentalGetImage.class, ExperimentalCamera2Interop.class})
public final class ScannerActivity extends AppCompatActivity {
    public static final String EXTRA_RAW_QR = "com.avanza.delivery.RAW_QR";

    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean resultSent = new AtomicBoolean(false);
    private final AtomicBoolean processingFrame = new AtomicBoolean(false);

    private PreviewView previewView;
    private TextView status;
    private BarcodeScanner scanner;
    private ToneGenerator toneGenerator;
    private Camera boundCamera;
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
        previewView.setImplementationMode(PreviewView.ImplementationMode.PERFORMANCE);
        previewView.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                focusAt(event.getX(), event.getY());
            }
            return true;
        });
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
        status.setText("در حال آماده‌سازی فوکوس خودکار...");
        panel.addView(status);

        TextView hint = new TextView(this);
        hint.setTextColor(0xFFE5E7EB);
        hint.setTextSize(13);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 6, 0, 4);
        hint.setText("QR را داخل قاب نگه دارید؛ برای فوکوس دستی روی تصویر ضربه بزنید.");
        panel.addView(hint);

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
        status.setText("در حال آماده‌سازی دوربین و فوکوس خودکار...");
        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build();
        scanner = BarcodeScanning.getClient(options);

        ListenableFuture<ProcessCameraProvider> providerFuture = ProcessCameraProvider.getInstance(this);
        providerFuture.addListener(() -> {
            try {
                ProcessCameraProvider provider = providerFuture.get();

                Preview preview = new Preview.Builder()
                        .setTargetResolution(new Size(1280, 720))
                        .build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setTargetResolution(new Size(1280, 720))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor, this::analyze);

                provider.unbindAll();
                boundCamera = provider.bindToLifecycle(
                        this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);

                enableContinuousAutoFocus();
                previewView.post(() -> focusAt(
                        previewView.getWidth() / 2f, previewView.getHeight() / 2f));

                status.setText("دوربین فعال است؛ QR را داخل قاب قرار دهید.");
            } catch (Exception exception) {
                status.setText("راه‌اندازی دوربین یا فوکوس خودکار ناموفق بود.");
                Toast.makeText(this, "دوربین در دسترس نیست یا راه‌اندازی نشد.", Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void enableContinuousAutoFocus() {
        if (boundCamera == null) return;
        try {
            CaptureRequestOptions captureOptions = new CaptureRequestOptions.Builder()
                    .setCaptureRequestOption(
                            CaptureRequest.CONTROL_AF_MODE,
                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    .build();
            Camera2CameraControl.from(boundCamera.getCameraControl())
                    .setCaptureRequestOptions(captureOptions);
        } catch (Exception ignored) {
            // Some camera implementations do not expose this Camera2 control.
            // The CameraX focus/metering request below remains enabled.
        }
    }

    private void focusAt(float x, float y) {
        Camera camera = boundCamera;
        if (camera == null || previewView == null
                || previewView.getWidth() == 0 || previewView.getHeight() == 0) {
            return;
        }
        try {
            MeteringPoint point = previewView.getMeteringPointFactory()
                    .createPoint(x, y, 0.20f);
            FocusMeteringAction action = new FocusMeteringAction.Builder(
                    point, FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE)
                    .setAutoCancelDuration(5, TimeUnit.SECONDS)
                    .build();
            camera.getCameraControl().startFocusAndMetering(action);
        } catch (Exception ignored) {
            // Keep scanning even on devices with limited focus-metering support.
        }
    }

    private void analyze(ImageProxy proxy) {
        if (resultSent.get() || !processingFrame.compareAndSet(false, true)) {
            proxy.close();
            return;
        }

        android.media.Image mediaImage = proxy.getImage();
        if (mediaImage == null) {
            processingFrame.set(false);
            proxy.close();
            return;
        }

        try {
            InputImage image = InputImage.fromMediaImage(
                    mediaImage, proxy.getImageInfo().getRotationDegrees());

            scanner.process(image)
                    .addOnSuccessListener(barcodes -> {
                        if (resultSent.get()) return;
                        for (Barcode barcode : barcodes) {
                            String rawValue = barcode.getRawValue();
                            if (rawValue != null && !rawValue.trim().isEmpty()
                                    && resultSent.compareAndSet(false, true)) {
                                onQrFound(rawValue);
                                break;
                            }
                        }
                    })
                    .addOnFailureListener(error -> runOnUiThread(() -> {
                        if (!resultSent.get() && !isFinishing() && !isDestroyed()) {
                            status.setText("در حال خواندن تصویر؛ QR را واضح و داخل قاب نگه دارید.");
                        }
                    }))
                    .addOnCompleteListener(task -> {
                        processingFrame.set(false);
                        proxy.close();
                    });
        } catch (Exception exception) {
            processingFrame.set(false);
            proxy.close();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    status.setText("پردازش تصویر دوربین ناموفق بود؛ دوربین را دوباره روبه‌روی QR بگیرید.");
                }
            });
        }
    }

    private void onQrFound(String rawValue) {
        runOnUiThread(() -> {
            status.setText("QR شناسایی شد؛ در حال نمایش مشخصات قطعه...");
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

            setResult(RESULT_OK, getIntent().putExtra(EXTRA_RAW_QR, rawValue));
            previewView.postDelayed(this::finish, 250);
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
        boundCamera = null;
        if (scanner != null) {
            scanner.close();
            scanner = null;
        }
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
        cameraExecutor.shutdown();
        super.onDestroy();
    }
}
