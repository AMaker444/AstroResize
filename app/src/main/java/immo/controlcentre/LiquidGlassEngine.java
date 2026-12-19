package immo.controlcentre;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Shader;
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
import android.graphics.drawable.LayerDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.ImageView;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * AstroResize V13.1_Deep — Authentic COUI 17 (coui-2.1.0 ShadowEdgeShader) + iOS 26 Unified Glass Engine.
 */
public final class LiquidGlassEngine {
    public static final float DEFAULT_RADIUS_DP = 24f;
    public static final float DEFAULT_LIGHT_X = 0.866f;
    public static final float DEFAULT_LIGHT_Y = 0.500f;

    public static final String COUI17_SHADOW_EDGE_AGSL = ""
            + "uniform float u_commonArray[12];\n"
            + "uniform float u_shadow;\n"
            + "uniform float u_shadowArray[16];\n"
            + "uniform float u_edge;\n"
            + "uniform float u_edgeArray[16];\n"
            + "uniform float u_optics;\n"
            + "uniform float u_opticsArray[9];\n"
            + "uniform float4 u_spotlight;\n"
            + "uniform float4 u_baseColor;\n"
            + "uniform shader u_wallpaper;\n"
            + "uniform float u_hasWallpaper;\n"
            + "uniform float4 u_crop;\n"
            + "uniform float u_rimOnly;\n"
            + "uniform float u_alpha;\n"
            + "\n"
            + "const float EPS = 1e-6;\n"
            + "const float EFFECT_PARAM_THRESHOLD = 0.001;\n"
            + "const float DEFAULT_TRANSITION_PIXELS = 4.0;\n"
            + "const float kAbs = 1.0;\n"
            + "const float kMax = 26.6;\n"
            + "const float junctionXBand = 70.0;\n"
            + "const float junctionYBand = 60.0;\n"
            + "\n"
            + "struct CommonDataRect {\n"
            + "    vec2 halfResolution;\n"
            + "    vec2 pos;\n"
            + "    vec2 halfSize;\n"
            + "    float coner;\n"
            + "    float weight;\n"
            + "    float preCalcMinC;\n"
            + "};\n"
            + "\n"
            + "float getQuadrantValue(vec2 pos, vec4 values) {\n"
            + "    vec2 s = step(vec2(0.0), pos);\n"
            + "    float valueTop = mix(values.x, values.y, s.x);\n"
            + "    float valueBot = mix(values.w, values.z, s.x);\n"
            + "    return mix(valueTop, valueBot, s.y);\n"
            + "}\n"
            + "\n"
            + "float noise(vec2 p) {\n"
            + "    return fract(sin(dot(p.yx, vec2(79.1214, 78.233))) * 43760.5453);\n"
            + "}\n"
            + "\n"
            + "float softLight(float A, float B) {\n"
            + "    float l = B - (1.0 - 2.0 * A) * B * (1.0 - B);\n"
            + "    float h = B + (2.0 * A - 1.0) * (sqrt(max(B, 0.0)) - B);\n"
            + "    return mix(l, h, step(0.5, A));\n"
            + "}\n"
            + "\n"
            + "float smoothAbs(float x, float k) {\n"
            + "    return sqrt(x * x + k * k);\n"
            + "}\n"
            + "\n"
            + "float smoothMaxSqrt(float a, float b, float k) {\n"
            + "    float d = a - b;\n"
            + "    return 0.5 * (a + b + sqrt(d * d + k * k));\n"
            + "}\n"
            + "\n"
            + "float sdCapsule(vec2 pLocal, vec2 halfSize, inout float zoneCap, inout float transitionPixels) {\n"
            + "    bool isVertical = halfSize.x < halfSize.y;\n"
            + "    vec2 hs = isVertical ? halfSize.yx : halfSize;\n"
            + "    vec2 pl = isVertical ? pLocal.yx : pLocal;\n"
            + "    vec2 q = vec2(smoothAbs(pl.x, kAbs), smoothAbs(pl.y, kAbs));\n"
            + "    float r = hs.y;\n"
            + "    float a = max(hs.x - r, 0.0);\n"
            + "    zoneCap = abs(pl.x) - a;\n"
            + "    float scale = r * 0.0125;\n"
            + "    float kMaxEff = kMax * scale;\n"
            + "    float xBandEff = junctionXBand * scale;\n"
            + "    float yBandEff = junctionYBand * scale;\n"
            + "    transitionPixels = max(DEFAULT_TRANSITION_PIXELS, xBandEff);\n"
            + "    float s = q.x - a;\n"
            + "    float xHard = max(s, 0.0);\n"
            + "    float xSoft = (kMaxEff > 0.0) ? smoothMaxSqrt(s, 0.0, kMaxEff) : xHard;\n"
            + "    float wx = 1.0 - smoothstep(0.0, max(xBandEff, 1e-3), abs(s));\n"
            + "    float wy = smoothstep(r - max(yBandEff, 1e-3), r, q.y);\n"
            + "    float w = clamp(wx * wy, 0.0, 1.0);\n"
            + "    float x = mix(xHard, xSoft, w);\n"
            + "    return length(vec2(x, q.y)) - r;\n"
            + "}\n"
            + "\n"
            + "float powFast(float x, float n) {\n"
            + "    x = max(x, 1e-8);\n"
            + "    return exp2(log2(x) * n);\n"
            + "}\n"
            + "\n"
            + "float lpNorm(vec2 v, float n) {\n"
            + "    v = abs(v);\n"
            + "    float m = max(v.x, v.y);\n"
            + "    if (m < 1e-8) return 0.0;\n"
            + "    vec2 u = v / m;\n"
            + "    float s = powFast(u.x, n) + powFast(u.y, n);\n"
            + "    return m * exp2(log2(max(s, EPS)) / n);\n"
            + "}\n"
            + "\n"
            + "float lpNorm4(vec2 v) {\n"
            + "    v = abs(v);\n"
            + "    vec2 v2 = v * v;\n"
            + "    vec2 v4 = v2 * v2;\n"
            + "    return sqrt(sqrt(max(v4.x + v4.y, 0.0)));\n"
            + "}\n"
            + "\n"
            + "float sdRoundRect(vec2 p, vec2 halfSize, float r, float n, inout vec2 q) {\n"
            + "    q = abs(p) - halfSize + vec2(r);\n"
            + "    float nClamped = max(n, 2.0);\n"
            + "    float dCorner = (abs(nClamped - 4.0) < 1e-3) ? lpNorm4(max(q, 0.0)) : lpNorm(max(q, 0.0), nClamped);\n"
            + "    if (q.x > 0.0 && q.y > 0.0) return dCorner - r;\n"
            + "    else return max(q.x, q.y) - r;\n"
            + "}\n"
            + "\n"
            + "float smoothSDF_D(vec2 p, vec2 b, float corner, float weight, inout float aaFactor) {\n"
            + "    float rectSdf = 0.0;\n"
            + "    float d_corner_zone = 0.0;\n"
            + "    vec2 q_rect = vec2(0.0, 0.0);\n"
            + "    float transitionPixels = DEFAULT_TRANSITION_PIXELS;\n"
            + "    if (weight < 2.0) {\n"
            + "        float zoneCap = 0.0;\n"
            + "        if (weight > 1.005) {\n"
            + "            float t = smoothstep(2.0, 1.0, weight);\n"
            + "            float d_G2 = sdRoundRect(p, b, corner, 2.0, q_rect);\n"
            + "            float zone_G2 = min(q_rect.x, q_rect.y);\n"
            + "            float d_Capsule = sdCapsule(p, b, zoneCap, transitionPixels);\n"
            + "            rectSdf = mix(d_G2, d_Capsule, t);\n"
            + "            d_corner_zone = mix(zone_G2, zoneCap, t);\n"
            + "        } else {\n"
            + "            rectSdf = sdCapsule(p, b, zoneCap, transitionPixels);\n"
            + "            d_corner_zone = zoneCap;\n"
            + "        }\n"
            + "    } else {\n"
            + "        rectSdf = sdRoundRect(p, b, corner, weight, q_rect);\n"
            + "        d_corner_zone = min(q_rect.x, q_rect.y);\n"
            + "    }\n"
            + "    aaFactor = smoothstep(-transitionPixels - 2.0, -transitionPixels * 0.2, d_corner_zone);\n"
            + "    return rectSdf;\n"
            + "}\n"
            + "\n"
            + "vec4 blendShadowColor(CommonDataRect rectData, vec4 color, float d, vec2 fragCoord) {\n"
            + "    vec3 uFadeColor = vec3(u_shadowArray[0], u_shadowArray[1], u_shadowArray[2]);\n"
            + "    vec3 uFadeAlpha = vec3(u_shadowArray[3], u_shadowArray[4], u_shadowArray[5]);\n"
            + "    float uFadeIn = u_shadowArray[6];\n"
            + "    vec2 uFadeOffset = vec2(u_shadowArray[7], u_shadowArray[8]);\n"
            + "    vec2 uFadeScale = vec2(u_shadowArray[9], u_shadowArray[10]);\n"
            + "    float uFadeInPara1 = u_shadowArray[11];\n"
            + "    float uFadeInPara2 = u_shadowArray[12];\n"
            + "    float uFadeOut = u_shadowArray[13];\n"
            + "    float uFadeOutPara1 = u_shadowArray[14];\n"
            + "    float uFadeOutPara2 = u_shadowArray[15];\n"
            + "    vec2 fadeConer = vec2(0.0);\n"
            + "    fadeConer.y = min(rectData.preCalcMinC, max(uFadeOut * 1.2, rectData.coner));\n"
            + "    float fadeAlpha = 0.0;\n"
            + "    if (any(greaterThan(uFadeAlpha.xy, vec2(EFFECT_PARAM_THRESHOLD)))) {\n"
            + "        vec2 pos_new = rectData.pos - uFadeOffset;\n"
            + "        fadeConer.x = getQuadrantValue(pos_new, vec4(u_commonArray[6], u_commonArray[7], u_commonArray[8], u_commonArray[9]));\n"
            + "        float fadeLine = uFadeIn * -1.0;\n"
            + "        vec2 halfSizeFade = rectData.halfSize * uFadeScale;\n"
            + "        fadeConer.x = min(min(halfSizeFade.x, halfSizeFade.y), max(uFadeIn * 1.2, fadeConer.x));\n"
            + "        if (rectData.weight < 2.0 || any(greaterThan(abs(pos_new), halfSizeFade - vec2(fadeConer.x)))) {\n"
            + "            float aaFactor = 1.0;\n"
            + "            float fadeSdf = smoothSDF_D(pos_new, halfSizeFade, fadeConer.x, rectData.weight, aaFactor);\n"
            + "            float alpha = smoothstep(fadeLine, 0.0, fadeSdf);\n"
            + "            if (uFadeInPara2 > EFFECT_PARAM_THRESHOLD) {\n"
            + "                alpha = pow(alpha, uFadeInPara1) * uFadeInPara2 + (1.0 - uFadeInPara2) * alpha;\n"
            + "            }\n"
            + "            fadeAlpha = alpha * (uFadeAlpha.x - uFadeAlpha.y) + uFadeAlpha.y;\n"
            + "        } else {\n"
            + "            fadeAlpha = uFadeAlpha.y;\n"
            + "        }\n"
            + "    }\n"
            + "    if (uFadeAlpha.z > EFFECT_PARAM_THRESHOLD) {\n"
            + "        float fadeLine = uFadeOut * -1.0;\n"
            + "        if (rectData.weight < 2.0 || any(greaterThan(abs(rectData.pos), rectData.halfSize - vec2(fadeConer.y)))) {\n"
            + "            float fadeSdf = d;\n"
            + "            if (abs(fadeConer.y - rectData.coner) >= EFFECT_PARAM_THRESHOLD) {\n"
            + "                float aaFactor = 1.0;\n"
            + "                fadeSdf = smoothSDF_D(rectData.pos, rectData.halfSize, fadeConer.y, rectData.weight, aaFactor);\n"
            + "            }\n"
            + "            float alpha = smoothstep(fadeLine, 0.0, fadeSdf);\n"
            + "            if (uFadeOutPara2 > EFFECT_PARAM_THRESHOLD) {\n"
            + "                alpha = pow(alpha, uFadeOutPara1) * uFadeOutPara2 + (1.0 - uFadeOutPara2) * alpha;\n"
            + "            }\n"
            + "            alpha *= uFadeAlpha.z;\n"
            + "            fadeAlpha = mix(fadeAlpha, 1.0, alpha);\n"
            + "        }\n"
            + "    }\n"
            + "    vec2 uv_pos = fragCoord.xy * 0.013;\n"
            + "    float n = clamp((noise(uv_pos) - 0.5) * 0.01 + 0.5, 0.0, 1.0);\n"
            + "    fadeAlpha = clamp(softLight(n, fadeAlpha), 0.0, 1.0);\n"
            + "    vec4 fadeColor = vec4(uFadeColor * fadeAlpha, fadeAlpha);\n"
            + "    return vec4(color.rgb * (1.0 - fadeColor.a) + fadeColor.rgb, color.a * (1.0 - fadeColor.a) + fadeColor.a);\n"
            + "}\n"
            + "\n"
            + "float getDis(vec2 pos, vec2 halfsize) {\n"
            + "    vec2 rect = abs(pos - halfsize);\n"
            + "    return rect.x + rect.y;\n"
            + "}\n"
            + "\n"
            + "vec4 blendEdge(CommonDataRect rectData, vec4 color, float d) {\n"
            + "    vec3 uRectLineColor = vec3(u_edgeArray[0], u_edgeArray[1], u_edgeArray[2]);\n"
            + "    vec2 rectLineNear = vec2(u_edgeArray[3], u_edgeArray[4]);\n"
            + "    vec2 rectLineFar = vec2(u_edgeArray[5], u_edgeArray[6]);\n"
            + "    vec2 uRectLineAlpha = vec2(u_edgeArray[7], u_edgeArray[8]);\n"
            + "    vec4 rectLineFade = vec4(u_edgeArray[9], u_edgeArray[10], u_edgeArray[11], u_edgeArray[12]);\n"
            + "    float uAngle = u_edgeArray[13];\n"
            + "    float uRectLinePara1 = u_edgeArray[14];\n"
            + "    float uRectLinePara2 = u_edgeArray[15];\n"
            + "    if (d < -max(rectLineNear.y, rectLineFar.y)) return color;\n"
            + "    float distanceAll = (rectData.halfSize.x + rectData.halfSize.y) * 2.0;\n"
            + "    vec2 halfSize = rectData.halfSize;\n"
            + "    float ratio = mod(uAngle + rectData.halfSize.x / max(distanceAll, 1.0) * 0.5 + 0.5, 1.0);\n"
            + "    float posLen = max(length(rectData.pos), 1e-5);\n"
            + "    vec2 dir_pos = rectData.pos / posLen;\n"
            + "    vec2 dirAbs_pos = abs(dir_pos);\n"
            + "    vec2 pos_n = min(vec2(dirAbs_pos.xy * halfSize.yx / max(vec2(EFFECT_PARAM_THRESHOLD), dirAbs_pos.yx)), halfSize) * sign(dir_pos);\n"
            + "    vec2 halfSize_symobol = vec2(-halfSize.y, halfSize.x);\n"
            + "    float flag = mix(-1.0, 1.0, step(ratio, 0.5)) * dot(halfSize_symobol, pos_n);\n"
            + "    float dis_point = distanceAll * min(ratio, 1.0 - ratio) * 2.0;\n"
            + "    float dis_pos = getDis(pos_n, halfSize);\n"
            + "    float distance_near = mix(dis_point + dis_pos, abs(dis_point - dis_pos), step(0.0, flag));\n"
            + "    distance_near = min(2.0 * distanceAll - distance_near, distance_near);\n"
            + "    float lineNearAlpha = uRectLineAlpha.x * smoothstep(rectLineFade.y * distanceAll, rectLineFade.x * distanceAll, distance_near);\n"
            + "    float lineFarAlpha = uRectLineAlpha.y * smoothstep(rectLineFade.w * distanceAll, rectLineFade.z * distanceAll, distanceAll - distance_near);\n"
            + "    float lineNearSdf = smoothstep(-rectLineNear.y, -rectLineNear.x, d);\n"
            + "    float lineFarSdf = smoothstep(-rectLineFar.y, -rectLineFar.x, d);\n"
            + "    if (uRectLinePara2 > EFFECT_PARAM_THRESHOLD) {\n"
            + "        lineNearSdf = pow(lineNearSdf, uRectLinePara1) * uRectLinePara2 + (1.0 - uRectLinePara2) * lineNearSdf;\n"
            + "        lineFarSdf = pow(lineFarSdf, uRectLinePara1) * uRectLinePara2 + (1.0 - uRectLinePara2) * lineFarSdf;\n"
            + "    }\n"
            + "    float lineAlpha = clamp(lineNearAlpha * lineNearSdf + lineFarAlpha * lineFarSdf, 0.0, 1.0);\n"
            + "    // ColorOS 17 BlurDrawableShaderStrokeStringKt: additive contour light mix (color.rgb + uRectLineColor)\n"
            + "    vec3 additiveRgb = clamp(color.rgb + uRectLineColor * lineAlpha, 0.0, 1.0);\n"
            + "    float outAlpha = clamp(color.a * (1.0 - lineAlpha) + lineAlpha, 0.0, 1.0);\n"
            + "    return vec4(additiveRgb, outAlpha);\n"
            + "}\n"
            + "\n"
            + "// ColorOS 17 BlurDrawableShaderOpticsStringKt: luminance-adaptive inner sheen with softLight dithering\n"
            + "vec4 blendOptics(vec2 fragCoord, CommonDataRect rectData, vec4 color) {\n"
            + "    vec4 opticsColor = vec4(u_opticsArray[0], u_opticsArray[1], u_opticsArray[2], u_opticsArray[3]);\n"
            + "    float luma = dot(color.rgb / max(color.a, 0.001), vec3(0.2126, 0.7152, 0.0722));\n"
            + "    float gray = clamp((luma - 0.6) * 1.6, 0.0, 1.0);\n"
            + "    opticsColor.a = u_opticsArray[3] * (1.0 - gray) * (1.0 - gray);\n"
            + "    if (opticsColor.a <= 0.001) return color;\n"
            + "    vec2 posOptics = rectData.pos - vec2(u_opticsArray[4], u_opticsArray[5]);\n"
            + "    vec2 halfOptics = rectData.halfSize * vec2(u_opticsArray[6], u_opticsArray[7]);\n"
            + "    float spread = max(u_opticsArray[8], 1.0);\n"
            + "    float rOpt = min(rectData.coner, min(halfOptics.x, halfOptics.y));\n"
            + "    vec2 q = abs(posOptics) - halfOptics + vec2(rOpt);\n"
            + "    float oSdf = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rOpt;\n"
            + "    float val = smoothstep(spread, 0.0, oSdf);\n"
            + "    float n = clamp((noise(fragCoord * 0.0127) - 0.5) * 0.01 + 0.5, 0.0, 1.0);\n"
            + "    val = clamp(softLight(n, val), 0.0, 1.0);\n"
            + "    float a = opticsColor.a * val;\n"
            + "    vec3 rgb = clamp(color.rgb + opticsColor.rgb * a, 0.0, 1.0);\n"
            + "    return vec4(rgb, clamp(color.a + a * 0.55, 0.0, 1.0));\n"
            + "}\n"
            + "\n"
            + "// ColorOS 17 COUISpotLightEffect: finger-tracking radial spotlight + boosted nearby contour rim\n"
            + "vec4 blendSpotlight(vec2 fragCoord, vec4 color, float d) {\n"
            + "    if (u_spotlight.w <= 0.005 || u_spotlight.z <= 1.0) return color;\n"
            + "    float dist = length(fragCoord - u_spotlight.xy);\n"
            + "    float radial = exp(-pow(dist / u_spotlight.z, 1.75)) * u_spotlight.w;\n"
            + "    float rimBoost = (1.0 - smoothstep(0.0, 4.0, abs(d))) * exp(-dist / (u_spotlight.z * 0.85)) * u_spotlight.w * 0.72;\n"
            + "    float glow = clamp(radial * 0.28 + rimBoost, 0.0, 0.85);\n"
            + "    vec3 rgb = clamp(color.rgb + vec3(1.0) * glow, 0.0, 1.0);\n"
            + "    return vec4(rgb, clamp(color.a + glow * 0.65, 0.0, 1.0));\n"
            + "}\n"
            + "\n"
            + "float computeEdgeMask(CommonDataRect rectData, float d) {\n"
            + "    vec2 rectLineNear = vec2(u_edgeArray[3], u_edgeArray[4]);\n"
            + "    vec2 rectLineFar = vec2(u_edgeArray[5], u_edgeArray[6]);\n"
            + "    vec2 uRectLineAlpha = vec2(u_edgeArray[7], u_edgeArray[8]);\n"
            + "    vec4 rectLineFade = vec4(u_edgeArray[9], u_edgeArray[10], u_edgeArray[11], u_edgeArray[12]);\n"
            + "    float uAngle = u_edgeArray[13];\n"
            + "    float uRectLinePara1 = u_edgeArray[14];\n"
            + "    float uRectLinePara2 = u_edgeArray[15];\n"
            + "    if (d < -max(rectLineNear.y, rectLineFar.y)) return 0.0;\n"
            + "    float distanceAll = (rectData.halfSize.x + rectData.halfSize.y) * 2.0;\n"
            + "    vec2 halfSize = rectData.halfSize;\n"
            + "    float ratio = mod(uAngle + rectData.halfSize.x / max(distanceAll, 1.0) * 0.5 + 0.5, 1.0);\n"
            + "    float posLen = max(length(rectData.pos), 1e-5);\n"
            + "    vec2 dir_pos = rectData.pos / posLen;\n"
            + "    vec2 dirAbs_pos = abs(dir_pos);\n"
            + "    vec2 pos_n = min(vec2(dirAbs_pos.xy * halfSize.yx / max(vec2(EFFECT_PARAM_THRESHOLD), dirAbs_pos.yx)), halfSize) * sign(dir_pos);\n"
            + "    vec2 halfSize_symobol = vec2(-halfSize.y, halfSize.x);\n"
            + "    float flag = mix(-1.0, 1.0, step(ratio, 0.5)) * dot(halfSize_symobol, pos_n);\n"
            + "    float dis_point = distanceAll * min(ratio, 1.0 - ratio) * 2.0;\n"
            + "    float dis_pos = getDis(pos_n, halfSize);\n"
            + "    float distance_near = mix(dis_point + dis_pos, abs(dis_point - dis_pos), step(0.0, flag));\n"
            + "    distance_near = min(2.0 * distanceAll - distance_near, distance_near);\n"
            + "    float lineNearAlpha = uRectLineAlpha.x * smoothstep(rectLineFade.y * distanceAll, rectLineFade.x * distanceAll, distance_near);\n"
            + "    float lineFarAlpha = uRectLineAlpha.y * smoothstep(rectLineFade.w * distanceAll, rectLineFade.z * distanceAll, distanceAll - distance_near);\n"
            + "    float lineNearSdf = smoothstep(-rectLineNear.y, -rectLineNear.x, d);\n"
            + "    float lineFarSdf = smoothstep(-rectLineFar.y, -rectLineFar.x, d);\n"
            + "    if (uRectLinePara2 > EFFECT_PARAM_THRESHOLD) {\n"
            + "        lineNearSdf = pow(lineNearSdf, uRectLinePara1) * uRectLinePara2 + (1.0 - uRectLinePara2) * lineNearSdf;\n"
            + "        lineFarSdf = pow(lineFarSdf, uRectLinePara1) * uRectLinePara2 + (1.0 - uRectLinePara2) * lineFarSdf;\n"
            + "    }\n"
            + "    return clamp(lineNearAlpha * lineNearSdf + lineFarAlpha * lineFarSdf, 0.0, 1.0);\n"
            + "}\n"
            + "\n"
            + "half4 main(vec2 fragCoord) {\n"
            + "    CommonDataRect rectData;\n"
            + "    vec2 res = vec2(u_commonArray[0], u_commonArray[1]);\n"
            + "    rectData.halfResolution = res * 0.5;\n"
            + "    rectData.pos = vec2(fragCoord.x, res.y - fragCoord.y) - vec2(u_commonArray[2], u_commonArray[3]) - rectData.halfResolution;\n"
            + "    rectData.halfSize = vec2(u_commonArray[4], u_commonArray[5]) * 0.5;\n"
            + "    vec2 s = step(vec2(0.0), rectData.pos);\n"
            + "    float rTop = mix(u_commonArray[6], u_commonArray[7], s.x);\n"
            + "    float rBot = mix(u_commonArray[9], u_commonArray[8], s.x);\n"
            + "    rectData.coner = mix(rTop, rBot, s.y);\n"
            + "    rectData.weight = u_commonArray[10];\n"
            + "    rectData.preCalcMinC = min(rectData.halfSize.x, rectData.halfSize.y);\n"
            + "    float aaFactor = 1.0;\n"
            + "    float d = smoothSDF_D(rectData.pos, rectData.halfSize, rectData.coner, rectData.weight, aaFactor);\n"
            + "    float aa = mix(EPS, 1.0, aaFactor);\n"
            + "    float shape = 1.0 - smoothstep(-aa, aa, d);\n"
            + "    if (shape < EFFECT_PARAM_THRESHOLD) return half4(0.0);\n"
            + "\n"
            + "    vec3 rawCol = vec3(0.32, 0.36, 0.44);\n"
            + "    if (u_hasWallpaper > 0.5) {\n"
            + "        vec2 uv = clamp(fragCoord / max(res, vec2(1.0)), 0.0, 1.0);\n"
            + "        rawCol = clamp(vec3(u_wallpaper.eval(u_crop.xy + uv * u_crop.zw).rgb), 0.0, 1.0);\n"
            + "    }\n"
            + "    float bgLuma = dot(rawCol, vec3(0.2126, 0.7152, 0.0722));\n"
            + "    // Authentic ColorOS 17 Material Blur chroma boost (rich luminous wallpaper color, zero muddy grey!)\n"
            + "    vec3 vividBg = clamp(mix(vec3(bgLuma), rawCol, 1.62), 0.0, 1.0);\n"
            + "    vec3 luminousBg = clamp(vividBg * 1.18 + vec3(0.05), 0.0, 1.0);\n"
            + "\n"
            + "    vec4 color = vec4(0.0);\n"
            + "    if (u_rimOnly < 0.5) {\n"
            + "        // ColorOS 17 luminous frosted glass body: pulls 64% live wallpaper hue so tiles/cards NEVER turn muddy grey!\n"
            + "        vec3 bodyRgb = (u_hasWallpaper > 0.5 && u_baseColor.a < 0.78)\n"
            + "                ? mix(u_baseColor.rgb, luminousBg, 0.64)\n"
            + "                : u_baseColor.rgb;\n"
            + "        color = vec4(bodyRgb * u_baseColor.a, u_baseColor.a);\n"
            + "        if (u_shadow > 0.5) {\n"
            + "            // Crisp subtle outer depth bevel only (zero dark center patch!)\n"
            + "            float rimShade = smoothstep(-max(u_shadowArray[13], 4.0), 0.0, d) * u_shadowArray[5] * 0.22;\n"
            + "            color.rgb = mix(color.rgb, luminousBg * 0.95, clamp(rimShade, 0.0, 0.12));\n"
            + "        }\n"
            + "        if (u_optics > 0.5) {\n"
            + "            float g = clamp((bgLuma - 0.62) * 1.5, 0.0, 1.0);\n"
            + "            float optA = u_opticsArray[3] * (1.0 - g) * (1.0 - g) * (1.0 - smoothstep(0.0, max(u_opticsArray[8], 10.0), -d));\n"
            + "            vec3 optTint = mix(vividBg * 1.44 + vec3(0.08), vec3(1.0), 0.20);\n"
            + "            color.rgb = clamp(color.rgb + optTint * optA, 0.0, 1.0);\n"
            + "            color.a = clamp(color.a + optA * 0.40, 0.0, 1.0);\n"
            + "        }\n"
            + "    }\n"
            + "\n"
            + "    if (u_edge > 0.5) {\n"
            + "        float lineAlpha = computeEdgeMask(rectData, d);\n"
            + "        if (lineAlpha > 0.002) {\n"
            + "            float gray = clamp(bgLuma * 1.15, 0.0, 1.0);\n"
            + "            float edgeImprove = (1.0 - gray);\n"
            + "            edgeImprove *= edgeImprove; edgeImprove *= edgeImprove; edgeImprove *= 0.16;\n"
            + "            vec3 lifted = clamp(vividBg + vec3(edgeImprove), 0.0, 1.0);\n"
            + "            vec3 uLineCol = vec3(u_edgeArray[0], u_edgeArray[1], u_edgeArray[2]);\n"
            + "            vec3 edgeTint = uLineCol * 0.90;\n"
            + "            vec3 overRgb = mix(2.0 * lifted * edgeTint, vec3(1.0) - 2.0 * (vec3(1.0) - lifted) * (vec3(1.0) - edgeTint), step(edgeTint, vec3(0.5)));\n"
            + "            vec3 boostRgb = clamp(lifted * 1.62 + vec3(0.09), 0.0, 1.0);\n"
            + "            vec3 glowRgb = (u_hasWallpaper > 0.5)\n"
            + "                    ? clamp(mix(overRgb, boostRgb, 0.52), 0.0, 1.0)\n"
            + "                    : clamp(uLineCol * 0.68, 0.0, 1.0);\n"
            + "            float eA = clamp(lineAlpha * 0.96, 0.0, 0.98);\n"
            + "            color.rgb = color.rgb * (1.0 - eA) + glowRgb * eA;\n"
            + "            color.a = clamp(color.a * (1.0 - eA) + eA, 0.0, 1.0);\n"
            + "        }\n"
            + "    }\n"
            + "\n"
            + "    if (u_spotlight.w > 0.005 && u_spotlight.z > 1.0) {\n"
            + "        float dist = length(fragCoord - u_spotlight.xy);\n"
            + "        float radial = exp(-pow(dist / u_spotlight.z, 1.75)) * u_spotlight.w;\n"
            + "        float rimB = (1.0 - smoothstep(0.0, 3.8, abs(d))) * exp(-dist / (u_spotlight.z * 0.85)) * u_spotlight.w * 0.65;\n"
            + "        float g = clamp(radial * 0.24 + rimB, 0.0, 0.78);\n"
            + "        vec3 sCol = (u_hasWallpaper > 0.5) ? clamp(vividBg * 1.35 + vec3(0.28), 0.0, 1.0) : vec3(0.95);\n"
            + "        color.rgb = clamp(color.rgb + sCol * g, 0.0, 1.0);\n"
            + "        color.a = clamp(color.a + g * 0.55, 0.0, 1.0);\n"
            + "    }\n"
            + "\n"
            + "    float outMul = shape * u_alpha;\n"
            + "    return half4(clamp(color.rgb, 0.0, 1.0) * outMul, clamp(color.a * outMul, 0.0, 1.0));\n"
            + "}\n";

