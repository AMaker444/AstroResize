package immo.controlcentre;

import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

/**
 * ColorOS 17 Media Panel MultiLight Animated AGSL Shader.
 * Ported from SystemUI com.oplus.systemui.qs.media.multilight.MultiLightShaderParams:
 *  - Album-art reactive concentric radial light waves (blendCircle + u_time)
 *  - Dual-color gradient contour glow (blendEdge, u_edgeArray[20])
 *  - Soft inner glass ambient shadow (blendShadowColor, u_shadowArray[16])
 */
final class CouiMediaMultiLight {
    private static final String MULTILIGHT_AGSL = ""
            + "uniform int u_cornerType;\n"
            + "uniform float u_commonArray[12];\n"
            + "uniform float u_shadow;\n"
            + "uniform float u_shadowArray[16];\n"
            + "uniform float u_edge;\n"
            + "uniform float u_edgeArray[20];\n"
            + "uniform float u_circle;\n"
            + "uniform float u_circleArray[14];\n"
            + "uniform float u_time;\n"
            + "uniform float u_overallAlpha;\n"
            + "\n"
            + "const float EPS = 1e-6;\n"
            + "\n"
            + "float getQuadrantValue(float2 pos, float4 values) {\n"
            + "    float2 s = step(float2(0.0), pos);\n"
            + "    float valueTop = mix(values.x, values.y, s.x);\n"
            + "    float valueBot = mix(values.w, values.z, s.x);\n"
            + "    return mix(valueTop, valueBot, s.y);\n"
            + "}\n"
            + "\n"
            + "struct CommonDataRect {\n"
            + "    float2 halfResolution;\n"
            + "    float2 pos;\n"
            + "    float2 halfSize;\n"
            + "    float coner;\n"
            + "    float weight;\n"
            + "    float preCalcMinC;\n"
            + "};\n"
            + "\n"
            + "float RBoxConer(float2 p, float2 b, float r) {\n"
            + "    float2 q = abs(p) - b + r;\n"
            + "    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;\n"
            + "}\n"
            + "\n"
            + "float noise(float2 p) {\n"
            + "    return fract(sin(dot(p.yx, float2(79.1214, 78.233))) * 43760.5453);\n"
            + "}\n"
            + "\n"
            + "float softLight(float A, float B) {\n"
            + "    float l = B - (1.0 - 2.0 * A) * B * (1.0 - B);\n"
            + "    float h = B + (2.0 * A - 1.0) * (sqrt(max(B, 0.0)) - B);\n"
            + "    return mix(l, h, step(0.5, A));\n"
            + "}\n"
            + "\n"
            + "float4 blendShadowColor(CommonDataRect rectData, float4 color, float d, float2 fragCoord) {\n"
            + "    float2 uFadeAlpha = float2(u_shadowArray[0], u_shadowArray[1]);\n"
            + "    float3 uFadeInColor = float3(u_shadowArray[2], u_shadowArray[3], u_shadowArray[4]);\n"
            + "    float uFadeIn = u_shadowArray[5];\n"
            + "    float2 uFadeOffset = float2(u_shadowArray[6], u_shadowArray[7]);\n"
            + "    float2 uFadeScale = float2(u_shadowArray[8], u_shadowArray[9]);\n"
            + "    float uFadeInPara = u_shadowArray[10];\n"
            + "    float3 uFadeOutColor = float3(u_shadowArray[11], u_shadowArray[12], u_shadowArray[13]);\n"
            + "    float uFadeOut = u_shadowArray[14];\n"
            + "    float uFadeOutPara = u_shadowArray[15];\n"
            + "\n"
            + "    float2 fadeConer = min(float2(rectData.preCalcMinC), float2(uFadeIn, uFadeOut) * 1.2);\n"
            + "    fadeConer.y = max(fadeConer.y, rectData.coner);\n"
            + "    float fadeInAlpha = 0.0;\n"
            + "    float fadeOutAlpha = 0.0;\n"
            + "\n"
            + "    if (uFadeAlpha.x > 0.001) {\n"
            + "        float2 pos_new = rectData.pos - uFadeOffset;\n"
            + "        fadeConer.x = max(fadeConer.x, rectData.coner);\n"
            + "        float fadeLine = -uFadeIn;\n"
            + "        float2 halfSizeFade = rectData.halfSize * uFadeScale;\n"
            + "        float fadeSdf = RBoxConer(pos_new, halfSizeFade, min(fadeConer.x, min(halfSizeFade.x, halfSizeFade.y)));\n"
            + "        float alpha = smoothstep(fadeLine, 0.0, fadeSdf);\n"
            + "        float alpha_6 = alpha * alpha * alpha;\n"
            + "        alpha_6 *= alpha_6;\n"
            + "        fadeInAlpha = mix(alpha, alpha_6, uFadeInPara) * uFadeAlpha.x;\n"
            + "    }\n"
            + "    if (uFadeAlpha.y > 0.001) {\n"
            + "        float fadeLine = -uFadeOut;\n"
            + "        float alpha = smoothstep(fadeLine, 0.0, d);\n"
            + "        float alpha_6 = alpha * alpha * alpha;\n"
            + "        alpha_6 *= alpha_6;\n"
            + "        fadeOutAlpha = mix(alpha, alpha_6, uFadeOutPara) * uFadeAlpha.y;\n"
            + "    }\n"
            + "    float n = clamp((noise(fragCoord / 1080.0) - 0.5) * 0.01 + 0.5, 0.0, 1.0);\n"
            + "    fadeInAlpha = clamp(softLight(n, fadeInAlpha), 0.0, 1.0);\n"
            + "    fadeOutAlpha = clamp(softLight(n, fadeOutAlpha), 0.0, 1.0);\n"
            + "    float4 colorIn = float4(uFadeInColor * fadeInAlpha, fadeInAlpha);\n"
            + "    float4 colorOut = float4(uFadeOutColor * fadeOutAlpha, fadeOutAlpha);\n"
            + "    float4 fadeColor = float4(colorIn.rgb * (1.0 - colorOut.a) + colorOut.rgb, colorIn.a * (1.0 - colorOut.a) + colorOut.a);\n"
            + "    return float4(color.rgb * (1.0 - fadeColor.a) + fadeColor.rgb, color.a * (1.0 - fadeColor.a) + fadeColor.a);\n"
            + "}\n"
            + "\n"
            + "float getDis(float2 pos, float2 halfsize) {\n"
            + "    float2 rect = abs(pos - halfsize);\n"
            + "    return rect.x + rect.y;\n"
            + "}\n"
            + "\n"
            + "float4 blendEdge(CommonDataRect rectData, float4 color, float d) {\n"
            + "    float3 uRectLineColorStart = float3(u_edgeArray[0], u_edgeArray[1], u_edgeArray[2]);\n"
            + "    float3 uRectLineColorEnd = float3(u_edgeArray[3], u_edgeArray[4], u_edgeArray[5]);\n"
            + "    float2 uRectLineNear = float2(u_edgeArray[6], u_edgeArray[7]);\n"
            + "    float2 uRectLineFar = float2(u_edgeArray[8], u_edgeArray[9]);\n"
            + "    float2 uRectLineAlpha = float2(u_edgeArray[10], u_edgeArray[11]);\n"
            + "    float4 uRectLineFade = float4(u_edgeArray[12], u_edgeArray[13], u_edgeArray[14], u_edgeArray[15]);\n"
            + "    float uAngle = u_edgeArray[16];\n"
            + "    float uRectLinePara = u_edgeArray[17];\n"
            + "    float uRectLineColorPara = u_edgeArray[18];\n"
            + "\n"
            + "    float2 rectLineNear = float2(uRectLineNear.x, uRectLineNear.x + uRectLineNear.y);\n"
            + "    float2 rectLineFar = float2(uRectLineFar.x, uRectLineFar.x + uRectLineFar.y);\n"
            + "    float4 rectLineFade = float4(uRectLineFade.x, uRectLineFade.x + uRectLineFade.y, uRectLineFade.z, uRectLineFade.z + uRectLineFade.w);\n"
            + "    if (d < -max(rectLineNear.y, rectLineFar.y)) return color;\n"
            + "\n"
            + "    float distanceAll = (rectData.halfSize.x + rectData.halfSize.y) * 2.0;\n"
            + "    float2 halfSize = rectData.halfSize;\n"
            + "    float ratio = mod(uAngle + rectData.halfSize.x / max(distanceAll, 1.0) * 0.5 + 0.5, 1.0);\n"
            + "    float posLen = max(length(rectData.pos), 1e-5);\n"
            + "    float2 dir_pos = rectData.pos / posLen;\n"
            + "    float2 dirAbs_pos = abs(dir_pos);\n"
            + "    float2 pos_n = min(float2(dirAbs_pos.xy * halfSize.yx / max(float2(0.001), dirAbs_pos.yx)), halfSize) * sign(dir_pos);\n"
            + "    float2 halfSize_sym = float2(-halfSize.y, halfSize.x);\n"
            + "    float flag = mix(-1.0, 1.0, step(ratio, 0.5)) * dot(halfSize_sym, pos_n);\n"
            + "    float dis_point = distanceAll * min(ratio, 1.0 - ratio) * 2.0;\n"
            + "    float dis_pos = getDis(pos_n, halfSize);\n"
            + "    float distance_near = mix(dis_point + dis_pos, abs(dis_point - dis_pos), step(0.0, flag));\n"
            + "    distance_near = min(2.0 * distanceAll - distance_near, distance_near);\n"
            + "    float lineNearAlpha = smoothstep(rectLineFade.y * distanceAll, rectLineFade.x * distanceAll, distance_near);\n"
            + "    float lineFarAlpha = smoothstep(rectLineFade.w * distanceAll, rectLineFade.z * distanceAll, distanceAll - distance_near);\n"
            + "\n"
            + "    float lineNearSdf = smoothstep(-rectLineNear.y, -rectLineNear.x, d);\n"
            + "    float lineFarSdf = smoothstep(-rectLineFar.y, -rectLineFar.x, d);\n"
            + "    float n6 = lineNearSdf * lineNearSdf * lineNearSdf; n6 *= n6;\n"
            + "    lineNearSdf = mix(lineNearSdf, n6, uRectLinePara);\n"
            + "    float f6 = lineFarSdf * lineFarSdf * lineFarSdf; f6 *= f6;\n"
            + "    lineFarSdf = mix(lineFarSdf, f6, uRectLinePara);\n"
            + "\n"
            + "    float colorNearMix = smoothstep(rectLineFade.y * distanceAll, 0.0, distance_near);\n"
            + "    float cn6 = colorNearMix * colorNearMix * colorNearMix; cn6 *= cn6;\n"
            + "    colorNearMix = mix(colorNearMix, cn6, uRectLineColorPara);\n"
            + "    float colorFarMix = smoothstep(rectLineFade.w * distanceAll, 0.0, distanceAll - distance_near);\n"
            + "    float cf6 = colorFarMix * colorFarMix * colorFarMix; cf6 *= cf6;\n"
            + "    colorFarMix = mix(colorFarMix, cf6, uRectLineColorPara);\n"
            + "\n"
            + "    float4 colorNear = float4(mix(uRectLineColorEnd, uRectLineColorStart, colorNearMix), lineNearAlpha * uRectLineAlpha.x * lineNearSdf);\n"
            + "    float4 colorFar = float4(mix(uRectLineColorEnd, uRectLineColorStart, colorFarMix), lineFarAlpha * uRectLineAlpha.y * lineFarSdf);\n"
            + "    colorNear.rgb *= colorNear.a;\n"
            + "    colorFar.rgb *= colorFar.a;\n"
            + "    float4 rectLineColor = float4(colorFar.rgb * (1.0 - colorNear.a) + colorNear.rgb, colorFar.a * (1.0 - colorNear.a) + colorNear.a);\n"
            + "    return float4(color.rgb * (1.0 - rectLineColor.a) + rectLineColor.rgb, color.a * (1.0 - rectLineColor.a) + rectLineColor.a);\n"
            + "}\n"
            + "\n"
            + "float getCircleMask(float2 pos, float4 factor) {\n"
            + "    float circleLen = length(pos);\n"
            + "    float ratio = u_commonArray[0] * 0.000926;\n"
            + "    float4 rf = factor * ratio;\n"
            + "    return smoothstep(rf.x - rf.z, rf.x, circleLen)\n"
            + "         - smoothstep(rf.x + rf.y, rf.x + rf.y + rf.w, circleLen);\n"
            + "}\n"
            + "\n"
            + "float4 blendCircle(CommonDataRect rectData, float4 color) {\n"
            + "    float2 uCirclePos = float2(u_circleArray[0], u_circleArray[1]);\n"
            + "    float uCircleSpeed = u_circleArray[2];\n"
            + "    float uCircleFreq = max(u_circleArray[3], 10.0);\n"
            + "    float uCircleAlpha = u_circleArray[4];\n"
            + "    float3 uCircleColor = float3(u_circleArray[5], u_circleArray[6], u_circleArray[7]);\n"
            + "    float2 uCircleWidth2 = float2(u_circleArray[8], u_circleArray[9]);\n"
            + "    float4 uCircleMaskDis = float4(u_circleArray[10], u_circleArray[11], u_circleArray[12], u_circleArray[13]);\n"
            + "\n"
            + "    float2 rel = rectData.pos - uCirclePos;\n"
            + "    float distFromCenter = length(rel);\n"
            + "    float circleMask = getCircleMask(rel, uCircleMaskDis);\n"
            + "    if (circleMask < 0.001) return color;\n"
            + "\n"
            + "    float t = clamp(distFromCenter / max(uCircleMaskDis.x, 1.0), 0.0, 1.0);\n"
            + "    float widthByDist = mix(uCircleWidth2.x, uCircleWidth2.y, t);\n"
            + "    float animDis = distFromCenter - u_time * uCircleSpeed * 1000.0;\n"
            + "    float wave = sin(animDis * 6.2831285 / uCircleFreq) + widthByDist;\n"
            + "    wave = clamp(wave, 0.0, 1.0);\n"
            + "    wave = wave * wave * uCircleAlpha * circleMask;\n"
            + "    float aura = exp(-distFromCenter / max(u_commonArray[0] * 0.42, 40.0)) * uCircleAlpha * 0.62;\n"
            + "    float intensity = clamp(wave + aura, 0.0, 0.72);\n"
            + "    if (intensity < 0.001) return color;\n"
            + "    float4 maskColor = float4(uCircleColor * intensity, intensity);\n"
            + "    return float4(color.rgb * (1.0 - maskColor.a) + maskColor.rgb, color.a * (1.0 - maskColor.a) + maskColor.a);\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 fragCoord) {\n"
            + "    CommonDataRect rectData;\n"
            + "    rectData.halfResolution = float2(u_commonArray[0], u_commonArray[1]) * 0.5;\n"
            + "    rectData.pos = fragCoord - float2(u_commonArray[2], u_commonArray[3]) - rectData.halfResolution;\n"
            + "    rectData.halfSize = float2(u_commonArray[4], u_commonArray[5]) * 0.5;\n"
            + "    rectData.coner = getQuadrantValue(rectData.pos,\n"
            + "        float4(u_commonArray[6], u_commonArray[7], u_commonArray[8], u_commonArray[9]));\n"
            + "    rectData.weight = u_commonArray[10];\n"
            + "    rectData.preCalcMinC = min(rectData.halfSize.x, rectData.halfSize.y);\n"
            + "\n"
            + "    float d = RBoxConer(rectData.pos, rectData.halfSize, min(rectData.coner, rectData.preCalcMinC));\n"
            + "    float shape = smoothstep(1.0, -1.0, d);\n"
            + "    if (shape < 0.001) return half4(0.0);\n"
            + "\n"
            + "    // Authentic ColorOS 17 Media Card: clean translucent glass interior, ONLY subtle album-art contour glow!\n"
            + "    float4 color = float4(0.0);\n"
            + "    if (u_shadow > 0.5) color = blendShadowColor(rectData, color, d, fragCoord);\n"
            + "    if (u_circle > 0.5) color = blendCircle(rectData, color);\n"
            + "    if (u_edge > 0.5) color = blendEdge(rectData, color, d);\n"
            + "    return half4(clamp(color * shape * u_overallAlpha, 0.0, 1.0));\n"
            + "}\n";

