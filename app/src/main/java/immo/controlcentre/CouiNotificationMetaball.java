package immo.controlcentre;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import java.lang.reflect.Method;

/**
 * ColorOS 17 Notification Shade Visual Effects:
 *  1) Tilt-Shift Top & Bottom Progressive Edge Blur/Melt (from OplusNotificationTiltShiftBlurController)
 *  2) Metaball Liquid Swipe Menu Neck (from NotificationMenuRowMetaBallController & BlurDrawableShaderMetaBallStringKt)
 */
final class CouiNotificationMetaball {
    private static final String METABALL_SWIPE_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float4 uCardRect;\n"
            + "uniform float  uCardRadius;\n"
            + "uniform float2 uPillCenter;\n"
            + "uniform float  uPillRadius;\n"
            + "uniform float  uSmoothK;\n"
            + "uniform float4 uFillColor;\n"
            + "uniform float4 uRimColor;\n"
            + "uniform float  uAlpha;\n"
            + "\n"
            + "float sdRoundBox(float2 p, float2 b, float r) {\n"
            + "    float2 q = abs(p) - b + r;\n"
            + "    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;\n"
            + "}\n"
            + "\n"
            + "float smin(float a, float b, float k) {\n"
            + "    float h = clamp(0.5 + 0.5 * (b - a) / max(k, 0.001), 0.0, 1.0);\n"
            + "    return mix(b, a, h) - k * h * (1.0 - h);\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 xy) {\n"
            + "    float2 cardCenter = (uCardRect.xy + uCardRect.zw) * 0.5;\n"
            + "    float2 cardHalf = max((uCardRect.zw - uCardRect.xy) * 0.5, float2(2.0));\n"
            + "    float dCard = sdRoundBox(xy - cardCenter, cardHalf, min(uCardRadius, min(cardHalf.x, cardHalf.y)));\n"
            + "    float dPill = length(xy - uPillCenter) - uPillRadius;\n"
            + "    float dFused = smin(dCard, dPill, uSmoothK);\n"
            + "    float outsideCard = smoothstep(-0.8, 1.4, dCard);\n"
            + "    float shape = (1.0 - smoothstep(-1.0, 1.0, dFused)) * outsideCard;\n"
            + "    if (shape < 0.002) return half4(0.0);\n"
            + "\n"
            + "    float rimBand = (1.0 - smoothstep(0.0, 2.6, abs(dFused))) * outsideCard;\n"
            + "    float3 rgb = clamp(uFillColor.rgb + uRimColor.rgb * rimBand * uRimColor.a, 0.0, 1.0);\n"
            + "    float a = clamp((uFillColor.a + rimBand * uRimColor.a * 0.72) * shape * uAlpha, 0.0, 1.0);\n"
            + "    return half4(rgb * a, a);\n"
            + "}\n";

    private static RuntimeShader sMetaballShader;
    private static boolean sMetaballFailed;
    private static final Paint sMetaballPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sTiltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sFallbackPillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static volatile boolean sOplusGradResolved;
    private static Method sCreateGradBlur;
    private static Method sSetBgRenderEffect;

    private CouiNotificationMetaball() {}

    private static RuntimeShader ensureMetaballShader() {
        if (sMetaballShader != null) return sMetaballShader;
        if (sMetaballFailed || Build.VERSION.SDK_INT < 33) return null;
        try {
            sMetaballShader = new RuntimeShader(METABALL_SWIPE_AGSL);
            return sMetaballShader;
        } catch (Throwable ignored) {
            sMetaballFailed = true;
            return null;
        }
    }

