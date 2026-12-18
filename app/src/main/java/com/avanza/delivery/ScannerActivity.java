package com.avanza.delivery;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.camera2.CaptureRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.camera2.interop.Camera2CameraControl;
import androidx.camera.camera2.interop.CaptureRequestOptions;
import androidx.camera.camera2.interop.ExperimentalCamera2Interop;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.Preview;
import androidx.camera.core.ZoomState;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@OptIn(markerClass = {ExperimentalGetImage.class, ExperimentalCamera2Interop.class})
public final class ScannerActivity extends AppCompatActivity {
    private static final String TAG = "AvenzaQrScanner";
    public static final String EXTRA_RAW_QR = "com.avanza.delivery.RAW_QR";
    private static final Size ANALYSIS_SIZE = new Size(1920, 1080);

    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean processingFrame = new AtomicBoolean(false);
    private final AtomicBoolean resultSent = new AtomicBoolean(false);

    private PreviewView previewView;
    private TextView status;
    private Button retryButton;
    private Button torchButton;
    private BarcodeScanner barcodeScanner;
    private ToneGenerator toneGenerator;
    private Camera boundCamera;
    private ProcessCameraProvider cameraProvider;
    private ImageAnalysis imageAnalysis;
    private ActivityResultLauncher<String> permissionLauncher;
    private ScaleGestureDetector scaleGestureDetector;

