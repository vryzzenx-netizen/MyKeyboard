package com.example.mykeyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.Intent
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ======================================================================
//  Стиль «Алмаз»: огранка, преломление с дисперсией и блики, для всей клавиатуры.
//
//  Как это устроено:
//   - Фон клавиатуры это кристалл из плоских граней (диаграмма Вороного).
//     Яркость этого кристалла считает одна функция backdrop().
//   - Каждая клавиша смотрит на этот кристалл «сквозь» свою огранку: на гранях
//     кромки луч преломляется по закону Снеллиуса (refract, n алмаза = 2.42),
//     для красного, зелёного и синего канала n чуть разный (дисперсия),
//     поэтому края граней получают тонкую цветную кайму.
//   - Грани освещены с направления uLight (следует за наклоном телефона), на гранях,
//     которые смотрят на свет, вспыхивают блики по Блинну-Фонгу.
// ======================================================================
internal const val DIAMOND_COMMON = """// Shared helpers (ASCII only: SkSL can reject other characters)
float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
}

float2 hash22(float2 p) {
    float3 q = fract(float3(p.x, p.y, p.x) * float3(0.1031, 0.1030, 0.0973));
    q += dot(q, float3(q.y, q.z, q.x) + float3(33.33, 33.33, 33.33));
    return fract(float2(q.x + q.y, q.x + q.z) * float2(q.z, q.y));
}

// "rainbow" lookup used to fake the fire of a cut stone
float3 spectrum(float t) {
    float3 ph = float3(t, t, t) + float3(0.0, 0.33, 0.67);
    return float3(0.5, 0.5, 0.5) + 0.5 * cos(6.2831853 * ph);
}

float4 overLayer(float4 top, float4 bottom) {
    return top + bottom * (1.0 - top.a);
}

// nearest two feature points of a jittered grid: xy = cell id, z = F1, w = F2
float4 voronoi(float2 x) {
    float2 n = floor(x);
    float2 f = fract(x);
    float md = 8.0;
    float md2 = 8.0;
    float2 mid = float2(0.0, 0.0);
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            float2 gOff = float2(float(i), float(j));
            float2 o = hash22(n + gOff);
            float2 r = gOff + o - f;
            float dd = dot(r, r);
            if (dd < md) {
                md2 = md;
                md = dd;
                mid = n + gOff;
            } else if (dd < md2) {
                md2 = dd;
            }
        }
    }
    return float4(mid.x, mid.y, sqrt(md), sqrt(md2));
}

// The crystal panel behind the keys, as a brightness field. The panel draws it
// directly, the keys look at it through their cut facets (that is the refraction).
float3 backdrop(float2 pos, float cell, float la) {
    float4 vv = voronoi(pos / cell);
    float2 h = hash22(vv.xy);
    float ang = h.x * 6.2831853;
    float tilt = 0.10 + 0.50 * h.y;
    float3 n = normalize(float3(cos(ang) * tilt, sin(ang) * tilt, 1.0));
    float3 l3 = normalize(float3(cos(la) * 0.8, sin(la) * 0.8, 0.6));
    float diff = clamp(dot(n, l3), 0.0, 1.0);
    float seam = 1.0 - smoothstep(0.0, 0.04, vv.w - vv.z);
    float v = 0.5 + (diff - 0.55) * 0.9 + seam * 0.35;
    return float3(v, v, v);
}
"""

