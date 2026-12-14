package immo.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import immo.controlcentre.LiquidGlassEngine;
import immo.controlcentre.PanelSettings;

/**
 * Authentic Kyant Liquid Glass Lens Shader ported from CherryPick-Icons 0.3.4
 * (LiquidGlassShader.kt + SmoothLensContour.kt).
 *
 * Refracts the REAL blurred OOS15 wallpaper through the Dock, Folders, AND App Icons
 * inside a single hardware-accelerated RuntimeShader pass — with zero SurfaceFlinger
 * BackgroundBlurDrawable dependency, zero Recents ghost blur, and zero screen-off/on flicker!
 */
final class CherryPickLiquidGlass {
    private static final float CIRCULAR_DIAGONAL = 0.29289322f;
    private static final float SMOOTH_DIAGONAL = 0.20629947f;

    // Kyant edge refraction + RGB chromatic dispersion + wallpaper bloom + directional Fresnel rim
    // Adapted from CherryPick-Icons 0.3.4 LiquidGlassShader.kt (Apache-2.0)
    private static final String KYANT_WALLPAPER_LENS_AGSL = ""
            + "uniform shader backdrop;\n"
            + "uniform shader mask;\n"
            + "uniform float  useMask;\n"
            + "uniform float2 size;\n"
            + "uniform float  radius;\n"
            + "uniform float  smoothLens;\n"
            + "uniform float  smoothRadius;\n"
            + "uniform float4 crop;\n"
            + "uniform float  kyantBand;\n"
            + "uniform float  kyantAmount;\n"
            + "uniform float  kyantLight;\n"
            + "uniform float  kyantDispersion;\n"
            + "uniform float  kyantVibrancy;\n"
            + "uniform float  wallpaperBloom;\n"
            + "uniform float2 wallpaperSpread;\n"
            + "uniform float4 tintColor;\n"
            + "uniform float2 lightDir;\n"
            + "uniform float  edgeOn;\n"
            + "uniform float  uAlpha;\n"
            + "\n"
            + "float3 kyantEdge(float2 xy) {\n"
            + "    float2 halfBox = size * 0.5;\n"
            + "    float2 center = xy - halfBox;\n"
            + "    if (smoothLens > 0.5) {\n"
            + "        float sr = min(smoothRadius, min(halfBox.x, halfBox.y));\n"
            + "        float2 q = abs(center) - halfBox + sr;\n"
            + "        float2 p = max(q, 0.0);\n"
            + "        float2 g = p * p;\n"
            + "        float axis = smoothstep(-1.0, 1.0, q.x - q.y);\n"
            + "        float blend = smoothstep(0.0, max(1.0, sr * 0.12), length(p));\n"
            + "        float2 normal = mix(float2(axis, 1.0 - axis), g / max(length(g), 0.0001), blend);\n"
            + "        float d = pow(max(dot(g, p), 0.0), 1.0 / 3.0) + min(max(q.x, q.y), 0.0) - sr;\n"
            + "        return float3(sign(center) * normal, d);\n"
            + "    }\n"
            + "    float r = min(radius, min(halfBox.x, halfBox.y));\n"
            + "    float2 q = abs(center) - halfBox + r;\n"
            + "    float2 outside = max(q, float2(0.0));\n"
            + "    float len = length(outside);\n"
            + "    float d = len + min(max(q.x, q.y), 0.0) - r;\n"
            + "    float2 axis = q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0);\n"
            + "    float2 normal = sign(center) * (len > 0.0001 ? outside / max(len, 0.0001) : axis);\n"
            + "    return float3(normal, d);\n"
            + "}\n"
            + "\n"
            + "float2 lensOffset(float2 xy, float3 edge) {\n"
            + "    if (kyantBand <= 0.5 || kyantAmount <= 0.01) return float2(0.0);\n"
            + "    float t = clamp(1.0 + edge.z / max(kyantBand, 0.5), 0.0, 1.0);\n"
            + "    float2 normal = edge.xy;\n"
            + "    float positionX = clamp((xy.x / max(size.x, 1.0) - 0.5) * 2.0, -1.0, 1.0);\n"
            + "    normal.x += positionX * abs(edge.y) * 0.8;\n"
            + "    float shift = 1.0 - sqrt(max(0.0, 1.0 - t * t));\n"
            + "    if (smoothLens > 0.5 && t > 0.85) {\n"
            + "        float start = sqrt(1.0 - 0.85 * 0.85);\n"
            + "        float u = (t - 0.85) / 0.15;\n"
            + "        float tail = 1.0 - u;\n"
            + "        shift = 1.0 + tail * tail * (-start * (1.0 + 2.0 * u) + (0.85 / start) * 0.15 * u);\n"
            + "    }\n"
            + "    return -normal * shift * kyantAmount;\n"
            + "}\n"
            + "\n"
            + "float2 kyantDispersionOffset(float3 edge) {\n"
            + "    float t = clamp(1.0 + edge.z / max(kyantBand, 0.5), 0.0, 1.0);\n"
            + "    return edge.xy * t * t * min(kyantAmount * 0.24, min(size.x, size.y) * 0.026) * kyantDispersion;\n"
            + "}\n"
            + "\n"
            + "float bloomHighlight(float3 rgb) {\n"
            + "    return mix(dot(rgb, float3(0.2126, 0.7152, 0.0722)), max(rgb.r, max(rgb.g, rgb.b)), 0.4);\n"
            + "}\n"
            + "\n"
            + "float3 bloomTap(float2 q) {\n"
            + "    half4 s = backdrop.eval(q);\n"
            + "    return float3(s.rgb) * smoothstep(0.53, 0.89, bloomHighlight(float3(s.rgb)));\n"
            + "}\n"
            + "\n"
            + "float3 wallpaperGlow(float3 rgb, float2 q) {\n"
            + "    if (wallpaperBloom <= 0.005) return rgb;\n"
            + "    float lift = smoothstep(0.44, 0.79, bloomHighlight(rgb)) * 0.55;\n"
            + "    float2 axis = wallpaperSpread * float2(0.92, 0.39);\n"
            + "    float2 other = wallpaperSpread * float2(-0.39, 0.92);\n"
            + "    float3 halo = (bloomTap(q + axis) + bloomTap(q - axis) + bloomTap(q + other) + bloomTap(q - other)) * 0.095;\n"
            + "    return rgb + (1.0 - rgb) * clamp((float3(lift) + halo) * wallpaperBloom, 0.0, 1.0);\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 xy) {\n"
            + "    float3 edge = kyantEdge(xy);\n"
            + "    float alpha = 1.0;\n"
            + "    if (useMask > 0.5) {\n"
            + "        alpha = float(mask.eval(xy).a);\n"
            + "    } else {\n"
            + "        alpha = 1.0 - smoothstep(-0.85, 0.85, edge.z);\n"
            + "    }\n"
            + "    if (alpha <= 0.002) return half4(0.0);\n"
            + "\n"
            + "    float2 uv = (xy + lensOffset(xy, edge)) / max(size, float2(1.0));\n"
            + "    float2 q = crop.xy + uv * crop.zw;\n"
            + "    float2 disp = kyantDispersion > 0.01 ? kyantDispersionOffset(edge) * crop.zw / max(size, float2(1.0)) : float2(0.0);\n"
            + "\n"
            + "    half4 sc = backdrop.eval(q);\n"
            + "    if (dot(disp, disp) > 0.0001) {\n"
            + "        sc.r = backdrop.eval(q + disp).r;\n"
            + "        sc.b = backdrop.eval(q - disp).b;\n"
            + "    }\n"
            + "    float3 rgb = wallpaperGlow(float3(sc.rgb), q);\n"
            + "\n"
            + "    // Vibrancy lift (iOS / CherryPick glass saturation)\n"
            + "    if (abs(kyantVibrancy - 1.0) > 0.01) {\n"
            + "        float lum = dot(rgb, float3(0.2126, 0.7152, 0.0722));\n"
            + "        rgb = clamp(mix(float3(lum), rgb, kyantVibrancy), 0.0, 1.0);\n"
            + "    }\n"
            + "\n"
            + "    // Translucent glass plate tint\n"
            + "    rgb = mix(rgb, tintColor.rgb, clamp(tintColor.a, 0.0, 0.88));\n"
            + "\n"
            + "    // Directional Fresnel specular rim + subtle inner bevel across ALL 4 rounded corners\n"
            + "    if (edgeOn > 0.5 && kyantLight > 0.005) {\n"
            + "        float facing = abs(dot(edge.xy, lightDir));\n"
            + "        float rimLobe = 0.34 + 0.66 * pow(facing, 1.75);\n"
            + "        float rimPx = clamp(min(size.x, size.y) * 0.032, 1.8, 3.8);\n"
            + "        float hair = 1.0 - smoothstep(0.0, rimPx, abs(edge.z));\n"
            + "        float innerGlow = (1.0 - smoothstep(0.0, rimPx * 3.2, abs(edge.z))) * 0.22;\n"
            + "        float spec = clamp((hair * 0.88 + innerGlow) * rimLobe * kyantLight, 0.0, 0.94);\n"
            + "        rgb = mix(rgb, float3(1.0), spec);\n"
            + "    }\n"
            + "\n"
            + "    float outA = clamp(alpha * uAlpha, 0.0, 1.0);\n"
            + "    return half4(half3(clamp(rgb, 0.0, 1.0)) * outA, outA);\n"
            + "}\n";

