package com.example.mykeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

// ============================================================
//  Значки (рисуются кодом, отдельные файлы не нужны)
// ============================================================

internal enum class Ic {
    COPY, CUT, PASTE, SELECT_ALL, HISTORY, EDIT, TRASH, CHECK, CLOSE, SMILE, GLOBE,
    SHIFT, SHIFT_ON, CAPS, BACKSPACE, RETURN, SMILE_FILL, SEARCH, GLASS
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
        d.setBounds(l, t, l + s, t + s)
        d.draw(canvas)
    }
}

// «Жидкое стекло»: полупрозрачная заливка с градиентом, мягкий блик сверху,
// светящаяся кромка по диагонали и лёгкая тень у нижнего края внутри клавиши
internal class GlassDrawable(
    private val base: Int,
    private val radius: Float,
    private val dark: Boolean,
    private val pressed: Boolean,
    private val strokeW: Float
) : Drawable() {
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val rimRect = RectF()
    private val shadeRect = RectF()
    private val clip = Path()

    private fun scaled(color: Int, f: Float): Int {
        val a = (Color.alpha(color) * f).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        val h = rect.height()
        val half = strokeW / 2f
        rimRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half)
        val sh = strokeW * 1.6f
        shadeRect.set(rect.left + sh, rect.top + sh, rect.right - sh, rect.bottom - sh)

        val boost = if (pressed) 1.55f else 1f
        fillP.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            scaled(base, 1.35f * boost), scaled(base, 0.72f * boost), Shader.TileMode.CLAMP
        )
        val sheenTop = Color.argb(
            if (dark) (if (pressed) 96 else 66) else (if (pressed) 200 else 150), 255, 255, 255
        )
        sheenP.shader = LinearGradient(
            0f, rect.top, 0f, rect.top + h * 0.55f, sheenTop, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        rimP.strokeWidth = strokeW
        val rimBright = Color.argb(if (dark) 235 else 255, 255, 255, 255)
        val rimMid = if (dark) Color.argb(26, 255, 255, 255) else Color.argb(40, 100, 110, 130)
        val rimEnd = Color.argb(if (dark) 150 else 210, 255, 255, 255)
        rimP.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(rimBright, rimMid, rimMid, rimEnd), floatArrayOf(0f, 0.38f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        shadeP.strokeWidth = strokeW * 1.6f
        shadeP.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(if (dark) 95 else 48, 0, 0, 0)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        clip.reset()
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW)
    }

    override fun draw(c: Canvas) {
        if (bounds.isEmpty) return
        c.drawRoundRect(rect, radius, radius, fillP)
        c.save()
        c.clipPath(clip)
        c.drawRect(rect, sheenP)
        c.restore()
        c.drawRoundRect(shadeRect, radius - strokeW, radius - strokeW, shadeP)
        c.drawRoundRect(rimRect, radius - strokeW / 2f, radius - strokeW / 2f, rimP)
    }

    override fun setAlpha(alpha: Int) { }
    override fun setColorFilter(colorFilter: ColorFilter?) { }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// Пузырь над нажатой клавишей, как на айфоне: широкая «голова» и «ножка» по ширине клавиши
