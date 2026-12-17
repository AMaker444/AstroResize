package immo.controlcentre;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * ColorOS 17 Interactive Flashlight Brightness & Beam Detail Card.
 * Ported from SystemUI com.oplus.systemui.qs.detail.flashlight.* & FlashlightThreeFlashLiteEffectView:
 *  - Vertical swipe adjusts real hardware torch strength (Android 13+ CameraManager.turnOnTorchWithStrengthLevel)
 *  - Horizontal swipe blends beam visual color temperature (Warm <-> Neutral <-> Cool)
 *  - Live AGSL volumetric flashlight beam cone + COUI 17 additive contour glow squircle card
 */
final class CouiFlashlightDetailOverlay extends FrameLayout {
    private static final String TAG = ControlCentreModule.TAG;

    private static final String FLASHLIGHT_BEAM_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float  uRadius;\n"
            + "uniform float  uLevel;\n"
            + "uniform float  uWarmth;\n"
            + "uniform float  uDark;\n"
            + "\n"
            + "float sdRoundRect(float2 p, float2 b, float r) {\n"
            + "    float2 q = abs(p) - b + r;\n"
            + "    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 xy) {\n"
            + "    float2 halfS = uSize * 0.5;\n"
            + "    float2 p = xy - halfS;\n"
            + "    float d = sdRoundRect(p, halfS, min(uRadius, min(halfS.x, halfS.y)));\n"
            + "    float shape = 1.0 - smoothstep(-1.0, 1.0, d);\n"
            + "    if (shape < 0.002) return half4(0.0);\n"
            + "\n"
            + "    float3 baseCol = (uDark > 0.5) ? float3(0.11, 0.12, 0.15) : float3(0.92, 0.94, 0.97);\n"
            + "    float baseA = (uDark > 0.5) ? 0.88 : 0.92;\n"
            + "\n"
            + "    float3 coolCol = float3(0.72, 0.87, 1.0);\n"
            + "    float3 neutCol = float3(1.0, 0.99, 0.96);\n"
            + "    float3 warmCol = float3(1.0, 0.80, 0.48);\n"
            + "    float3 beamCol = (uWarmth >= 0.0) ? mix(neutCol, warmCol, uWarmth) : mix(neutCol, coolCol, -uWarmth);\n"
            + "\n"
            + "    float ny = 1.0 - clamp(xy.y / max(uSize.y, 1.0), 0.0, 1.0);\n"
            + "    float nx = (xy.x - halfS.x) / max(uSize.x, 1.0);\n"
            + "    float coneWidth = mix(0.14, 0.62, ny);\n"
            + "    float coneMask = 1.0 - smoothstep(coneWidth * 0.35, coneWidth, abs(nx));\n"
            + "    float heightCut = 1.0 - smoothstep(max(0.05, uLevel - 0.14), min(1.08, uLevel + 0.12), ny);\n"
            + "    float coreGlow = exp(-length(float2(nx * 2.2, ny * 1.1)) * 2.6) * uLevel;\n"
            + "    float beam = clamp((coneMask * heightCut * (0.28 + 0.72 * (1.0 - ny * 0.45)) * uLevel) + coreGlow * 0.55, 0.0, 1.0);\n"
            + "\n"
            + "    float barFill = (1.0 - smoothstep(uLevel - 0.012, uLevel + 0.012, ny)) * 0.16 * uLevel;\n"
            + "    float3 rgb = mix(baseCol, beamCol, clamp(beam * 0.86 + barFill, 0.0, 0.95));\n"
            + "\n"
            + "    float rim = 1.0 - smoothstep(0.0, 2.8, abs(d));\n"
            + "    float3 rimTint = mix(float3(1.0), beamCol, uLevel * 0.55);\n"
            + "    rgb = clamp(rgb + rimTint * rim * (0.45 + 0.35 * uLevel), 0.0, 1.0);\n"
            + "\n"
            + "    float outA = clamp((baseA + beam * 0.12 + rim * 0.4) * shape, 0.0, 1.0);\n"
            + "    return half4(rgb * outA, outA);\n"
            + "}\n";

    private static CouiFlashlightDetailOverlay sActiveOverlay;

    private final ViewGroup hostRoot;
    private final CameraManager cameraManager;
    private final String backCameraId;
    private final int maxStrengthLevel;
    private final BeamCardView beamCard;
    private final TextView pctLabel;
    private final TextView modeLabel;
    private final TextView powerBtn;
    private final boolean dark;
    private float brightness = 0.65f;
    private float warmth = 0f;
    private boolean torchOn = true;
    private int lastAppliedLevel = -1;
    private boolean dismissing;