internal const val DIAMOND_KEY_AGSL = DIAMOND_COMMON + """
uniform float2 uCenter;
uniform float2 uSize;
uniform float uRadius;
uniform float uBezel;
uniform float uThick;
uniform float uLight;
uniform float uPress;
uniform float uDark;
uniform float4 uTint;
uniform float uSpec;
uniform float2 uOrigin;
uniform float uCell;

half4 main(float2 fc) {
    float2 p = fc - uCenter;
    float2 hs = 0.5 * uSize;
    float d = sdRoundRect(p, hs, uRadius);
    float cover = clamp(0.5 - d, 0.0, 1.0);
    if (cover <= 0.0) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    float depth = max(-d, 0.0);
    float2 g = float2(
        sdRoundRect(p + float2(1.0, 0.0), hs, uRadius) - sdRoundRect(p - float2(1.0, 0.0), hs, uRadius),
        sdRoundRect(p + float2(0.0, 1.0), hs, uRadius) - sdRoundRect(p - float2(0.0, 1.0), hs, uRadius));
    float gLen = length(g);
    float2 n2 = float2(0.0, -1.0);
    if (gLen > 0.0001) {
        n2 = g / gLen;
    }

    // narrow cut bevel: crown (outer half) and table (inner half), flat table in the middle
    float m = min(uSize.x, uSize.y);
    float bezel = max(min(uBezel, 0.20 * m) * (1.0 + 0.25 * uPress), 1.0);
    float xr = depth / bezel;
    float k = clamp(uThick / 45.0, 0.2, 2.0);
    float crown = 1.0 - step(0.5, xr);
    float onBevel = 1.0 - step(1.0, xr);

    // 8 flat faces around the key (cut corners)
    float secF = atan(n2.y, n2.x) / 0.7853982 + 0.5;
    float sector = floor(secF);
    float qa = sector * 0.7853982;
    float2 qn = float2(cos(qa), sin(qa));
    float edgeA = min(fract(secF), 1.0 - fract(secF));
    float lineA = 1.0 - smoothstep(0.0, 0.035, edgeA);
    float lineR = max(1.0 - smoothstep(0.0, 0.035, abs(xr - 0.5)), 1.0 - smoothstep(0.0, 0.035, abs(xr - 1.0)));
    float seams = max(lineA * onBevel, lineR * (1.0 - step(1.05, xr)));

    float tilt = mix(0.10 + 0.08 * k, 0.34 + 0.22 * k, crown) * onBevel;
    float3 N = normalize(float3(qn * sin(tilt), cos(tilt)));

    // Snell refraction on the facet, one index per colour channel (diamond n = 2.42)
    float3 inc = float3(0.0, 0.0, -1.0);
    float3 tr = refract(inc, N, 1.0 / 2.33);
    float3 tg = refract(inc, N, 1.0 / 2.42);
    float3 tb = refract(inc, N, 1.0 / 2.51);
    float depthPx = uThick * 0.9;
    float2 offR = tr.xy / max(-tr.z, 0.2) * depthPx;
    float2 offG = tg.xy / max(-tg.z, 0.2) * depthPx;
    float2 offB = tb.xy / max(-tb.z, 0.2) * depthPx;
    // the table is a very weak lens
    float2 mag = -p * 0.07 * (1.0 - onBevel);

    // what the key shows: the crystal panel behind it, bent by the facets
    float2 pos = fc + uOrigin;
    float3 base = backdrop(pos, uCell, uLight);
    float3 seen = base;
    if (onBevel > 0.5) {
        seen = float3(
            backdrop(pos + offR, uCell, uLight).r,
            backdrop(pos + offG, uCell, uLight).g,
            backdrop(pos + offB, uCell, uLight).b);
    } else {
        seen = backdrop(pos + mag, uCell, uLight);
    }
    float3 delta = seen - base;

    float a1 = clamp(uTint.a * (1.0 + 0.5 * onBevel) * (1.0 + 0.3 * uPress), 0.0, 1.0);
    float4 outc = float4(uTint.rgb * a1, a1);

    // light on the facet: bright faces toward the light, dark faces away
    float3 l3 = normalize(float3(cos(uLight) * 0.8, sin(uLight) * 0.8, 0.6));
    float facetShade = (clamp(dot(N, l3), 0.0, 1.0) - 0.62) * onBevel;
    float lumD = dot(delta, float3(0.299, 0.587, 0.114));
    float aDark = clamp(max(-lumD, 0.0) * 0.30 + max(-facetShade, 0.0) * 0.28, 0.0, 0.40);
    outc = overLayer(float4(0.0, 0.0, 0.0, aDark), outc);

    float3 addC = max(delta, float3(0.0, 0.0, 0.0)) * 0.26 + float3(1.0, 1.0, 1.0) * (max(facetShade, 0.0) * 0.30);
    // soft sheen on the flat table
    float sheen = clamp(1.0 - length(p - float2(-0.25 * uSize.x, -0.30 * uSize.y)) / (0.65 * uSize.y), 0.0, 1.0);
    addC += float3(1.0, 1.0, 1.0) * (sheen * sheen * 0.05 * (1.0 - onBevel));
    addC = clamp(addC, float3(0.0, 0.0, 0.0), float3(1.0, 1.0, 1.0));
    float aL = max(addC.r, max(addC.g, addC.b));
    outc = overLayer(float4(addC, aL), outc);

    float2 l2 = float2(cos(uLight), sin(uLight));
    float facing = dot(qn, l2);
    float lineI = seams * (0.10 + 0.30 * max(facing, 0.0)) * uSpec;
    outc = overLayer(float4(lineI, lineI, lineI, lineI), outc);

    float rim = (1.0 - clamp(depth / 1.4, 0.0, 1.0)) * (0.30 + 0.70 * max(facing, 0.0)) * uSpec * (0.7 + 0.3 * uDark);
    outc = overLayer(float4(rim, rim, rim, rim), outc);

    float3 hv = normalize(l3 + float3(0.0, 0.0, 1.0));
    float glint = pow(max(dot(N, hv), 0.0), 80.0) * onBevel * uSpec * (1.0 + 0.8 * uPress);
    glint = clamp(glint, 0.0, 1.0);
    float3 fire = spectrum(0.17 * sector + 0.55 * facing + uLight * 0.25);
    float3 gc = mix(float3(1.0, 1.0, 1.0), fire, 0.25);
    outc = overLayer(float4(gc * glint, glint), outc);

    outc = outc * cover;
    return half4(outc);
}
"""