    private RuntimeShader shader;
    private boolean failed;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    { paint.setBlendMode(BlendMode.SRC_OVER); }
    private final long startMs = SystemClock.uptimeMillis();
    private Drawable lastArtRef;
    private boolean hasRealArt;
    private int primaryAccent = 0xFF4CA8FF;
    private int secondaryAccent = 0xFF9C78FF;
    private float smoothR = 0.30f, smoothG = 0.66f, smoothB = 1.0f;
    private float smooth2R = 0.61f, smooth2G = 0.47f, smooth2B = 1.0f;
    private final float[] commonArr = new float[12];
    private final float[] shadowArr = new float[16];
    private final float[] edgeArr = new float[20];
    private final float[] circleArr = new float[14];

    private RuntimeShader ensureShader() {
        if (shader != null) return shader;
        if (failed || Build.VERSION.SDK_INT < 33) return null;
        try {
            shader = new RuntimeShader(MULTILIGHT_AGSL);
            return shader;
        } catch (Throwable ignored) {
            failed = true;
            return null;
        }
    }

    void clearAlbumArt() {
        lastArtRef = null;
        hasRealArt = false;
    }

    void updateAlbumArt(Drawable coverDrawable) {
        if (coverDrawable == null) {
            clearAlbumArt();
            return;
        }
        if (coverDrawable == lastArtRef) return;
        lastArtRef = coverDrawable;
        int[] extracted = extractVibrantAccentPair(coverDrawable);
        if (extracted == null) {
            hasRealArt = false;
            return;
        }
        primaryAccent = extracted[0];
        secondaryAccent = extracted[1];
        hasRealArt = true;
    }

