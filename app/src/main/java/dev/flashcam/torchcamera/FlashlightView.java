package dev.flashcam.torchcamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.LinearGradient;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.os.Build;

/**
 * Minimal Pixel / GrapheneOS-inspired torch UI.
 * All artwork is drawn as vector geometry; no bitmap or camera preview is used.
 */
public final class FlashlightView extends View {
    public interface Listener {
        void onMainAction();
        void onPermissionAction();
        void onStrengthChanged(int strength);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private Listener listener;
    private boolean enabled;
    private boolean permissionRequired;
    private boolean permissionDenied;
    private boolean strengthSupported;
    private boolean trackingSlider;
    private boolean touchingSliderArea;
    private String errorMessage;
    private int strength = 1;
    private int maxStrength = 1;
    private int pendingStrength = 1;

    // Neutral dark palette with a restrained Pixel-style lavender accent.
    private static final int BACKGROUND = Color.rgb(18, 19, 24);
    private static final int SURFACE = Color.rgb(35, 36, 44);
    private static final int SURFACE_HIGHLIGHT = Color.rgb(55, 56, 67);
    private static final int ACCENT = Color.rgb(205, 199, 255);
    private static final int ACCENT_BRIGHT = Color.rgb(235, 231, 255);
    private static final int TEXT = Color.rgb(241, 239, 247);
    private static final int SECONDARY = Color.rgb(174, 173, 187);
    private static final int MUTED = Color.rgb(119, 120, 134);

    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Window insets are reported in physical pixels; drawing and touch positions use dp.
    private int topInsetPx;
    private int bottomInsetPx;
    private float sliderTop;
    private float sliderLeft;
    private float sliderRight;
    private float sliderY;

    public FlashlightView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(true);
        setContentDescription("FlashCam. Lampe torche. Touchez pour allumer ou éteindre.");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setState(boolean enabled, boolean permissionRequired,
                         boolean permissionDenied, String errorMessage,
                         int strength, int maxStrength, boolean strengthSupported) {
        this.enabled = enabled;
        this.permissionRequired = permissionRequired;
        this.permissionDenied = permissionDenied;
        this.errorMessage = errorMessage;
        this.maxStrength = Math.max(1, maxStrength);
        this.strength = clamp(strength, 1, this.maxStrength);
        this.pendingStrength = this.strength;
        this.strengthSupported = strengthSupported && this.maxStrength > 1;

        if (permissionRequired) {
            setContentDescription("FlashCam. Autorisation caméra nécessaire pour commander la LED.");
        } else if (errorMessage != null) {
            setContentDescription("FlashCam. Flash indisponible. " + errorMessage);
        } else {
            String level = this.strengthSupported
                    ? " Intensité " + Math.round(this.strength * 100f / this.maxStrength) + " pour cent."
                    : " Intensité automatique.";
            setContentDescription(enabled
                    ? "FlashCam. Lampe allumée. Touchez pour éteindre." + level
                    : "FlashCam. Lampe éteinte. Touchez pour allumer." + level);
        }
        invalidate();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            topInsetPx = bars.top;
            bottomInsetPx = bars.bottom;
        } else {
            topInsetPx = insets.getSystemWindowInsetTop();
            bottomInsetPx = insets.getSystemWindowInsetBottom();
        }
        invalidate();
        return super.onApplyWindowInsets(insets);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        final float widthDp = getWidth() / density;
        final float fullHeightDp = getHeight() / density;

        // The previous layout used dp coordinates on a pixel canvas, making the entire
        // interface appear tiny on high-density phones. Scale once, then draw everything in dp.
        canvas.save();
        canvas.scale(density, density);
        drawBackground(canvas, widthDp, fullHeightDp);

        canvas.save();
        canvas.translate(0f, topInsetPx / density);
        final float heightDp = Math.max(1f,
                (getHeight() - topInsetPx - bottomInsetPx) / density);

        if (permissionRequired) {
            drawMessageScreen(canvas, widthDp, heightDp,
                    "Autorisation nécessaire",
                    "FlashCam a besoin de l'autorisation caméra Android uniquement pour commander la LED.",
                    permissionDenied ? "OUVRIR LES PARAMÈTRES" : "AUTORISER");
        } else if (errorMessage != null) {
            drawMessageScreen(canvas, widthDp, heightDp,
                    "Flash indisponible", errorMessage, "RÉESSAYER");
        } else {
            drawMainScreen(canvas, widthDp, heightDp);
        }