internal const val DIAMOND_PANEL_AGSL = DIAMOND_COMMON + """
uniform float2 uCenter;
uniform float2 uSize;
uniform float uRadius;
uniform float uBezel;
uniform float uLight;
uniform float uDark;
uniform float4 uTint;
uniform float uCell;
uniform float uSpec;

half4 main(float2 fc) {
    float2 p = fc - uCenter;
    // rounded top corners, square bottom: the rectangle is extended below the bounds
    float2 q = p - float2(0.0, 0.5 * uRadius);
    float2 hs = float2(0.5 * uSize.x, 0.5 * uSize.y + 0.5 * uRadius);
    float d = sdRoundRect(q, hs, uRadius);
    float cover = clamp(0.5 - d, 0.0, 1.0);
    if (cover <= 0.0) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }
    float depth = max(-d, 0.0);

    // crystal facets: the same field the keys look through
    float v = backdrop(fc, uCell, uLight).r;
    float aLight = max(v - 0.5, 0.0) * 0.22 * (0.7 + 0.3 * uSpec) * (1.0 + 0.3 * uDark);
    float aDark = max(0.5 - v, 0.0) * 0.24;

    // rare glints on facets that face the light, they move with the tilt of the phone
    float4 vv = voronoi(fc / uCell);
    float2 h = hash22(vv.xy);
    float ang = h.x * 6.2831853;
    float tilt = 0.10 + 0.50 * h.y;
    float3 N = normalize(float3(cos(ang) * tilt, sin(ang) * tilt, 1.0));
    float3 L3 = normalize(float3(cos(uLight) * 0.8, sin(uLight) * 0.8, 0.6));
    float3 H = normalize(L3 + float3(0.0, 0.0, 1.0));
    float spk = pow(max(dot(N, H), 0.0), 140.0);
    float rare = smoothstep(0.45, 1.0, hash22(vv.xy + float2(7.7, 3.1)).x);
    float glint = clamp(spk * rare * uSpec, 0.0, 1.0);
    float3 fire = spectrum(h.x * 2.0 + dot(N.xy, float2(cos(uLight), sin(uLight))) * 1.6);
    float3 gc = mix(float3(1.0, 1.0, 1.0), fire, 0.30);

    // bevel along the outer edge: 12 flat segments, almost white rim light
    float2 g = float2(
        sdRoundRect(q + float2(1.0, 0.0), hs, uRadius) - sdRoundRect(q - float2(1.0, 0.0), hs, uRadius),
        sdRoundRect(q + float2(0.0, 1.0), hs, uRadius) - sdRoundRect(q - float2(0.0, 1.0), hs, uRadius));
    float gLen = length(g);
    float2 n2 = float2(0.0, -1.0);
    if (gLen > 0.0001) {
        n2 = g / gLen;
    }
    float secF = atan(n2.y, n2.x) / 0.5235988 + 0.5;
    float sector = floor(secF);
    float qa = sector * 0.5235988;
    float facing = dot(float2(cos(qa), sin(qa)), float2(cos(uLight), sin(uLight)));
    float bz = max(uBezel, 1.0);
    float rimBand = 1.0 - smoothstep(0.0, bz, depth);
    float rimLine = 1.0 - smoothstep(0.0, 1.4, depth);
    float3 rimFire = spectrum(sector * 0.11 + uLight * 0.2);
    float rimI = (rimBand * 0.07 + rimLine * 0.22) * (0.25 + 0.75 * max(facing, 0.0)) * uSpec;

    float a1 = uTint.a;
    float4 outc = float4(uTint.rgb * a1, a1);
    outc = overLayer(float4(0.0, 0.0, 0.0, aDark), outc);
    outc = overLayer(float4(aLight, aLight, aLight, aLight), outc);
    float3 rc = mix(float3(1.0, 1.0, 1.0), rimFire, 0.12) * rimI;
    outc = overLayer(float4(rc, rimI), outc);
    outc = overLayer(float4(gc * glint, glint), outc);
    outc = outc * cover;
    return half4(outc);
}
"""

internal object DiamondShaders {
    val key: RuntimeShader? by lazy { make(DIAMOND_KEY_AGSL) }
    val panel: RuntimeShader? by lazy { make(DIAMOND_PANEL_AGSL) }

    private fun make(src: String): RuntimeShader? = try {
        if (Build.VERSION.SDK_INT >= 33) RuntimeShader(src) else null
    } catch (_: Throwable) {
        null
    }
}