    void draw(Canvas canvas, View host, RectF bounds, float cornerRadius,
              PanelSettings.LiquidGlass cfg, boolean dark, float alphaMul) {
        if (canvas == null || !canvas.isHardwareAccelerated() || bounds == null || cfg == null) return;
        if (!hasRealArt || !cfg.enabled() || cfg.style() != PanelSettings.LiquidGlass.STYLE_COUI_GLASS) return;
        float w = bounds.width();
        float h = bounds.height();
        if (w <= 4f || h <= 4f || alphaMul <= 0.02f) return;

        RuntimeShader sh = ensureShader();
        if (sh == null) return;

        float tr = Color.red(primaryAccent) / 255f;
        float tg = Color.green(primaryAccent) / 255f;
        float tb = Color.blue(primaryAccent) / 255f;
        float t2r = Color.red(secondaryAccent) / 255f;
        float t2g = Color.green(secondaryAccent) / 255f;
        float t2b = Color.blue(secondaryAccent) / 255f;
        smoothR += (tr - smoothR) * 0.32f;
        smoothG += (tg - smoothG) * 0.32f;
        smoothB += (tb - smoothB) * 0.32f;
        smooth2R += (t2r - smooth2R) * 0.32f;
        smooth2G += (t2g - smooth2G) * 0.32f;
        smooth2B += (t2b - smooth2B) * 0.32f;

        float density = host != null ? host.getResources().getDisplayMetrics().density : 3f;
        float r = Math.max(2f, Math.min(cornerRadius, Math.min(w, h) * 0.5f));
        float elapsedSec = ((SystemClock.uptimeMillis() - startMs) % 600_000L) * 0.001f;
        float hiNorm = cfg.edgeLighting() ? (cfg.highlightPercent() / 100f) : 0f;
        float rimWidth = (1.9f * (cfg.rimWidthPercent() / 100f)) * density;

        commonArr[0] = w;
        commonArr[1] = h;
        commonArr[2] = 0f;
        commonArr[3] = 0f;
        commonArr[4] = w;
        commonArr[5] = h;
        commonArr[6] = r;
        commonArr[7] = r;
        commonArr[8] = r;
        commonArr[9] = r;
        commonArr[10] = 2.0f;
        commonArr[11] = 1.0f;

        shadowArr[0] = dark ? 0.14f : 0.12f;
        shadowArr[1] = dark ? 0.06f : 0.04f;
        shadowArr[2] = smoothR;
        shadowArr[3] = smoothG;
        shadowArr[4] = smoothB;
        shadowArr[5] = 56f * density;
        shadowArr[6] = -w * 0.12f;
        shadowArr[7] = -h * 0.08f;
        shadowArr[8] = 1.08f;
        shadowArr[9] = 1.08f;
        shadowArr[10] = 0.32f;
        shadowArr[11] = smooth2R;
        shadowArr[12] = smooth2G;
        shadowArr[13] = smooth2B;
        shadowArr[14] = 32f * density;
        shadowArr[15] = 0.42f;

        float edgeA = cfg.edgeLighting() ? ((dark ? 0.80f : 0.76f) * (0.48f + 0.58f * hiNorm)) : 0f;
        // Rich pure album-art hues along the rim (no pale white washout in Light Mode!)
        float lift = dark ? 0.16f : 0.04f;
        edgeArr[0] = Math.min(1f, smoothR * (1f - lift) + lift);
        edgeArr[1] = Math.min(1f, smoothG * (1f - lift) + lift);
        edgeArr[2] = Math.min(1f, smoothB * (1f - lift) + lift);
        edgeArr[3] = Math.min(1f, smooth2R * (1f - lift) + lift);
        edgeArr[4] = Math.min(1f, smooth2G * (1f - lift) + lift);
        edgeArr[5] = Math.min(1f, smooth2B * (1f - lift) + lift);
        edgeArr[6] = 1.2f;
        edgeArr[7] = Math.max(2.6f, rimWidth * 1.45f);
        edgeArr[8] = 1.2f;
        edgeArr[9] = Math.max(2.0f, rimWidth * 1.1f);
        edgeArr[10] = edgeA;
        edgeArr[11] = edgeA * 0.85f;
        edgeArr[12] = 0.08f;
        edgeArr[13] = 0.38f;
        edgeArr[14] = 0.08f;
        edgeArr[15] = 0.38f;
        edgeArr[16] = (cfg.highlightAngleDeg() / 360f) + (cfg.lowPerformanceMode() ? 0f : (elapsedSec * 0.035f));
        edgeArr[17] = 0.65f;
        edgeArr[18] = 0.45f;
        edgeArr[19] = 0f;

        circleArr[0] = -w * 0.24f;
        circleArr[1] = -h * 0.08f;
        circleArr[2] = cfg.lowPerformanceMode() ? 0f : 0.045f;
        circleArr[3] = Math.max(140f, Math.max(w, h) * 0.85f);
        circleArr[4] = dark ? 0.14f : 0.12f;
        circleArr[5] = smoothR;
        circleArr[6] = smoothG;
        circleArr[7] = smoothB;
        circleArr[8] = 0.16f;
        circleArr[9] = -0.18f;
        circleArr[10] = 60f;
        circleArr[11] = 280f;
        circleArr[12] = 60f;
        circleArr[13] = 360f;

        try {
            sh.setIntUniform("u_cornerType", 1);
            sh.setFloatUniform("u_commonArray", commonArr);
            sh.setFloatUniform("u_shadow", 1.0f);
            sh.setFloatUniform("u_shadowArray", shadowArr);
            sh.setFloatUniform("u_edge", cfg.edgeLighting() ? 1.0f : 0.0f);
            sh.setFloatUniform("u_edgeArray", edgeArr);
            sh.setFloatUniform("u_circle", 1.0f);
            sh.setFloatUniform("u_circleArray", circleArr);
            sh.setFloatUniform("u_time", elapsedSec);
            sh.setFloatUniform("u_overallAlpha", Math.max(0f, Math.min(1f, alphaMul)));

            paint.setShader(sh);
            int save = canvas.save();
            try {
                canvas.translate(bounds.left, bounds.top);
                canvas.drawRect(0f, 0f, w, h, paint);
            } finally {
                canvas.restoreToCount(save);
            }

            if (!cfg.lowPerformanceMode() && host != null && host.isAttachedToWindow()
                    && host.isShown() && alphaMul > 0.15f) {
                host.postInvalidateDelayed(32L);
            }
        } catch (Throwable ignored) {}
    }