    static boolean show(View anchorView, ViewGroup hostRoot) {
        if (anchorView == null || hostRoot == null) return false;
        dismissActive();
        try {
            CouiFlashlightDetailOverlay overlay = new CouiFlashlightDetailOverlay(anchorView.getContext(), hostRoot);
            sActiveOverlay = overlay;
            hostRoot.addView(overlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            overlay.animateOpen();
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "Unable to open Flashlight detail card: " + t.getMessage());
            return false;
        }
    }

    static void dismissActive() {
        CouiFlashlightDetailOverlay cur = sActiveOverlay;
        sActiveOverlay = null;
        if (cur != null) {
            cur.dismissImmediate();
        }
    }

    private CouiFlashlightDetailOverlay(Context context, ViewGroup hostRoot) {
        super(context);
        this.hostRoot = hostRoot;
        this.dark = LiquidGlassEngine.isDarkMode(context);
        this.cameraManager = context.getSystemService(CameraManager.class);

        String foundId = null;
        int foundMax = 1;
        if (cameraManager != null) {
            try {
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics cc = cameraManager.getCameraCharacteristics(id);
                    Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                    if (Boolean.TRUE.equals(hasFlash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                        foundId = id;
                        if (Build.VERSION.SDK_INT >= 33) {
                            Integer maxL = cc.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
                            if (maxL != null && maxL > 1) foundMax = maxL;
                        }
                        break;
                    }
                }
            } catch (Throwable ignored) {}
        }
        this.backCameraId = foundId;
        this.maxStrengthLevel = foundMax;

        if (cameraManager != null && backCameraId != null && Build.VERSION.SDK_INT >= 33 && maxStrengthLevel > 1) {
            try {
                int curLvl = cameraManager.getTorchStrengthLevel(backCameraId);
                if (curLvl > 0) {
                    brightness = Math.max(0.1f, Math.min(1f, curLvl / (float) maxStrengthLevel));
                    torchOn = true;
                }
            } catch (Throwable ignored) {}
        }

        setClickable(true);
        setFocusable(true);
        setBackgroundColor(0x99000000);
        setTranslationZ(dp(48));

        LinearLayout centerCol = new LinearLayout(context);
        centerCol.setOrientation(LinearLayout.VERTICAL);
        centerCol.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams colLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        addView(centerCol, colLp);

        TextView titleView = new TextView(context);
        titleView.setText("Flashlight");
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        centerCol.addView(titleView);

        pctLabel = new TextView(context);
        pctLabel.setTextColor(0xE6FFFFFF);
        pctLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        pctLabel.setPadding(0, dp(4), 0, dp(16));
        centerCol.addView(pctLabel);

        beamCard = new BeamCardView(context);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(dp(186), dp(296));
        centerCol.addView(beamCard, cardLp);

        modeLabel = new TextView(context);
        modeLabel.setTextColor(0xB8FFFFFF);
        modeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        modeLabel.setPadding(0, dp(14), 0, dp(12));
        centerCol.addView(modeLabel);

        powerBtn = new TextView(context);
        powerBtn.setTextColor(Color.WHITE);
        powerBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        powerBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        powerBtn.setGravity(Gravity.CENTER);
        powerBtn.setPadding(dp(26), dp(10), dp(26), dp(10));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(dp(24));
        btnBg.setColor(0x38FFFFFF);
        btnBg.setStroke(dp(1), 0x55FFFFFF);
        powerBtn.setBackground(btnBg);
        powerBtn.setOnClickListener(v -> {
            torchOn = !torchOn;
            if (torchOn && brightness < 0.1f) brightness = 0.5f;
            applyTorchHardware(true);
            refreshUi();
        });
        centerCol.addView(powerBtn);

        setOnClickListener(v -> animateClose());

        applyTorchHardware(false);
        refreshUi();
    }

    private void refreshUi() {
        int pct = torchOn ? Math.max(1, Math.round(brightness * 100f)) : 0;
        String lvlNote = maxStrengthLevel > 1 ? (" · Level " + Math.max(1, Math.round(brightness * maxStrengthLevel)) + "/" + maxStrengthLevel) : "";
        pctLabel.setText(torchOn ? (pct + "%" + lvlNote) : "Off");
        String tempStr = warmth > 0.22f ? "Warm beam" : (warmth < -0.22f ? "Cool beam" : "Neutral beam");
        modeLabel.setText("Swipe ↕ brightness · ↔ " + tempStr);
        powerBtn.setText(torchOn ? "Turn off" : "Turn on");
        beamCard.invalidate();
    }