    private RuntimeShader lensShader;
    private boolean shaderFailed;
    private Bitmap cachedWallpaper;
    private BitmapShader cachedWallpaperShader;
    private Bitmap cachedMask;
    private BitmapShader cachedMaskShader;
    private final Matrix maskMatrix = new Matrix();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackStroke = new Paint(Paint.ANTI_ALIAS_FLAG);

    CherryPickLiquidGlass() {
        fallbackStroke.setStyle(Paint.Style.STROKE);
    }

    private RuntimeShader ensureShader() {
        if (lensShader != null) return lensShader;
        if (shaderFailed || Build.VERSION.SDK_INT < 33) return null;
        try {
            lensShader = new RuntimeShader(KYANT_WALLPAPER_LENS_AGSL);
            return lensShader;
        } catch (Throwable ignored) {
            shaderFailed = true;
            return null;
        }
    }

    /**
     * Draws authentic CherryPick Kyant Liquid Glass refracting [wallpaper] inside [bounds].
     *
     * @param alphaMask Optional icon silhouette mask bitmap (null for Dock & Folders).
     * @return true if wallpaper-refracting glass rendered, false if caller should fall back.
     */
    boolean draw(Canvas canvas, RectF bounds, float radiusPx, Bitmap wallpaper, RectF wallpaperCrop,
                 Bitmap alphaMask, PanelSettings.LiquidGlass cfg, boolean dark, float alphaMultiplier,
                 boolean isIcon) {
        if (canvas == null || bounds == null || cfg == null || !cfg.enabled()) return false;
        float w = bounds.width();
        float h = bounds.height();
        if (w <= 2f || h <= 2f || alphaMultiplier <= 0.01f) return false;

        // Software Canvas safety (DragView snapshot on folder/icon long-press)
        if (!canvas.isHardwareAccelerated()) {
            drawSoftwareFallback(canvas, bounds, radiusPx, cfg, dark, alphaMultiplier);
            return true;
        }

        if (wallpaper == null || wallpaper.isRecycled() || wallpaperCrop == null) {
            return false;
        }

        RuntimeShader sh = ensureShader();
        if (sh == null) return false;

        try {
            if (cachedWallpaper != wallpaper) {
                cachedWallpaper = wallpaper;
                cachedWallpaperShader = new BitmapShader(wallpaper, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
            sh.setInputShader("backdrop", cachedWallpaperShader);

            if (alphaMask != null && !alphaMask.isRecycled()) {
                if (cachedMask != alphaMask) {
                    cachedMask = alphaMask;
                    cachedMaskShader = new BitmapShader(alphaMask, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                }
                maskMatrix.reset();
                maskMatrix.setScale(w / Math.max(1f, alphaMask.getWidth()), h / Math.max(1f, alphaMask.getHeight()));
                cachedMaskShader.setLocalMatrix(maskMatrix);
                sh.setInputShader("mask", cachedMaskShader);
                sh.setFloatUniform("useMask", 1.0f);
            } else {
                sh.setInputShader("mask", cachedWallpaperShader);
                sh.setFloatUniform("useMask", 0.0f);
            }

            float minEdge = Math.min(w, h);
            float clampedR = Math.max(1f, Math.min(radiusPx, minEdge * 0.5f));
            boolean isFrosted = cfg.style() == PanelSettings.LiquidGlass.STYLE_FROSTED;
            boolean isCoui = cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS;
            boolean isClear = cfg.style() == PanelSettings.LiquidGlass.STYLE_CLEAR;
            boolean smoothLens = !isFrosted && clampedR < minEdge * 0.485f;
            float circularRatio = clampedR / Math.max(1f, minEdge);
            float smoothR = minEdge * Math.min(0.5f, circularRatio * (CIRCULAR_DIAGONAL / SMOOTH_DIAGONAL));

            // Map AstroResize refraction/highlight/dispersion sliders -> CherryPick Kyant optics!
            float refNorm = cfg.refractionPercent() / 100f;
            float hiNorm = cfg.edgeLighting() ? (cfg.highlightPercent() / 100f) : 0f;
            float bandFrac = isIcon ? (0.12f + 0.14f * refNorm) : (0.06f + 0.12f * refNorm);
            float kyantBand = isFrosted ? 0f : Math.max(6f, minEdge * bandFrac);
            float amountScale = isIcon ? 0.55f : (isCoui ? 0.36f : 0.48f);
            float kyantAmount = isFrosted ? 0f : (kyantBand * amountScale * (0.35f + 0.65f * refNorm));
            float kyantDispersion = (!isFrosted && cfg.dispersion() && !cfg.lowPerformanceMode())
                    ? (isIcon ? 0.95f : 0.85f) : 0f;
            float kyantVibrancy = isFrosted ? 1.06f : (isClear ? 1.24f : 1.16f);
            float kyantLight = cfg.edgeLighting()
                    ? ((isCoui ? 0.42f : 0.68f) * (0.35f + 0.85f * hiNorm))
                    : 0f;
            float bloomStr = isFrosted ? 0.06f : (isClear ? 0.22f : 0.16f);
            float spreadX = 3.2f * (wallpaperCrop.width() / Math.max(1f, w));
            float spreadY = 3.2f * (wallpaperCrop.height() / Math.max(1f, h));

            // Glass plate tint color (clean translucent iOS/COUI tint over refracted wallpaper)
            int baseArgb = LiquidGlassEngine.computeGlassBaseColor(cfg, dark, false, 0, false);
            float tintMul = isIcon ? 0.72f : (isCoui ? 0.78f : 0.65f);
            float tA = Math.min(0.75f, (Color.alpha(baseArgb) / 255f) * tintMul);

            double angleRad = Math.toRadians(cfg.highlightAngleDeg());
            float lx = (float) Math.cos(angleRad);
            float ly = (float) Math.sin(angleRad);

            sh.setFloatUniform("size", w, h);
            sh.setFloatUniform("radius", clampedR);
            sh.setFloatUniform("smoothLens", smoothLens ? 1.0f : 0.0f);
            sh.setFloatUniform("smoothRadius", smoothR);
            sh.setFloatUniform("crop", wallpaperCrop.left, wallpaperCrop.top, wallpaperCrop.width(), wallpaperCrop.height());
            sh.setFloatUniform("kyantBand", kyantBand);
            sh.setFloatUniform("kyantAmount", kyantAmount);
            sh.setFloatUniform("kyantLight", kyantLight);
            sh.setFloatUniform("kyantDispersion", kyantDispersion);
            sh.setFloatUniform("kyantVibrancy", kyantVibrancy);
            sh.setFloatUniform("wallpaperBloom", bloomStr);
            sh.setFloatUniform("wallpaperSpread", spreadX, spreadY);
            sh.setFloatUniform("tintColor",
                    Color.red(baseArgb) / 255f,
                    Color.green(baseArgb) / 255f,
                    Color.blue(baseArgb) / 255f,
                    tA);
            sh.setFloatUniform("lightDir", lx, ly);
            sh.setFloatUniform("edgeOn", cfg.edgeLighting() ? 1.0f : 0.0f);
            sh.setFloatUniform("uAlpha", Math.max(0f, Math.min(1f, alphaMultiplier)));

            paint.setShader(sh);
            int save = canvas.save();
            try {
                canvas.translate(bounds.left, bounds.top);
                canvas.drawRect(0f, 0f, w, h, paint);
            } finally {
                canvas.restoreToCount(save);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void drawSoftwareFallback(Canvas canvas, RectF bounds, float radiusPx,
                                      PanelSettings.LiquidGlass cfg, boolean dark, float alphaMul) {
        int baseArgb = LiquidGlassEngine.computeGlassBaseColor(cfg, dark, false, 0, false);
        int a = Math.round(Color.alpha(baseArgb) * alphaMul);
        fallbackPaint.setColor(Color.argb(Math.max(0, Math.min(255, a)),
                Color.red(baseArgb), Color.green(baseArgb), Color.blue(baseArgb)));
        float r = Math.min(radiusPx, Math.min(bounds.width(), bounds.height()) * 0.5f);
        canvas.drawRoundRect(bounds, r, r, fallbackPaint);
        if (cfg.edgeLighting()) {
            fallbackStroke.setStrokeWidth(1.5f);
            fallbackStroke.setColor(Color.argb(Math.round(110f * alphaMul), 255, 255, 255));
            canvas.drawRoundRect(bounds, r, r, fallbackStroke);
        }
    }
}
