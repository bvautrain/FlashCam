package dev.flashcam.torchcamera;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.graphics.Color;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.view.Window;
import android.view.WindowManager;

/**
 * A camera-intent handler with no camera preview or capture pipeline.
 * It only controls the rear LED through CameraManager's torch API.
 */
public class MainActivity extends Activity {
    private static final int REQUEST_CAMERA = 41;

    private CameraManager cameraManager;
    private String torchCameraId;
    private boolean torchEnabled;
    private boolean callbackRegistered;
    private boolean permissionDeniedOnce;
    private boolean strengthSupported;
    private int maxTorchStrength = 1;
    private int torchStrength = 1;
    private FlashlightView flashlightView;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String cameraId, boolean enabled) {
            if (cameraId.equals(torchCameraId)) {
                torchEnabled = enabled;
                if (enabled) refreshTorchStrength();
                renderState(null);
            }
        }

        @Override
        public void onTorchModeUnavailable(String cameraId) {
            if (cameraId.equals(torchCameraId)) {
                torchEnabled = false;
                renderState("Le flash est momentanément indisponible.");
            }
        }

        @Override
        public void onTorchStrengthLevelChanged(String cameraId, int newStrengthLevel) {
            if (cameraId.equals(torchCameraId) && strengthSupported) {
                torchStrength = clamp(newStrengthLevel, 1, maxTorchStrength);
                renderState(null);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        window.setStatusBarColor(Color.rgb(18, 19, 25));
        window.setNavigationBarColor(Color.rgb(18, 19, 25));
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setDecorFitsSystemWindows(true);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        }

        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        flashlightView = new FlashlightView(this);
        flashlightView.setListener(new FlashlightView.Listener() {
            @Override
            public void onMainAction() {
                if (!hasCameraPermission()) {
                    requestCameraPermission();
                } else {
                    toggleTorch();
                }
            }

            @Override
            public void onPermissionAction() {
                requestCameraPermission();
            }

            @Override
            public void onStrengthChanged(int strength) {
                setTorchStrength(strength);
            }
        });
        setContentView(flashlightView);

        if (hasCameraPermission()) {
            prepareAndTurnOnTorch();
        } else {
            renderPermissionRequired(false);
            requestCameraPermission();
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // The hardware camera shortcut can relaunch this activity while it is alive.
        if (hasCameraPermission()) prepareAndTurnOnTorch();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!hasCameraPermission()) {
            renderPermissionRequired(permissionDeniedOnce);
        } else if (torchCameraId == null) {
            prepareAndTurnOnTorch();
        }
    }

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCameraPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;

        if (permissionDeniedOnce
                && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            android.content.Intent settingsIntent = new android.content.Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null));
            startActivity(settingsIntent);
            return;
        }
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_CAMERA) return;

        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            prepareAndTurnOnTorch();
        } else {
            permissionDeniedOnce = true;
            renderPermissionRequired(true);
        }
    }

    private void prepareAndTurnOnTorch() {
        if (!hasCameraPermission()) {
            renderPermissionRequired(false);
            return;
        }

        try {
            if (torchCameraId == null) torchCameraId = findTorchCameraId();
            if (torchCameraId == null) {
                renderState("Aucun flash LED compatible n'a été détecté.");
                return;
            }

            if (!callbackRegistered) {
                cameraManager.registerTorchCallback(torchCallback, mainHandler);
                callbackRegistered = true;
            }

            turnTorchOn();
        } catch (CameraAccessException | IllegalArgumentException | SecurityException exception) {
            renderState(messageFor(exception));
        }
    }

    private String findTorchCameraId() throws CameraAccessException {
        String fallback = null;
        CameraCharacteristics fallbackCharacteristics = null;

        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics characteristics = cameraManager.getCameraCharacteristics(id);
            Boolean hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (!Boolean.TRUE.equals(hasFlash)) continue;

            Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                configureStrength(characteristics);
                return id;
            }
            if (fallback == null) {
                fallback = id;
                fallbackCharacteristics = characteristics;
            }
        }

        if (fallbackCharacteristics != null) configureStrength(fallbackCharacteristics);
        return fallback;
    }

    private void configureStrength(CameraCharacteristics characteristics) {
        strengthSupported = false;
        maxTorchStrength = 1;
        torchStrength = 1;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Integer maximum = characteristics.get(
                    CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
            Integer defaultLevel = characteristics.get(
                    CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL);
            if (maximum != null && maximum > 1) {
                maxTorchStrength = maximum;
                torchStrength = defaultLevel != null
                        ? clamp(defaultLevel, 1, maximum)
                        : maximum;
                strengthSupported = true;
            }
        }
    }

    private void turnTorchOn() throws CameraAccessException {
        if (strengthSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            cameraManager.turnOnTorchWithStrengthLevel(
                    torchCameraId, clamp(torchStrength, 1, maxTorchStrength));
        } else {
            cameraManager.setTorchMode(torchCameraId, true);
        }
        torchEnabled = true;
        renderState(null);
    }

    private void toggleTorch() {
        if (torchCameraId == null) {
            prepareAndTurnOnTorch();
            return;
        }
        try {
            if (torchEnabled) {
                cameraManager.setTorchMode(torchCameraId, false);
                torchEnabled = false;
            } else {
                turnTorchOn();
                return;
            }
            renderState(null);
        } catch (CameraAccessException | IllegalArgumentException | SecurityException exception) {
            renderState(messageFor(exception));
        }
    }

    private void setTorchStrength(int requestedStrength) {
        if (!strengthSupported || maxTorchStrength <= 1) return;
        torchStrength = clamp(requestedStrength, 1, maxTorchStrength);
        try {
            if (torchEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                cameraManager.turnOnTorchWithStrengthLevel(torchCameraId, torchStrength);
            }
            renderState(null);
        } catch (CameraAccessException | IllegalArgumentException | SecurityException exception) {
            renderState(messageFor(exception));
        }
    }

    private void refreshTorchStrength() {
        if (!strengthSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || torchCameraId == null) return;
        try {
            torchStrength = clamp(cameraManager.getTorchStrengthLevel(torchCameraId),
                    1, maxTorchStrength);
        } catch (CameraAccessException | IllegalArgumentException ignored) {
            // Keep the last known slider value if the torch service is temporarily busy.
        }
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private String messageFor(Exception exception) {
        if (exception instanceof CameraAccessException) {
            int reason = ((CameraAccessException) exception).getReason();
            if (reason == CameraAccessException.CAMERA_IN_USE
                    || reason == CameraAccessException.MAX_CAMERAS_IN_USE) {
                return "Le flash est utilisé par une autre application. Réessaie dans un instant.";
            }
        }
        return "Impossible de commander le flash. Vérifie que l'accès caméra est autorisé.";
    }

    private void renderState(String error) {
        if (flashlightView != null) {
            flashlightView.setState(torchEnabled, false, false, error,
                    torchStrength, maxTorchStrength, strengthSupported);
        }
    }

    private void renderPermissionRequired(boolean denied) {
        if (flashlightView != null) {
            flashlightView.setState(false, true, denied, null,
                    torchStrength, maxTorchStrength, strengthSupported);
        }
    }

    @Override
    public void onBackPressed() {
        turnTorchOffSafely();
        super.onBackPressed();
    }

    private void turnTorchOffSafely() {
        if (hasCameraPermission() && torchCameraId != null) {
            try {
                cameraManager.setTorchMode(torchCameraId, false);
            } catch (Exception ignored) {
                // The camera service may already have released the torch.
            }
        }
        torchEnabled = false;
    }

    @Override
    protected void onDestroy() {
        if (callbackRegistered && cameraManager != null) {
            try {
                cameraManager.unregisterTorchCallback(torchCallback);
            } catch (Exception ignored) {
                // Nothing else to clean up.
            }
        }
        super.onDestroy();
    }
}