    // =========================================================================
    // LITERAL COLOROS 17 BlurDrawable AGSL (Wallpaper-Sampled `uniBDFBitmap`)
    // Runs verbatim EdgeType.OVERLAY (rawColor + edgeImprove + Overlay/Dodge) for
    // System Launcher Dock & Folders -> 0% Recents ghost blur + real background glow!
    // =========================================================================
    public static final String COUI17_WALLPAPER_BACKDROP_AGSL = ""
            + "uniform shader uniBDFBitmap;\n"
            + "uniform float4 u_crop;\n"
            + "uniform float u_commonArray[12];\n"
            + "uniform float u_shadow;\n"
            + "uniform float u_shadowArray[16];\n"
            + "uniform float u_edge;\n"
            + "uniform float u_edgeArray[16];\n"
            + "uniform float u_optics;\n"
            + "uniform float u_opticsArray[9];\n"
            + "uniform float4 u_spotlight;\n"
            + "uniform float4 u_baseColor;\n"
            + "uniform float u_alpha;\n"
            + "\n"
            + "const float EPS = 1e-6;\n"
            + "const float EFFECT_PARAM_THRESHOLD = 0.001;\n"
            + "const float kAbs = 1.0;\n"
            + "const float kMax = 26.6;\n"
            + "const float junctionXBand = 70.0;\n"
            + "const float junctionYBand = 60.0;\n"
            + "\n"
            + "struct CommonDataRect {\n"
            + "    vec2 halfResolution;\n"
            + "    vec2 pos;\n"
            + "    vec2 halfSize;\n"
            + "    float coner;\n"
            + "    float weight;\n"
            + "    float preCalcMinC;\n"
            + "};\n"
            + "\n"
            + "float noise(vec2 p) { return fract(sin(dot(p.yx, vec2(79.1214, 78.233))) * 43760.5453); }\n"
            + "float softLight(float A, float B) {\n"
            + "    float l = B - (1.0 - 2.0 * A) * B * (1.0 - B);\n"
            + "    float h = B + (2.0 * A - 1.0) * (sqrt(max(B, 0.0)) - B);\n"
            + "    return mix(l, h, step(0.5, A));\n"
            + "}\n"
            + "float smoothAbs(float x, float k) { return sqrt(x * x + k * k); }\n"
            + "float smoothMaxSqrt(float a, float b, float k) { float d = a - b; return 0.5 * (a + b + sqrt(d * d + k * k)); }\n"
            + "float sdCapsule(vec2 pLocal, vec2 halfSize) {\n"
            + "    bool isV = halfSize.x < halfSize.y;\n"
            + "    vec2 hs = isV ? halfSize.yx : halfSize;\n"
            + "    vec2 pl = isV ? pLocal.yx : pLocal;\n"
            + "    vec2 q = vec2(smoothAbs(pl.x, kAbs), smoothAbs(pl.y, kAbs));\n"
            + "    float r = hs.y;\n"
            + "    float a = max(hs.x - r, 0.0);\n"
            + "    float sc = r * 0.0125;\n"
            + "    float s = q.x - a;\n"
            + "    float xHard = max(s, 0.0);\n"
            + "    float xSoft = smoothMaxSqrt(s, 0.0, kMax * sc);\n"
            + "    float wx = 1.0 - smoothstep(0.0, max(junctionXBand * sc, 1e-3), abs(s));\n"
            + "    float wy = smoothstep(r - max(junctionYBand * sc, 1e-3), r, q.y);\n"
            + "    return length(vec2(mix(xHard, xSoft, clamp(wx * wy, 0.0, 1.0)), q.y)) - r;\n"
            + "}\n"
            + "float sdRoundBox(vec2 p, vec2 b, float r) {\n"
            + "    vec2 q = abs(p) - b + vec2(r);\n"
            + "    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;\n"
            + "}\n"
            + "float getDis(vec2 pos, vec2 halfsize) { vec2 r = abs(pos - halfsize); return r.x + r.y; }\n"
            + "\n"
            + "vec3 blendEdgeOverlay(CommonDataRect rectData, vec3 color, vec3 rawColor, float d) {\n"
            + "    vec3 uRectLineColor = vec3(u_edgeArray[0], u_edgeArray[1], u_edgeArray[2]);\n"
            + "    vec2 rectLineNear = vec2(u_edgeArray[3], u_edgeArray[4]);\n"
            + "    vec2 rectLineFar = vec2(u_edgeArray[5], u_edgeArray[6]);\n"
            + "    vec2 uRectLineAlpha = vec2(u_edgeArray[7], u_edgeArray[8]);\n"
            + "    vec4 rectLineFade = vec4(u_edgeArray[9], u_edgeArray[10], u_edgeArray[11], u_edgeArray[12]);\n"
            + "    float uAngle = u_edgeArray[13];\n"
            + "    float uRectLinePara1 = u_edgeArray[14];\n"
            + "    float uRectLinePara2 = u_edgeArray[15];\n"
            + "    if (d < -max(rectLineNear.y, rectLineFar.y)) return color;\n"
            + "    float distanceAll = (rectData.halfSize.x + rectData.halfSize.y) * 2.0;\n"
            + "    vec2 halfSize = rectData.halfSize;\n"
            + "    float ratio = mod(uAngle + rectData.halfSize.x / max(distanceAll, 1.0) * 0.5 + 0.5, 1.0);\n"
            + "    vec2 dir_pos = rectData.pos / max(length(rectData.pos), 1e-5);\n"
            + "    vec2 dirAbs_pos = abs(dir_pos);\n"
            + "    vec2 pos_n = min(vec2(dirAbs_pos.xy * halfSize.yx / max(vec2(0.001), dirAbs_pos.yx)), halfSize) * sign(dir_pos);\n"
            + "    vec2 halfSize_sym = vec2(-halfSize.y, halfSize.x);\n"
            + "    float flag = mix(-1.0, 1.0, step(ratio, 0.5)) * dot(halfSize_sym, pos_n);\n"
            + "    float dis_point = distanceAll * min(ratio, 1.0 - ratio) * 2.0;\n"
            + "    float dis_pos = getDis(pos_n, halfSize);\n"
            + "    float distance_near = mix(dis_point + dis_pos, abs(dis_point - dis_pos), step(0.0, flag));\n"
            + "    distance_near = min(2.0 * distanceAll - distance_near, distance_near);\n"
            + "    float lineNearAlpha = uRectLineAlpha.x * smoothstep(rectLineFade.y * distanceAll, rectLineFade.x * distanceAll, distance_near);\n"
            + "    float lineFarAlpha = uRectLineAlpha.y * smoothstep(rectLineFade.w * distanceAll, rectLineFade.z * distanceAll, distanceAll - distance_near);\n"
            + "    float lineNearSdf = smoothstep(-rectLineNear.y, -rectLineNear.x, d);\n"
            + "    float lineFarSdf = smoothstep(-rectLineFar.y, -rectLineFar.x, d);\n"
            + "    if (uRectLinePara2 > EFFECT_PARAM_THRESHOLD) {\n"
            + "        lineNearSdf = pow(lineNearSdf, uRectLinePara1) * uRectLinePara2 + (1.0 - uRectLinePara2) * lineNearSdf;\n"
            + "        lineFarSdf = pow(lineFarSdf, uRectLinePara1) * uRectLinePara2 + (1.0 - uRectLinePara2) * lineFarSdf;\n"
            + "    }\n"
            + "    float lineAlpha = clamp(lineNearAlpha * lineNearSdf + lineFarAlpha * lineFarSdf, 0.0, 1.0);\n"
            + "    float bgLuma = dot(rawColor, vec3(0.2126, 0.7152, 0.0722));\n"
            + "    vec3 vividBg = clamp(mix(vec3(bgLuma), rawColor, 1.48), 0.0, 1.0);\n"
            + "    float gray = clamp(bgLuma * 1.2, 0.0, 1.0);\n"
            + "    float edgeImprove = (1.0 - gray);\n"
            + "    edgeImprove *= edgeImprove; edgeImprove *= edgeImprove; edgeImprove *= 0.12;\n"
            + "    vec3 lifted = clamp(vividBg + vec3(edgeImprove), 0.0, 1.0);\n"
            + "    // Exact ColorOS 17 BlurDrawableShaderStrokeStringKt EdgeType.OVERLAY (matches Control Centre 1:1!)\n"
            + "    vec3 edgeTint = uRectLineColor * 0.88;\n"
            + "    vec3 overCol = mix(2.0 * lifted * edgeTint, vec3(1.0) - 2.0 * (vec3(1.0) - lifted) * (vec3(1.0) - edgeTint), step(edgeTint, vec3(0.5)));\n"
            + "    vec3 boostCol = clamp(lifted * 1.48 + vec3(0.04), 0.0, 1.0);\n"
            + "    vec3 glowCol = clamp(mix(overCol, boostCol, 0.45), 0.0, 1.0);\n"
            + "    return mix(color, glowCol, clamp(lineAlpha * 0.94, 0.0, 0.96));\n"
            + "}\n"
            + "\n"
            + "half4 main(vec2 fragCoord) {\n"
            + "    CommonDataRect rectData;\n"
            + "    vec2 res = vec2(u_commonArray[0], u_commonArray[1]);\n"
            + "    rectData.halfResolution = res * 0.5;\n"
            + "    rectData.pos = vec2(fragCoord.x, res.y - fragCoord.y) - rectData.halfResolution;\n"
            + "    rectData.halfSize = vec2(u_commonArray[4], u_commonArray[5]) * 0.5;\n"
            + "    rectData.coner = min(u_commonArray[6], min(rectData.halfSize.x, rectData.halfSize.y));\n"
            + "    rectData.weight = u_commonArray[10];\n"
            + "    rectData.preCalcMinC = min(rectData.halfSize.x, rectData.halfSize.y);\n"
            + "\n"
            + "    float d = (rectData.weight < 1.5) ? sdCapsule(rectData.pos, rectData.halfSize) : sdRoundBox(rectData.pos, rectData.halfSize, rectData.coner);\n"
            + "    float shape = 1.0 - smoothstep(-1.0, 1.0, d);\n"
            + "    if (shape < EFFECT_PARAM_THRESHOLD) return half4(0.0);\n"
            + "\n"
            + "    vec2 uv = clamp(fragCoord / max(res, vec2(1.0)), 0.0, 1.0);\n"
            + "    vec2 q = u_crop.xy + uv * u_crop.zw;\n"
            + "    vec3 rawCol = clamp(vec3(uniBDFBitmap.eval(q).rgb), 0.0, 1.0);\n"
            + "    float lum = dot(rawCol, vec3(0.2126, 0.7152, 0.0722));\n"
            + "    vec3 vividBg = clamp(mix(vec3(lum), rawCol, 1.38), 0.0, 1.0);\n"
            + "    // Harmonize glass body tint with wallpaper hue (exact same ColorOS 17 glass feel as Control Centre!)\n"
            + "    vec3 bodyRgb = mix(u_baseColor.rgb, vividBg, 0.24);\n"
            + "    vec3 col = mix(vividBg, bodyRgb, clamp(u_baseColor.a * 0.88, 0.0, 0.78));\n"
            + "\n"
            + "    if (u_shadow > 0.5) {\n"
            + "        float fadeOut = max(u_shadowArray[13], 6.0);\n"
            + "        float sA = smoothstep(-fadeOut, 0.0, d) * u_shadowArray[5] * 0.50;\n"
            + "        col = mix(col, vec3(u_shadowArray[0], u_shadowArray[1], u_shadowArray[2]), clamp(sA, 0.0, 0.30));\n"
            + "    }\n"
            + "    if (u_optics > 0.5) {\n"
            + "        float g = clamp((lum - 0.58) * 1.6, 0.0, 1.0);\n"
            + "        float optA = u_opticsArray[3] * (1.0 - g) * (1.0 - g) * (1.0 - smoothstep(0.0, max(u_opticsArray[8], 10.0), -d));\n"
            + "        float n = clamp((noise(fragCoord * 0.0127) - 0.5) * 0.01 + 0.5, 0.0, 1.0);\n"
            + "        vec3 optTint = mix(vividBg * 1.38 + vec3(0.05), vec3(1.0), 0.14);\n"
            + "        col = clamp(col + optTint * softLight(n, optA), 0.0, 1.0);\n"
            + "    }\n"
            + "\n"
            + "    if (u_edge > 0.5) {\n"
            + "        col = blendEdgeOverlay(rectData, col, rawCol, d);\n"
            + "    }\n"
            + "\n"
            + "    if (u_spotlight.w > 0.005 && u_spotlight.z > 1.0) {\n"
            + "        float dist = length(fragCoord - u_spotlight.xy);\n"
            + "        float rad = exp(-pow(dist / u_spotlight.z, 1.75)) * u_spotlight.w;\n"
            + "        float rimB = (1.0 - smoothstep(0.0, 4.0, abs(d))) * exp(-dist / (u_spotlight.z * 0.85)) * u_spotlight.w * 0.65;\n"
            + "        col = clamp(col + mix(rawCol + vec3(0.35), vec3(1.0), 0.45) * (rad * 0.28 + rimB), 0.0, 1.0);\n"
            + "    }\n"
            + "\n"
            + "    float outA = clamp(shape * u_alpha, 0.0, 1.0);\n"
            + "    return half4(clamp(col, 0.0, 1.0) * outA, outA);\n"
            + "}\n";

