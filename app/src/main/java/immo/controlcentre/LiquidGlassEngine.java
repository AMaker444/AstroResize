package immo.controlcentre;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Liquid Glass 2.0 GPU AGSL SDF Engine (API 33+, inspired by QWEA0/Liquid-Glass-Android).
 *
 * V11 Architecture:
 *  1. Analytical Rounded-Rect Signed Distance Field (SDF) AGSL RuntimeShader per pixel:
 *     - Curved convex lens bevel refraction ring following real-time corner radii
 *     - Physical per-channel RGB spectral chromatic dispersion along SDF surface normals
 *     - Dual-lobe gravity/tilt-reactive Fresnel specular rim + inner caustic meniscus
 *  2. Persistent SurfaceFlinger BackgroundBlurDrawable:
 *     - NEVER detached during open/close animations (eliminates Control Centre open/close vanish bug!)
 *     - Smoothly scales setBlurRadius(target * frac) + setAlpha(255 * frac) down to 0 when closed
 *  3. Shared GlassShaderPainter, LiquidGlassDrawable, GlassBackdropView & StandaloneGlassDecorator
 *     for Control Centre, Notification Cards, Heads-Up, Volume Panel, Fluid Cloud, and System Launcher.
 */
public final class LiquidGlassEngine {
    public static final float DEFAULT_RADIUS_DP = 24f;

