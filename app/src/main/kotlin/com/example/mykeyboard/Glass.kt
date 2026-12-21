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

// Пузырь над нажатой клавишей, как на айфоне: широкая «голова» и «ножка» по ширине клавиши
internal class BalloonDrawable(
    fill: Int,
    private val keyLeft: Float,
    private val keyRight: Float,
    private val headH: Float,
    private val neck: Float,
    private val r: Float
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = fill
    }

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val head = Path().apply { addRoundRect(RectF(0f, 0f, w, headH), r, r, Path.Direction.CW) }
        val foot = Path().apply {
            addRoundRect(RectF(keyLeft, headH - neck, keyRight, h), r * 0.6f, r * 0.6f, Path.Direction.CW)
        }
        head.op(foot, Path.Op.UNION)
        c.drawPath(head, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// Направление света для стекла (меняется по наклону телефона)
internal object GlassLight {
    @Volatile
    var angle: Float = -2.356f // -135°: свет сверху слева
}

internal object GlassShaderHolder {
    // Один общий шейдер на все клавиши: компилируется один раз
    val shader: RuntimeShader? by lazy {
        try {
            if (Build.VERSION.SDK_INT >= 33) RuntimeShader(GLASS_AGSL) else null
        } catch (_: Throwable) {
            null
        }
    }
}

// Клавиша «жидкое стекло»: рисуется шейдером, нажатие плавно «надувает» стекло
internal class LiquidGlassDrawable(
    private val tint: Int,
    private val radiusPx: Float,
    private val bezelPx: Float,
    private val thickPx: Float,
    private val dark: Boolean,
    private val fixedPress: Float = -1f,
    private val specMul: Float = 1f
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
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
        val sh = GlassShaderHolder.shader ?: return
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val m = minOf(w, h)
        val r = minOf(radiusPx, m / 2f)
        try {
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
            sh.setFloatUniform("uSpec", (if (dark) 1f else 0.8f) * specMul)
            sh.setFloatUniform("uDisp", 0.06f)
            sh.setFloatUniform("uEnv", 1f)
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

internal const val GLASS_AGSL = """// Liquid Glass (AGSL, Android 13+).
// 1. The key rim is a convex "pillow": h(x) = (1 - (1 - x)^4)^(1/4).
// 2. The normal comes from the distance-field gradient and the profile slope.
// 3. A vertical ray refracts there by Snell's law (n = 1.5) and shifts inward.
// 4. R, G and B refract slightly differently (dispersion).
// 5. Specular rim light from direction uLight, Fresnel at the very edge, and a
//    weak internal reflection on the opposite side.
// The app behind the keyboard is not readable by an IME, so the lens refracts a
// soft studio-light environment; the real backdrop blur is done by the window.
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
uniform float uDisp;
uniform float uEnv;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
}

float shapeDist(float2 p) {
    return sdRoundRect(p, 0.5 * uSize, uRadius);
}

float profileH(float x) {
    float t = 1.0 - x;
    float t2 = t * t;
    return pow(max(1.0 - t2 * t2, 0.0001), 0.25);
}

float profileD(float x) {
    float t = 1.0 - x;
    float t2 = t * t;
    float base = max(1.0 - t2 * t2, 0.0001);
    return pow(base, -0.75) * t2 * t;
}

float3 envLight(float2 q) {
    float2 u = q / uSize.y;
    float top = smoothstep(-0.65, 0.65, -u.y);
    float bandArg = (u.y + 0.18) * 3.2;
    float band = exp(-bandArg * bandArg);
    float side = 0.5 + 0.5 * sin(u.x * 2.6 + 0.8);
    float lum = 0.30 + 0.55 * top + 0.35 * band + 0.10 * side;
    float3 c = float3(lum, lum, lum);
    c += float3(0.05, 0.02, -0.04) * (side - 0.5);
    return c;
}

float4 overLayer(float4 top, float4 bottom) {
    return top + bottom * (1.0 - top.a);
}

half4 main(float2 fc) {
    float2 p = fc - uCenter;
    float d = shapeDist(p);
    float cover = clamp(0.5 - d, 0.0, 1.0);
    if (cover <= 0.0) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    float depth = max(-d, 0.0);
    float2 g = float2(
        shapeDist(p + float2(1.0, 0.0)) - shapeDist(p - float2(1.0, 0.0)),
        shapeDist(p + float2(0.0, 1.0)) - shapeDist(p - float2(0.0, 1.0)));
    float gLen = length(g);
    float2 n = float2(0.0, -1.0);
    if (gLen > 0.0001) {
        n = g / gLen;
    }

    float bezel = max(uBezel * (1.0 + 0.35 * uPress), 1.0);
    float thick = uThick * (1.0 + 0.55 * uPress);
    float x = clamp(depth / bezel, 0.0, 1.0);
    float xs = max(x, 0.02);

    // surface and refraction (Snell's law)
    float slope = min(profileD(xs), 7.0) * (thick / bezel);
    float sinT1 = slope / sqrt(1.0 + slope * slope);
    float sinT2 = sinT1 / 1.5;
    float cosT2 = sqrt(max(1.0 - sinT2 * sinT2, 0.0));
    float tanT2 = sinT2 / max(cosT2, 0.0001);
    float tanDiff = (slope - tanT2) / (1.0 + slope * tanT2);
    float shift = clamp(profileH(x) * thick * tanDiff, 0.0, bezel * 1.3);

    float3 base = envLight(p);
    float3 refr = float3(0.0, 0.0, 0.0);
    refr.r = envLight(p - n * shift * (1.0 - uDisp)).r;
    refr.g = envLight(p - n * shift).g;
    refr.b = envLight(p - n * shift * (1.0 + uDisp)).b;
    float3 delta = (refr - base) * uEnv;

    // glass body: light frost, denser toward the rim
    float a1 = clamp(uTint.a * (1.0 + 0.9 * (1.0 - x) * (1.0 - x)) * (1.0 + 0.35 * uPress), 0.0, 1.0);
    float4 outc = float4(uTint.rgb * a1, a1);

    // light and shadow from refraction
    float lum = dot(delta, float3(0.299, 0.587, 0.114));
    float3 addC = max(delta, float3(0.0, 0.0, 0.0)) * 0.5;
    float aLight = max(addC.r, max(addC.g, addC.b));
    float aDark = clamp(max(-lum, 0.0) * 0.55, 0.0, 0.5);
    outc = overLayer(float4(0.0, 0.0, 0.0, aDark), outc);
    outc = overLayer(float4(addC, aLight), outc);

    // rim highlights from direction uLight
    float2 L = float2(cos(uLight), sin(uLight));
    float facing = dot(n, L);
    float rimLine = clamp(1.0 - depth / (1.6 + 0.5 * uPress), 0.0, 1.0);
    float rimGlow = exp(-depth / (0.40 * bezel));
    float fres = pow(1.0 - 1.0 / sqrt(1.0 + slope * slope), 2.0);
    float prim = pow(max(facing, 0.0), 1.6);
    float opp = pow(max(-facing, 0.0), 2.5) * 0.35;
    float spec = uSpec * (1.0 + 0.6 * uPress)
        * ((0.85 * rimLine + 0.45 * rimGlow) * (prim + opp) * (0.55 + 0.45 * fres));
    spec = clamp(spec, 0.0, 1.0);

    // inner shade on the side away from the light
    float ring = smoothstep(0.0, 0.5, x) * (1.0 - smoothstep(0.5, 1.0, x));
    float shade = clamp(ring * max(-facing, 0.0) * (0.20 + 0.12 * uDark), 0.0, 0.45);
    outc = overLayer(float4(0.0, 0.0, 0.0, shade), outc);
    outc = overLayer(float4(spec, spec, spec, spec), outc);

    outc = outc * cover;
    return half4(outc);
}
"""