    static void drawSwipeMetaball(Canvas canvas, View row, float translationX,
                                  int cardTop, int cardBottom, float cornerRadius,
                                  PanelSettings.LiquidGlass cfg, boolean dark) {
        if (canvas == null || row == null || cfg == null || !cfg.enabled() || !cfg.notifCardsGlass()) return;
        if (cfg.style() != PanelSettings.LiquidGlass.STYLE_COUI_GLASS) return;
        float absTx = Math.abs(translationX);
        float density = row.getResources().getDisplayMetrics().density;
        float minReveal = 10f * density;
        if (absTx < minReveal) return;

        int w = row.getWidth();
        int h = cardBottom - cardTop;
        if (w <= 20 || h <= 20) return;

        boolean revealRight = translationX < 0f;
        float pillR = Math.min(22f * density, h * 0.34f);
        float maxSnap = 92f * density;
        float progress = Math.max(0f, Math.min(1f, (absTx - minReveal) / maxSnap));
        float appearAlpha = Math.min(1f, progress * 2.2f);

        float detach = Math.max(0f, (progress - 0.62f) / 0.38f);
        float smoothK = Math.max(2f, (26.0f * density * 0.42f) * (1f - detach * 0.85f));

        float cardLeft = translationX;
        float cardRight = w + translationX;
        float pillCy = cardTop + h * 0.5f;
        float margin = 14f * density;
        float pillCx = revealRight
                ? Math.max(cardRight + pillR * 0.35f, w - pillR - margin)
                : Math.min(cardLeft - pillR * 0.35f, pillR + margin);

        int fillArgb = dark ? Color.argb(148, 46, 48, 56) : Color.argb(176, 244, 246, 250);
        int rimArgb = dark ? Color.argb(190, 255, 255, 255) : Color.argb(175, 255, 255, 255);

        RuntimeShader sh = canvas.isHardwareAccelerated() ? ensureMetaballShader() : null;
        if (sh != null) {
            try {
                sh.setFloatUniform("uSize", (float) w, (float) Math.max(cardBottom, row.getHeight()));
                sh.setFloatUniform("uCardRect", cardLeft, (float) cardTop, cardRight, (float) cardBottom);
                sh.setFloatUniform("uCardRadius", cornerRadius);
                sh.setFloatUniform("uPillCenter", pillCx, pillCy);
                sh.setFloatUniform("uPillRadius", pillR * (0.68f + 0.32f * progress));
                sh.setFloatUniform("uSmoothK", smoothK);
                sh.setFloatUniform("uFillColor",
                        Color.red(fillArgb) / 255f,
                        Color.green(fillArgb) / 255f,
                        Color.blue(fillArgb) / 255f,
                        Color.alpha(fillArgb) / 255f);
                sh.setFloatUniform("uRimColor",
                        Color.red(rimArgb) / 255f,
                        Color.green(rimArgb) / 255f,
                        Color.blue(rimArgb) / 255f,
                        (cfg.edgeLighting() ? (Color.alpha(rimArgb) / 255f) : 0f));
                sh.setFloatUniform("uAlpha", appearAlpha);
                sMetaballPaint.setShader(sh);
                canvas.drawRect(0f, Math.max(0f, cardTop - 8f), w, cardBottom + 8f, sMetaballPaint);
                return;
            } catch (Throwable ignored) {}
        }

        sFallbackPillPaint.setColor(Color.argb(Math.round(Color.alpha(fillArgb) * appearAlpha),
                Color.red(fillArgb), Color.green(fillArgb), Color.blue(fillArgb)));
        canvas.drawCircle(pillCx, pillCy, pillR * (0.68f + 0.32f * progress), sFallbackPillPaint);
    }

    static void drawTiltShiftEdges(Canvas canvas, View nssl, float expandFraction,
                                   PanelSettings.LiquidGlass cfg, boolean dark) {
        if (canvas == null || nssl == null || cfg == null || !cfg.enabled() || !cfg.notifCardsGlass()) return;
        if (cfg.style() != PanelSettings.LiquidGlass.STYLE_COUI_GLASS) return;
        if (expandFraction <= 0.08f) return;

        int w = nssl.getWidth();
        int h = nssl.getHeight();
        if (w <= 40 || h <= 160) return;

        float density = nssl.getResources().getDisplayMetrics().density;
        float topBandH = Math.min(h * 0.14f, 64f * density);
        float botBandH = Math.min(h * 0.13f, 58f * density);
        float alpha = Math.min(1f, (expandFraction - 0.08f) * 1.4f);

        int edgeCol = dark
                ? Color.argb(Math.round(92f * alpha), 14, 16, 22)
                : Color.argb(Math.round(74f * alpha), 236, 240, 248);
        int midCol = dark
                ? Color.argb(Math.round(34f * alpha), 22, 26, 36)
                : Color.argb(Math.round(28f * alpha), 240, 244, 252);

        sTiltPaint.setShader(new LinearGradient(
                0f, 0f, 0f, topBandH,
                new int[]{edgeCol, midCol, Color.TRANSPARENT},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, topBandH, sTiltPaint);

        sTiltPaint.setShader(new LinearGradient(
                0f, h - botBandH, 0f, h,
                new int[]{Color.TRANSPARENT, midCol, edgeCol},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, h - botBandH, w, h, sTiltPaint);
        sTiltPaint.setShader(null);
    }

    static void tryApplyNativeTiltShiftRenderEffect(View container, boolean enable, float density) {
        if (container == null || Build.VERSION.SDK_INT < 33) return;
        try {
            if (!sOplusGradResolved) {
                sOplusGradResolved = true;
                Class<?> ore = Class.forName("com.oplus.graphics.OplusRenderEffect");
                sCreateGradBlur = ore.getMethod("createGradientBlurEffect",
                        float.class, float.class, boolean.class, float.class, int.class, int.class, int.class);
                Class<?> ovb = Class.forName("com.oplus.view.OplusViewBackgroundRenderEffect");
                sSetBgRenderEffect = ovb.getMethod("setBackgroundRenderEffect", RenderEffect.class, View.class);
            }
            if (sCreateGradBlur != null && sSetBgRenderEffect != null) {
                if (enable) {
                    RenderEffect eff = (RenderEffect) sCreateGradBlur.invoke(
                            null, 50f * (density / 3f), 4f, true, 1f, 0, 0, 0);
                    if (eff != null) sSetBgRenderEffect.invoke(null, eff, container);
                } else {
                    sSetBgRenderEffect.invoke(null, null, container);
                }
            }
        } catch (Throwable ignored) {}
    }
}