    // Analytical SDF Liquid Glass 2.0 AGSL shader (API 33+)
    private static final String LIQUID_GLASS_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float  uRadius;\n"
            + "uniform float  uRefraction;\n"
            + "uniform float  uHighlight;\n"
            + "uniform float  uDispersion;\n"
            + "uniform float  uDarkMode;\n"
            + "uniform float  uIsActive;\n"
            + "uniform float  uTintStrength;\n"
            + "uniform float  uStyle;\n"
            + "uniform float2 uTilt;\n"
            + "uniform float4 uBaseColor;\n"
            + "uniform float  uAlpha;\n"
            + "\n"
            + "float sdRoundBox(float2 p, float2 b, float r) {\n"
            + "    float2 q = abs(p) - b + float2(r);\n"
            + "    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;\n"
            + "}\n"
            + "\n"
            + "float2 sdNormal(float2 p, float2 b, float r) {\n"
            + "    float e = 1.0;\n"
            + "    float dx = sdRoundBox(p + float2(e, 0.0), b, r) - sdRoundBox(p - float2(e, 0.0), b, r);\n"
            + "    float dy = sdRoundBox(p + float2(0.0, e), b, r) - sdRoundBox(p - float2(0.0, e), b, r);\n"
            + "    float len = max(length(float2(dx, dy)), 0.0001);\n"
            + "    return float2(dx, dy) / len;\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 fragCoord) {\n"
            + "    float2 halfSize = max(uSize * 0.5, float2(1.0));\n"
            + "    float r = clamp(uRadius, 1.0, min(halfSize.x, halfSize.y));\n"
            + "    float2 p = fragCoord - halfSize;\n"
            + "    float dist = sdRoundBox(p, halfSize - float2(0.5), r);\n"
            + "    float shapeMask = smoothstep(0.9, -0.9, dist);\n"
            + "    if (shapeMask <= 0.001) return half4(0.0);\n"
            + "\n"
            + "    float edgeDepth = max(-dist, 0.0);\n"
            + "    float minDim = min(uSize.x, uSize.y);\n"
            + "    float2 n = sdNormal(p, halfSize - float2(0.5), r);\n"
            + "\n"
            + "    float2 lightDir = normalize(float2(-0.58 + uTilt.x * 0.72, -0.82 + uTilt.y * 0.52));\n"
            + "    float ndl = dot(n, lightDir);\n"
            + "    float opp = dot(n, -lightDir);\n"
            + "\n"
            + "    // 1. Curved convex lens bevel profile (QWEA0 inverse-power SDF edge compression)\n"
            + "    float bevelW = clamp(minDim * (0.12 + 0.17 * uRefraction), 5.0, 36.0);\n"
            + "    float tBevel = clamp(1.0 - edgeDepth / bevelW, 0.0, 1.0);\n"
            + "    float lensFold = pow(tBevel, 2.05);\n"
            + "    float innerCaustic = exp(-pow((edgeDepth - bevelW * 0.40) / max(bevelW * 0.28, 1.5), 2.0));\n"
            + "\n"
            + "    // 2. Interior body tint + liquid top meniscus depth\n"
            + "    float2 uv = fragCoord / max(uSize, float2(1.0));\n"
            + "    float topMeniscus = pow(clamp(1.0 - uv.y * 1.45, 0.0, 1.0), 2.0);\n"
            + "    float bottomDepth = pow(clamp((uv.y - 0.55) * 2.2, 0.0, 1.0), 1.8);\n"
            + "\n"
            + "    float3 rgb = uBaseColor.rgb;\n"
            + "    float a = uBaseColor.a;\n"
            + "\n"
            + "    float styleLiquidBoost = (uStyle > 1.5 && uStyle < 3.5) ? 1.28 : 1.0;\n"
            + "    float meniscusA = topMeniscus * (0.06 + 0.12 * uHighlight) * (1.0 - uIsActive * 0.32);\n"
            + "    float innerBright = lensFold * uRefraction * (0.13 + 0.15 * styleLiquidBoost) * (0.45 + 0.55 * max(ndl, 0.0));\n"
            + "    float causticRim = innerCaustic * uRefraction * 0.14 * (0.35 + 0.65 * max(opp, 0.0));\n"
            + "    float innerShadow = lensFold * max(opp, 0.0) * (uDarkMode > 0.5 ? 0.15 : 0.07) * (0.3 + 0.7 * uRefraction);\n"
            + "\n"
            + "    float addWhite = (meniscusA + innerBright + causticRim) * (uDarkMode > 0.5 ? 1.0 : 0.92);\n"
            + "    rgb = rgb + float3(1.0) * addWhite;\n"
            + "    a = clamp(a + addWhite * 0.72, 0.0, 1.0);\n"
            + "\n"
            + "    rgb = rgb * (1.0 - innerShadow * 0.45);\n"
            + "    a = clamp(a + innerShadow * 0.35, 0.0, 1.0);\n"
            + "\n"
            + "    // 3. Physical RGB Chromatic Dispersion along SDF normal\n"
            + "    if (uDispersion > 0.01) {\n"
            + "        float dispBand = smoothstep(bevelW * 0.64, 0.5, edgeDepth) * smoothstep(0.0, 2.0, edgeDepth + 1.0);\n"
            + "        float dispR = pow(clamp(1.0 - abs(edgeDepth - 1.3) / max(bevelW * 0.36, 2.2), 0.0, 1.0), 1.55);\n"
            + "        float dispB = pow(clamp(1.0 - abs(edgeDepth - 3.5) / max(bevelW * 0.44, 2.8), 0.0, 1.0), 1.55);\n"
            + "        float angleShift = n.x * 0.65 - n.y * 0.75;\n"
            + "        float3 prism = float3(\n"
            + "            dispR * max(0.0, 0.56 + angleShift) * 0.98,\n"
            + "            dispBand * 0.34,\n"
            + "            dispB * max(0.0, 0.56 - angleShift) * 1.08\n"
            + "        );\n"
            + "        float cornerWeight = abs(n.x * n.y) * 2.1;\n"
            + "        float dispPower = uDispersion * (0.30 + 0.35 * cornerWeight) * (0.45 + 0.55 * uRefraction);\n"
            + "        rgb += prism * dispPower;\n"
            + "        a = clamp(a + (prism.r + prism.g + prism.b) * dispPower * 0.38, 0.0, 1.0);\n"
            + "    }\n"
            + "\n"
            + "    // 4. Dual-lobe Fresnel Specular Rim\n"
            + "    float rimOuter = smoothstep(2.7, 0.0, edgeDepth);\n"
            + "    float rimSharp = smoothstep(1.38, 0.0, edgeDepth);\n"
            + "    float primaryLobe = pow(clamp(ndl * 0.5 + 0.5, 0.0, 1.0), 2.3);\n"
            + "    float secondaryLobe = pow(clamp(opp * 0.5 + 0.5, 0.0, 1.0), 3.4) * 0.64;\n"
            + "    float rimIntensity = (0.18 + primaryLobe * 0.90 + secondaryLobe) * uHighlight;\n"
            + "    float rimAlpha = (rimSharp * 0.80 + rimOuter * 0.28) * rimIntensity;\n"
            + "    float3 rimColor = (uDarkMode > 0.5) ? float3(0.96, 0.99, 1.0) : float3(1.0, 1.0, 1.0);\n"
            + "    rgb = mix(rgb, rimColor, clamp(rimAlpha, 0.0, 0.94));\n"
            + "    a = clamp(a + rimAlpha * 0.86, 0.0, 1.0);\n"
            + "\n"
            + "    float bottomHair = rimSharp * bottomDepth * (uDarkMode > 0.5 ? 0.16 : 0.08);\n"
            + "    rgb = rgb * (1.0 - bottomHair);\n"
            + "\n"
            + "    float outA = clamp(a * shapeMask * uAlpha, 0.0, 1.0);\n"
            + "    return half4(clamp(rgb, 0.0, 1.0) * outA, outA);\n"
            + "}\n";