    public static final String LIQUID_GLASS_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float  uRadius;\n"
            + "uniform float  uRefraction;\n"
            + "uniform float  uHighlight;\n"
            + "uniform float  uDispersion;\n"
            + "uniform float  uDarkMode;\n"
            + "uniform float  uIsActive;\n"
            + "uniform float  uTintStrength;\n"
            + "uniform float  uStyle;\n"
            + "uniform float2 uLightDir;\n"
            + "uniform float4 uBaseColor;\n"
            + "uniform float  uAlpha;\n"
            + "uniform float  uEdgeLighting;\n"
            + "\n"
            + "float sdRoundedBox(float2 p, float2 b, float r) {\n"
            + "    float2 q = abs(p) - b + float2(r, r);\n"
            + "    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 fragCoord) {\n"
            + "    float2 halfSize = max(uSize * 0.5, float2(1.0, 1.0));\n"
            + "    float minHalf = min(halfSize.x, halfSize.y);\n"
            + "    float r = clamp(uRadius, 1.0, minHalf);\n"
            + "    float2 p = fragCoord - halfSize;\n"
            + "    float d = sdRoundedBox(p, halfSize - float2(0.5, 0.5), r);\n"
            + "    float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);\n"
            + "    if (cov <= 0.004) return half4(0.0);\n"
            + "\n"
            + "    float edgeDepth = max(-d, 0.0);\n"
            + "    float minDim = min(uSize.x, uSize.y);\n"
            + "\n"
            + "    if (uStyle > 4.5) {\n"
            + "        float3 wRgb = uBaseColor.rgb;\n"
            + "        float wA = uBaseColor.a;\n"
            + "        if (uEdgeLighting > 0.5) {\n"
            + "            float2 nE = float2(\n"
            + "                sdRoundedBox(p + float2(1.0, 0.0), halfSize - float2(0.5, 0.5), r)\n"
            + "              - sdRoundedBox(p - float2(1.0, 0.0), halfSize - float2(0.5, 0.5), r),\n"
            + "                sdRoundedBox(p + float2(0.0, 1.0), halfSize - float2(0.5, 0.5), r)\n"
            + "              - sdRoundedBox(p - float2(0.0, 1.0), halfSize - float2(0.5, 0.5), r)\n"
            + "            );\n"
            + "            float nELen = length(nE);\n"
            + "            nE = (nELen > 0.0001) ? (nE / nELen) : float2(0.0, -1.0);\n"
            + "            float fE = dot(nE, -uLightDir);\n"
            + "            float lobeE = 0.28 + 0.72 * (pow(max(fE, 0.0), 3.2) + pow(max(-fE, 0.0), 3.2));\n"
            + "            float crispRim = clamp(1.0 - abs(d + 0.95) / 1.85, 0.0, 1.0);\n"
            + "            float softInner = pow(clamp(1.0 - edgeDepth / 7.0, 0.0, 1.0), 2.4);\n"
            + "            float boost = 0.35 + 0.65 * uHighlight;\n"
            + "            float edgeAmt = (crispRim * 0.74 * lobeE + softInner * 0.14 * lobeE) * boost;\n"
            + "            wRgb = mix(wRgb, float3(0.97, 0.99, 1.0), clamp(edgeAmt, 0.0, 0.94));\n"
            + "            wA = clamp(wA + edgeAmt * 0.84, 0.0, 1.0);\n"
            + "        }\n"
            + "        float outWA = clamp(wA * cov * uAlpha, 0.0, 1.0);\n"
            + "        return half4(clamp(wRgb, 0.0, 1.0) * outWA, outWA);\n"
            + "    }\n"
            + "\n"
            + "    float2 n = float2(\n"
            + "        sdRoundedBox(p + float2(1.0, 0.0), halfSize - float2(0.5, 0.5), r)\n"
            + "      - sdRoundedBox(p - float2(1.0, 0.0), halfSize - float2(0.5, 0.5), r),\n"
            + "        sdRoundedBox(p + float2(0.0, 1.0), halfSize - float2(0.5, 0.5), r)\n"
            + "      - sdRoundedBox(p - float2(0.0, 1.0), halfSize - float2(0.5, 0.5), r)\n"
            + "    );\n"
            + "    float nLen = length(n);\n"
            + "    n = (nLen > 0.0001) ? (n / nLen) : float2(0.0, -1.0);\n"
            + "\n"
            + "    float isFrosted = (uStyle > 3.5 && uStyle < 4.5) ? 1.0 : 0.0;\n"
            + "    float isLiquid = (uStyle > 1.5 && uStyle < 2.5) ? 1.0 : 0.0;\n"
            + "\n"
            + "    float bevel = clamp(minDim * (0.14 + 0.14 * uRefraction), 6.0, 42.0);\n"
            + "    float t = clamp(edgeDepth / max(bevel, 1.0), 0.0, 1.0);\n"
            + "    float gB = pow(5.0, -2.0);\n"
            + "    float invPowSlope = (pow(1.0 + 4.0 * t, -2.0) - gB) / (1.0 - gB);\n"
            + "    float slope = mix(invPowSlope, (1.0 - t) * (1.0 - t), isFrosted);\n"
            + "\n"
            + "    float3 rgb = uBaseColor.rgb;\n"
            + "    float a = uBaseColor.a;\n"
            + "\n"
            + "    float facing = dot(n, -uLightDir);\n"
            + "    float lobeF = pow(max(facing, 0.0), 4.5);\n"
            + "    float lobeB = pow(max(-facing, 0.0), 4.5);\n"
            + "    float lensBoost = mix(1.0, 1.22, isLiquid) * mix(1.0, 0.45, isFrosted);\n"
            + "    float bevelRefract = slope * uRefraction * lensBoost * (0.04 + 0.13 * (lobeF + 0.72 * lobeB));\n"
            + "    rgb = rgb + float3(0.96, 0.99, 1.0) * bevelRefract;\n"
            + "    a = clamp(a + bevelRefract * 0.52, 0.0, 1.0);\n"
            + "\n"
            + "    if (uDispersion > 0.01 && isFrosted < 0.5) {\n"
            + "        float dR = exp(-pow((edgeDepth - 1.2) / 1.7, 2.0));\n"
            + "        float dG = exp(-pow((edgeDepth - 2.6) / 2.0, 2.0));\n"
            + "        float dB = exp(-pow((edgeDepth - 4.2) / 2.4, 2.0));\n"
            + "        float diag = clamp(0.5 + 0.5 * (n.x * 0.70 - n.y * 0.70), 0.0, 1.0);\n"
            + "        float3 prism = float3(\n"
            + "            dR * diag * 0.92,\n"
            + "            dG * 0.40,\n"
            + "            dB * (1.0 - diag) * 1.02\n"
            + "        ) * slope;\n"
            + "        float dispScale = uDispersion * (0.26 + 0.44 * (lobeF + lobeB)) * uRefraction;\n"
            + "        rgb += prism * dispScale;\n"
            + "        a = clamp(a + (prism.r + prism.g + prism.b) * dispScale * 0.32, 0.0, 1.0);\n"
            + "    }\n"
            + "\n"
            + "    if (uEdgeLighting > 0.5) {\n"
            + "        float rimBandMax = clamp(minDim * 0.08, 3.0, 6.0);\n"
            + "        float bandW = clamp(bevel * 0.3, 2.0, rimBandMax);\n"
            + "        float glowIn = clamp((edgeDepth - 1.0) / 2.0, 0.0, 1.0);\n"
            + "        float glow = glowIn * pow(clamp(1.0 - (edgeDepth - 3.0) / bandW, 0.0, 1.0), 1.5) * cov;\n"
            + "        float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0) * cov;\n"
            + "        float specStrength = 0.25 + 0.95 * uHighlight;\n"
            + "        float rimLobe = 0.36 + 0.64 * (lobeF + lobeB);\n"
            + "        float spec = (hair * 0.76 * rimLobe + glow * 0.16 * (0.28 + 0.72 * lobeF)) * specStrength;\n"
            + "        float3 specCol = (uDarkMode > 0.5) ? float3(0.97, 0.99, 1.0) : float3(1.0, 1.0, 1.0);\n"
            + "        rgb = mix(rgb, specCol, clamp(spec, 0.0, 0.96));\n"
            + "        a = clamp(a + spec * 0.90, 0.0, 1.0);\n"
            + "    }\n"
            + "\n"
            + "    float outA = clamp(a * cov * uAlpha, 0.0, 1.0);\n"
            + "    return half4(clamp(rgb, 0.0, 1.0) * outA, outA);\n"
            + "}\n";

