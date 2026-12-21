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
//  Эффекты печатания: частицы, которые вылетают при нажатии клавиш
// ======================================================================
internal object Fx {
    const val SPARKS = 1     // искры
    const val CONFETTI = 2   // конфетти
    const val BUBBLES = 4    // пузыри
    const val RIPPLE = 8     // волна
    const val STARS = 16     // звёзды
    const val HEARTS = 32    // сердечки
    const val EMBERS = 64    // огонь
    const val GLOW = 128     // неоновое свечение
    const val GHOST = 256    // улетающая буква
    const val BEADS = 512    // шарики (сыплются вниз)
    const val SNOW = 1024    // снег
    const val GLITTER = 2048 // блёстки
    const val COINS = 4096   // монетки
}

internal class ParticleView(context: Context) : View(context) {
    private class P {
        var alive = false
        var kind = 0
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var gy = 0f
        var age = 0f
        var life = 1f
        var size = 1f
        var rot = 0f
        var vrot = 0f
        var color = 0
        var text: String? = null
        var wob = 0f
        var wobSpeed = 0f
        var seed = 0f
    }

    // экранные координаты левого верхнего угла (нужны, когда вид стоит во всплывающем окне)
    var originX = 0f
    var originY = 0f
    var sizeScale = 1f

    private val d = resources.displayMetrics.density
    private val ps = Array(300) { P() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rnd = java.util.Random()
    private val hsv = FloatArray(3)
    private var last = 0L

    private val cGold = intArrayOf(0xFFFFD60A.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF9F0A.toInt())
    private val cPastel = intArrayOf(0xFF9AD7FF.toInt(), 0xFFFFFFFF.toInt(), 0xFFB28DFF.toInt())
    private val cStars = intArrayOf(0xFFFFD60A.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF7AD9.toInt())
    private val cHearts = intArrayOf(0xFFFF375F.toInt(), 0xFFFF6482.toInt(), 0xFFFF2D55.toInt())
    private val cFire = intArrayOf(0xFFFF9F0A.toInt(), 0xFFFF453A.toInt(), 0xFFFFD60A.toInt())
    private val cGlow = intArrayOf(0xFF0A84FF.toInt(), 0xFFBF5AF2.toInt(), 0xFF64D2FF.toInt())
    private val cRing = intArrayOf(0xFFFFFFFF.toInt(), 0xFF64D2FF.toInt())
    private val cSnow = intArrayOf(0xFFFFFFFF.toInt(), 0xFFDCEBFF.toInt(), 0xFFBFE0FF.toInt())
    private val cGlitter = intArrayOf(
        0xFFFFD60A.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF7AD9.toInt(), 0xFF64D2FF.toInt()
    )

    private fun rainbow(): Int {
        hsv[0] = rnd.nextFloat() * 360f
        hsv[1] = 0.8f
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }

    // mode: 0 авто (цвета эффекта), 1 белый, 2 радуга, 3 синий
    private fun pick(mode: Int, accent: Int, auto: IntArray): Int = when (mode) {
        1 -> Color.WHITE
        2 -> rainbow()
        3 -> accent
        else -> auto[rnd.nextInt(auto.size)]
    }

    private fun obtain(): P? {
        for (p in ps) {
            if (!p.alive) {
                p.alive = true
                return p
            }
        }
        return null
    }

    private fun setup(
        p: P, kind: Int, x: Float, y: Float, vx: Float, vy: Float, gy: Float,
        life: Float, size: Float, color: Int
    ) {
        p.kind = kind
        p.x = x
        p.y = y
        p.vx = vx
        p.vy = vy
        p.gy = gy
        p.age = 0f
        p.life = life
        p.size = size * sizeScale
        p.color = color
        p.rot = 0f
        p.vrot = 0f
        p.text = null
        p.wob = 0f
        p.wobSpeed = 0f
        p.seed = rnd.nextFloat() * 6.28f
    }

    fun spawn(mask: Int, power: Int, colorMode: Int, accent: Int, x: Float, y: Float, label: String?) {
        val k = when (power) { 0 -> 0.65f; 2 -> 1.7f; else -> 1f }
        val tau = 6.2831853f

        if ((mask and Fx.GLOW) != 0) {
            val p = obtain()
            if (p != null) {
                setup(p, 7, x, y, 0f, 0f, 0f, 0.45f, (46f + 18f * power) * d, pick(colorMode, accent, cGlow))
            }
        }
        if ((mask and Fx.RIPPLE) != 0) {
            val p1 = obtain()
            if (p1 != null) {
                setup(p1, 3, x, y, 0f, 0f, 0f, 0.55f, (52f + 26f * power) * d, pick(colorMode, accent, cRing))
            }
            val p2 = obtain()
            if (p2 != null) {
                setup(p2, 3, x, y, 0f, 0f, 0f, 0.8f, (80f + 34f * power) * d, pick(colorMode, accent, cRing))
            }
        }
        if ((mask and Fx.SPARKS) != 0) {
            repeat((10 * k).toInt()) {
                val p = obtain() ?: return
                val a = rnd.nextFloat() * tau
                val sp = (150f + rnd.nextFloat() * 260f) * d
                setup(
                    p, 0, x, y, cos(a) * sp, sin(a) * sp, 620f * d,
                    0.42f + rnd.nextFloat() * 0.4f, (1.6f + rnd.nextFloat() * 1.8f) * d,
                    pick(colorMode, accent, cGold)
                )
            }
        }
        if ((mask and Fx.CONFETTI) != 0) {
            repeat((11 * k).toInt()) {
                val p = obtain() ?: return
                val a = -1.5708f + (rnd.nextFloat() - 0.5f) * 2f
                val sp = (260f + rnd.nextFloat() * 380f) * d
                val col = if (colorMode == 0) rainbow() else pick(colorMode, accent, cRing)
                setup(
                    p, 1, x, y, cos(a) * sp, sin(a) * sp, 1100f * d,
                    0.9f + rnd.nextFloat() * 0.7f, (3.2f + rnd.nextFloat() * 3f) * d, col
                )
                p.vrot = (rnd.nextFloat() - 0.5f) * 1500f
                p.rot = rnd.nextFloat() * 360f
            }
        }
        if ((mask and Fx.BUBBLES) != 0) {
            repeat((4 * k).toInt().coerceAtLeast(1)) {
                val p = obtain() ?: return
                setup(
                    p, 2, x + (rnd.nextFloat() - 0.5f) * 20f * d, y,
                    (rnd.nextFloat() - 0.5f) * 70f * d, -(70f + rnd.nextFloat() * 150f) * d, -40f * d,
                    1f + rnd.nextFloat() * 0.6f, (5f + rnd.nextFloat() * 8f) * d,
                    pick(colorMode, accent, cPastel)
                )
                p.wob = (10f + rnd.nextFloat() * 18f) * d
                p.wobSpeed = 4f + rnd.nextFloat() * 4f
            }
        }
        if ((mask and Fx.STARS) != 0) {
            repeat((3 * k).toInt().coerceAtLeast(1)) {
                val p = obtain() ?: return
                val a = rnd.nextFloat() * tau
                val sp = (110f + rnd.nextFloat() * 170f) * d
                setup(
                    p, 4, x, y, cos(a) * sp, sin(a) * sp, 260f * d,
                    0.75f + rnd.nextFloat() * 0.4f, (5f + rnd.nextFloat() * 5f) * d,
                    pick(colorMode, accent, cStars)
                )
                p.vrot = (rnd.nextFloat() - 0.5f) * 540f
            }
        }
        if ((mask and Fx.HEARTS) != 0) {
            repeat((3 * k).toInt().coerceAtLeast(1)) {
                val p = obtain() ?: return
                setup(
                    p, 5, x, y, (rnd.nextFloat() - 0.5f) * 60f * d, -(100f + rnd.nextFloat() * 170f) * d,
                    -20f * d, 1f + rnd.nextFloat() * 0.5f, (6f + rnd.nextFloat() * 6f) * d,
                    pick(colorMode, accent, cHearts)
                )
                p.wob = (8f + rnd.nextFloat() * 14f) * d
                p.wobSpeed = 3f + rnd.nextFloat() * 3f
            }
        }
        if ((mask and Fx.EMBERS) != 0) {
            repeat((8 * k).toInt()) {
                val p = obtain() ?: return
                setup(
                    p, 6, x, y, (rnd.nextFloat() - 0.5f) * 110f * d, -(120f + rnd.nextFloat() * 260f) * d,
                    -60f * d, 0.5f + rnd.nextFloat() * 0.6f, (2f + rnd.nextFloat() * 3f) * d,
                    pick(colorMode, accent, cFire)
                )
            }
        }
        if ((mask and Fx.BEADS) != 0) {
            repeat((7 * k).toInt().coerceAtLeast(1)) {
                val p = obtain() ?: return
                val col = if (colorMode == 0) rainbow() else pick(colorMode, accent, cRing)
                setup(
                    p, 9, x + (rnd.nextFloat() - 0.5f) * 28f * d, y + 4f * d,
                    (rnd.nextFloat() - 0.5f) * 90f * d, rnd.nextFloat() * 60f * d, 620f * d,
                    0.9f + rnd.nextFloat() * 0.6f, (3.5f + rnd.nextFloat() * 3f) * d, col
                )
            }
        }
        if ((mask and Fx.SNOW) != 0) {
            repeat((6 * k).toInt().coerceAtLeast(1)) {
                val p = obtain() ?: return
                setup(
                    p, 10, x + (rnd.nextFloat() - 0.5f) * 48f * d, y,
                    (rnd.nextFloat() - 0.5f) * 36f * d, (20f + rnd.nextFloat() * 40f) * d, 120f * d,
                    1.6f + rnd.nextFloat() * 0.8f, (2f + rnd.nextFloat() * 2.5f) * d,
                    pick(colorMode, accent, cSnow)
                )
                p.wob = (10f + rnd.nextFloat() * 14f) * d
                p.wobSpeed = 2f + rnd.nextFloat() * 2f
            }
        }
        if ((mask and Fx.GLITTER) != 0) {
            repeat((9 * k).toInt().coerceAtLeast(1)) {
                val p = obtain() ?: return
                val col = if (colorMode == 0) pick(0, accent, cGlitter) else pick(colorMode, accent, cRing)
                setup(
                    p, 11, x + (rnd.nextFloat() - 0.5f) * 44f * d, y,
                    (rnd.nextFloat() - 0.5f) * 60f * d, rnd.nextFloat() * 40f * d, 260f * d,
                    1f + rnd.nextFloat() * 0.6f, (2f + rnd.nextFloat() * 2f) * d, col
                )
            }
        }
        if ((mask and Fx.COINS) != 0) {
            repeat((4 * k).toInt().coerceAtLeast(1)) {
                val p = obtain() ?: return
                setup(
                    p, 12, x + (rnd.nextFloat() - 0.5f) * 30f * d, y,
                    (rnd.nextFloat() - 0.5f) * 80f * d, rnd.nextFloat() * 40f * d, 700f * d,
                    1f + rnd.nextFloat() * 0.4f, (6f + rnd.nextFloat() * 3f) * d,
                    0xFFFFD60A.toInt()
                )
            }
        }
        if ((mask and Fx.GHOST) != 0 && !label.isNullOrBlank()) {
            val p = obtain()
            if (p != null) {
                val col = if (colorMode == 0) Color.WHITE else pick(colorMode, accent, cRing)
                setup(p, 8, x, y, 0f, -150f * d, 0f, 0.65f, 26f * d, col)
                p.text = label
            }
        }
        invalidate()
    }

    private fun withAlpha(color: Int, a: Float): Int {
        val al = (Color.alpha(color) * a.coerceIn(0f, 1f)).toInt()
        return (color and 0x00FFFFFF) or (al shl 24)
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        var dt = if (last == 0L) 0.016f else (now - last) / 1_000_000_000f
        last = now
        if (dt > 0.033f) dt = 0.033f
        var any = false
        for (p in ps) {
            if (!p.alive) continue
            p.age += dt
            if (p.age >= p.life) {
                p.alive = false
                continue
            }
            any = true
            p.vy += p.gy * dt
            if (p.kind == 10 && p.vy > 110f * d) p.vy = 110f * d
            if (p.kind == 1) {
                p.vx *= (1f - 1.3f * dt)
                p.vy *= (1f - 0.6f * dt)
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.wob != 0f) p.x += sin(p.age * p.wobSpeed + p.seed) * p.wob * dt
            p.rot += p.vrot * dt
            drawOne(c, p)
        }
        if (any) postInvalidateOnAnimation() else last = 0L
    }

    private fun drawOne(c: Canvas, p: P) {
        val t = p.age / p.life
        val fade = if (t < 0.65f) 1f else (1f - t) / 0.35f
        when (p.kind) {
            0 -> { // искра: короткий штрих по направлению полёта
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = p.size
                paint.color = withAlpha(p.color, 1f - t)
                c.drawLine(p.x, p.y, p.x - p.vx * 0.035f, p.y - p.vy * 0.035f, paint)
            }
            1 -> { // конфетти
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, fade)
                c.save()
                c.translate(p.x, p.y)
                c.rotate(p.rot)
                c.drawRect(-p.size, -p.size * 0.6f, p.size, p.size * 0.6f, paint)
                c.restore()
            }
            2 -> { // пузырь с бликом
                val r = p.size * (0.8f + 0.4f * t)
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, 0.12f * (1f - t))
                c.drawCircle(p.x, p.y, r, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.5f * d
                paint.color = withAlpha(p.color, 0.8f * (1f - t))
                c.drawCircle(p.x, p.y, r, paint)
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(Color.WHITE, 0.8f * (1f - t))
                c.drawCircle(p.x - r * 0.35f, p.y - r * 0.35f, r * 0.16f, paint)
            }
            3 -> { // расходящаяся волна
                val e = 1f - (1f - t) * (1f - t)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = (3f * (1f - t) + 1f) * d
                paint.color = withAlpha(p.color, 0.85f * (1f - t))
                c.drawCircle(p.x, p.y, p.size * e, paint)
            }
            4 -> { // звезда
                val outer = p.size * (1f - t * 0.3f)
                val inner = outer * 0.45f
                path.reset()
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outer else inner
                    val a = Math.toRadians((p.rot + i * 36f - 90f).toDouble()).toFloat()
                    val px = p.x + cos(a) * r
                    val py = p.y + sin(a) * r
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, fade)
                c.drawPath(path, paint)
            }
            5 -> { // сердечко
                val s = p.size * (0.8f + 0.4f * minOf(t * 3f, 1f))
                path.reset()
                path.moveTo(0f, s * 0.9f)
                path.cubicTo(-s * 1.3f, s * 0.1f, -s * 0.9f, -s * 0.9f, 0f, -s * 0.35f)
                path.cubicTo(s * 0.9f, -s * 0.9f, s * 1.3f, s * 0.1f, 0f, s * 0.9f)
                path.close()
                c.save()
                c.translate(p.x, p.y)
                c.rotate(sin(p.age * 3f + p.seed) * 12f)
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, fade)
                c.drawPath(path, paint)
                c.restore()
            }
            6 -> { // уголёк со свечением
                val r = p.size * (1f - t * 0.7f)
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, 0.25f * (1f - t))
                c.drawCircle(p.x, p.y, r * 2.4f, paint)
                paint.color = withAlpha(p.color, 1f - t)
                c.drawCircle(p.x, p.y, r, paint)
            }
            7 -> { // неоновая вспышка
                val e = 1f - (1f - t) * (1f - t)
                val radius = p.size * (0.4f + 0.8f * e)
                paint.style = Paint.Style.FILL
                for (i in 0 until 3) {
                    paint.color = withAlpha(p.color, (0.22f + 0.14f * i) * (1f - t))
                    c.drawCircle(p.x, p.y, radius * (1f - i * 0.25f), paint)
                }
            }
            9 -> { // шарик с бликом
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, fade)
                c.drawCircle(p.x, p.y, p.size, paint)
                paint.color = withAlpha(Color.WHITE, 0.55f * fade)
                c.drawCircle(p.x - p.size * 0.3f, p.y - p.size * 0.3f, p.size * 0.28f, paint)
            }
            10 -> { // снежинка
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, 0.18f * fade)
                c.drawCircle(p.x, p.y, p.size * 2.2f, paint)
                paint.color = withAlpha(p.color, 0.95f * fade)
                c.drawCircle(p.x, p.y, p.size, paint)
            }
            11 -> { // мерцающая блёстка
                val tw = 0.55f + 0.45f * sin(p.age * 18f + p.seed)
                val r = p.size * 1.8f
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, tw * fade)
                path.reset()
                path.moveTo(p.x, p.y - r)
                path.lineTo(p.x + r * 0.28f, p.y)
                path.lineTo(p.x, p.y + r)
                path.lineTo(p.x - r * 0.28f, p.y)
                path.close()
                c.drawPath(path, paint)
                path.reset()
                path.moveTo(p.x - r, p.y)
                path.lineTo(p.x, p.y - r * 0.28f)
                path.lineTo(p.x + r, p.y)
                path.lineTo(p.x, p.y + r * 0.28f)
                path.close()
                c.drawPath(path, paint)
            }
            12 -> { // вращающаяся монетка
                val sx = abs(cos(p.age * 10f + p.seed)).coerceAtLeast(0.12f)
                val r = p.size
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(p.color, fade)
                c.drawOval(p.x - r * sx, p.y - r, p.x + r * sx, p.y + r, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.2f * d
                paint.color = withAlpha(0xFFB8860B.toInt(), fade)
                c.drawOval(p.x - r * sx * 0.72f, p.y - r * 0.72f, p.x + r * sx * 0.72f, p.y + r * 0.72f, paint)
            }
            8 -> { // улетающая буква
                val e = 1f - (1f - t) * (1f - t)
                paint.style = Paint.Style.FILL
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = p.size * (1f + 0.9f * e)
                paint.color = withAlpha(p.color, 0.9f * (1f - t))
                c.drawText(p.text ?: "", p.x, p.y, paint)
                paint.textAlign = Paint.Align.LEFT
            }
        }
    }
}