// Алмазная клавиша. Чтобы преломлять тот же кристалл, что нарисован на панели,
// ей нужно знать, где она стоит относительно панели (anchor и panelRoot).
internal class DiamondKeyDrawable(
    private val tint: Int,
    private val radiusPx: Float,
    private val bezelPx: Float,
    private val thickPx: Float,
    private val dark: Boolean,
    private val fixedPress: Float = -1f,
    private val specMul: Float = 1f,
    private val cellPx: Float = 200f
) : Drawable() {
    var anchor: View? = null
    var panelRoot: View? = null
    var fixedOx = 0f
    var fixedOy = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val locA = IntArray(2)
    private val locR = IntArray(2)
    private var press = 0f
    private var targetPress = 0f
    private var anim: ValueAnimator? = null

    override fun isStateful(): Boolean = fixedPress < 0f

    override fun onStateChange(state: IntArray): Boolean {
        if (fixedPress >= 0f) return false
        val target = if (state.contains(android.R.attr.state_pressed)) 1f else 0f
        if (target == targetPress) return false
        targetPress = target
        anim?.cancel()
        val a = ValueAnimator.ofFloat(press, target)
        a.duration = if (target > press) 70L else 280L
        a.interpolator = android.view.animation.DecelerateInterpolator()
        a.addUpdateListener {
            press = it.animatedValue as Float
            invalidateSelf()
        }
        anim = a
        a.start()
        return true
    }

    override fun draw(c: Canvas) {
        val sh = DiamondShaders.key ?: return
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val m = minOf(w, h)
        val r = minOf(radiusPx, m / 2f)
        try {
            var ox = fixedOx
            var oy = fixedOy
            val a = anchor
            val root = panelRoot
            if (a != null && root != null) {
                a.getLocationInWindow(locA)
                root.getLocationInWindow(locR)
                ox = (locA[0] - locR[0]).toFloat()
                oy = (locA[1] - locR[1]).toFloat()
            }
            sh.setFloatUniform("uCenter", b.exactCenterX(), b.exactCenterY())
            sh.setFloatUniform("uSize", w, h)
            sh.setFloatUniform("uRadius", r)
            sh.setFloatUniform("uBezel", minOf(bezelPx, 0.34f * m))
            sh.setFloatUniform("uThick", thickPx)
            sh.setFloatUniform("uLight", GlassLight.angle)
            sh.setFloatUniform("uPress", if (fixedPress >= 0f) fixedPress else press)
            sh.setFloatUniform("uDark", if (dark) 1f else 0f)
            sh.setFloatUniform(
                "uTint",
                Color.red(tint) / 255f, Color.green(tint) / 255f,
                Color.blue(tint) / 255f, Color.alpha(tint) / 255f
            )
            sh.setFloatUniform("uSpec", (if (dark) 1f else 0.85f) * specMul)
            sh.setFloatUniform("uOrigin", ox, oy)
            sh.setFloatUniform("uCell", cellPx)
            paint.shader = sh
            rect.set(b)
            c.drawRoundRect(rect, r, r, paint)
        } catch (_: Throwable) {
            paint.shader = null
            paint.color = tint
            rect.set(b)
            c.drawRoundRect(rect, r, r, paint)
        }
    }

    override fun setAlpha(alpha: Int) { }
    override fun setColorFilter(colorFilter: ColorFilter?) { }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// Фон всей клавиатуры: кристалл с гранями, бликами и светлой кромкой
internal class DiamondPanelDrawable(
    private val tint: Int,
    private val radiusPx: Float,
    private val cellPx: Float,
    private val bezelPx: Float,
    private val dark: Boolean,
    private val specMul: Float
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun draw(c: Canvas) {
        val sh = DiamondShaders.panel ?: return
        val b = bounds
        if (b.isEmpty) return
        rect.set(b)
        try {
            sh.setFloatUniform("uCenter", b.exactCenterX(), b.exactCenterY())
            sh.setFloatUniform("uSize", b.width().toFloat(), b.height().toFloat())
            sh.setFloatUniform("uRadius", radiusPx)
            sh.setFloatUniform("uBezel", bezelPx)
            sh.setFloatUniform("uLight", GlassLight.angle)
            sh.setFloatUniform("uDark", if (dark) 1f else 0f)
            sh.setFloatUniform(
                "uTint",
                Color.red(tint) / 255f, Color.green(tint) / 255f,
                Color.blue(tint) / 255f, Color.alpha(tint) / 255f
            )
            sh.setFloatUniform("uCell", cellPx)
            sh.setFloatUniform("uSpec", (if (dark) 1f else 0.85f) * specMul)
            paint.shader = sh
            c.drawRect(rect, paint)
        } catch (_: Throwable) {
            paint.shader = null
            paint.color = tint
            c.drawRect(rect, paint)
        }
    }

    override fun setAlpha(alpha: Int) { }
    override fun setColorFilter(colorFilter: ColorFilter?) { }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