    private static int[] extractVibrantAccentPair(Drawable d) {
        int fallback1 = 0xFF4CA8FF;
        int fallback2 = 0xFF9C78FF;
        Bitmap sample = null;
        boolean recycleSample = false;
        try {
            if (d instanceof BitmapDrawable bd && bd.getBitmap() != null && !bd.getBitmap().isRecycled()) {
                Bitmap src = bd.getBitmap();
                if (src.getConfig() == Bitmap.Config.HARDWARE) {
                    Bitmap sw = src.copy(Bitmap.Config.ARGB_8888, false);
                    if (sw != null) {
                        sample = Bitmap.createScaledBitmap(sw, 20, 20, true);
                        sw.recycle();
                        recycleSample = true;
                    }
                } else {
                    sample = Bitmap.createScaledBitmap(src, 20, 20, true);
                    recycleSample = true;
                }
            } else {
                sample = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
                recycleSample = true;
                Canvas c = new Canvas(sample);
                Rect oldB = new Rect(d.getBounds());
                d.setBounds(0, 0, 20, 20);
                d.draw(c);
                d.setBounds(oldB);
            }
            if (sample == null || sample.isRecycled()) return null;

            float[] hsv = new float[3];
            int best1 = fallback1, best2 = fallback2;
            float score1 = -1f, score2 = -1f;
            float hue1 = -100f;

            int w = sample.getWidth();
            int h = sample.getHeight();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = sample.getPixel(x, y);
                    if (Color.alpha(p) < 120) continue;
                    Color.colorToHSV(p, hsv);
                    float lumaWeight = 1f - Math.abs(hsv[2] - 0.68f) * 1.15f;
                    float score = hsv[1] * 1.4f + Math.max(0f, lumaWeight);
                    if (score > score1) {
                        score1 = score;
                        best1 = boostVibrancy(p);
                        hue1 = hsv[0];
                    }
                }
            }
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = sample.getPixel(x, y);
                    if (Color.alpha(p) < 120) continue;
                    Color.colorToHSV(p, hsv);
                    float hueDiff = Math.abs(hsv[0] - hue1);
                    if (hueDiff > 180f) hueDiff = 360f - hueDiff;
                    if (hueDiff < 28f) continue;
                    float score = hsv[1] * 1.3f + hsv[2] * 0.8f;
                    if (score > score2) {
                        score2 = score;
                        best2 = boostVibrancy(p);
                    }
                }
            }
            if (score1 < 0.25f) return null;
            if (score2 < 0f) {
                Color.colorToHSV(best1, hsv);
                hsv[0] = (hsv[0] + 42f) % 360f;
                hsv[1] = Math.min(1f, hsv[1] * 0.9f + 0.1f);
                hsv[2] = Math.max(0.75f, hsv[2]);
                best2 = Color.HSVToColor(hsv);
            }
            return new int[]{best1, best2};
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (recycleSample && sample != null && !sample.isRecycled()) {
                try { sample.recycle(); } catch (Throwable ignored) {}
            }
        }
    }

    private static int boostVibrancy(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(0.38f, Math.min(0.92f, hsv[1] * 1.25f));
        hsv[2] = Math.max(0.68f, Math.min(1.0f, hsv[2] * 1.18f));
        return Color.HSVToColor(hsv);
    }
}