    public static float[] buildCouiCommonArray(float w, float h, float cornerRadius, float weight) {
        return new float[]{
                w, h, 0f, 0f, w, h,
                cornerRadius, cornerRadius, cornerRadius, cornerRadius,
                weight, 1f
        };
    }

    public static float[] buildCouiOpticsArray(float w, float h, boolean dark, float strengthMul, float density) {
        float alpha = (dark ? 0.15f : 0.055f) * Math.max(0f, Math.min(1.5f, strengthMul));
        float spread = Math.max(12f, Math.min(Math.min(w, h) * 0.28f, 34f * density));
        return new float[]{
                1.0f, 1.0f, 1.0f, alpha,
                0f, Math.min(h * 0.16f, 18f * density),
                0.92f, 0.88f,
                spread
        };
    }

    /**
     * ColorOS 17 COUISpotLightEffect touch tracker — shared by Control Centre tiles,
     * Notification cards, System Launcher Dock & Folders. Zero background cost when idle!
     */
    public static final class TouchSpotlight {
        private static final long FADE_OUT_MS = 240L;
        private static final java.util.WeakHashMap<View, State> STATES = new java.util.WeakHashMap<>();

        private static final class State {
            float x, y;
            boolean pressed;
            long releaseMs;
        }

        public static void onTouch(View view, MotionEvent ev) {
            if (view == null || ev == null) return;
            onLocalTouch(view, ev.getActionMasked(), ev.getX(), ev.getY());
        }