    private boolean torchEnabled;
    private boolean scalingGesture;
    private String previousCandidate;
    private int consecutiveCandidateFrames;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        startCamera();
                    } else {
                        showPermissionDenied();
                    }
                });

        createContent();
        if (hasCameraPermission()) {
            startCamera();
        } else {
            requestCameraPermission();
        }
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void createContent() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        previewView = new PreviewView(this);
        previewView.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        previewView.setImplementationMode(PreviewView.ImplementationMode.PERFORMANCE);
        scaleGestureDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    private float startZoom = 1f;

                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        scalingGesture = true;
                        startZoom = getCurrentZoom();
                        return boundCamera != null;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        setZoom(startZoom * detector.getScaleFactor());
                        return true;
                    }
                });
        previewView.setOnTouchListener((view, event) -> {
            scaleGestureDetector.onTouchEvent(event);
            if (event.getAction() == MotionEvent.ACTION_UP) {
                if (!scalingGesture) {
                    focusAt(event.getX(), event.getY());
                }
                scalingGesture = false;
            }
            return true;
        });
        root.addView(previewView, new FrameLayout.LayoutParams(-1, -1));

        View scanFrame = new View(this);
        scanFrame.setBackgroundResource(R.drawable.scan_frame);
        int frameSize = (int) (getResources().getDisplayMetrics().widthPixels * 0.76f);
        FrameLayout.LayoutParams frameParams = new FrameLayout.LayoutParams(
                frameSize, frameSize, Gravity.CENTER);
        frameParams.bottomMargin = (int) (getResources().getDisplayMetrics().heightPixels * 0.06f);
        root.addView(scanFrame, frameParams);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(18, 12, 18, 16);
        panel.setBackgroundColor(0xE6111827);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                -1, -2, Gravity.BOTTOM);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setText("در حال آماده‌سازی دوربین و موتور تشخیص QR...");
        panel.addView(status, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = new TextView(this);
        hint.setTextColor(0xFFE5E7EB);
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 5, 0, 6);
        hint.setText("QR را داخل قاب نگه دارید؛ برای فوکوس ضربه بزنید و برای زوم دو انگشت را باز کنید.");
        panel.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        torchButton = new Button(this);
        torchButton.setText("چراغ‌قوه");
        torchButton.setOnClickListener(v -> toggleTorch());
        controls.addView(torchButton, new LinearLayout.LayoutParams(0, -2, 1));

        Button zoomOut = new Button(this);
        zoomOut.setText("− زوم");
        zoomOut.setOnClickListener(v -> setZoom(getCurrentZoom() / 1.35f));
        controls.addView(zoomOut, new LinearLayout.LayoutParams(0, -2, 1));

        Button zoomIn = new Button(this);
        zoomIn.setText("+ زوم");
        zoomIn.setOnClickListener(v -> setZoom(getCurrentZoom() * 1.35f));
        controls.addView(zoomIn, new LinearLayout.LayoutParams(0, -2, 1));
        panel.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        retryButton = new Button(this);
        retryButton.setText("راه‌اندازی مجدد دوربین");
        retryButton.setVisibility(View.GONE);
        retryButton.setOnClickListener(v -> {
            if (hasCameraPermission()) startCamera();
            else requestCameraPermission();
        });
        panel.addView(retryButton, new LinearLayout.LayoutParams(-1, -2));

        Button stop = new Button(this);
        stop.setText("توقف اسکن و بازگشت");
        stop.setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        panel.addView(stop, new LinearLayout.LayoutParams(-1, -2));

        root.addView(panel, panelParams);
        setContentView(root);
    }

    private void requestCameraPermission() {
        if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            new AlertDialog.Builder(this)
                    .setTitle("اجازه استفاده از دوربین")
                    .setMessage("برای خواندن QR قطعات، دسترسی دوربین لازم است. تمام پردازش تصویر داخل همین گوشی انجام می‌شود.")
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
        retryButton.setVisibility(View.VISIBLE);
        Toast.makeText(this, "اجازه دسترسی به دوربین داده نشد.", Toast.LENGTH_LONG).show();
    }

    private void startCamera() {
        if (isFinishing() || isDestroyed()) return;
        retryButton.setVisibility(View.GONE);
        status.setText("در حال آماده‌سازی دوربین...");
        try {
            if (barcodeScanner != null) {
                barcodeScanner.close();
                barcodeScanner = null;
            }
            ListenableFuture<ProcessCameraProvider> providerFuture =
                    ProcessCameraProvider.getInstance(this);
            providerFuture.addListener(() -> {
                if (isFinishing() || isDestroyed()) return;
                try {
                    cameraProvider = providerFuture.get();
                    cameraProvider.unbindAll();

                    Preview preview = new Preview.Builder()
                            .setTargetResolution(ANALYSIS_SIZE)
                            .build();
                    preview.setSurfaceProvider(previewView.getSurfaceProvider());

                    imageAnalysis = new ImageAnalysis.Builder()
                            .setTargetResolution(ANALYSIS_SIZE)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build();
                    imageAnalysis.setAnalyzer(cameraExecutor, this::analyzeFrame);

                    boundCamera = cameraProvider.bindToLifecycle(
                            this,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalysis);

                    enableContinuousAutoFocus();
                    previewView.post(() -> focusAt(
                            previewView.getWidth() / 2f,
                            previewView.getHeight() / 2f));
                    configureBundledScanner();

                    boolean hasFlash = boundCamera.getCameraInfo().hasFlashUnit();
                    torchButton.setEnabled(hasFlash);
                    torchButton.setText(hasFlash ? "چراغ‌قوه خاموش" : "بدون چراغ‌قوه");
                    status.setText("اسکنر داخلی آماده است؛ QR را داخل قاب قرار دهید.");
                } catch (Exception error) {
                    Log.e(TAG, "Camera initialization failed", error);
                    showScannerError("راه‌اندازی دوربین ناموفق بود: " + safeError(error));
                }
            }, ContextCompat.getMainExecutor(this));
        } catch (RuntimeException error) {
            Log.e(TAG, "Unable to request camera provider", error);
            showScannerError("دسترسی به دوربین ممکن نشد: " + safeError(error));
        }
    }

    private void configureBundledScanner() {
        float maxZoom = getMaxZoomRatio();
        ZoomSuggestionOptions zoomOptions = new ZoomSuggestionOptions.Builder(zoomRatio -> {
            Camera camera = boundCamera;
            if (camera == null || isFinishing() || isDestroyed()) return false;
            float limit = getMaxZoomRatio();
            float target = Math.max(1.0f, Math.min(zoomRatio, limit));
            try {
                camera.getCameraControl().setZoomRatio(target);
                return true;
            } catch (RuntimeException error) {
                Log.w(TAG, "ML Kit auto-zoom request was rejected", error);
                return false;
            }
        }).setMaxSupportedZoomRatio(maxZoom).build();

        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAllPotentialBarcodes()
                .setZoomSuggestionOptions(zoomOptions)
                .build();
        barcodeScanner = BarcodeScanning.getClient(options);
    }

    private float getMaxZoomRatio() {
        Camera camera = boundCamera;
        if (camera == null) return 1.0f;
        ZoomState zoomState = camera.getCameraInfo().getZoomState().getValue();
        return zoomState == null ? 1.0f : Math.max(1.0f, zoomState.getMaxZoomRatio());
    }

    private float getCurrentZoom() {
        Camera camera = boundCamera;
        if (camera == null) return 1.0f;
        ZoomState zoomState = camera.getCameraInfo().getZoomState().getValue();
        return zoomState == null ? 1.0f : zoomState.getZoomRatio();
    }

    private void setZoom(float requestedZoom) {
        Camera camera = boundCamera;
        if (camera == null) return;
        float maxZoom = getMaxZoomRatio();
        float safeZoom = Math.max(1.0f, Math.min(requestedZoom, maxZoom));
        camera.getCameraControl().setZoomRatio(safeZoom);
    }

    private void toggleTorch() {
        Camera camera = boundCamera;
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) return;
        torchEnabled = !torchEnabled;
        camera.getCameraControl().enableTorch(torchEnabled);
        torchButton.setText(torchEnabled ? "چراغ‌قوه روشن" : "چراغ‌قوه خاموش");
    }

    private void enableContinuousAutoFocus() {
        Camera camera = boundCamera;
        if (camera == null) return;
        try {
            CaptureRequestOptions options = new CaptureRequestOptions.Builder()
                    .setCaptureRequestOption(
                            CaptureRequest.CONTROL_AF_MODE,
                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    .build();
            Camera2CameraControl.from(camera.getCameraControl())
                    .setCaptureRequestOptions(options);
        } catch (Exception error) {
            Log.d(TAG, "Camera2 continuous AF not exposed; using CameraX metering", error);
        }
    }

    private void focusAt(float x, float y) {
        Camera camera = boundCamera;
        if (camera == null || previewView == null
                || previewView.getWidth() == 0 || previewView.getHeight() == 0) return;
        try {
            MeteringPoint point = previewView.getMeteringPointFactory()
                    .createPoint(x, y, 0.18f);
            FocusMeteringAction action = new FocusMeteringAction.Builder(
                    point,
                    FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE)
                    .setAutoCancelDuration(8, TimeUnit.SECONDS)
                    .build();
            camera.getCameraControl().startFocusAndMetering(action);
        } catch (RuntimeException error) {
            Log.d(TAG, "Tap-to-focus is not supported by this camera", error);
        }
    }

    private void analyzeFrame(ImageProxy proxy) {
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

        BarcodeScanner activeScanner = barcodeScanner;
        if (activeScanner == null) {
            processingFrame.set(false);
            proxy.close();
            return;
        }

        try {
            InputImage input = InputImage.fromMediaImage(
                    mediaImage, proxy.getImageInfo().getRotationDegrees());

            activeScanner.process(input)
                    .addOnSuccessListener(barcodes -> handleDetectedBarcodes(barcodes))
                    .addOnFailureListener(error -> {
                        Log.w(TAG, "Bundled ML Kit frame analysis failed", error);
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed() && !resultSent.get()) {
                                status.setText("در حال تحلیل تصویر؛ QR را واضح و ثابت داخل قاب نگه دارید.");
                            }
                        });
                    })
                    .addOnCompleteListener(task -> {
                        processingFrame.set(false);
                        proxy.close();
                    });
        } catch (Exception error) {
            processingFrame.set(false);
            proxy.close();
            Log.e(TAG, "Unable to process camera frame", error);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && !resultSent.get()) {
                    status.setText("پردازش تصویر دوربین ناموفق بود؛ دوربین را دوباره تنظیم کنید.");
                }
            });
        }
    }

    private void handleDetectedBarcodes(java.util.List<Barcode> barcodes) {
        if (resultSent.get()) return;

        String detectedValue = null;
        if (barcodes != null) {
            for (Barcode barcode : barcodes) {
                if (barcode != null && barcode.getFormat() == Barcode.FORMAT_QR_CODE) {
                    String value = barcode.getRawValue();
                    if (value == null || value.trim().isEmpty()) {
                        value = barcode.getDisplayValue();
                    }
                    if (value != null && !value.trim().isEmpty()) {
                        detectedValue = value;
                        break;
                    }
                }
            }
        }

        if (detectedValue == null) {
            previousCandidate = null;
            consecutiveCandidateFrames = 0;
            return;
        }

        if (detectedValue.equals(previousCandidate)) {
            consecutiveCandidateFrames++;
        } else {
            previousCandidate = detectedValue;
            consecutiveCandidateFrames = 1;
        }

        // Require two matching frames to reject transient/partial reads.
        if (consecutiveCandidateFrames >= 2 && resultSent.compareAndSet(false, true)) {
            onQrFound(detectedValue);
        }
    }

    private void onQrFound(String rawValue) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            status.setText("QR شناسایی شد؛ مشخصات قطعه در حال بررسی است...");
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

            Intent result = new Intent().putExtra(EXTRA_RAW_QR, rawValue);
            setResult(RESULT_OK, result);
            previewView.postDelayed(this::finish, 180);
        });
    }

    private void playScanBeep() {
        try {
            if (toneGenerator == null) {
                toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 100);
            }
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 190);
        } catch (RuntimeException error) {
            Log.d(TAG, "Beep unavailable", error);
        }
    }

    private String safeError(Exception error) {
        String detail = error.getLocalizedMessage();
        if (detail == null || detail.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return error.getClass().getSimpleName() + ": " + detail.trim();
    }

    private void showScannerError(String message) {
        if (isFinishing() || isDestroyed()) return;
        status.setText(message);
        retryButton.setVisibility(View.VISIBLE);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        boundCamera = null;
        if (cameraProvider != null) {
            try {
                cameraProvider.unbindAll();
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to unbind camera cleanly", error);
            }
        }
        if (barcodeScanner != null) {
            barcodeScanner.close();
            barcodeScanner = null;
        }
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
        cameraExecutor.shutdown();
        super.onDestroy();
    }
}