    private void applyTorchHardware(boolean haptic) {
        if (haptic) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (cameraManager == null || backCameraId == null) return;
        try {
            if (!torchOn || brightness <= 0.02f) {
                cameraManager.setTorchMode(backCameraId, false);
                lastAppliedLevel = 0;
                return;
            }
            if (Build.VERSION.SDK_INT >= 33 && maxStrengthLevel > 1) {
                int level = Math.max(1, Math.min(maxStrengthLevel, Math.round(brightness * maxStrengthLevel)));
                if (level != lastAppliedLevel) {
                    lastAppliedLevel = level;
                    cameraManager.turnOnTorchWithStrengthLevel(backCameraId, level);
                }
            } else if (lastAppliedLevel <= 0) {
                lastAppliedLevel = 1;
                cameraManager.setTorchMode(backCameraId, true);
            }
        } catch (Throwable ignored) {}
    }

    private void animateOpen() {
        setAlpha(0f);
        beamCard.setScaleX(0.84f);
        beamCard.setScaleY(0.84f);
        animate().alpha(1f).setDuration(200L).setInterpolator(new DecelerateInterpolator()).start();
        beamCard.animate().scaleX(1f).scaleY(1f).setDuration(280L)
                .setInterpolator(new OvershootInterpolator(0.9f)).start();
    }

    private void animateClose() {
        if (dismissing) return;
        dismissing = true;
        if (sActiveOverlay == this) sActiveOverlay = null;
        beamCard.animate().scaleX(0.88f).scaleY(0.88f).setDuration(150L).start();
        animate().alpha(0f).setDuration(160L).setListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                dismissImmediate();
            }
        }).start();
    }

    private void dismissImmediate() {
        if (getParent() instanceof ViewGroup p) {
            p.removeView(this);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private final class BeamCardView extends View {
        private RuntimeShader shader;
        private boolean shaderFailed;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float lastX, lastY;

        BeamCardView(Context context) {
            super(context);
            setClickable(true);
        }

        private RuntimeShader ensureShader() {
            if (shader != null) return shader;
            if (shaderFailed || Build.VERSION.SDK_INT < 33) return null;
            try {
                shader = new RuntimeShader(FLASHLIGHT_BEAM_AGSL);
                return shader;
            } catch (Throwable ignored) {
                shaderFailed = true;
                return null;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                lastX = event.getX();
                lastY = event.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = event.getX() - lastX;
                float dy = lastY - event.getY();
                lastX = event.getX();
                lastY = event.getY();

                if (Math.abs(dy) >= Math.abs(dx) * 0.65f) {
                    float nextB = Math.max(0f, Math.min(1f, brightness + dy / Math.max(1f, getHeight() * 0.85f)));
                    boolean prevOn = torchOn;
                    int prevStep = Math.round(brightness * Math.max(1, maxStrengthLevel));
                    brightness = nextB;
                    torchOn = brightness > 0.04f;
                    int nextStep = Math.round(brightness * Math.max(1, maxStrengthLevel));
                    applyTorchHardware(prevOn != torchOn || prevStep != nextStep);
                } else {
                    warmth = Math.max(-1f, Math.min(1f, warmth + dx / Math.max(1f, getWidth() * 0.75f)));
                }
                refreshUi();
                return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 4 || h <= 4) return;
            float r = dp(38);
            float level = torchOn ? brightness : 0f;

            RuntimeShader sh = canvas.isHardwareAccelerated() ? ensureShader() : null;
            if (sh != null) {
                try {
                    sh.setFloatUniform("uSize", (float) w, (float) h);
                    sh.setFloatUniform("uRadius", r);
                    sh.setFloatUniform("uLevel", level);
                    sh.setFloatUniform("uWarmth", warmth);
                    sh.setFloatUniform("uDark", dark ? 1.0f : 0.0f);
                    paint.setShader(sh);
                    canvas.drawRect(0f, 0f, w, h, paint);
                    return;
                } catch (Throwable ignored) {}
            }

            paint.setShader(null);
            rect.set(0f, 0f, w, h);
            paint.setColor(0xDD1F242E);
            canvas.drawRoundRect(rect, r, r, paint);
            if (level > 0.02f) {
                paint.setColor(0xCCFFE4A8);
                rect.set(0f, h * (1f - level), w, h);
                canvas.drawRoundRect(rect, r, r, paint);
            }
        }
    }
}