        public static void onLocalTouch(View view, int action, float localX, float localY) {
            if (view == null) return;
            State st;
            synchronized (STATES) {
                st = STATES.get(view);
                if (st == null) {
                    if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE) return;
                    st = new State();
                    STATES.put(view, st);
                }
            }
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                st.x = localX;
                st.y = localY;
                st.pressed = true;
                view.invalidate();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (st.pressed) {
                    st.pressed = false;
                    st.releaseMs = SystemClock.uptimeMillis();
                    view.postInvalidateOnAnimation();
                }
            }
        }

        public static boolean resolve(View view, float width, float height, float[] out4) {
            out4[0] = 0f; out4[1] = 0f; out4[2] = 0f; out4[3] = 0f;
            if (view == null || width <= 2f || height <= 2f) return false;
            State st;
            synchronized (STATES) {
                st = STATES.get(view);
            }
            if (st == null) return false;
            float alpha;
            if (st.pressed) {
                alpha = 1.0f;
            } else {
                long dt = SystemClock.uptimeMillis() - st.releaseMs;
                if (dt >= FADE_OUT_MS) {
                    synchronized (STATES) { STATES.remove(view); }
                    return false;
                }
                float t = 1f - (dt / (float) FADE_OUT_MS);
                alpha = t * t;
                view.postInvalidateOnAnimation();
            }
            out4[0] = st.x;
            out4[1] = st.y;
            out4[2] = Math.max(48f, Math.min(Math.max(width, height) * 0.58f, 220f));
            out4[3] = alpha;
            return alpha > 0.005f;
        }
    }

    public static float[] buildCouiEdgeArray(float w, float h, float radius, float lineWidthPx,
                                             float lineAlpha, float lineAngle, float density) {
        float minDim = Math.max(1f, Math.min(w, h));
        float aspect = Math.max(w, h) / minDim;
        boolean isCircle = aspect <= 1.18f && radius >= minDim * 0.44f;
        boolean isCapsule = !isCircle && (radius >= minDim * 0.40f || aspect >= 2.0f);
        boolean isRoundedSquare = !isCircle && !isCapsule && aspect <= 1.38f;

        // V13.3: Wrap COUI 17 specular edge lighting smoothly around rounded corners on
        // 2x2 Folder / Media cards AND wide notification cards (matching 1x2 pill wrap!)
        float sizeW = isCircle ? 160f : (isRoundedSquare ? 240f : (isCapsule ? 380f : 420f));
        float sizeH = isCircle ? 160f : (isRoundedSquare ? 240f : (isCapsule ? 100f : 140f));
        float near0 = 2f, near1 = isCircle ? 6f : (isRoundedSquare ? 6.2f : 6.0f);
        float far0 = 2f, far1 = isCircle ? 3.2f : (isRoundedSquare ? 3.8f : 3.4f);
        float alpha0 = isRoundedSquare ? 0.84f : 0.78f;
        float alpha1 = isCircle ? 1.0f : (isRoundedSquare ? 0.96f : 1.0f);
        float fade0 = isCircle ? 0.06f : (isRoundedSquare ? 0.06f : (isCapsule ? 0.18f : 0.12f));
        float fade1 = isCircle ? 0.44f : (isRoundedSquare ? 0.46f : (isCapsule ? 0.42f : 0.44f));
        float fade2 = isCircle ? 0.02f : (isRoundedSquare ? 0.04f : (isCapsule ? 0.14f : 0.08f));
        float fade3 = isCircle ? 0.34f : (isRoundedSquare ? 0.40f : (isCapsule ? 0.36f : 0.38f));

        float unit = Math.max(1f, density) * 0.34f;
        float unitW = Math.max(1f, w) / unit;
        float unitH = Math.max(1f, h) / unit;
        float specWidth = Math.max(Math.max(near0 + near1, far0 + far1), 1.0e-4f);
        float widthScale = (lineWidthPx > 0f ? lineWidthPx : specWidth) / specWidth;

        float[] out = new float[16];
        out[0] = 1f; out[1] = 1f; out[2] = 1f;
        out[3] = Math.max(near0 * widthScale, 2f);
        out[4] = Math.max(near1 * widthScale, 2f);
        out[5] = Math.max(far0 * widthScale, 2f);
        out[6] = Math.max(far1 * widthScale, 2f);
        out[7] = alpha0 * lineAlpha;
        out[8] = alpha1 * lineAlpha;
        if (isCircle) {
            rectLineFadeForSize(fade0, fade1, sizeW, sizeH, unitW, unitH, out, 9, 10);
            rectLineFadeForSize(fade2, fade3, sizeW, sizeH, unitW, unitH, out, 11, 12);
            out[10] += out[9];
            out[12] += out[11];
        } else {
            // Dynamic aspect-aware corner fraction: corner sits at hx / (2*(hx+hy)) on bottom and (1 - that) on top!
            // Anchoring fade around cornerFrac guarantees smooth 4-corner COUI rim lighting for 1x1, 1x2, 2x1, 2x2, Dock & any radius!
            float cornerFrac = (w * 0.5f) / Math.max(w + h, 1f);
            float fStart = Math.max(0.06f, cornerFrac - 0.06f);
            float fEnd = Math.min(0.495f, cornerFrac + 0.22f);
            out[9] = fStart;
            out[10] = fEnd;
            out[11] = fStart;
            out[12] = fEnd;
        }
        out[4] += out[3];
        out[6] += out[5];
        out[13] = lineAngle;
        out[14] = 4f;
        out[15] = 0.8f;
        return out;
    }

    public static float[] buildCouiShadowArray(float w, float h, float radius,
                                               float fadeWidthScale, float fadeAlphaInScale,
                                               float fadeAlphaOutScale, float density) {
        boolean isCircle = Math.abs(w - h) <= Math.min(w, h) * 0.18f && radius >= Math.min(w, h) * 0.44f;
        boolean isCapsule = !isCircle && (radius >= Math.min(w, h) * 0.40f || Math.max(w, h) / Math.max(1f, Math.min(w, h)) >= 2.0f);

        float fadeSizeW = isCircle ? 160f : (isCapsule ? 400f : 600f);
        float fadeSizeH = isCircle ? 160f : (isCapsule ? 100f : 600f);
        float fadeAlpha0 = isCircle ? 0.45f : (isCapsule ? 0.85f : 0.60f);
        float fadeOffY = isCircle ? 20f : (isCapsule ? 20f : 10f);
        float fadeScaleX = isCircle ? 1.40f : (isCapsule ? 1.30f : 1.12f);
        float fadeScaleY = isCircle ? 1.35f : (isCapsule ? 1.15f : 1.08f);
        float fadeIn = isCircle ? 140f : (isCapsule ? 120f : 86f);
        float fadeInPara2 = isCircle ? 0.9f : (isCapsule ? 0.9f : 0.7f);
        float fadeOut = isCircle ? 20f : (isCapsule ? 20f : 14f);
        float fadeOutPara1 = isCircle ? 4f : (isCapsule ? 4f : 3.2f);
        float fadeOutPara2 = isCircle ? 0.7f : (isCapsule ? 0.7f : 0.55f);

        float unit = Math.max(1f, density) * 0.34f;
        float unitW = Math.max(1f, w) / unit;
        float unitH = Math.max(1f, h) / unit;

        float[] out = new float[16];
        out[0] = 1f; out[1] = 1f; out[2] = 1f;
        out[3] = fadeAlpha0 * fadeAlphaInScale;
        out[4] = 0f;
        out[5] = 0.08f * fadeAlphaOutScale;
        out[6] = fadeIn * fadeWidthScale * unit;
        out[7] = 0f;
        out[8] = fadeOffY * unit;
        out[9] = fadeSizeW * (fadeScaleX - 1f) / unitW + 1f;
        out[10] = fadeSizeH * (fadeScaleY - 1f) / unitH + 1f;
        out[11] = 4f;
        out[12] = fadeInPara2;
        out[13] = fadeOut * fadeWidthScale * unit;
        out[14] = fadeOutPara1;
        out[15] = fadeOutPara2;
        return out;
    }

    private static void rectLineFadeForSize(float fadeStart, float fadeLength,
                                            float sizeW, float sizeH, float unitW, float unitH,
                                            float[] out, int startIdx, int lenIdx) {
        float specPerimeter = (sizeH + sizeW) * 2f;
        float perimeter = Math.max((unitH + unitW) * 2f, 1f);
        float fadeTotal = fadeStart + fadeLength;
        float fadeEnd = fadeTotal * specPerimeter;
        if (fadeEnd > sizeW) {
            float length = fadeLength * specPerimeter;
            out[startIdx] = (unitW + (fadeEnd - sizeW) - length) / perimeter;
            out[lenIdx] = length / perimeter;
            return;
        }
        if (fadeTotal <= 0f) {
            out[startIdx] = fadeStart;
            out[lenIdx] = fadeLength;
        } else {
            float scaled = (unitW - (sizeW - fadeEnd)) / perimeter;
            out[startIdx] = fadeStart * scaled / fadeTotal;
            out[lenIdx] = scaled * fadeLength / fadeTotal;
        }
    }

    private static volatile float sLightX = DEFAULT_LIGHT_X;
    private static volatile float sLightY = DEFAULT_LIGHT_Y;
    private static volatile float sLastNotifiedX = DEFAULT_LIGHT_X;
    private static volatile float sLastNotifiedY = DEFAULT_LIGHT_Y;
    private static SensorManager sSensorManager;
    private static SensorEventListener sSensorListener;
    private static boolean sSensorActive = false;
    private static final Set<View> sLiveViews = Collections.newSetFromMap(new WeakHashMap<>());
    private static volatile boolean sEditModePaused = false;

    public static void setEditModePaused(boolean paused) {
        sEditModePaused = paused;
    }

    private static volatile long sLastLiveBackdropInvalidMs = 0L;

    public static void invalidateAllLiveViews() {
        if (sEditModePaused) return;
        long now = SystemClock.uptimeMillis();
        if (now - sLastLiveBackdropInvalidMs < 75L) return;
        sLastLiveBackdropInvalidMs = now;
        synchronized (sLiveViews) {
            for (View v : sLiveViews) {
                if (v != null && v.isAttachedToWindow() && v.isShown()) {
                    v.postInvalidateOnAnimation();
                }
            }
        }
    }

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

    public static float lightDirX() { return sLightX; }
    public static float lightDirY() { return sLightY; }

    public static boolean updateLightFromGravity(float gx, float gy) {
        float mag = (float) Math.hypot(gx, gy);
        float targetX, targetY;
        if (mag < 1.2f) {
            targetX = DEFAULT_LIGHT_X;
            targetY = DEFAULT_LIGHT_Y;
        } else {
            float nx = clamp(gx / mag, -1f, 1f);
            float ny = clamp(gy / mag, -1f, 1f);
            float flatBlend = clamp((mag - 1.2f) / 3.0f, 0f, 1f);
            targetX = DEFAULT_LIGHT_X * (1f - flatBlend) + nx * flatBlend;
            targetY = DEFAULT_LIGHT_Y * (1f - flatBlend) + ny * flatBlend;
            float len = (float) Math.hypot(targetX, targetY);
            if (len > 0.001f) { targetX /= len; targetY /= len; }
        }
        sLightX += (targetX - sLightX) * 0.14f;
        sLightY += (targetY - sLightY) * 0.14f;
        float len = (float) Math.hypot(sLightX, sLightY);
        if (len > 0.001f) { sLightX /= len; sLightY /= len; }
        if (Math.abs(sLightX - sLastNotifiedX) > 0.025f || Math.abs(sLightY - sLastNotifiedY) > 0.025f) {
            sLastNotifiedX = sLightX;
            sLastNotifiedY = sLightY;
            return true;
        }
        return false;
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
                        if (sEditModePaused || e == null || e.values == null || e.values.length < 2) return;
                        if (!updateLightFromGravity(e.values[0], e.values[1])) return;
                        long now = SystemClock.uptimeMillis();
                        if (now - lastPushMs < 55L) return;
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
                if (sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_NORMAL)) {
                    sSensorManager = sm;
                    sSensorListener = listener;
                    sSensorActive = true;
                }
            } catch (Throwable t) {
                Log.w(ControlCentreModule.TAG, "LiquidGlass sensor init failed: " + t.getMessage());
            }
        } else if (!enable && sSensorActive) {
            try {
                if (sSensorManager != null && sSensorListener != null) {
                    sSensorManager.unregisterListener(sSensorListener);
                }
            } catch (Throwable ignored) {}
            sSensorActive = false;
            sSensorListener = null;
            sLightX = DEFAULT_LIGHT_X;
            sLightY = DEFAULT_LIGHT_Y;
            sLastNotifiedX = DEFAULT_LIGHT_X;
            sLastNotifiedY = DEFAULT_LIGHT_Y;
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
        } catch (Throwable t) {
            sBlurReflectionAvailable = false;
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

    public static boolean usesControlCentreBackdropOnly(PanelSettings.LiquidGlass cfg) {
        if (cfg == null) return false;
        int s = cfg.style();
        return s == PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING
                || s == PanelSettings.LiquidGlass.STYLE_COUI_GLASS;
    }

    public static int computeBlurRadiusPx(PanelSettings.LiquidGlass cfg, float density) {
        if (cfg == null || !cfg.enabled() || cfg.blurPercent() <= 0) return 0;
        if (usesControlCentreBackdropOnly(cfg)) return 0;
        float norm = cfg.blurPercent() / 100f;
        float styleScale = switch (cfg.style()) {
            case PanelSettings.LiquidGlass.STYLE_CLEAR -> 0.34f;
            case PanelSettings.LiquidGlass.STYLE_LIQUID -> 0.72f;
            case PanelSettings.LiquidGlass.STYLE_REFRACTION -> 0.80f;
            case PanelSettings.LiquidGlass.STYLE_FROSTED -> 1.48f;
            default -> 0.96f;
        };
        float perfMul = cfg.lowPerformanceMode() ? 0.55f : 1.0f;
        float dp = (4f + norm * 28f) * styleScale * perfMul;
        return Math.round(Math.max(0f, Math.min(72f, dp)) * density);
    }

    public static int computeLauncherBlurRadiusPx(PanelSettings.LiquidGlass cfg, float density) {
        if (cfg == null || !cfg.enabled()) return 0;
        if (cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS) {
            float scale = cfg.blurPercent() > 0 ? (0.55f + 0.75f * (cfg.blurPercent() / 100f)) : 1.0f;
            return Math.round(clamp(32f * scale, 18f, 52f) * density);
        }
        if (cfg.style() == PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING) {
            return Math.round(22f * density);
        }
        return computeBlurRadiusPx(cfg, density);
    }

    public static int computeGlassBaseColor(PanelSettings.LiquidGlass cfg, boolean dark,
                                            boolean active, int accentColor, boolean isNotif) {
        float tintNorm = cfg.tintOpacityPercent() / 100f;

        if (cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS) {
            if (active && !isNotif) {
                float activeOp = cfg.activeTintOpacityPercent() / 100f;
                if (cfg.keepWhiteActive()) {
                    int alpha = Math.round(218f + 37f * activeOp);
                    return Color.argb(Math.min(255, Math.max(204, alpha)), 252, 253, 255);
                }
                int acc = accentColor != 0 ? accentColor : 0xFF1F7AE8;
                int alpha = Math.round(122f + 122f * activeOp);
                return Color.argb(Math.min(242, Math.max(98, alpha)), Color.red(acc), Color.green(acc), Color.blue(acc));
            }
            if (dark) {
                // ColorOS 17 luminous cool-frosted Material Blur (matches 1000203930.jpg: zero flat grey overlay!)
                int couiA = Math.round((isNotif ? 56f : 44f) + (isNotif ? 52f : 44f) * tintNorm);
                return Color.argb(Math.min(124, Math.max(36, couiA)), 118, 134, 164);
            }
            if (cfg.autoDarkenLightBg() && !cfg.blackIconsAndFont() && !isNotif) {
                float darkStr = cfg.darkenStrengthPercent() / 100f;
                int shade = Math.round(128f - 48f * darkStr);
                int couiA = Math.round(42f + 42f * tintNorm + 20f * darkStr);
                return Color.argb(Math.min(122, Math.max(34, couiA)), shade, Math.min(255, shade + 8), Math.min(255, shade + 18));
            }
            // ColorOS 17 Light Mode: translucent frosted crystal glass (zero milky white wash!)
            int lightA = Math.round((isNotif ? 46f : 34f) + (isNotif ? 38f : 32f) * tintNorm);
            return Color.argb(Math.min(96, Math.max(28, lightA)), 166, 180, 204);
        }

        if (cfg.style() == PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING) {
            if (active && !isNotif) {
                float activeOp = cfg.activeTintOpacityPercent() / 100f;
                if (cfg.keepWhiteActive()) {
                    int alpha = Math.round(182f + 58f * activeOp);
                    return Color.argb(Math.min(245, Math.max(120, alpha)), 235, 238, 244);
                }
                int acc = accentColor != 0 ? accentColor : 0xFF1F7AE8;
                int alpha = Math.round(108f + 125f * activeOp);
                return Color.argb(Math.min(238, Math.max(84, alpha)), Color.red(acc), Color.green(acc), Color.blue(acc));
            }
            if (dark) {
                int edgeA = Math.round(36f + 72f * tintNorm);
                return Color.argb(Math.min(138, Math.max(24, edgeA)), 148, 154, 166);
            }
            int edgeA = Math.round(44f + 64f * tintNorm);
            return Color.argb(Math.min(134, Math.max(32, edgeA)), 212, 218, 230);
        }

        float styleAlphaMul = switch (cfg.style()) {
            case PanelSettings.LiquidGlass.STYLE_CLEAR -> 0.30f;
            case PanelSettings.LiquidGlass.STYLE_LIQUID -> 0.46f;
            case PanelSettings.LiquidGlass.STYLE_REFRACTION -> 0.56f;
            case PanelSettings.LiquidGlass.STYLE_FROSTED -> 1.36f;
            default -> 0.78f;
        };

        if (active && !isNotif) {
            float activeOp = cfg.activeTintOpacityPercent() / 100f;
            if (cfg.keepWhiteActive()) {
                int alpha = Math.round((152f + 66f * activeOp) * Math.min(1.08f, styleAlphaMul + 0.28f));
                return Color.argb(Math.min(238, Math.max(84, alpha)), 248, 251, 255);
            }
            int acc = accentColor != 0 ? accentColor : 0xFF1F85F5;
            int alpha = Math.round((56f + 158f * activeOp) * Math.min(1.12f, styleAlphaMul + 0.24f));
            return Color.argb(Math.min(228, Math.max(42, alpha)), Color.red(acc), Color.green(acc), Color.blue(acc));
        }

        if (dark) {
            int baseA = Math.round(((isNotif ? 14f : 10f) + (isNotif ? 60f : 62f) * tintNorm) * styleAlphaMul);
            return Color.argb(Math.min(138, Math.max(8, baseA)), 234, 242, 255);
        } else {
            if (cfg.autoDarkenLightBg() && !cfg.blackIconsAndFont() && !isNotif) {
                float darkStr = cfg.darkenStrengthPercent() / 100f;
                int shade = Math.round(220f - 175f * darkStr);
                int baseA = Math.round((24f + 74f * tintNorm + 42f * darkStr) * styleAlphaMul);
                return Color.argb(Math.min(165, Math.max(16, baseA)), shade, Math.min(255, shade + 4), Math.min(255, shade + 10));
            }
            int baseA = Math.round(((isNotif ? 26f : 20f) + (isNotif ? 74f : 72f) * tintNorm) * styleAlphaMul);
            return applyToneCalibration(Color.argb(Math.min(160, Math.max(16, baseA)), 248, 251, 255), cfg);
        }
    }

    public static int applyToneCalibration(int argb, PanelSettings.LiquidGlass cfg) {
        if (cfg == null) return argb;
        int a = Color.alpha(argb);
        float r = Color.red(argb) / 255f;
        float g = Color.green(argb) / 255f;
        float b = Color.blue(argb) / 255f;

        // Brightness offset (-50..+50)
        float bright = cfg.brightnessOffset() / 160f;
        r += bright; g += bright; b += bright;

        // Warmth (-50 cool blue .. +50 warm amber)
        float warm = cfg.glassWarmth() / 220f;
        r += warm;
        g += warm * 0.28f;
        b -= warm;

        // Contrast (-50..+50)
        float con = 1f + (cfg.glassContrast() / 120f);
        r = (r - 0.5f) * con + 0.5f;
        g = (g - 0.5f) * con + 0.5f;
        b = (b - 0.5f) * con + 0.5f;

        // Glass dimming (0..200%, 100 = neutral)
        float dimScale = cfg.glassDimmingPercent() / 100f;
        if (dimScale > 1.0f) {
            float darken = Math.min(0.45f, (dimScale - 1.0f) * 0.42f);
            r *= (1f - darken);
            g *= (1f - darken);
            b *= (1f - darken);
            a = Math.min(242, Math.round(a * (1f + (dimScale - 1.0f) * 0.25f)));
        } else if (dimScale < 1.0f) {
            a = Math.max(8, Math.round(a * (0.45f + 0.55f * dimScale)));
        }

        return Color.argb(
                Math.max(0, Math.min(255, a)),
                Math.round(clamp(r, 0f, 1f) * 255f),
                Math.round(clamp(g, 0f, 1f) * 255f),
                Math.round(clamp(b, 0f, 1f) * 255f));
    }

    public static float resolvedLightX(PanelSettings.LiquidGlass cfg) {
        if (cfg != null && cfg.tiltReactive() && !cfg.lowPerformanceMode() && cfg.edgeLighting()) {
            return sLightX;
        }
        int deg = cfg != null ? cfg.highlightAngleDeg() : 0;
        if (deg == 0) return DEFAULT_LIGHT_X;
        double rad = Math.toRadians(30.0 + deg);
        return (float) Math.cos(rad);
    }

    public static float resolvedLightY(PanelSettings.LiquidGlass cfg) {
        if (cfg != null && cfg.tiltReactive() && !cfg.lowPerformanceMode() && cfg.edgeLighting()) {
            return sLightY;
        }
        int deg = cfg != null ? cfg.highlightAngleDeg() : 0;
        if (deg == 0) return DEFAULT_LIGHT_Y;
        double rad = Math.toRadians(30.0 + deg);
        return (float) Math.sin(rad);
    }

    public static final class GlassShaderPainter {
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float spotX, spotY, spotRadius, spotAlpha;

        public void setSpotlight(float x, float y, float radius, float alpha) {
            this.spotX = x;
            this.spotY = y;
            this.spotRadius = radius;
            this.spotAlpha = alpha;
        }
        private final Paint fallbackFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF wallpaperCrop = new RectF();
        private final int[] hostLoc = new int[2];
        private Bitmap lastCouiSysWp;
        private BitmapShader lastCouiSysWpShader;
        private View boundHostView;

        public void setHostView(View hostView) {
            this.boundHostView = hostView;
        }
        private RuntimeShader couiShader;
        private boolean couiFailed = false;
        private RuntimeShader couiBackdropShader;
        private boolean couiBackdropFailed = false;
        private Bitmap lastCouiWp;
        private BitmapShader lastCouiWpShader;
        private RuntimeShader agslShader;
        private boolean agslFailed = false;

        public GlassShaderPainter() {
            fallbackStrokePaint.setStyle(Paint.Style.STROKE);
        }

        private RuntimeShader ensureCouiBackdropShader() {
            if (couiBackdropShader != null) return couiBackdropShader;
            if (couiBackdropFailed || Build.VERSION.SDK_INT < 33) return null;
            try {
                couiBackdropShader = new RuntimeShader(COUI17_WALLPAPER_BACKDROP_AGSL);
                return couiBackdropShader;
            } catch (Throwable t) {
                couiBackdropFailed = true;
                return null;
            }
        }

        /**
         * Renders LITERAL ColorOS 17 BlurDrawable (uniBDFBitmap + EdgeType.OVERLAY on real rawCol)
         * for System Launcher Dock & Folders — zero BackgroundBlurDrawable -> 0% Recents blur ghosting!
         */
        public boolean drawCouiWithBackdrop(Canvas canvas, RectF bounds, float radiusPx,
                                            Bitmap wallpaper, RectF crop,
                                            PanelSettings.LiquidGlass cfg, boolean dark,
                                            float alphaMultiplier) {
            if (canvas == null || !canvas.isHardwareAccelerated() || bounds == null
                    || wallpaper == null || wallpaper.isRecycled() || crop == null
                    || cfg == null || !cfg.enabled()) {
                return false;
            }
            float w = bounds.width();
            float h = bounds.height();
            if (w <= 2f || h <= 2f || alphaMultiplier <= 0.005f) return false;
            RuntimeShader bs = ensureCouiBackdropShader();
            if (bs == null) return false;

            try {
                if (lastCouiWp != wallpaper) {
                    lastCouiWp = wallpaper;
                    lastCouiWpShader = new BitmapShader(wallpaper, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                }
                float density = Math.max(1f, android.content.res.Resources.getSystem().getDisplayMetrics().density);
                float r = Math.max(1f, Math.min(radiusPx, Math.min(w, h) * 0.5f));
                boolean isCircle = Math.abs(w - h) <= Math.min(w, h) * 0.16f && r >= Math.min(w, h) * 0.45f;
                // Small pills (<= 66dp height, e.g. Lock Screen Capsule) use pure circular sdRoundBox (weight=2.0)
                // so left & right ends are 100% pure semicircles matching the circular Flashlight & Camera buttons!
                boolean isCapsule = !isCircle && r >= Math.min(w, h) * 0.49f && Math.min(w, h) > 66f * density;
                float weight = isCapsule ? 1.0f : 2.0f;
                boolean edgeOn = cfg.edgeLighting();
                float perfHiMul = cfg.lowPerformanceMode() ? 0.72f : 1.0f;
                float hiNorm = edgeOn ? (cfg.highlightPercent() / 100f) * perfHiMul : 0f;
                float rimWidthMul = cfg.rimWidthPercent() / 100f;
                float tiltShift = (cfg.tiltReactive() && !cfg.lowPerformanceMode() && edgeOn)
                        ? ((float) Math.atan2(sLightY, sLightX) / (float) (2.0 * Math.PI))
                        : (cfg.highlightAngleDeg() / 360f);

                int rawBase = computeGlassBaseColor(cfg, dark, false, 0, false);
                int baseColor = applyToneCalibration(rawBase, cfg);
                float edgeAlpha = edgeOn ? ((dark ? 0.88f : 0.72f) * (0.42f + 0.72f * hiNorm)) : 0f;
                float lineWidthPx = (isCircle ? 2.1f : 2.25f) * rimWidthMul * density;
                float shadowInScale = edgeOn ? ((dark ? 0.18f : 0.12f) * (0.40f + 0.75f * hiNorm)) : 0f;
                float shadowOutScale = edgeOn ? (0.34f * (0.40f + 0.65f * hiNorm)) : 0f;

                bs.setInputShader("uniBDFBitmap", lastCouiWpShader);
                bs.setFloatUniform("u_crop", crop.left, crop.top, crop.width(), crop.height());
                bs.setFloatUniform("u_commonArray", buildCouiCommonArray(w, h, r, weight));
                bs.setFloatUniform("u_shadow", edgeOn ? 1.0f : 0.0f);
                bs.setFloatUniform("u_shadowArray", buildCouiShadowArray(w, h, r, 1.0f, shadowInScale, shadowOutScale, density));
                bs.setFloatUniform("u_edge", edgeOn ? 1.0f : 0.0f);
                bs.setFloatUniform("u_edgeArray", buildCouiEdgeArray(w, h, r, lineWidthPx, edgeAlpha, tiltShift, density));
                bs.setFloatUniform("u_optics", edgeOn ? 1.0f : 0.0f);
                bs.setFloatUniform("u_opticsArray", buildCouiOpticsArray(w, h, dark, 0.50f + 0.65f * hiNorm, density));
                bs.setFloatUniform("u_spotlight", spotX, spotY, spotRadius, cfg.lowPerformanceMode() ? 0f : spotAlpha);
                bs.setFloatUniform("u_baseColor",
                        Color.red(baseColor) / 255f,
                        Color.green(baseColor) / 255f,
                        Color.blue(baseColor) / 255f,
                        Color.alpha(baseColor) / 255f);
                bs.setFloatUniform("u_alpha", clamp(alphaMultiplier, 0f, 1f));

                shaderPaint.setShader(bs);
                int save = canvas.save();
                try {
                    canvas.translate(bounds.left, bounds.top);
                    canvas.drawRect(0f, 0f, w, h, shaderPaint);
                } finally {
                    canvas.restoreToCount(save);
                }
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        private RuntimeShader ensureCouiShader() {
            if (couiShader != null) return couiShader;
            if (couiFailed || Build.VERSION.SDK_INT < 33) return null;
            try {
                couiShader = new RuntimeShader(COUI17_SHADOW_EDGE_AGSL);
                return couiShader;
            } catch (Throwable t) {
                couiFailed = true;
                return null;
            }
        }

        private RuntimeShader ensureShader() {
            if (agslShader != null) return agslShader;
            if (agslFailed || Build.VERSION.SDK_INT < 33) return null;
            try {
                agslShader = new RuntimeShader(LIQUID_GLASS_AGSL);
                return agslShader;
            } catch (Throwable t) {
                agslFailed = true;
                return null;
            }
        }

        public void draw(Canvas canvas, RectF bounds, float radiusPx,
                         PanelSettings.LiquidGlass cfg, boolean dark, boolean active,
                         int accentColor, float alphaMultiplier, boolean allowHighlight,
                         boolean isNotificationCard) {
            drawInternal(canvas, bounds, radiusPx, cfg, dark, active, accentColor,
                    alphaMultiplier, allowHighlight, isNotificationCard, false);
        }

        public void drawRimOnly(Canvas canvas, RectF bounds, float radiusPx,
                                PanelSettings.LiquidGlass cfg, boolean dark, float alphaMultiplier) {
            drawInternal(canvas, bounds, radiusPx, cfg, dark, false, 0,
                    alphaMultiplier, true, false, true);
        }

        private void drawInternal(Canvas canvas, RectF bounds, float radiusPx,
                                  PanelSettings.LiquidGlass cfg, boolean dark, boolean active,
                                  int accentColor, float alphaMultiplier, boolean allowHighlight,
                                  boolean isNotificationCard, boolean rimOnly) {
            if (canvas == null || bounds == null || cfg == null || !cfg.enabled()) return;
            float w = bounds.width();
            float h = bounds.height();
            if (w <= 1f || h <= 1f || alphaMultiplier <= 0.005f) return;

            float r = Math.max(1f, Math.min(radiusPx, Math.min(w, h) * 0.5f));
            int rawBase = rimOnly ? Color.TRANSPARENT
                    : computeGlassBaseColor(cfg, dark, active, accentColor, isNotificationCard);
            int baseColor = rimOnly ? Color.TRANSPARENT : applyToneCalibration(rawBase, cfg);
            boolean edgeOn = cfg.edgeLighting() && allowHighlight;
            float perfHiMul = cfg.lowPerformanceMode() ? 0.72f : 1.0f;
            float hiNorm = edgeOn ? (cfg.highlightPercent() / 100f) * perfHiMul : 0f;
            float rimWidthMul = cfg.rimWidthPercent() / 100f;

            // CRITICAL: RuntimeShader (AGSL) is ONLY supported on hardware-accelerated Canvas!
            // On software Canvas(Bitmap) (e.g., Launcher DragView snapshot on folder long-press),
            // go straight to the clean anti-aliased software drawRoundRect fallback (ZERO crashes!).
            boolean hwCanvas = canvas.isHardwareAccelerated();
            if (hwCanvas && cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS) {
                RuntimeShader cs = ensureCouiShader();
                if (cs != null) {
                    try {
                        float density = Math.max(1f, android.content.res.Resources.getSystem().getDisplayMetrics().density);
                        boolean isCircle = Math.abs(w - h) <= Math.min(w, h) * 0.16f && r >= Math.min(w, h) * 0.45f;
                        boolean isCapsule = !isCircle && r >= Math.min(w, h) * 0.49f && Math.min(w, h) > 66f * density;
                        float weight = isCapsule ? 1.0f : 2.0f;
                        float tiltShift = (cfg.tiltReactive() && !cfg.lowPerformanceMode() && edgeOn)
                                ? ((float) Math.atan2(sLightY, sLightX) / (float) (2.0 * Math.PI))
                                : (cfg.highlightAngleDeg() / 360f);

                        float notifRimMul = isNotificationCard ? 0.86f : 1.0f;
                        float notifShadowMul = isNotificationCard ? 0.56f : 1.0f;
                        float edgeAlpha = edgeOn
                                ? ((dark ? 0.86f : 0.70f) * (0.40f + 0.80f * hiNorm) * notifRimMul * (active && cfg.keepWhiteActive() ? 0.32f : 1.0f))
                                : 0f;
                        float lineWidthPx = (isCircle ? 2.0f : (isCapsule ? 2.15f : (isNotificationCard ? 1.85f : 2.15f))) * rimWidthMul * density;
                        float shadowInScale = edgeOn ? ((dark ? 0.22f : 0.15f) * (0.40f + 0.85f * hiNorm) * notifShadowMul * (active && cfg.keepWhiteActive() ? 0.25f : 1.0f)) : 0f;
                        float shadowOutScale = edgeOn ? (0.42f * (0.40f + 0.70f * hiNorm) * notifShadowMul) : 0f;

                        cs.setFloatUniform("u_commonArray", buildCouiCommonArray(w, h, r, weight));
                        cs.setFloatUniform("u_shadow", (edgeOn && !rimOnly) ? 1.0f : 0.0f);
                        cs.setFloatUniform("u_shadowArray", buildCouiShadowArray(w, h, r, 1.0f, shadowInScale, shadowOutScale, density));
                        cs.setFloatUniform("u_edge", edgeOn ? 1.0f : 0.0f);
                        cs.setFloatUniform("u_edgeArray", buildCouiEdgeArray(w, h, r, lineWidthPx, edgeAlpha, tiltShift, density));
                        boolean opticsOn = edgeOn && !rimOnly && !(active && cfg.keepWhiteActive());
                        cs.setFloatUniform("u_optics", opticsOn ? 1.0f : 0.0f);
                        cs.setFloatUniform("u_opticsArray", buildCouiOpticsArray(w, h, dark, (0.45f + 0.70f * hiNorm) * notifShadowMul, density));
                        cs.setFloatUniform("u_spotlight", spotX, spotY, spotRadius, cfg.lowPerformanceMode() ? 0f : spotAlpha);
                        cs.setFloatUniform("u_baseColor",
                                Color.red(baseColor) / 255f,
                                Color.green(baseColor) / 255f,
                                Color.blue(baseColor) / 255f,
                                Color.alpha(baseColor) / 255f);
                        Bitmap sysWp = null;
                        if (boundHostView != null && boundHostView.isAttachedToWindow()) {
                            sysWp = WallpaperBackdropCache.getLiveScreenBackdrop(boundHostView.getContext(), 45);
                            if (sysWp != null && !sysWp.isRecycled()
                                    && WallpaperBackdropCache.resolveViewScreenOrigin(boundHostView, hostLoc)) {
                                android.util.DisplayMetrics dm = boundHostView.getResources().getDisplayMetrics();
                                float sx = hostLoc[0] + bounds.left;
                                float sy = hostLoc[1] + bounds.top;
                                WallpaperBackdropCache.mapScreenRectToCrop(
                                        sysWp, dm.widthPixels, dm.heightPixels,
                                        sx, sy, sx + w, sy + h, wallpaperCrop);
                            } else {
                                sysWp = null;
                            }
                        }
                        Bitmap shaderWp = sysWp != null ? sysWp : WallpaperBackdropCache.getDummyBitmap();
                        if (lastCouiSysWp != shaderWp) {
                            lastCouiSysWp = shaderWp;
                            lastCouiSysWpShader = new BitmapShader(shaderWp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        }
                        cs.setInputShader("u_wallpaper", lastCouiSysWpShader);
                        cs.setFloatUniform("u_hasWallpaper", sysWp != null ? 1.0f : 0.0f);
                        cs.setFloatUniform("u_crop",
                                sysWp != null ? wallpaperCrop.left : 0f,
                                sysWp != null ? wallpaperCrop.top : 0f,
                                sysWp != null ? wallpaperCrop.width() : 1f,
                                sysWp != null ? wallpaperCrop.height() : 1f);
                        cs.setFloatUniform("u_rimOnly", rimOnly ? 1.0f : 0.0f);
                        cs.setFloatUniform("u_alpha", clamp(alphaMultiplier, 0f, 1f));
                        shaderPaint.setShader(cs);

                        int save = canvas.save();
                        try {
                            canvas.translate(bounds.left, bounds.top);
                            canvas.drawRect(0f, 0f, w, h, shaderPaint);
                        } finally {
                            canvas.restoreToCount(save);
                        }
                        return;
                    } catch (Throwable ignored) {}
                }
            }

            boolean ccBackdropMode = usesControlCentreBackdropOnly(cfg);
            float tintNorm = rimOnly ? 0f : (cfg.tintOpacityPercent() / 100f);
            float refNorm = ccBackdropMode ? 0f : (cfg.refractionPercent() / 100f);
            float dispNorm = (cfg.dispersion() && !cfg.lowPerformanceMode() && !ccBackdropMode
                    && cfg.style() != PanelSettings.LiquidGlass.STYLE_FROSTED) ? 1.0f : 0.0f;
            float lx = resolvedLightX(cfg);
            float ly = resolvedLightY(cfg);

            RuntimeShader shader = hwCanvas ? ensureShader() : null;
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
                    shader.setFloatUniform("uLightDir", lx, ly);
                    shader.setFloatUniform("uBaseColor",
                            Color.red(baseColor) / 255f,
                            Color.green(baseColor) / 255f,
                            Color.blue(baseColor) / 255f,
                            Color.alpha(baseColor) / 255f);
                    shader.setFloatUniform("uAlpha", clamp(alphaMultiplier, 0f, 1f));
                    shader.setFloatUniform("uEdgeLighting", edgeOn ? 1.0f : 0.0f);
                    shaderPaint.setShader(shader);

                    int save = canvas.save();
                    try {
                        canvas.translate(bounds.left, bounds.top);
                        canvas.drawRect(0f, 0f, w, h, shaderPaint);
                    } finally {
                        canvas.restoreToCount(save);
                    }
                    return;
                } catch (Throwable ignored) {}
            }

            if (!rimOnly) {
                int fillA = Math.round(Color.alpha(baseColor) * clamp(alphaMultiplier, 0f, 1f));
                fallbackFillPaint.setColor(Color.argb(fillA, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)));
                canvas.drawRoundRect(bounds, r, r, fallbackFillPaint);
            }
            if (edgeOn) {
                int strokeA = Math.round(135f * hiNorm * clamp(alphaMultiplier, 0f, 1f));
                fallbackStrokePaint.setStrokeWidth(1.5f);
                fallbackStrokePaint.setColor(Color.argb(Math.min(220, strokeA), 255, 255, 255));
                canvas.drawRoundRect(bounds, r, r, fallbackStrokePaint);
            }
        }
    }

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
        private boolean rimOnlyMode = false;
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
            this.rimOnlyMode = false;
            this.opacityScale = clamp(opacityScale, 0f, 1f);
            invalidateSelf();
        }

        public void setCornerRadiusPx(float r) {
            if (Math.abs(this.cornerRadiusPx - r) > 0.5f) {
                this.cornerRadiusPx = Math.max(0f, r);
                invalidateSelf();
            }
        }

        public void configureRimOnly(PanelSettings.LiquidGlass cfg, float radiusPx,
                                     boolean darkSurface, float alphaMul) {
            this.config = cfg != null ? cfg : PanelSettings.DEFAULT_LIQUID_GLASS;
            this.cornerRadiusPx = Math.max(0f, radiusPx);
            this.dark = darkSurface;
            this.active = false;
            this.accentColor = 0;
            this.allowHighlight = true;
            this.isNotifCard = false;
            this.opacityScale = clamp(alphaMul, 0f, 1f);
            this.rimOnlyMode = true;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty() || !config.enabled() || drawableAlpha <= 1) return;
            rectF.set(b);
            float r = cornerRadiusPx > 0f ? cornerRadiusPx : Math.min(rectF.width(), rectF.height()) * 0.34f;
            float totalAlpha = (drawableAlpha / 255f) * opacityScale;
            if (getCallback() instanceof View cbView) painter.setHostView(cbView);
            if (rimOnlyMode) {
                painter.drawRimOnly(canvas, rectF, r, config, dark, totalAlpha);
            } else {
                painter.draw(canvas, rectF, r, config, dark, active, accentColor, totalAlpha, allowHighlight, isNotifCard);
            }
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

    public static final class TiltTracker implements SensorEventListener {
        private final SensorManager manager;
        private final Sensor sensor;
        private final Consumer<Float> listener;
        private boolean registered;
        private float angle = (float) Math.atan2(DEFAULT_LIGHT_Y, DEFAULT_LIGHT_X);
        private long lastPushMs = 0L;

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
                    registered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL);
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
            if (!updateLightFromGravity(event.values[0], event.values[1])) return;
            long now = SystemClock.uptimeMillis();
            if (now - lastPushMs < 55L) return;
            lastPushMs = now;
            angle = (float) Math.atan2(sLightY, sLightX);
            if (listener != null) listener.accept(angle);
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    }

    public static final class GlassBackdropView extends View {
        private PanelSettings.LiquidGlass config = PanelSettings.DEFAULT_LIQUID_GLASS;
        private float cornerRadiusPx = 0f;
        private boolean active = false;
        private boolean openFolderBackdrop = false;
        private final Paint folderBackdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int accentColor = 0;
        private boolean darkSurface = true;
        private float blurFraction = 1f;
        private Drawable hardwareBlur;
        private final GlassShaderPainter painter = new GlassShaderPainter();
        private final RectF bounds = new RectF();
        private final float[] spotOut = new float[4];

        public void onHostTouch(MotionEvent event) {
            if (config == null || !config.enabled() || config.lowPerformanceMode()) return;
            TouchSpotlight.onTouch(this, event);
        }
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
                detachHardwareBlur();
            }
            invalidateOutline();
            syncHardwareBlur(true);
            invalidate();
        }

        public void setLiveBlurFraction(float fraction) {
            float clamped = clamp(fraction, 0f, 1f);
            boolean wasActive = this.blurFraction > 0f;
            boolean nowActive = clamped > 0f;
            boolean crossed = wasActive != nowActive;
            if (!crossed && Math.abs(this.blurFraction - clamped) < 0.02f) return;
            this.blurFraction = clamped;
            if (config == null || !config.enabled()) {
                detachHardwareBlur();
                return;
            }
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            syncHardwareBlur(crossed);
            if (crossed) invalidate();
        }

        public void setOpenFolderBackdrop(boolean isOpenFolder) {
            this.openFolderBackdrop = isOpenFolder;
        }

        public void setTiltAngle(float angleRad) {
            if (config == null || !config.enabled() || !config.edgeLighting() || !config.tiltReactive()) return;
            invalidate();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            registerLiveView(this);
            syncHardwareBlur(true);
        }

        @Override protected void onDetachedFromWindow() {
            unregisterLiveView(this);
            super.onDetachedFromWindow();
            detachHardwareBlur();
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
            if (config == null || !config.enabled() || usesControlCentreBackdropOnly(config)) return;
            Drawable created = createHardwareBlurDrawable(this);
            if (created != null) {
                hardwareBlur = created;
                setBackground(created);
                lastBlurPx = -1;
                lastBlurAlpha = -1;
            }
        }

        private void detachHardwareBlur() {
            if (hardwareBlur != null) {
                updateHardwareBlurDrawable(hardwareBlur, 0, 0f, Color.TRANSPARENT);
                hardwareBlur.setAlpha(0);
                hardwareBlur.setVisible(false, false);
                hardwareBlur = null;
            }
            if (getBackground() != null) setBackground(null);
            lastBlurPx = -1;
            lastBlurAlpha = -1;
        }

        private void zeroBlurOnly() {
            if (hardwareBlur != null && (lastBlurPx != 0 || lastBlurAlpha != 0)) {
                updateHardwareBlurDrawable(hardwareBlur, 0, resolvedRadius(getWidth(), getHeight()), Color.TRANSPARENT);
                hardwareBlur.setAlpha(0);
                hardwareBlur.setVisible(false, false);
                lastBlurPx = 0;
                lastBlurAlpha = 0;
            }
        }

        private void syncHardwareBlur(boolean force) {
            if (!isAttachedToWindow()) return;
            if (config == null || !config.enabled()) {
                detachHardwareBlur();
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            int fullBlurPx = computeBlurRadiusPx(config, density);
            if (fullBlurPx <= 0) {
                detachHardwareBlur();
                return;
            }
            // Pre-allocate hardwareBlur once attached so Frame-0 swipe activation has ZERO reflection lag!
            ensureHardwareBlur();
            if (blurFraction <= 0f) {
                zeroBlurOnly();
                return;
            }
            if (hardwareBlur == null) return;
            float r = resolvedRadius(getWidth(), getHeight());
            if (!force && fullBlurPx == lastBlurPx && Math.abs(r - lastCornerPx) < 0.5f && 255 == lastBlurAlpha) return;
            lastBlurPx = fullBlurPx;
            lastCornerPx = r;
            lastBlurAlpha = 255;
            hardwareBlur.setVisible(true, false);
            updateHardwareBlurDrawable(hardwareBlur, fullBlurPx, r, Color.TRANSPARENT);
            hardwareBlur.setAlpha(255);
        }

        @Override protected void onDraw(Canvas canvas) {
            // ALWAYS keep AGSL Liquid Glass RenderNode pre-warmed (parent scroll hides it when closed)
            // so even a 1px Control Centre swipe displays full Liquid Glass on Frame 0!
            if (config == null || !config.enabled()) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            bounds.set(0f, 0f, w, h);
            float r = resolvedRadius(w, h);
            if (openFolderBackdrop) {
                // Solid-frosted ColorOS 17 folder sheet base so underlying CC tiles never visually clash!
                folderBackdropPaint.setColor(darkSurface ? 0xCC1E222B : 0xD4D4DCE8);
                canvas.drawRoundRect(bounds, r, r, folderBackdropPaint);
            }
            painter.setHostView(this);
            if (!sEditModePaused) {
                TouchSpotlight.resolve(this, w, h, spotOut);
                painter.setSpotlight(spotOut[0], spotOut[1], spotOut[2], spotOut[3]);
            } else {
                painter.setSpotlight(0f, 0f, 0f, 0f);
            }
            painter.draw(canvas, bounds, r, config, darkSurface, active, accentColor, 1.0f, true, false);
        }
    }

    public static final class StandaloneGlassDecorator {
        private static final int SAVED_OUTLINE_TAG = 0x5A7B2001;
        private static final int SAVED_CLIP_TAG = 0x5A7B2002;
        private static final int SAVED_FG_TAG = 0x5A7B2003;
        private static final int GLASS_DRAWABLE_TAG = 0x5A7B2004;
        private static final int ACTIVE_TAG = 0x5A7B2005;
        private static final int SAVED_BG_TAG = 0x5A7B2006;
        private static final int BLUR_BG_TAG = 0x5A7B2007;
        private static final int COMPOSED_BG_TAG = 0x5A7B2008;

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
            apply(target, cfg, tiltAngle, darkSurface, 1.0f);
        }

        public static void apply(View target, PanelSettings.LiquidGlass cfg, float tiltAngle,
                                 boolean darkSurface, float visibleFraction) {
            if (target == null) return;
            boolean active = cfg != null && cfg.enabled() && cfg.bottomButtons();
            boolean wasActive = Boolean.TRUE.equals(target.getTag(ACTIVE_TAG));

            if (!active) {
                if (!wasActive) return;
                Object blurObj = target.getTag(BLUR_BG_TAG);
                if (blurObj instanceof Drawable bd) {
                    updateHardwareBlurDrawable(bd, 0, 0f, Color.TRANSPARENT);
                    bd.setAlpha(0);
                    bd.setVisible(false, false);
                }
                Object savedBg = target.getTag(SAVED_BG_TAG);
                if (savedBg instanceof Drawable sbg) {
                    restoreOriginalDrawableAlpha(sbg);
                    target.setBackground(sbg);
                } else {
                    target.setBackground(null);
                }
                Object savedOutline = target.getTag(SAVED_OUTLINE_TAG);
                target.setOutlineProvider(savedOutline instanceof ViewOutlineProvider p ? p : ViewOutlineProvider.BACKGROUND);
                target.setClipToOutline(Boolean.TRUE.equals(target.getTag(SAVED_CLIP_TAG)));
                Object savedFg = target.getTag(SAVED_FG_TAG);
                target.setForeground(savedFg instanceof Drawable d ? d : null);
                target.setTag(GLASS_DRAWABLE_TAG, null);
                target.setTag(BLUR_BG_TAG, null);
                target.setTag(COMPOSED_BG_TAG, null);
                target.setTag(ACTIVE_TAG, Boolean.FALSE);
                target.invalidateOutline();
                target.invalidate();
                return;
            }

            boolean hasOwnImageSrc = (target instanceof ImageView iv && iv.getDrawable() != null);
            boolean hasChildViews = (target instanceof android.view.ViewGroup vg && vg.getChildCount() > 0);
            boolean iconLivesInBackground = !hasOwnImageSrc && !hasChildViews;

            LiquidGlassDrawable glassDrawable;
            Drawable origBg;
            if (!wasActive) {
                target.setTag(SAVED_OUTLINE_TAG, target.getOutlineProvider());
                target.setTag(SAVED_CLIP_TAG, target.getClipToOutline());
                target.setTag(SAVED_FG_TAG, target.getForeground());
                origBg = target.getBackground();
                target.setTag(SAVED_BG_TAG, origBg);
                target.setOutlineProvider(CIRCULAR_OUTLINE);
                target.setClipToOutline(true);
                glassDrawable = new LiquidGlassDrawable();
                target.setTag(GLASS_DRAWABLE_TAG, glassDrawable);
                target.setTag(ACTIVE_TAG, Boolean.TRUE);
                target.invalidateOutline();
            } else {
                Object sb = target.getTag(SAVED_BG_TAG);
                origBg = sb instanceof Drawable d ? d : null;
                Object existing = target.getTag(GLASS_DRAWABLE_TAG);
                if (existing instanceof LiquidGlassDrawable d) glassDrawable = d;
                else {
                    glassDrawable = new LiquidGlassDrawable();
                    target.setTag(GLASS_DRAWABLE_TAG, glassDrawable);
                }
            }

            float r = Math.min(target.getWidth(), target.getHeight()) * 0.5f;
            float frac = clamp(visibleFraction, 0f, 1f);
            boolean shown = frac > 0f && target.isAttachedToWindow();
            int fullBlurPx = computeBlurRadiusPx(cfg, target.getResources().getDisplayMetrics().density);

            Object blurObj = target.getTag(BLUR_BG_TAG);
            Drawable blurBg = blurObj instanceof Drawable bd ? bd : null;
            if (shown && fullBlurPx > 0 && target.isAttachedToWindow()) {
                if (blurBg == null) {
                    blurBg = createHardwareBlurDrawable(target);
                    if (blurBg != null) target.setTag(BLUR_BG_TAG, blurBg);
                }
                if (blurBg != null) {
                    blurBg.setVisible(true, false);
                    updateHardwareBlurDrawable(blurBg, fullBlurPx, r > 0 ? r : 999f, Color.TRANSPARENT);
                    blurBg.setAlpha(255);
                }
            } else if (blurBg != null) {
                updateHardwareBlurDrawable(blurBg, 0, 0f, Color.TRANSPARENT);
                blurBg.setAlpha(0);
                blurBg.setVisible(false, false);
                if (fullBlurPx <= 0) {
                    blurBg = null;
                    target.setTag(BLUR_BG_TAG, null);
                }
            }

            glassDrawable.configure(cfg, r > 0 ? r : 999f, darkSurface, false, 0, true, false, 0.94f);

            Drawable composed = buildButtonBackground(blurBg, glassDrawable, origBg, iconLivesInBackground);
            if (target.getBackground() != composed) {
                target.setBackground(composed);
                target.setTag(COMPOSED_BG_TAG, composed);
            }
            Object savedFg = target.getTag(SAVED_FG_TAG);
            if (target.getForeground() == glassDrawable) {
                target.setForeground(savedFg instanceof Drawable d ? d : null);
            }
            target.invalidate();
        }

        private static Drawable buildButtonBackground(Drawable blurBg, Drawable glassDrawable,
                                                      Drawable origBg, boolean iconLivesInBackground) {
            java.util.ArrayList<Drawable> layers = new java.util.ArrayList<>(3);
            if (blurBg != null) layers.add(blurBg);
            layers.add(glassDrawable);
            if (iconLivesInBackground && origBg != null) {
                if (origBg instanceof LayerDrawable ld && ld.getNumberOfLayers() >= 2) {
                    Drawable bgLayer = ld.getDrawable(0);
                    if (bgLayer != null) bgLayer.mutate().setAlpha(0);
                    for (int i = 1; i < ld.getNumberOfLayers(); i++) {
                        Drawable iconLayer = ld.getDrawable(i);
                        if (iconLayer != null) iconLayer.mutate().setAlpha(255);
                    }
                } else {
                    origBg.mutate().setAlpha(255);
                }
                layers.add(origBg);
            } else if (!iconLivesInBackground && origBg != null) {
                origBg.mutate().setAlpha(0);
            }
            if (layers.size() == 1) return layers.get(0);
            return new LayerDrawable(layers.toArray(new Drawable[0]));
        }

        private static void restoreOriginalDrawableAlpha(Drawable d) {
            if (d == null) return;
            if (d instanceof LayerDrawable ld) {
                for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                    Drawable child = ld.getDrawable(i);
                    if (child != null) child.mutate().setAlpha(255);
                }
            }
            d.mutate().setAlpha(255);
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