    private static volatile float sTiltX = 0f;
    private static volatile float sTiltY = 0f;
    private static SensorManager sSensorManager;
    private static SensorEventListener sSensorListener;
    private static boolean sSensorActive = false;
    private static final Set<View> sLiveViews = Collections.newSetFromMap(new WeakHashMap<>());

    private static volatile boolean sBlurReflectionChecked = false;
    private static volatile boolean sBlurReflectionAvailable = false;
    private static volatile Method sGetVriMethod;
    private static volatile Method sCreateBlurDrawableMethod;
    private static volatile Method sSetBlurRadiusMethod;
    private static volatile Method sSetCornerRadiusMethod;
    private static volatile Method sSetColorMethod;

    private LiquidGlassEngine() {}

    public static boolean isDarkMode(Context context) {
        if (context == null) return true;
        int ui = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_YES;
    }

    public static float tiltX() { return sTiltX; }
    public static float tiltY() { return sTiltY; }

    public static void updateTiltFromAngle(float angleRad) {
        sTiltX = clamp((float) Math.cos(angleRad), -1f, 1f);
        sTiltY = clamp((float) Math.sin(angleRad), -1f, 1f);
    }

    public static void registerLiveView(View view) {
        if (view != null) synchronized (sLiveViews) { sLiveViews.add(view); }
    }

    public static void unregisterLiveView(View view) {
        if (view != null) synchronized (sLiveViews) { sLiveViews.remove(view); }
    }

