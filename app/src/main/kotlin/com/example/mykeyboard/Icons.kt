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

// ============================================================
//  Значки (рисуются кодом, отдельные файлы не нужны)
// ============================================================

internal enum class Ic {
    COPY, CUT, PASTE, SELECT_ALL, HISTORY, EDIT, TRASH, CHECK, CLOSE, SMILE, GLOBE,
    SHIFT, SHIFT_ON, CAPS, BACKSPACE, RETURN, SMILE_FILL, SEARCH, VIBRO, GLASS, SETTINGS
}

internal class IconDrawable(private val kind: Ic, tint: Int, private val inner: Int = Color.TRANSPARENT) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.9f
        this.color = tint
    }
    private val path = Path()

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val s = minOf(b.width(), b.height()) / 24f
        c.save()
        c.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        c.scale(s, s)
        when (kind) {
            Ic.COPY -> {
                c.drawRoundRect(RectF(9f, 9f, 20f, 20f), 2.5f, 2.5f, p)
                path.reset()
                path.moveTo(9f, 15f); path.lineTo(6.5f, 15f); path.quadTo(4f, 15f, 4f, 12.5f)
                path.lineTo(4f, 6.5f); path.quadTo(4f, 4f, 6.5f, 4f); path.lineTo(12.5f, 4f)
                path.quadTo(15f, 4f, 15f, 6.5f); path.lineTo(15f, 9f)
                c.drawPath(path, p)
            }
            Ic.CUT -> {
                c.drawCircle(6.5f, 17.5f, 2.8f, p)
                c.drawCircle(17.5f, 17.5f, 2.8f, p)
                c.drawLine(8.6f, 15.6f, 17.5f, 4.5f, p)
                c.drawLine(15.4f, 15.6f, 6.5f, 4.5f, p)
            }
            Ic.PASTE -> {
                c.drawRoundRect(RectF(5f, 5f, 19f, 21f), 3f, 3f, p)
                c.drawRoundRect(RectF(8.5f, 2.8f, 15.5f, 7.2f), 1.8f, 1.8f, p)
                c.drawLine(8.5f, 12.5f, 15.5f, 12.5f, p)
                c.drawLine(8.5f, 16.5f, 13f, 16.5f, p)
            }
            Ic.SELECT_ALL -> {
                p.pathEffect = DashPathEffect(floatArrayOf(3.2f, 2.6f), 0f)
                c.drawRoundRect(RectF(3.5f, 3.5f, 20.5f, 20.5f), 3f, 3f, p)
                p.pathEffect = null
                c.drawLine(8f, 10f, 16f, 10f, p)
                c.drawLine(8f, 14f, 13.5f, 14f, p)
            }
            Ic.HISTORY -> {
                c.drawCircle(12f, 12f, 8.5f, p)
                c.drawLine(12f, 7.5f, 12f, 12f, p)
                c.drawLine(12f, 12f, 15.5f, 14f, p)
            }
            Ic.EDIT -> {
                path.reset()
                path.moveTo(15f, 5.5f); path.lineTo(18.5f, 9f); path.lineTo(9f, 18.5f)
                path.lineTo(4.8f, 19.2f); path.lineTo(5.5f, 15f); path.close()
                c.drawPath(path, p)
                c.drawLine(12.5f, 8f, 16f, 11.5f, p)
            }
            Ic.TRASH -> {
                c.drawLine(4.5f, 7f, 19.5f, 7f, p)
                path.reset()
                path.moveTo(9.5f, 7f); path.lineTo(9.5f, 4.5f); path.lineTo(14.5f, 4.5f); path.lineTo(14.5f, 7f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(6.5f, 7f); path.lineTo(7.5f, 19f); path.quadTo(7.6f, 20.5f, 9.2f, 20.5f)
                path.lineTo(14.8f, 20.5f); path.quadTo(16.4f, 20.5f, 16.5f, 19f); path.lineTo(17.5f, 7f)
                c.drawPath(path, p)
                c.drawLine(10.5f, 11f, 10.5f, 16.5f, p)
                c.drawLine(13.5f, 11f, 13.5f, 16.5f, p)
            }
            Ic.CHECK -> {
                path.reset()
                path.moveTo(5f, 12.5f); path.lineTo(10f, 17.5f); path.lineTo(19f, 7f)
                c.drawPath(path, p)
            }
            Ic.CLOSE -> {
                c.drawLine(6f, 6f, 18f, 18f, p)
                c.drawLine(18f, 6f, 6f, 18f, p)
            }
            Ic.SMILE -> {
                c.drawCircle(12f, 12f, 8.5f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(9.1f, 10.2f, 1.1f, p)
                c.drawCircle(14.9f, 10.2f, 1.1f, p)
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(8.3f, 14f); path.quadTo(12f, 18.2f, 15.7f, 14f)
                c.drawPath(path, p)
            }
            Ic.GLOBE -> {
                c.drawCircle(12f, 12f, 8.5f, p)
                c.drawLine(3.5f, 12f, 20.5f, 12f, p)
                c.drawOval(RectF(8f, 3.5f, 16f, 20.5f), p)
            }
            Ic.SHIFT, Ic.SHIFT_ON, Ic.CAPS -> {
                path.reset()
                path.moveTo(12f, 4.5f); path.lineTo(19.5f, 12.5f); path.lineTo(15.2f, 12.5f)
                path.lineTo(15.2f, 19f); path.lineTo(8.8f, 19f); path.lineTo(8.8f, 12.5f)
                path.lineTo(4.5f, 12.5f); path.close()
                if (kind != Ic.SHIFT) p.style = Paint.Style.FILL_AND_STROKE
                c.drawPath(path, p)
                p.style = Paint.Style.STROKE
                if (kind == Ic.CAPS) c.drawLine(9f, 21.8f, 15f, 21.8f, p)
            }
            Ic.BACKSPACE -> {
                path.reset()
                path.moveTo(2.8f, 12f); path.lineTo(8.6f, 5.5f); path.lineTo(20.2f, 5.5f)
                path.lineTo(20.2f, 18.5f); path.lineTo(8.6f, 18.5f); path.close()
                c.drawPath(path, p)
                c.drawLine(11.8f, 9.6f, 16.6f, 14.4f, p)
                c.drawLine(16.6f, 9.6f, 11.8f, 14.4f, p)
            }
            Ic.RETURN -> {
                path.reset()
                path.moveTo(18.5f, 6f); path.lineTo(18.5f, 13f); path.lineTo(6.5f, 13f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(10.6f, 8.9f); path.lineTo(6.5f, 13f); path.lineTo(10.6f, 17.1f)
                c.drawPath(path, p)
            }
            Ic.SMILE_FILL -> {
                p.style = Paint.Style.FILL
                c.drawCircle(12f, 12f, 10f, p)
                val old = p.color
                p.color = inner
                c.drawCircle(8.6f, 9.4f, 1.3f, p)
                c.drawCircle(15.4f, 9.4f, 1.3f, p)
                path.reset()
                path.moveTo(6.6f, 13f); path.lineTo(17.4f, 13f)
                path.quadTo(16.5f, 18.4f, 12f, 18.4f); path.quadTo(7.5f, 18.4f, 6.6f, 13f)
                path.close()
                c.drawPath(path, p)
                p.color = old
                p.style = Paint.Style.STROKE
            }
            Ic.SEARCH -> {
                c.drawCircle(10.5f, 10.5f, 5.8f, p)
                c.drawLine(14.8f, 14.8f, 19.5f, 19.5f, p)
            }
            Ic.SETTINGS -> {
                c.drawCircle(12f, 12f, 3.2f, p)
                c.drawCircle(12f, 12f, 7.1f, p)
                val keep = p.strokeWidth
                p.strokeWidth = 3.4f
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val cs = Math.cos(a).toFloat()
                    val sn = Math.sin(a).toFloat()
                    c.drawLine(12f + cs * 8.2f, 12f + sn * 8.2f, 12f + cs * 9.9f, 12f + sn * 9.9f, p)
                }
                p.strokeWidth = keep
            }
            Ic.GLASS -> {
                path.reset()
                path.moveTo(12f, 3.2f)
                path.cubicTo(15.5f, 7.2f, 18.5f, 10.5f, 18.5f, 14.3f)
                path.cubicTo(18.5f, 18f, 15.6f, 20.8f, 12f, 20.8f)
                path.cubicTo(8.4f, 20.8f, 5.5f, 18f, 5.5f, 14.3f)
                path.cubicTo(5.5f, 10.5f, 8.5f, 7.2f, 12f, 3.2f)
                path.close()
                c.drawPath(path, p)
                path.reset()
                path.moveTo(9f, 14.6f); path.quadTo(9f, 17.2f, 11.4f, 18.1f)
                c.drawPath(path, p)
            }
            Ic.VIBRO -> {
                c.drawRoundRect(RectF(8.2f, 4f, 15.8f, 20f), 2.2f, 2.2f, p)
                path.reset()
                path.moveTo(5.4f, 9f); path.quadTo(4.2f, 12f, 5.4f, 15f)
                path.moveTo(18.6f, 9f); path.quadTo(19.8f, 12f, 18.6f, 15f)
                path.moveTo(2.8f, 8f); path.quadTo(1.2f, 12f, 2.8f, 16f)
                path.moveTo(21.2f, 8f); path.quadTo(22.8f, 12f, 21.2f, 16f)
                c.drawPath(path, p)
            }
        }
        c.restore()
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { p.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// Кнопка: может рисовать значок по центру и маленькую подсказку в углу
internal class IconButton(context: Context) : Button(context) {
    var icon: Drawable? = null
    var iconDp: Int = 22
    var cornerHint: String? = null
    var cornerHintColor: Int = Color.GRAY
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT }

    // Анимация значка: подпрыгивание (Shift / Caps Lock)
    private var iconTy = 0f
    private var iconSx = 1f
    private var iconSy = 1f
    private var bounceAnim: ValueAnimator? = null
    private var iconRot = 0f
    private var spinAnim: ValueAnimator? = null

    // Вращение значка (глобус при смене языка)
    fun playSpin() {
        spinAnim?.cancel()
        val a = ValueAnimator.ofFloat(0f, 360f)
        a.duration = 440L
        a.interpolator = android.view.animation.DecelerateInterpolator(1.6f)
        a.addUpdateListener {
            iconRot = it.animatedValue as Float
            invalidate()
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                iconRot = 0f
                invalidate()
            }
        })
        spinAnim = a
        a.start()
    }

    // strengthDp > 0: значок подпрыгивает вверх и затухающими «пружинками» садится на место;
    // strengthDp < 0: мягко «проседает» вниз и возвращается
    fun playBounce(strengthDp: Float) {
        bounceAnim?.cancel()
        val density = resources.displayMetrics.density
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 480L
        a.addUpdateListener {
            val t = it.animatedValue as Float
            val env = Math.exp((-4.4f * t).toDouble()).toFloat()
            val w = Math.sin(2.0 * Math.PI * 1.6 * t).toFloat()
            iconTy = -strengthDp * density * env * w
            val stretch = 0.14f * env * w * (if (strengthDp >= 0f) 1f else -0.6f)
            iconSy = 1f + stretch
            iconSx = 1f - stretch * 0.7f
            invalidate()
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                iconTy = 0f
                iconSx = 1f
                iconSy = 1f
                invalidate()
            }
        })
        bounceAnim = a
        a.start()
    }

    fun stopBounce() {
        spinAnim?.cancel()
        iconRot = 0f
        bounceAnim?.cancel()
        iconTy = 0f
        iconSx = 1f
        iconSy = 1f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val h = cornerHint
        if (h != null) {
            hintPaint.textSize = 10f * density
            hintPaint.color = cornerHintColor
            canvas.drawText(h, width - 8f * density, 16f * density, hintPaint)
        }
        val d = icon ?: return
        val s = (iconDp * density).toInt()
        val l = (width - s) / 2
        val t = (height - s) / 2
        canvas.save()
        canvas.translate(0f, iconTy)
        canvas.scale(iconSx, iconSy, l + s / 2f, t + s / 2f)
        canvas.rotate(iconRot, l + s / 2f, t + s / 2f)
        d.setBounds(l, t, l + s, t + s)
        d.draw(canvas)
        canvas.restore()
    }
}