internal class BalloonDrawable(
    fill: Int,
    private val keyLeft: Float,
    private val keyRight: Float,
    private val headH: Float,
    private val neck: Float,
    private val r: Float,
    private val glass: Boolean = false,
    private val dark: Boolean = true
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
        if (glass) {
            val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h * 0.6f,
                    Color.argb(if (dark) 80 else 160, 255, 255, 255), Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            c.save()
            c.clipPath(head)
            c.drawRect(0f, 0f, w, h, sheen)
            c.restore()
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.2f
                shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(
                        Color.argb(240, 255, 255, 255),
                        if (dark) Color.argb(30, 255, 255, 255) else Color.argb(45, 100, 110, 130),
                        if (dark) Color.argb(30, 255, 255, 255) else Color.argb(45, 100, 110, 130),
                        Color.argb(170, 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.4f, 0.6f, 1f), Shader.TileMode.CLAMP
                )
            }
            c.drawPath(head, rim)
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

internal class EmojiCat(val icon: String, val items: List<String>)

// ============================================================
//  Клавиатура
// ============================================================

class KeyboardService : InputMethodService() {

    private enum class Layer { LETTERS, NUMBERS, SYMBOLS, CLIP, EMOJI }
    private enum class Style { LETTER, MOD, SPECIAL, LIGHT, ENTER, ACCENT, PLAIN }

    private companion object {
        const val KEY_H = 56   // высота ряда клавиш, dp
        const val BAR_H = 40   // высота верхней панели, dp
        const val EMOJI_H = 46 // высота ячейки смайла, dp
        const val EMOJI_COLS = 8
    }

    private var layer = Layer.LETTERS
    private var russian = true
    private var shiftState = 0 // 0 выкл, 1 одна заглавная, 2 Caps Lock
    private var lastShiftTap = 0L
    private var lastSpaceTime = 0L
    private var glassMode = true // эффект жидкого стекла (переключается на панели буфера)
    private val prefs by lazy { getSharedPreferences("keyboard_prefs", MODE_PRIVATE) }
    private var shownLayer: Layer? = null
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val previews = HashMap<View, PopupWindow>() // у каждой клавиши свой пузырь
    private var altPopup: PopupWindow? = null
    private val activeLongs = mutableListOf<Runnable>()
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }

    // всплывающий выбор доп. символов (удержание)
    private var altCells: List<TextView> = emptyList()
    private var altLeft = 0
    private var altCellW = 0
    private var altSel = 0

    // буфер обмена
    private val clipHistory = mutableListOf<String>()
    private var blockedClip: String? = null
    private val clipboard by lazy { getSystemService(CLIPBOARD_SERVICE) as ClipboardManager }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { rememberClip(true) }

    // редактирование записи буфера
    private var editIndex = -1
    private val editBuf = StringBuilder()
    private var editView: TextView? = null
    private val editing get() = editIndex >= 0

    // смайлы
    private var emojiCat = 1
    private val emojiRecent = mutableListOf<String>()

    // цвета
    private var bgColor = 0
    private var keyColor = 0
    private var specialColor = 0
    private var textColor = 0
    private var pressedLetter = 0
    private var pressedSpecial = 0
    private var modColor = 0
    private var lightColor = 0
    private var enterColor = 0
    private var pressedMod = 0
    private var pressedLight = 0
    private var plainPressed = 0
    private var edgeColor = 0
    private var innerColor = 0
    private var night = false
    private var previewColor = 0
    private var shadowColor = 0
    private val accentColor = Color.parseColor("#0A84FF")
    private val pressedAccent = Color.parseColor("#0069D9")

    private val ruRows = listOf("йцукенгшщзх", "фывапролджэ", "ячсмитьбю")
    private val enRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val symbolRows = listOf("[]{}#%^*+=", "_\\|~<>€£¥•", ".,?!'")

    // Удержание буквы: сначала «ё» (для е), потом цифры и знаки
    private val ruAlts: Map<Char, List<String>> = mapOf(
        'й' to listOf("1"), 'ц' to listOf("2"), 'у' to listOf("3"), 'к' to listOf("4"),
        'е' to listOf("ё", "5"), 'н' to listOf("6"), 'г' to listOf("7"), 'ш' to listOf("8"),
        'щ' to listOf("9"), 'з' to listOf("0"), 'х' to listOf("["),
        'ф' to listOf("@"), 'ы' to listOf("#"), 'в' to listOf("₽"), 'а' to listOf("%"),
        'п' to listOf("&"), 'р' to listOf("*"), 'о' to listOf("("), 'л' to listOf(")"),
        'д' to listOf("-"), 'ж' to listOf("+"), 'э' to listOf("="),
        'я' to listOf("~"), 'ч' to listOf("\""), 'с' to listOf("'"), 'м' to listOf(":"),
        'и' to listOf(";"), 'т' to listOf("/"), 'ь' to listOf("ъ"), 'б' to listOf(","),
        'ю' to listOf(".")
    )
    private val enAlts: Map<Char, List<String>> = mapOf(
        'q' to listOf("1"), 'w' to listOf("2"), 'e' to listOf("3"), 'r' to listOf("4"),
        't' to listOf("5"), 'y' to listOf("6"), 'u' to listOf("7"), 'i' to listOf("8"),
        'o' to listOf("9"), 'p' to listOf("0"),
        'a' to listOf("@"), 's' to listOf("#"), 'd' to listOf("\$"), 'f' to listOf("%"),
        'g' to listOf("&"), 'h' to listOf("*"), 'j' to listOf("("), 'k' to listOf(")"),
        'l' to listOf("'"),
        'z' to listOf("-"), 'x' to listOf("+"), 'c' to listOf("="), 'v' to listOf("/"),
        'b' to listOf(":"), 'n' to listOf(";"), 'm' to listOf("\"")
    )

    private val emojiCats = listOf(
        EmojiCat("🕘", emptyList()), // недавние
        EmojiCat(
            "😀",
            ("😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋 😛 😝 😜 🤪 🤨 🧐 🤓 😎 🤩 🥳 " +
                "😏 😒 😞 😔 😟 😕 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 😓 🤗 🤔 🤭 🤫 " +
                "😶 😐 😑 😬 🙄 😯 😲 😴 🤤 😪 😵 🤐 🤢 🤮 🤧 😷 🤒 🤕 🤑 🤠 😈 👿 💀 👻 👽 🤖 💩 🤡").split(" ")
        ),
        EmojiCat(
            "👍",
            ("👍 👎 👌 \u270C\uFE0F 🤞 🤟 🤘 🤙 👈 👉 👆 👇 \u261D\uFE0F ✋ 🤚 🖖 👋 🤝 🙏 💪 👏 🙌 👐 🤲 ✊ 👊 🤛 🤜 " +
                "🙋 🙆 🙅 🤷 🤦 🙇 💁 👶 👦 👧 👨 👩 👴 👵 👀 👅 👄 👂 👃 🧠").split(" ")
        ),
        EmojiCat(
            "\u2764\uFE0F",
            ("\u2764\uFE0F 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 \u2763\uFE0F 💕 💞 💓 💗 💖 💘 💝 💟 ✨ ⭐ 🌟 💫 ⚡ 🔥 💥 💢 " +
                "💯 ✅ ❌ ❓ ❗ \u203C\uFE0F \u26A0\uFE0F 🔔 🎉 🎊 🎁 🏆 🥇 🎯 💤 💦 💨").split(" ")
        ),
        EmojiCat(
            "🐶",
            ("🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🐛 🦋 " +
                "🐌 🐞 🐜 🐢 🐍 🦎 🐙 🦑 🦀 🐠 🐟 🐬 🐳 🦈 🐊 🐘 🦒 🐑 🐐 🌵 🌲 🌳 🌴 🌱 🌿 🍀 🍁 🍂 🌺 🌻 🌹 🌷 🌸 🌼 " +
                "🌞 🌝 🌈 \u2601\uFE0F \u2744\uFE0F 💧 🌊").split(" ")
        ),
        EmojiCat(
            "🍔",
            ("🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍈 🍒 🍑 🍍 🥝 🍅 🥑 🍆 🥔 🥕 🌽 🥒 🍄 🥜 🍞 🥐 🥖 🧀 🥚 🍳 🥓 🍔 🍟 🍕 " +
                "🌭 🥪 🌮 🌯 🍝 🍜 🍲 🍣 🍱 🍤 🍙 🍚 🍦 🍧 🍨 🍩 🍪 🎂 🍰 🍫 🍬 🍭 🍮 🍯 🍼 ☕ 🍵 🍶 🍺 🍻 🥂 🍷 🍸 🍹 🥤").split(" ")
        ),
        EmojiCat(
            "⚽",
            ("⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🥅 🏒 ⛳ 🏹 🎣 🥊 🥋 🎿 🏂 🎮 🎲 🎳 🎰 🎨 🎭 🎤 🎧 🎸 🎹 🎺 🎻 🥁 🎬 🎪").split(" ")
        ),
        EmojiCat(
            "🚗",
            ("🚗 🚕 🚙 🚌 🚎 🚓 🚑 🚒 🚐 🚚 🚛 🚜 🛵 🚲 \u2708\uFE0F 🚀 🛸 🚁 ⛵ 🚤 🚂 🚆 🚇 🚊 🏠 🏡 🏢 🏥 🏦 🏨 🏪 🏫 " +
                "⛪ 🗼 🗽 🌉 🎡 🎢 🌋 🗻").split(" ")
        ),
        EmojiCat(
            "💡",
            ("⌚ 📱 💻 🖥 🖨 🖱 💾 📷 📸 📹 🎥 📞 \u260E\uFE0F 📺 📻 ⏰ 🔋 🔌 💡 🔦 💰 💵 💳 💎 🔧 🔨 \u2699\uFE0F 🔑 🔒 🔓 " +
                "📌 📎 \u2702\uFE0F 📝 📖 📚 📅 📦 📬 🎈 🛒 🚪").split(" ")
        )
    )

    private val repeatDelete = object : Runnable {
        override fun run() {
            deleteOne()
            handler.postDelayed(this, 50)
        }
    }

    override fun onCreate() {
        super.onCreate()
        glassMode = try { prefs.getBoolean("glass", true) } catch (_: Exception) { true }
        try { clipboard.addPrimaryClipChangedListener(clipListener) } catch (_: Exception) { }
    }

    override fun onDestroy() {
        try { clipboard.removePrimaryClipChangedListener(clipListener) } catch (_: Exception) { }
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            isMotionEventSplittingEnabled = true
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(6), dp(2), dp(2))
        }
        build()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        layer = if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE)
            Layer.NUMBERS else Layer.LETTERS
        shiftState = 0
        editIndex = -1
        editBuf.setLength(0)
        rememberClip(false)
        applyBlur()
        shownLayer = layer // при показе клавиатуры без плавного проявления
        if (::root.isInitialized) build()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        applyBlur()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        hidePreview()
        handler.removeCallbacksAndMessages(null)
    }

    // ---------- размытие фона (Android 12+) ----------

    // Размытие включаем на любом Android 12+, а не только когда система его «разрешила»
    private fun supportsBlur(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun applyBlur() {
        val w = window?.window ?: return
        updateTheme()
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        if (supportsBlur()) w.setBackgroundBlurRadius(if (glassMode) 140 else 110)
        applyNavBar(w)
    }

    // Полоса навигации под клавиатурой красится в цвет панели (и тоже размыта),
    // поэтому снизу нет «щели» и клавиатура доходит до самого низа экрана
    private fun applyNavBar(w: Window) {
        try {
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            w.navigationBarColor = bgColor
            if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT >= 30) {
                w.insetsController?.setSystemBarsAppearance(
                    if (night) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                )
            }
        } catch (_: Exception) {
        }
    }

    // ---------- тема ----------

    private fun updateTheme() {
        night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val blur = supportsBlur()
        val white = Color.WHITE
        if (night) {
            bgColor = if (blur) Color.argb(110, 18, 18, 20) else Color.parseColor("#1C1C1E")
            keyColor = if (blur) Color.argb(50, 255, 255, 255) else Color.parseColor("#3A3A3C")
            modColor = keyColor
            specialColor = if (blur) Color.argb(32, 255, 255, 255) else Color.parseColor("#2C2C2E")
            lightColor = if (blur) Color.argb(130, 255, 255, 255) else Color.parseColor("#9A9A9C")
            enterColor = if (blur) Color.argb(112, 255, 255, 255) else Color.parseColor("#707072")
            pressedLetter = if (blur) Color.argb(100, 255, 255, 255) else Color.parseColor("#5E5E60")
            pressedMod = pressedLetter
            pressedLight = if (blur) Color.argb(165, 255, 255, 255) else Color.parseColor("#A6A6A8")
            plainPressed = Color.argb(46, 255, 255, 255)
            edgeColor = Color.argb(46, 255, 255, 255)
            innerColor = Color.parseColor("#1A1A1A")
            textColor = white
            previewColor = Color.parseColor("#6E6E72")
        } else {
            bgColor = if (blur) Color.argb(120, 236, 238, 242) else Color.parseColor("#D2D5DB")
            keyColor = if (blur) Color.argb(220, 255, 255, 255) else white
            modColor = if (blur) Color.argb(115, 150, 156, 170) else Color.parseColor("#AEB3BE")
            specialColor = if (blur) Color.argb(150, 255, 255, 255) else Color.parseColor("#F1F2F5")
            lightColor = if (blur) Color.argb(245, 255, 255, 255) else white
            enterColor = modColor
            pressedLetter = if (blur) Color.argb(120, 150, 156, 170) else Color.parseColor("#B4B9C4")
            pressedMod = if (blur) Color.argb(220, 255, 255, 255) else white
            pressedLight = pressedLetter
            plainPressed = Color.argb(40, 0, 0, 0)
            edgeColor = Color.argb(120, 255, 255, 255)
            innerColor = white
            textColor = Color.BLACK
            previewColor = white
        }
    }

    // Панель клавиатуры с большими скруглёнными верхними углами, как в iOS
    private fun panelBg(): GradientDrawable {
        val r = dp(24).toFloat()
        val g = if (glassMode) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(scaleAlpha(bgColor, 1.3f), scaleAlpha(bgColor, 0.85f))
            )
        } else {
            GradientDrawable().apply { setColor(bgColor) }
        }
        return g.apply { cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
    }

    private fun scaleAlpha(color: Int, f: Float): Int {
        val a = (Color.alpha(color) * f).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    // ---------- раскладки ----------

    private fun build() {
        val firstBuild = shownLayer == null
        val layerChanged = shownLayer != layer
        shownLayer = layer
        activeLongs.forEach { handler.removeCallbacks(it) }
        activeLongs.clear()
        hidePreview()
        updateTheme()
        root.background = panelBg()
        root.removeAllViews()
        editView = null

        // Панель буфера обмена: только на цифрах/символах/в истории
        if (editing) root.addView(editBar())
        else if (layer == Layer.NUMBERS || layer == Layer.SYMBOLS || layer == Layer.CLIP)
            root.addView(toolbar())

        when (layer) {
            Layer.LETTERS -> buildLetters()
            Layer.NUMBERS -> buildPunct(
                listOf(
                    "1234567890",
                    if (russian) "-/:;()₽&@\"" else "-/:;()\$&@\"",
                    ".,?!'"
                ), "#+=", Layer.SYMBOLS
            )
            Layer.SYMBOLS -> buildPunct(symbolRows, "123", Layer.NUMBERS)
            Layer.CLIP -> buildClip()
            Layer.EMOJI -> buildEmoji()
        }
        root.addView(bottomRow())
        if (layerChanged) {
            if (!firstBuild) {
                root.alpha = 0.35f
                root.animate().alpha(1f).setDuration(120).start()
            }
        }
    }

    // Верхняя панель: копировать / вырезать / вставить / выделить всё / история
    private fun toolbar() = row().apply {
        addView(iconKey(Ic.COPY, 1f, Style.SPECIAL, BAR_H) { copySelected() })
        addView(iconKey(Ic.CUT, 1f, Style.SPECIAL, BAR_H) { cutSelected() })
        addView(iconKey(Ic.PASTE, 1f, Style.SPECIAL, BAR_H) { pasteClip() })
        addView(iconKey(Ic.SELECT_ALL, 1f, Style.SPECIAL, BAR_H) { selectAll() })
        val st = if (layer == Layer.CLIP) Style.ACCENT else Style.SPECIAL
        addView(iconKey(Ic.HISTORY, 1f, st, BAR_H) {
            layer = if (layer == Layer.CLIP) Layer.NUMBERS else Layer.CLIP
            build()
        })
        // Переключатель «жидкого стекла»
        addView(iconKey(Ic.GLASS, 1f, if (glassMode) Style.ACCENT else Style.SPECIAL, BAR_H) {
            toggleGlass()
        })
    }

    // Панель редактирования записи буфера
    private fun editBar() = row().apply {
        val tv = TextView(this@KeyboardService).apply {
            textSize = 15f
            setTextColor(textColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.START
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), 0)
            background = GradientDrawable().apply {
                setColor(keyColor)
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(BAR_H), 4f).apply {
                setMargins(dp(3), dp(4), dp(3), dp(4))
            }
        }
        editView = tv
        refreshEdit()
        addView(tv)
        addView(iconKey(Ic.PASTE, 1f, Style.SPECIAL, BAR_H) { pasteClip() })
        addView(iconKey(Ic.CLOSE, 1f, Style.SPECIAL, BAR_H) { finishEdit(false) })
        addView(iconKey(Ic.CHECK, 1f, Style.ACCENT, BAR_H) { finishEdit(true) })
    }

    private fun buildLetters() {
        val rows = if (russian) ruRows else enRows
        root.addView(letterRow(rows[0], 0f))
        root.addView(letterRow(rows[1], (rows[0].length - rows[1].length) / 2f))
        root.addView(row().apply {
            val kind = when (shiftState) { 0 -> Ic.SHIFT; 1 -> Ic.SHIFT_ON; else -> Ic.CAPS }
            val st = if (shiftState == 0) Style.MOD else Style.LIGHT
            val side = if (russian) 1.15f else 1.5f
            addView(iconKey(kind, side, st) { onShift() })
            rows[2].forEach { addView(letterKey(it)) }
            addView(backspace(side))
        })
    }

    private fun buildPunct(rows: List<String>, toggleLabel: String, toggleTo: Layer) {
        root.addView(row().apply { rows[0].forEach { addView(symbolKey(it, 1f)) } })
        root.addView(row().apply { rows[1].forEach { addView(symbolKey(it, 1f)) } })
        root.addView(row().apply {
            addView(key(toggleLabel, 1.5f, Style.MOD, 16f) { layer = toggleTo; build() })
            rows[2].forEach { addView(symbolKey(it, 1.4f)) }
            addView(backspace(1.5f))
        })
    }

    // История буфера: прокручиваемый список. Нажатие на текст вставляет его,
    // карандаш редактирует, корзина удаляет.
    private fun buildClip() {
        val scroll = makeScroll()
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (clipHistory.isEmpty()) {
            list.addView(row().apply {
                addView(key(
                    if (russian) "Буфер обмена пуст" else "Clipboard is empty",
                    1f, Style.SPECIAL, 15f
                ) { })
            })
        } else {
            clipHistory.forEachIndexed { i, t -> list.addView(clipRow(i, t)) }
        }
        scroll.addView(list)
        root.addView(scroll)
    }

    private fun clipRow(index: Int, text: String) = row().apply {
        val main = key(text.replace("\n", " ").take(80), 5f, Style.LETTER, 15f) {
            type(text)
            layer = Layer.LETTERS
            build()
        }
        main.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        main.maxLines = 1
        main.ellipsize = TextUtils.TruncateAt.END
        main.setPadding(dp(18), 0, dp(18), 0)
        addView(main)
        addView(iconKey(Ic.EDIT, 1f, Style.SPECIAL) { startEdit(index) })
        addView(iconKey(Ic.TRASH, 1f, Style.SPECIAL) { deleteClip(index) })
    }

    // Панель смайлов: вкладки категорий + прокручиваемая сетка
    private fun buildEmoji() {
        root.addView(row().apply {
            emojiCats.forEachIndexed { i, cat ->
                val st = if (i == emojiCat) Style.LETTER else Style.SPECIAL
                addView(key(cat.icon, 1f, st, 17f, false, BAR_H) { emojiCat = i; build() })
            }
        })
        val scroll = makeScroll()
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val items = if (emojiCat == 0) emojiRecent.toList() else emojiCats[emojiCat].items
        if (items.isEmpty()) {
            list.addView(row().apply {
                addView(key(
                    if (russian) "Здесь будут недавние смайлы" else "Recent emoji will appear here",
                    1f, Style.SPECIAL, 15f
                ) { })
            })
        } else {
            items.chunked(EMOJI_COLS).forEach { chunk ->
                list.addView(row().apply {
                    chunk.forEach { addView(emojiCell(it)) }
                    repeat(EMOJI_COLS - chunk.size) {
                        addView(View(this@KeyboardService).apply {
                            layoutParams = LinearLayout.LayoutParams(0, dp(EMOJI_H), 1f)
                        })
                    }
                })
            }
        }
        scroll.addView(list)
        root.addView(scroll)
    }

    // Смайл вставляется при отпускании, чтобы прокрутка списка не вводила лишнее
    private fun emojiCell(e: String): IconButton {
        val b = key(e, 1f, Style.LETTER, 26f, false, EMOJI_H) {
            type(e)
            addRecentEmoji(e)
        }
        b.background = keyBg(Color.TRANSPARENT, pressedLetter, 3)
        b.setPadding(0, 0, 0, 0)
        return b
    }

    private fun addRecentEmoji(e: String) {
        emojiRecent.remove(e)
        emojiRecent.add(0, e)
        while (emojiRecent.size > 24) emojiRecent.removeAt(emojiRecent.size - 1)
    }

    private fun makeScroll() = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(KEY_H * 3)
        )
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    private fun bottomRow() = row().apply {
        when (layer) {
            Layer.EMOJI -> {
                addView(key(if (russian) "АБВ" else "ABC", 2.5f, Style.MOD, 17f) { layer = Layer.LETTERS; build() })
                addView(spaceKey(3.9f))
                addView(backspace(1.6f))
                addView(returnKey(2f))
            }
            Layer.LETTERS -> {
                addView(key("123", 1.35f, Style.MOD, 17f) { layer = Layer.NUMBERS; build() })
                val smile = iconKey(Ic.SMILE_FILL, 1f, Style.MOD) { layer = Layer.EMOJI; build() }
                smile.iconDp = 24
                addView(smile)
                addView(iconKey(Ic.GLOBE, 1f, Style.MOD) { russian = !russian; shiftState = 0; build() })
                addView(key(",", 0.9f, Style.LETTER, 26f, true) { type(",") })
                addView(spaceKey(3.9f))
                // Точка; удержание открывает «?» и «!»
                val dot = key(".", 0.9f, Style.LETTER, 26f, true, alts = listOf("?", "!")) { type(".") }
                setHint(dot, "?")
                addView(dot)
                addView(returnKey(1.95f))
            }
            else -> {
                addView(key(if (russian) "АБВ" else "ABC", 2.5f, Style.MOD, 17f) { layer = Layer.LETTERS; build() })
                addView(spaceKey(5f))
                addView(returnKey(2.5f))
            }
        }
    }

    // Ряд букв. Пустые боковые отступы передают касание ближайшей клавише,
    // поэтому «мёртвых зон» нет.
    private fun letterRow(chars: String, pad: Float) = row().apply {
        val keys = chars.map { letterKey(it) }
        if (pad > 0f) addView(spacer(pad, keys.first()))
        keys.forEach { addView(it) }
        if (pad > 0f) addView(spacer(pad, keys.last()))
    }

    // ---------- клавиши ----------

    private fun letterKey(c: Char): Button {
        val shifted = shiftState != 0
        val t = if (shifted) c.uppercaseChar().toString() else c.toString()
        val alts = (if (russian) ruAlts else enAlts)[c].orEmpty()
            .map { if (shifted) it.uppercase() else it }
        val b = key(t, 1f, Style.LETTER, 26f, true, alts = alts) {
            type(t)
            if (shiftState == 1) {
                shiftState = 0
                handler.postDelayed({ build() }, 150)
            }
        }
        setHint(b, alts.firstOrNull())
        return b
    }

    private fun symbolKey(c: Char, weight: Float) =
        key(c.toString(), weight, Style.LETTER, 24f, true) { type(c.toString()) }

    private fun setHint(b: IconButton, hint: String?) {
        b.cornerHint = hint
        b.cornerHintColor = Color.argb(
            130, Color.red(textColor), Color.green(textColor), Color.blue(textColor)
        )
    }

    private fun backspace(weight: Float): Button {
        val b = key("", weight, Style.MOD, 20f) { }
        b.icon = IconDrawable(Ic.BACKSPACE, textColor)
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    feedback(v, AudioManager.FX_KEYPRESS_DELETE)
                    pressAnim(v)
                    deleteOne()
                    handler.postDelayed(repeatDelete, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    releaseAnim(v)
                    handler.removeCallbacks(repeatDelete)
                }
            }
            true
        }
        return b
    }

    // Пробел без надписи. Касание ставит пробел, а свайп вправо/влево двигает курсор.
    private fun spaceKey(weight: Float): IconButton {
        val b = key("", weight, Style.SPECIAL, 16f) { }
        var downX = 0f
        var lastX = 0f
        var acc = 0f
        var swiping = false
        val step = dp(11).toFloat()
        val startDist = dp(8).toFloat()
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    feedback(v, AudioManager.FX_KEYPRESS_SPACEBAR)
                    pressAnim(v)
                    downX = e.x
                    lastX = e.x
                    acc = 0f
                    swiping = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!editing) {
                        if (!swiping && abs(e.x - downX) > startDist) swiping = true
                        if (swiping) {
                            acc += e.x - lastX
                            while (acc >= step) {
                                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
                                acc -= step
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            while (acc <= -step) {
                                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
                                acc += step
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                        lastX = e.x
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    releaseAnim(v)
                    if (!swiping) typeSpace()
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    releaseAnim(v)
                }
            }
            true
        }
        return b
    }

    // Клавиша со значком по центру
    private fun iconKey(
        kind: Ic,
        weight: Float,
        style: Style,
        heightDp: Int = KEY_H,
        fx: Int = AudioManager.FX_KEYPRESS_STANDARD,
        onClick: () -> Unit
    ): IconButton {
        val b = key("", weight, style, 14f, false, heightDp, fx = fx) { onClick() }
        b.icon = IconDrawable(kind, if (style == Style.ACCENT) Color.WHITE else textColor, innerColor)
        return b
    }

    // Как на айфоне: серая клавиша; в поле поиска на ней значок лупы
    private fun returnKey(weight: Float): IconButton {
        val action = (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val kind = if (action == EditorInfo.IME_ACTION_SEARCH) Ic.SEARCH else Ic.RETURN
        return iconKey(kind, weight, Style.ENTER, KEY_H, AudioManager.FX_KEYPRESS_RETURN) { enter() }
    }

    // instant = true: символ вводится в момент касания (быстро и без промахов).
    // instant = false: действие срабатывает при отпускании (для переключателей).
    // alts: удержание клавиши (≈0,35 с) открывает выбор запасных символов.
    private fun key(
        label: String,
        weight: Float,
        style: Style,
        size: Float = 22f,
        instant: Boolean = false,
        heightDp: Int = KEY_H,
        alts: List<String> = emptyList(),
        fx: Int = AudioManager.FX_KEYPRESS_STANDARD,
        onClick: () -> Unit
    ): IconButton = IconButton(this).apply {
        val btn = this
        var longPressed = false
        val longRunnable = Runnable {
            // Если после этой буквы уже напечатана другая (второй палец), текст не трогаем
            if (instant && !lastCharIs(label)) return@Runnable
            longPressed = true
            feedback(btn)
            if (instant) deleteOne() // убираем букву, введённую при касании
            hidePreview(btn)
            showAlts(btn, alts)
        }
        text = label
        isAllCaps = false
        textSize = size
        typeface = if (style == Style.LETTER && size >= 20f)
            Typeface.create("sans-serif", Typeface.NORMAL)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (style == Style.ACCENT) Color.WHITE else textColor)
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        val normal = when (style) {
            Style.LETTER -> keyColor
            Style.MOD -> modColor
            Style.SPECIAL -> specialColor
            Style.LIGHT -> lightColor
            Style.ENTER -> enterColor
            Style.ACCENT -> if (glassMode) Color.argb(185, 10, 132, 255) else accentColor
            Style.PLAIN -> Color.TRANSPARENT
        }
        val pressed = when (style) {
            Style.LETTER, Style.SPECIAL -> pressedLetter
            Style.MOD -> pressedMod
            Style.LIGHT, Style.ENTER -> pressedLight
            Style.ACCENT -> if (glassMode) Color.argb(215, 0, 105, 217) else pressedAccent
            Style.PLAIN -> plainPressed
        }
        val vIn = if (heightDp < 48) 4 else 5
        background = keyBg(normal, pressed, vIn)
        setPadding(0, 0, 0, 0)
        // Клавиша занимает всю свою ячейку: между клавишами нет промежутков.
        layoutParams = LinearLayout.LayoutParams(0, dp(heightDp), weight)
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    feedback(v, fx)
                    pressAnim(v)
                    longPressed = false
                    if (instant) {
                        if ((style == Style.LETTER || style == Style.PLAIN) && label.length == 1) showPreview(v, label)
                        onClick()
                    }
                    if (alts.isNotEmpty()) {
                        activeLongs.add(longRunnable)
                        handler.postDelayed(longRunnable, 350)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (longPressed && alts.size > 1) {
                        val idx = ((e.rawX - altLeft) / altCellW).toInt().coerceIn(0, alts.size - 1)
                        if (idx != altSel) highlightAlt(idx)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    releaseAnim(v)
                    handler.removeCallbacks(longRunnable)
                    activeLongs.remove(longRunnable)
                    val chosen = if (longPressed) alts.getOrNull(altSel) else null
                    hidePreview(v)
                    if (longPressed) hideAlts()
                    if (chosen != null) {
                        type(chosen)
                    } else if (!instant && !longPressed) {
                        val inside = e.x >= 0f && e.x <= v.width.toFloat() &&
                            e.y >= 0f && e.y <= v.height.toFloat()
                        if (inside) onClick()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    releaseAnim(v)
                    handler.removeCallbacks(longRunnable)
                    activeLongs.remove(longRunnable)
                    hidePreview(v)
                    if (longPressed) hideAlts()
                }
            }
            true
        }
    }

    private fun keyBg(normal: Int, pressed: Int, vIn: Int) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), face(pressed, vIn, true))
        addState(intArrayOf(), face(normal, vIn))
    }

    // Видимая часть клавиши меньше ячейки: отступы рисуются внутри, а не снаружи.
    // В режиме «жидкого стекла» рисуется стеклянная клавиша, иначе плоская.
    private fun face(color: Int, vIn: Int, isPressed: Boolean = false): InsetDrawable {
        val inner: Drawable = if (glassMode && Color.alpha(color) != 0) {
            GlassDrawable(color, dp(10).toFloat(), night, isPressed, resources.displayMetrics.density * 1.25f)
        } else {
            GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(8).toFloat()
            }
        }
        return InsetDrawable(inner, dp(2), dp(vIn), dp(2), dp(vIn))
    }

    // «Жидкое» нажатие: клавиша слегка сжимается и пружинит обратно
    private fun pressAnim(v: View) {
        if (!glassMode) return
        v.animate().cancel()
        v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(60)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun releaseAnim(v: View) {
        if (!glassMode) {
            v.scaleX = 1f
            v.scaleY = 1f
            return
        }
        v.animate().cancel()
        v.animate().scaleX(1f).scaleY(1f).setDuration(240)
            .setInterpolator(OvershootInterpolator(3.2f)).start()
    }

    private fun toggleGlass() {
        glassMode = !glassMode
        try { prefs.edit().putBoolean("glass", glassMode).apply() } catch (_: Exception) { }
        applyBlur()
        build()
    }

    private fun row() = LinearLayout(this).apply {
        isMotionEventSplittingEnabled = true
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun spacer(weight: Float, forwardTo: View) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, dp(KEY_H), weight)
        setOnTouchListener { _, e -> forwardTo.dispatchTouchEvent(e); true }
    }

    // ---------- всплывающие подсказки над клавишей ----------

    private fun showPreview(v: View, label: String) {
        try {
            val vIn = dp(5)
            val sideIn = dp(2)
            val keyH = v.height - vIn * 2
            val headH = dp(54)
            val neck = dp(14)
            val w = (v.width - sideIn * 2 + dp(26)).coerceAtLeast(dp(54))
            val h = (headH - neck) + keyH
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            val keyL = loc[0] + sideIn
            val keyR = loc[0] + v.width - sideIn
            val screenW = resources.displayMetrics.widthPixels
            val x = ((keyL + keyR) / 2 - w / 2).coerceIn(0, screenW - w)
            val y = loc[1] + v.height - vIn - h
            var pw = previews[v]
            if (pw == null) {
                val tv = TextView(this).apply {
                    text = label
                    textSize = 30f
                    includeFontPadding = false
                    gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
                    setPadding(0, dp(9), 0, 0)
                    setTextColor(textColor)
                    background = BalloonDrawable(
                        if (glassMode) scaleAlpha(previewColor, 0.88f) else previewColor,
                        (keyL - x).toFloat(), (keyR - x).toFloat(),
                        headH.toFloat(), neck.toFloat(), dp(10).toFloat(),
                        glass = glassMode, dark = night
                    )
                }
                pw = PopupWindow(tv, w, h, false).apply {
                    isTouchable = false
                    isClippingEnabled = false
                }
                previews[v] = pw
            }
            if (!pw.isShowing) pw.showAtLocation(root, Gravity.NO_GRAVITY, x, y)
        } catch (_: Exception) {
        }
    }

    // Панель выбора запасных символов. Можно просто отпустить палец
    // (введётся первый) или сдвинуть палец на нужный символ.
    private fun showAlts(v: View, alts: List<String>) {
        if (alts.isEmpty()) return
        hideAlts()
        try {
            val cw = dp(44)
            val ch = dp(56)
            val pad = dp(4)
            val cells = alts.map { a ->
                TextView(this).apply {
                    text = a
                    textSize = 24f
                    gravity = Gravity.CENTER
                    setTextColor(textColor)
                    layoutParams = LinearLayout.LayoutParams(cw, ch)
                }
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = GradientDrawable().apply {
                    setColor(previewColor)
                    cornerRadius = dp(12).toFloat()
                }
                setPadding(pad, pad, pad, pad)
                cells.forEach { addView(it) }
            }
            val totalW = cw * alts.size + pad * 2
            val totalH = ch + pad * 2
            val pw = PopupWindow(box, totalW, totalH, false).apply {
                isTouchable = false
                isClippingEnabled = false
                elevation = dp(6).toFloat()
            }
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            val screenW = resources.displayMetrics.widthPixels
            val x = (loc[0] + v.width / 2 - totalW / 2).coerceIn(0, screenW - totalW)
            val y = loc[1] - totalH + dp(6)
            pw.showAtLocation(root, Gravity.NO_GRAVITY, x, y)
            altPopup = pw
            altCells = cells
            altLeft = x + pad
            altCellW = cw
            highlightAlt(0)
        } catch (_: Exception) {
        }
    }

    private fun highlightAlt(index: Int) {
        altSel = index
        altCells.forEachIndexed { i, tv ->
            if (i == index) {
                tv.background = GradientDrawable().apply {
                    setColor(accentColor)
                    cornerRadius = dp(8).toFloat()
                }
                tv.setTextColor(Color.WHITE)
            } else {
                tv.background = null
                tv.setTextColor(textColor)
            }
        }
    }

    // v == null: убрать все пузыри; иначе только пузырь этой клавиши
    private fun hidePreview(v: View? = null) {
        try {
            if (v != null) {
                previews[v]?.dismiss()
            } else {
                previews.values.forEach { it.dismiss() }
                previews.clear()
                hideAlts()
            }
        } catch (_: Exception) {
        }
    }

    private fun hideAlts() {
        try { altPopup?.dismiss() } catch (_: Exception) { }
        altPopup = null
        altCells = emptyList()
        altSel = 0
    }

    // ---------- буфер обмена ----------

    private fun currentClipText(): String? = try {
        val clip = clipboard.primaryClip
        if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString() else null
    } catch (_: Exception) {
        null
    }

    // fromListener = true: пользователь скопировал что-то новое.
    // Удалённую или отредактированную запись не возвращаем при старте клавиатуры.
    private fun rememberClip(fromListener: Boolean) {
        val t = currentClipText() ?: return
        if (t.isBlank()) return
        if (fromListener) blockedClip = null
        else if (t == blockedClip) return
        clipHistory.remove(t)
        clipHistory.add(0, t)
        while (clipHistory.size > 20) clipHistory.removeAt(clipHistory.size - 1)
    }

    private fun toast(ru: String, en: String) {
        Toast.makeText(this, if (russian) ru else en, Toast.LENGTH_SHORT).show()
    }

    private fun copySelected(): Boolean {
        val sel = currentInputConnection?.getSelectedText(0)
        if (sel == null || sel.isEmpty()) {
            toast("Сначала выдели текст", "Select some text first")
            return false
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("text", sel))
        rememberClip(true)
        if (Build.VERSION.SDK_INT < 33) toast("Скопировано", "Copied")
        return true
    }

    private fun cutSelected() {
        if (copySelected()) currentInputConnection?.commitText("", 1)
    }

    private fun pasteClip() {
        val t = currentClipText()
        if (t.isNullOrEmpty()) toast("Буфер обмена пуст", "Clipboard is empty") else type(t)
    }

    private fun selectAll() {
        currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
    }

    private fun deleteClip(index: Int) {
        val t = clipHistory.getOrNull(index) ?: return
        if (t == currentClipText()) blockedClip = t
        clipHistory.removeAt(index)
        build()
    }

    private fun startEdit(index: Int) {
        val t = clipHistory.getOrNull(index) ?: return
        editIndex = index
        editBuf.setLength(0)
        editBuf.append(t)
        layer = Layer.LETTERS
        build()
    }

    private fun finishEdit(save: Boolean) {
        val i = editIndex
        if (save && i in clipHistory.indices) {
            val old = clipHistory[i]
            val newText = editBuf.toString()
            if (old == currentClipText()) blockedClip = old
            if (newText.isBlank()) clipHistory.removeAt(i) else clipHistory[i] = newText
        }
        editIndex = -1
        editBuf.setLength(0)
        layer = Layer.CLIP
        build()
    }

    private fun refreshEdit() {
        editView?.text = editBuf.toString().replace("\n", "↵") + "▏"
    }

    // ---------- действия ----------

    private fun onShift() {
        val now = System.currentTimeMillis()
        shiftState = when {
            shiftState == 0 -> 1
            now - lastShiftTap < 400 -> 2
            else -> 0
        }
        lastShiftTap = now
        build()
    }

    private fun feedback(v: View, fx: Int = AudioManager.FX_KEYPRESS_STANDARD) {
        @Suppress("DEPRECATION")
        v.performHapticFeedback(
            HapticFeedbackConstants.KEYBOARD_TAP,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
        audio.playSoundEffect(fx)
    }

    // Текст идёт в поле ввода, а в режиме редактирования записи, в её буфер
    private fun type(text: String) {
        if (editing) {
            editBuf.append(text)
            refreshEdit()
        } else {
            currentInputConnection?.commitText(text, 1)
        }
    }

    // Двойной пробел после слова ставит точку и пробел
    private fun typeSpace() {
        val now = System.currentTimeMillis()
        if (!editing && now - lastSpaceTime < 500) {
            val ic = currentInputConnection
            val before = ic?.getTextBeforeCursor(2, 0)
            if (ic != null && before != null && before.length == 2 &&
                before[1] == ' ' && before[0].isLetterOrDigit()
            ) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                lastSpaceTime = 0L
                return
            }
        }
        lastSpaceTime = now
        type(" ")
    }

    // Проверка, что последним в тексте стоит символ именно этой клавиши
    // (при печати двумя пальцами рядом может быть уже другая буква)
    private fun lastCharIs(sym: String): Boolean {
        if (editing) return editBuf.endsWith(sym)
        val before = currentInputConnection?.getTextBeforeCursor(sym.length, 0) ?: return false
        return before.toString() == sym
    }

    private fun deleteOne() {
        if (editing) {
            if (editBuf.isNotEmpty()) editBuf.deleteCharAt(editBuf.length - 1)
            refreshEdit()
            return
        }
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)
        if (sel != null && sel.isNotEmpty()) ic.commitText("", 1)
        else ic.deleteSurroundingText(1, 0)
    }

    private fun enter() {
        if (editing) {
            type("\n")
            return
        }
        val ic = currentInputConnection ?: return
        val opts = currentInputEditorInfo?.imeOptions ?: 0
        val action = opts and EditorInfo.IME_MASK_ACTION
        if ((opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0 &&
            action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            ic.performEditorAction(action)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