    public static void setSensorEnabled(Context context, boolean enable) {
        if (context == null) return;
        if (enable && !sSensorActive) {
            try {
                SensorManager sm = (SensorManager) context.getApplicationContext()
                        .getSystemService(Context.SENSOR_SERVICE);
                if (sm == null) return;
                Sensor accel = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
                if (accel == null) accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (accel == null) return;
                SensorEventListener listener = new SensorEventListener() {
                    private long lastPushMs = 0L;
                    @Override public void onSensorChanged(SensorEvent e) {
                        if (e == null || e.values == null || e.values.length < 2) return;
                        float tx = clamp(-e.values[0] / 6.5f, -1f, 1f);
                        float ty = clamp((e.values[1] - 4.5f) / 6.5f, -1f, 1f);
                        sTiltX = sTiltX * 0.80f + tx * 0.20f;
                        sTiltY = sTiltY * 0.80f + ty * 0.20f;
                        long now = SystemClock.uptimeMillis();
                        if (now - lastPushMs < 32L) return;
                        lastPushMs = now;
                        synchronized (sLiveViews) {
                            for (View v : sLiveViews) {
                                if (v != null && v.isAttachedToWindow() && v.getVisibility() == View.VISIBLE) {
                                    v.postInvalidateOnAnimation();
                                }
                            }
                        }
                    }
                    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
                };
                if (sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)) {
                    sSensorManager = sm;
                    sSensorListener = listener;
                    sSensorActive = true;
                }
            } catch (Throwable t) {
                Log.w(ControlCentreModule.TAG, "LiquidGlass tilt sensor init failed: " + t.getMessage());
            }
        } else if (!enable && sSensorActive) {
            try {
                if (sSensorManager != null && sSensorListener != null) {
                    sSensorManager.unregisterListener(sSensorListener);
                }
            } catch (Throwable ignored) {}
            sSensorActive = false;
            sSensorListener = null;
            sTiltX = 0f;
            sTiltY = 0f;
        }
    }

    private static void initBlurReflection() {
        if (sBlurReflectionChecked) return;
        sBlurReflectionChecked = true;
        try {
            Method getVri = View.class.getMethod("getViewRootImpl");
            getVri.setAccessible(true);
            Class<?> viewRootCls = getVri.getReturnType();
            Method create = viewRootCls.getMethod("createBackgroundBlurDrawable");
            create.setAccessible(true);
            Class<?> blurCls = create.getReturnType();
            Method setR = blurCls.getMethod("setBlurRadius", int.class);
            Method setCr = blurCls.getMethod("setCornerRadius", float.class);
            Method setCol = blurCls.getMethod("setColor", int.class);
            setR.setAccessible(true);
            setCr.setAccessible(true);
            setCol.setAccessible(true);
            sGetVriMethod = getVri;
            sCreateBlurDrawableMethod = create;
            sSetBlurRadiusMethod = setR;
            sSetCornerRadiusMethod = setCr;
            sSetColorMethod = setCol;
            sBlurReflectionAvailable = true;
            Log.i(ControlCentreModule.TAG, "LiquidGlass V11: BackgroundBlurDrawable reflection OK");
        } catch (Throwable t) {
            sBlurReflectionAvailable = false;
            Log.w(ControlCentreModule.TAG, "LiquidGlass V11: BackgroundBlurDrawable unavailable: " + t.getMessage());
        }
    }

    public static Drawable createHardwareBlurDrawable(View view) {
        initBlurReflection();
        if (!sBlurReflectionAvailable || view == null || !view.isAttachedToWindow()) return null;
        try {
            Object viewRoot = sGetVriMethod != null ? sGetVriMethod.invoke(view) : null;
            if (viewRoot == null) {
                ViewParent p = view.getRootView().getParent();
                if (p != null && p.getClass().getName().endsWith("ViewRootImpl")) viewRoot = p;
            }
            if (viewRoot == null) return null;
            Object drawable = sCreateBlurDrawableMethod.invoke(viewRoot);
            return drawable instanceof Drawable d ? d : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void updateHardwareBlurDrawable(Drawable blurDrawable, int blurRadiusPx, float cornerRadiusPx, int tintColor) {
        if (blurDrawable == null || !sBlurReflectionAvailable) return;
        try {
            sSetBlurRadiusMethod.invoke(blurDrawable, Math.max(0, blurRadiusPx));
            sSetCornerRadiusMethod.invoke(blurDrawable, Math.max(0f, cornerRadiusPx));
            sSetColorMethod.invoke(blurDrawable, tintColor);
        } catch (Throwable ignored) {}
    }

    public static int computeBlurRadiusPx(PanelSettings.LiquidGlass cfg, float density) {
        if (cfg == null || !cfg.enabled() || cfg.blurPercent() <= 0) return 0;
        float norm = cfg.blurPercent() / 100f;
        float styleScale = switch (cfg.style()) {
            case PanelSettings.LiquidGlass.STYLE_CLEAR -> 0.55f;
            case PanelSettings.LiquidGlass.STYLE_LIQUID -> 0.88f;
            case PanelSettings.LiquidGlass.STYLE_REFRACTION -> 0.94f;
            case PanelSettings.LiquidGlass.STYLE_FROSTED -> 1.42f;
            default -> 1.05f;
        };
        float dp = (6f + norm * 32f) * styleScale;
        return Math.round(Math.max(0f, Math.min(72f, dp)) * density);
    }

    public static int computeGlassBaseColor(PanelSettings.LiquidGlass cfg, boolean dark,
                                            boolean active, int accentColor, boolean isNotif) {
        float tintNorm = cfg.tintOpacityPercent() / 100f;
        float styleAlphaMul = switch (cfg.style()) {
            case PanelSettings.LiquidGlass.STYLE_CLEAR -> 0.55f;
            case PanelSettings.LiquidGlass.STYLE_LIQUID -> 0.78f;
            case PanelSettings.LiquidGlass.STYLE_REFRACTION -> 0.85f;
            case PanelSettings.LiquidGlass.STYLE_FROSTED -> 1.48f;
            default -> 1.0f;
        };

        if (active && !isNotif) {
            float activeOp = cfg.activeTintOpacityPercent() / 100f;
            if (cfg.keepWhiteActive()) {
                int alpha = Math.round((175f + 65f * activeOp) * Math.min(1.1f, styleAlphaMul));
                return Color.argb(Math.min(242, Math.max(90, alpha)), 248, 251, 255);
            }
            int acc = accentColor != 0 ? accentColor : 0xFF3378FF;
            int alpha = Math.round((54f + 166f * activeOp) * Math.min(1.15f, styleAlphaMul));
            return Color.argb(Math.min(232, Math.max(38, alpha)), Color.red(acc), Color.green(acc), Color.blue(acc));
        }

        if (dark) {
            int baseA = Math.round((20f + 108f * tintNorm) * styleAlphaMul);
            return Color.argb(Math.min(185, Math.max(14, baseA)), 235, 243, 255);
        } else {
            if (cfg.autoDarkenLightBg() && !cfg.blackIconsAndFont() && !isNotif) {
                float darkStr = cfg.darkenStrengthPercent() / 100f;
                int shade = Math.round(240f - 185f * darkStr);
                int baseA = Math.round((46f + 112f * tintNorm + 50f * darkStr) * styleAlphaMul);
                return Color.argb(Math.min(212, Math.max(24, baseA)), shade, Math.min(255, shade + 4), Math.min(255, shade + 10));
            }
            int baseA = Math.round((46f + 124f * tintNorm) * styleAlphaMul);
            return Color.argb(Math.min(215, Math.max(26, baseA)), 250, 252, 255);
        }
    }

    /**
     * Reusable AGSL Liquid Glass 2.0 Shader Painter.
     */
    public static final class GlassShaderPainter {
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private RuntimeShader agslShader;
        private boolean agslFailed = false;

        public GlassShaderPainter() {
            fallbackStrokePaint.setStyle(Paint.Style.STROKE);
        }

        private RuntimeShader ensureShader() {
            if (agslShader != null) return agslShader;
            if (agslFailed || Build.VERSION.SDK_INT < 33) return null;
            try {
                agslShader = new RuntimeShader(LIQUID_GLASS_AGSL);
                return agslShader;
            } catch (Throwable t) {
                agslFailed = true;
                Log.w(ControlCentreModule.TAG, "AGSL RuntimeShader compile fallback: " + t.getMessage());
                return null;
            }
        }

        public void draw(Canvas canvas, RectF bounds, float radiusPx,
                         PanelSettings.LiquidGlass cfg, boolean dark, boolean active,
                         int accentColor, float alphaMultiplier, boolean allowHighlight,
                         boolean isNotificationCard) {
            if (canvas == null || bounds == null || cfg == null || !cfg.enabled()) return;
            float w = bounds.width();
            float h = bounds.height();
            if (w <= 1f || h <= 1f || alphaMultiplier <= 0.005f) return;

            float r = Math.max(1f, Math.min(radiusPx, Math.min(w, h) * 0.5f));
            int baseColor = computeGlassBaseColor(cfg, dark, active, accentColor, isNotificationCard);
            float tintNorm = cfg.tintOpacityPercent() / 100f;
            float refNorm = cfg.refractionPercent() / 100f;
            float hiNorm = allowHighlight ? (cfg.highlightPercent() / 100f) : 0.14f;
            float dispNorm = (cfg.dispersion() && cfg.style() != PanelSettings.LiquidGlass.STYLE_FROSTED) ? 1.0f : 0.0f;

            RuntimeShader shader = ensureShader();
            if (shader != null) {
                try {
                    shader.setFloatUniform("uSize", w, h);
                    shader.setFloatUniform("uRadius", r);
                    shader.setFloatUniform("uRefraction", refNorm);
                    shader.setFloatUniform("uHighlight", hiNorm);
                    shader.setFloatUniform("uDispersion", dispNorm);
                    shader.setFloatUniform("uDarkMode", dark ? 1.0f : 0.0f);
                    shader.setFloatUniform("uIsActive", active ? 1.0f : 0.0f);
                    shader.setFloatUniform("uTintStrength", tintNorm);
                    shader.setFloatUniform("uStyle", (float) cfg.style());
                    shader.setFloatUniform("uTilt", cfg.tiltReactive() ? sTiltX : 0f, cfg.tiltReactive() ? sTiltY : 0f);
                    shader.setFloatUniform("uBaseColor",
                            Color.red(baseColor) / 255f,
                            Color.green(baseColor) / 255f,
                            Color.blue(baseColor) / 255f,
                            Color.alpha(baseColor) / 255f);
                    shader.setFloatUniform("uAlpha", clamp(alphaMultiplier, 0f, 1f));
                    shaderPaint.setShader(shader);

                    int save = canvas.save();
                    canvas.translate(bounds.left, bounds.top);
                    canvas.drawRect(0f, 0f, w, h, shaderPaint);
                    canvas.restoreToCount(save);
                    return;
                } catch (Throwable ignored) {}
            }

            int fillA = Math.round(Color.alpha(baseColor) * alphaMultiplier);
            fallbackFillPaint.setColor(Color.argb(fillA, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)));
            canvas.drawRoundRect(bounds, r, r, fallbackFillPaint);
            fallbackStrokePaint.setStrokeWidth(1.5f);
            fallbackStrokePaint.setColor(Color.argb(Math.round(140 * hiNorm * alphaMultiplier), 255, 255, 255));
            canvas.drawRoundRect(bounds, r, r, fallbackStrokePaint);
        }
    }

    /**
     * Reusable Drawable wrapper around GlassShaderPainter for Notification cards,
     * Volume panel, Fluid Cloud, and Launcher Dock/Folders/Popups/Cards.
     */
    public static final class LiquidGlassDrawable extends Drawable {
        private final GlassShaderPainter painter = new GlassShaderPainter();
        private final RectF rectF = new RectF();
        private PanelSettings.LiquidGlass config = PanelSettings.DEFAULT_LIQUID_GLASS;
        private float cornerRadiusPx = 0f;
        private boolean dark = true;
        private boolean active = false;
        private int accentColor = 0;
        private boolean allowHighlight = true;
        private boolean isNotifCard = false;
        private float opacityScale = 1f;
        private int drawableAlpha = 255;

        public void configure(PanelSettings.LiquidGlass cfg, float cornerRadiusPx, boolean dark,
                              boolean active, int accentColor, boolean allowHighlight,
                              boolean isNotifCard, float opacityScale) {
            this.config = cfg != null ? cfg : PanelSettings.DEFAULT_LIQUID_GLASS;
            this.cornerRadiusPx = Math.max(0f, cornerRadiusPx);
            this.dark = dark;
            this.active = active;
            this.accentColor = accentColor;
            this.allowHighlight = allowHighlight;
            this.isNotifCard = isNotifCard;
            this.opacityScale = clamp(opacityScale, 0f, 1f);
            invalidateSelf();
        }

        public void setCornerRadiusPx(float r) {
            if (Math.abs(this.cornerRadiusPx - r) > 0.5f) {
                this.cornerRadiusPx = Math.max(0f, r);
                invalidateSelf();
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty() || !config.enabled() || drawableAlpha <= 1) return;
            rectF.set(b);
            float r = cornerRadiusPx > 0f ? cornerRadiusPx : Math.min(rectF.width(), rectF.height()) * 0.34f;
            float totalAlpha = (drawableAlpha / 255f) * opacityScale;
            painter.draw(canvas, rectF, r, config, dark, active, accentColor, totalAlpha, allowHighlight, isNotifCard);
        }

        @Override public void setAlpha(int alpha) {
            if (drawableAlpha != alpha) {
                drawableAlpha = Math.max(0, Math.min(255, alpha));
                invalidateSelf();
            }
        }

        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Gravity/Accelerometer tilt tracker updating global AGSL light direction + optional callback.
     */
    public static final class TiltTracker implements SensorEventListener {
        private final SensorManager manager;
        private final Sensor sensor;
        private final Consumer<Float> listener;
        private boolean registered;
        private float angle = (float) (Math.PI * 0.25);

        public TiltTracker(Context context, Consumer<Float> listener) {
            this.listener = listener;
            manager = context != null ? context.getSystemService(SensorManager.class) : null;
            Sensor s = manager != null ? manager.getDefaultSensor(Sensor.TYPE_GRAVITY) : null;
            if (s == null && manager != null) s = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            sensor = s;
        }

        public void setActive(boolean active) {
            if (manager == null || sensor == null) return;
            if (active && !registered) {
                try {
                    registered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
                } catch (RuntimeException ignored) {
                    registered = false;
                }
            } else if (!active && registered) {
                try {
                    manager.unregisterListener(this);
                } catch (RuntimeException ignored) {}
                registered = false;
            }
        }

        public float currentAngle() { return angle; }

        @Override public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length < 2) return;
            float tx = clamp(-event.values[0] / 6.5f, -1f, 1f);
            float ty = clamp((event.values[1] - 4.5f) / 6.5f, -1f, 1f);
            sTiltX = sTiltX * 0.80f + tx * 0.20f;
            sTiltY = sTiltY * 0.80f + ty * 0.20f;
            float target = (float) Math.atan2(event.values[1] + 3.5f, event.values[0] + 3.5f);
            float diff = target - angle;
            while (diff > Math.PI) diff -= (float) (2.0 * Math.PI);
            while (diff < -Math.PI) diff += (float) (2.0 * Math.PI);
            angle += diff * 0.14f;
            if (listener != null) listener.accept(angle);
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    }

    /**
     * Persistent Hardware-blurred Liquid Glass 2.0 backdrop view for Control Centre tiles, sliders & media.
     * NEVER detaches BackgroundBlurDrawable during open/close — prevents Frame-1 disappear bug completely!
     */
    public static final class GlassBackdropView extends View {
        private PanelSettings.LiquidGlass config = PanelSettings.DEFAULT_LIQUID_GLASS;
        private float cornerRadiusPx = 0f;
        private boolean active = false;
        private int accentColor = 0;
        private boolean darkSurface = true;
        private float blurFraction = 1f;
        private Drawable hardwareBlur;
        private final GlassShaderPainter painter = new GlassShaderPainter();
        private final RectF bounds = new RectF();
        private int lastBlurPx = -1;
        private float lastCornerPx = -1f;
        private int lastBlurAlpha = -1;

        public GlassBackdropView(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setWillNotDraw(false);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    int w = view.getWidth();
                    int h = view.getHeight();
                    if (w <= 0 || h <= 0) return;
                    outline.setRoundRect(0, 0, w, h, resolvedRadius(w, h));
                }
            });
            setClipToOutline(true);
        }

        public void configure(PanelSettings.LiquidGlass cfg, float radiusPx, boolean active,
                              int activeColor, boolean isMedia, boolean isSlider,
                              boolean dark, float angleRad) {
            this.config = cfg != null ? cfg : PanelSettings.DEFAULT_LIQUID_GLASS;
            this.cornerRadiusPx = Math.max(0f, radiusPx);
            this.active = active && !isMedia && !isSlider;
            this.accentColor = activeColor;
            this.darkSurface = dark;
            if (this.config.enabled()) {
                if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            } else {
                if (getVisibility() != GONE) setVisibility(GONE);
            }
            invalidateOutline();
            syncHardwareBlur(false);
            invalidate();
        }

        public void setLiveBlurFraction(float fraction) {
            float clamped = clamp(fraction, 0f, 1f);
            if (Math.abs(this.blurFraction - clamped) < 0.008f
                    && !((clamped <= 0.008f && lastBlurPx > 0) || (clamped > 0.008f && lastBlurPx <= 0))) {
                return;
            }
            this.blurFraction = clamped;
            if (config == null || !config.enabled()) {
                zeroBlurOnly();
                return;
            }
            // Keep View VISIBLE during animation so BackgroundBlurDrawable stays warm in SurfaceFlinger!
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            syncHardwareBlur(false);
            invalidate();
        }

        public void setTiltAngle(float angleRad) {
            if (config == null || !config.enabled() || !config.tiltReactive()) return;
            invalidate();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            registerLiveView(this);
            ensureHardwareBlur();
            syncHardwareBlur(true);
        }

        @Override protected void onDetachedFromWindow() {
            unregisterLiveView(this);
            super.onDetachedFromWindow();
            if (hardwareBlur != null) {
                updateHardwareBlurDrawable(hardwareBlur, 0, 0f, Color.TRANSPARENT);
                hardwareBlur.setAlpha(0);
                setBackground(null);
                hardwareBlur = null;
                lastBlurPx = -1;
                lastBlurAlpha = -1;
            }
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            bounds.set(0f, 0f, w, h);
            invalidateOutline();
            syncHardwareBlur(true);
        }

        private float resolvedRadius(int w, int h) {
            if (w <= 0 || h <= 0) return 0f;
            float maxR = Math.min(w, h) * 0.5f;
            float target = cornerRadiusPx > 0f ? cornerRadiusPx : DEFAULT_RADIUS_DP * getResources().getDisplayMetrics().density;
            return Math.min(target, maxR);
        }

        private void ensureHardwareBlur() {
            if (hardwareBlur != null || !isAttachedToWindow()) return;
            if (config == null || !config.enabled()) return;
            Drawable created = createHardwareBlurDrawable(this);
            if (created != null) {
                hardwareBlur = created;
                setBackground(created);
                lastBlurPx = -1;
                lastBlurAlpha = -1;
            }
        }

        private void zeroBlurOnly() {
            if (hardwareBlur != null && (lastBlurPx != 0 || lastBlurAlpha != 0)) {
                updateHardwareBlurDrawable(hardwareBlur, 0, resolvedRadius(getWidth(), getHeight()), Color.TRANSPARENT);
                hardwareBlur.setAlpha(0);
                lastBlurPx = 0;
                lastBlurAlpha = 0;
            }
        }

        private void syncHardwareBlur(boolean force) {
            if (!isAttachedToWindow()) return;
            if (config == null || !config.enabled()) {
                zeroBlurOnly();
                return;
            }
            ensureHardwareBlur();
            if (hardwareBlur == null) return;
            float density = getResources().getDisplayMetrics().density;
            int fullBlurPx = computeBlurRadiusPx(config, density);
            // Smooth curve: appears immediately from frame 1 of open, fades cleanly to 0 on close
            float smoothFrac = blurFraction <= 0.008f ? 0f : (float) Math.pow(blurFraction, 0.72);
            int blurPx = smoothFrac <= 0f ? 0 : Math.max(1, Math.round(fullBlurPx * smoothFrac));
            int blurAlpha = Math.round(255f * smoothFrac);
            float r = resolvedRadius(getWidth(), getHeight());
            if (!force && blurPx == lastBlurPx && Math.abs(r - lastCornerPx) < 0.5f && blurAlpha == lastBlurAlpha) {
                return;
            }
            lastBlurPx = blurPx;
            lastCornerPx = r;
            lastBlurAlpha = blurAlpha;
            updateHardwareBlurDrawable(hardwareBlur, blurPx, r, Color.TRANSPARENT);
            hardwareBlur.setAlpha(blurAlpha);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (config == null || !config.enabled() || blurFraction <= 0.008f) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            bounds.set(0f, 0f, w, h);
            float r = resolvedRadius(w, h);
            painter.draw(canvas, bounds, r, config, darkSurface, active, accentColor, blurFraction, true, false);
        }
    }

    /**
     * Circular Liquid Glass 2.0 decorator for Control Centre Edit, Settings & More buttons.
     */
    public static final class StandaloneGlassDecorator {
        private static final int SAVED_OUTLINE_TAG = 0x5A7B2001;
        private static final int SAVED_CLIP_TAG = 0x5A7B2002;
        private static final int SAVED_FG_TAG = 0x5A7B2003;
        private static final int FG_DRAWABLE_TAG = 0x5A7B2004;
        private static final int ACTIVE_TAG = 0x5A7B2005;

        private static final ViewOutlineProvider CIRCULAR_OUTLINE = new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                int w = view.getWidth(), h = view.getHeight();
                if (w <= 0 || h <= 0) return;
                int size = Math.min(w, h);
                int left = (w - size) / 2, top = (h - size) / 2;
                outline.setOval(left, top, left + size, top + size);
            }
        };

        public static void apply(View target, PanelSettings.LiquidGlass cfg, float tiltAngle, boolean darkSurface) {
            if (target == null) return;
            boolean active = cfg != null && cfg.enabled() && cfg.bottomButtons();
            boolean wasActive = Boolean.TRUE.equals(target.getTag(ACTIVE_TAG));

            if (!active) {
                if (!wasActive) return;
                Object savedOutline = target.getTag(SAVED_OUTLINE_TAG);
                target.setOutlineProvider(savedOutline instanceof ViewOutlineProvider p ? p : ViewOutlineProvider.BACKGROUND);
                target.setClipToOutline(Boolean.TRUE.equals(target.getTag(SAVED_CLIP_TAG)));
                Object savedFg = target.getTag(SAVED_FG_TAG);
                target.setForeground(savedFg instanceof Drawable d ? d : null);
                target.setTag(FG_DRAWABLE_TAG, null);
                target.setTag(ACTIVE_TAG, Boolean.FALSE);
                target.invalidateOutline();
                target.invalidate();
                return;
            }

            LiquidGlassDrawable fg;
            if (!wasActive) {
                target.setTag(SAVED_OUTLINE_TAG, target.getOutlineProvider());
                target.setTag(SAVED_CLIP_TAG, target.getClipToOutline());
                target.setTag(SAVED_FG_TAG, target.getForeground());
                target.setOutlineProvider(CIRCULAR_OUTLINE);
                target.setClipToOutline(true);
                fg = new LiquidGlassDrawable();
                target.setForeground(fg);
                target.setTag(FG_DRAWABLE_TAG, fg);
                target.setTag(ACTIVE_TAG, Boolean.TRUE);
                target.invalidateOutline();
            } else {
                Object existing = target.getTag(FG_DRAWABLE_TAG);
                if (existing instanceof LiquidGlassDrawable d) fg = d;
                else {
                    fg = new LiquidGlassDrawable();
                    target.setForeground(fg);
                    target.setTag(FG_DRAWABLE_TAG, fg);
                }
            }
            float r = Math.min(target.getWidth(), target.getHeight()) * 0.5f;
            fg.configure(cfg, r > 0 ? r : 999f, darkSurface, false, 0, true, false, 0.85f);
            target.invalidate();
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