        canvas.restore();
        canvas.restore();
    }

    private void drawBackground(Canvas canvas, float width, float height) {
        canvas.drawColor(BACKGROUND);
        // A very subtle top-to-bottom surface shift; no cards or decorative imagery.
        paint.setShader(new LinearGradient(0f, 0f, 0f, height,
                new int[]{Color.rgb(23, 24, 31), BACKGROUND}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, width, height, paint);
        paint.setShader(null);
    }

    private void drawMainScreen(Canvas canvas, float width, float height) {
        drawHeader(canvas, width);

        sliderTop = Math.max(165f, height - 190f);
        // Reserve room for the tall, front-facing torch glyph and its status labels.
        float iconCenterY = Math.min(height * 0.39f, sliderTop - 170f);
        iconCenterY = Math.max(120f, iconCenterY);

        drawTorchVector(canvas, width / 2f, iconCenterY);
        drawStatus(canvas, width / 2f, iconCenterY + 123f);
        drawIntensityControl(canvas, width, sliderTop);
        drawPowerButton(canvas, width, height);
    }

    private void drawHeader(Canvas canvas, float width) {
        float left = 25f;
        float top = 35f;
        drawSmallTorchMark(canvas, left + 6f, top + 2f);

        paint.setTypeface(medium);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(19f);
        paint.setColor(TEXT);
        canvas.drawText("FlashCam", left + 32f, top + 8f, paint);

        paint.setTypeface(regular);
        paint.setTextSize(11f);
        paint.setColor(SECONDARY);
        canvas.drawText("LAMPE TORCHE", left + 32f, top + 27f, paint);

        paint.setColor(enabled ? Color.rgb(137, 213, 163) : MUTED);
        canvas.drawCircle(width - 27f, top + 4f, 4f, paint);
    }

    /**
     * Front-facing flashlight silhouette inspired by the supplied reference.
     * Every element is native Canvas vector geometry; no bitmap artwork is used.
     */
    private void drawTorchVector(Canvas canvas, float cx, float cy) {
        canvas.save();
        canvas.translate(cx, cy);

        final int metal = Color.rgb(67, 69, 82);
        final int metalLight = Color.rgb(91, 93, 108);
        final int metalEdge = Color.rgb(125, 127, 144);
        final int rayColor = enabled ? ACCENT : Color.rgb(103, 104, 119);

        // Three short rays above the lens, like the reference pictogram.
        paint.setColor(rayColor);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(6f);
        canvas.drawLine(0f, -127f, 0f, -99f, paint);
        canvas.drawLine(-69f, -98f, -49f, -72f, paint);
        canvas.drawLine(69f, -98f, 49f, -72f, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);

        // Wide flashlight head / bezel.
        RectF head = new RectF(-53f, -69f, 53f, -38f);
        paint.setColor(metal);
        canvas.drawRoundRect(head, 6f, 6f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f);
        paint.setColor(metalEdge);
        canvas.drawRoundRect(head, 6f, 6f, paint);
        paint.setStyle(Paint.Style.FILL);

        // Flat lens face. A restrained highlight communicates the active state.
        RectF lens = new RectF(-46f, -63f, 46f, -44f);
        paint.setColor(enabled ? Color.rgb(231, 227, 255) : Color.rgb(154, 155, 171));
        canvas.drawRoundRect(lens, 3f, 3f, paint);
        paint.setColor(enabled ? Color.rgb(255, 255, 255) : Color.rgb(188, 189, 202));
        canvas.drawRoundRect(new RectF(-41f, -60f, 41f, -55f), 2f, 2f, paint);

        // Tapered shoulder from the wide head to the narrower body.
        Path shoulder = new Path();
        shoulder.moveTo(-51f, -37f);
        shoulder.lineTo(51f, -37f);
        shoulder.lineTo(28f, -5f);
        shoulder.lineTo(-28f, -5f);
        shoulder.close();
        paint.setColor(metalLight);
        canvas.drawPath(shoulder, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setColor(metalEdge);
        canvas.drawPath(shoulder, paint);
        paint.setStyle(Paint.Style.FILL);

        // Narrow neck and its two machined separator rings.
        paint.setColor(metal);
        canvas.drawRect(-27f, -5f, 27f, 19f, paint);
        paint.setStrokeWidth(2f);
        paint.setColor(Color.rgb(38, 39, 48));
        canvas.drawLine(-27f, 1f, 27f, 1f, paint);
        paint.setColor(metalEdge);
        canvas.drawLine(-27f, 18f, 27f, 18f, paint);

        // Main handle with a softly rounded end cap.
        Path body = new Path();
        body.moveTo(-27f, 20f);
        body.lineTo(27f, 20f);
        body.lineTo(27f, 84f);
        body.quadTo(27f, 101f, 11f, 101f);
        body.lineTo(-11f, 101f);
        body.quadTo(-27f, 101f, -27f, 84f);
        body.close();
        paint.setColor(Color.rgb(48, 50, 61));
        canvas.drawPath(body, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.3f);
        paint.setColor(Color.rgb(91, 93, 108));
        canvas.drawPath(body, paint);
        paint.setStyle(Paint.Style.FILL);

        // Small body joint near the tail.
        paint.setStrokeWidth(2f);
        paint.setColor(Color.rgb(30, 31, 39));
        canvas.drawLine(-26f, 81f, 26f, 81f, paint);
        paint.setColor(Color.rgb(104, 106, 122));
        canvas.drawLine(-24f, 84f, 24f, 84f, paint);

        // The narrow pill-shaped switch from the reference image.
        RectF switchSlot = new RectF(-6f, 43f, 6f, 72f);
        paint.setColor(enabled ? ACCENT_BRIGHT : Color.rgb(194, 194, 207));
        canvas.drawRoundRect(switchSlot, 6f, 6f, paint);
        paint.setColor(Color.rgb(48, 50, 61));
        canvas.drawRoundRect(new RectF(-2f, 48f, 2f, 58f), 2f, 2f, paint);

        canvas.restore();
    }

    private void drawSmallTorchMark(Canvas canvas, float cx, float cy) {
        canvas.save();
        canvas.translate(cx, cy);
        paint.setColor(ACCENT);
        Path beam = new Path();
        beam.moveTo(-5f, -5f);
        beam.lineTo(-10f, -15f);
        beam.lineTo(10f, -15f);
        beam.lineTo(5f, -5f);
        beam.close();
        canvas.drawPath(beam, paint);
        canvas.drawRoundRect(new RectF(-5f, -6f, 5f, 15f), 3f, 3f, paint);
        canvas.drawRoundRect(new RectF(-9f, -10f, 9f, -3f), 3f, 3f, paint);
        canvas.restore();
    }

    private void drawStatus(Canvas canvas, float cx, float y) {
        paint.setTypeface(medium);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(17f);
        paint.setColor(enabled ? ACCENT_BRIGHT : TEXT);
        canvas.drawText(enabled ? "Torche allumée" : "Torche éteinte", cx, y, paint);

        paint.setTypeface(regular);
        paint.setTextSize(12f);
        paint.setColor(SECONDARY);
        canvas.drawText(enabled ? "Touchez pour l’éteindre" : "Touchez pour l’allumer",
                cx, y + 23f, paint);
    }

    private void drawIntensityControl(Canvas canvas, float width, float top) {
        paint.setTypeface(medium);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(14f);
        paint.setColor(TEXT);
        canvas.drawText("Intensité", 25f, top + 15f, paint);

        String value = strengthSupported
                ? Math.round(strength * 100f / maxStrength) + " %"
                : "AUTO";
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setColor(strengthSupported ? ACCENT_BRIGHT : SECONDARY);
        canvas.drawText(value, width - 25f, top + 15f, paint);

        sliderLeft = 31f;
        sliderRight = width - 31f;
        sliderY = top + 51f;
        float ratio = strengthSupported && maxStrength > 1
                ? (strength - 1f) / (maxStrength - 1f) : 1f;
        float knobX = sliderLeft + (sliderRight - sliderLeft) * ratio;

        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(4f);
        paint.setColor(Color.rgb(66, 67, 78));
        canvas.drawLine(sliderLeft, sliderY, sliderRight, sliderY, paint);
        if (strengthSupported) {
            paint.setColor(ACCENT);
            canvas.drawLine(sliderLeft, sliderY, knobX, sliderY, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);

        if (strengthSupported) {
            paint.setColor(Color.argb(35, 205, 199, 255));
            canvas.drawCircle(knobX, sliderY, 17f, paint);
            paint.setColor(ACCENT_BRIGHT);
            canvas.drawCircle(knobX, sliderY, 9f, paint);
        } else {
            paint.setColor(Color.rgb(111, 112, 126));
            canvas.drawCircle(sliderRight, sliderY, 7f, paint);
        }

        paint.setTypeface(regular);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(10.5f);
        paint.setColor(MUTED);
        canvas.drawText(strengthSupported
                        ? "Réglage matériel · " + maxStrength + " niveaux"
                        : "Intensité non réglable sur cet appareil",
                25f, top + 79f, paint);
    }

    private void drawPowerButton(Canvas canvas, float width, float height) {
        float top = height - 66f;
        RectF button = new RectF(24f, top, width - 24f, top + 48f);
        paint.setColor(enabled ? Color.rgb(58, 57, 72) : ACCENT);
        canvas.drawRoundRect(button, 24f, 24f, paint);
        // Text-only action button: no power glyph, centered like a native Pixel control.
        paint.setTypeface(medium);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(14f);
        paint.setColor(enabled ? TEXT : Color.rgb(40, 37, 58));
        canvas.drawText(enabled ? "Éteindre" : "Allumer", width / 2f, top + 29f, paint);
    }

    private void drawMessageScreen(Canvas canvas, float width, float height,
                                   String title, String message, String action) {
        drawHeader(canvas, width);
        float cx = width / 2f;
        float centerY = Math.min(height * 0.40f, height - 230f);
        centerY = Math.max(145f, centerY);
        drawTorchVector(canvas, cx, centerY);

        paint.setTypeface(medium);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(19f);
        paint.setColor(TEXT);
        canvas.drawText(title, cx, centerY + 125f, paint);

        paint.setTypeface(regular);
        paint.setTextSize(13f);
        paint.setColor(SECONDARY);
        drawWrappedText(canvas, message, cx, centerY + 153f, width - 56f, 19f);

        float buttonTop = Math.min(centerY + 210f, height - 75f);
        RectF button = new RectF(24f, buttonTop, width - 24f, buttonTop + 48f);
        paint.setColor(ACCENT);
        canvas.drawRoundRect(button, 24f, 24f, paint);
        paint.setTypeface(medium);
        paint.setTextSize(13f);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.rgb(40, 37, 58));
        canvas.drawText(action, cx, buttonTop + 29f, paint);
    }

    private void drawWrappedText(Canvas canvas, String text, float cx, float y,
                                 float maxWidth, float lineHeight) {
        paint.setTextAlign(Paint.Align.CENTER);
        String[] words = text.split("\\s+");
        StringBuilder line = new StringBuilder();
        int lineNumber = 0;
        for (String word : words) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (paint.measureText(candidate) > maxWidth && line.length() > 0) {
                canvas.drawText(line.toString(), cx, y + lineNumber++ * lineHeight, paint);
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (line.length() > 0) {
            canvas.drawText(line.toString(), cx, y + lineNumber * lineHeight, paint);
        }
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private int strengthFromX(float xPixels) {
        if (maxStrength <= 1) return 1;
        float xDp = xPixels / density;
        float ratio = Math.max(0f, Math.min(1f,
                (xDp - sliderLeft) / Math.max(1f, sliderRight - sliderLeft)));
        return clamp(1 + Math.round(ratio * (maxStrength - 1)), 1, maxStrength);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (listener != null) {
            if (permissionRequired) listener.onPermissionAction();
            else listener.onMainAction();
        }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = (event.getY() - topInsetPx) / density;
        boolean inSliderArea = y >= sliderTop + 27f && y <= sliderTop + 72f;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!permissionRequired && errorMessage == null
                        && y >= sliderTop - 7f && y <= sliderTop + 84f) {
                    touchingSliderArea = true;
                    if (strengthSupported && inSliderArea) {
                        trackingSlider = true;
                        pendingStrength = strengthFromX(x);
                        invalidate();
                    }
                    return true;
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (trackingSlider) {
                    pendingStrength = strengthFromX(x);
                    if (pendingStrength != strength) {
                        strength = pendingStrength;
                        if (listener != null) listener.onStrengthChanged(strength);
                    }
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (touchingSliderArea) {
                    touchingSliderArea = false;
                    if (trackingSlider) {
                        trackingSlider = false;
                        pendingStrength = strengthFromX(x);
                        if (pendingStrength != strength) {
                            strength = pendingStrength;
                            if (listener != null) listener.onStrengthChanged(strength);
                        }
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        invalidate();
                    }
                    return true;
                }
                performClick();
                return true;

            case MotionEvent.ACTION_CANCEL:
                trackingSlider = false;
                touchingSliderArea = false;
                strength = pendingStrength;
                invalidate();
                return true;
        }
        return true;
    }
}
