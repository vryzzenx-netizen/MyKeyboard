package com.example.mykeyboard

import android.content.ClipData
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
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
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
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

// ============================================================
//  Значки (рисуются кодом, отдельные файлы не нужны)
// ============================================================

internal enum class Ic { COPY, CUT, PASTE, SELECT_ALL, HISTORY, EDIT, TRASH, CHECK, CLOSE }

internal class IconDrawable(private val kind: Ic, color: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.9f
        this.color = color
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
        }
        c.restore()
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { p.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// Кнопка, которая умеет рисовать значок строго по центру
internal class IconButton(context: Context) : Button(context) {
    var icon: Drawable? = null
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = icon ?: return
        val s = (22 * resources.displayMetrics.density).toInt()
        val l = (width - s) / 2
        val t = (height - s) / 2
        d.setBounds(l, t, l + s, t + s)
        d.draw(canvas)
    }
}

// ============================================================
//  Клавиатура
// ============================================================

class KeyboardService : InputMethodService() {

    private enum class Layer { LETTERS, NUMBERS, SYMBOLS, CLIP }
    private enum class Style { LETTER, SPECIAL, ACCENT }

    private companion object {
        const val KEY_H = 52   // высота ряда клавиш, dp
        const val BAR_H = 40   // высота верхней панели, dp
    }

    private var layer = Layer.LETTERS
    private var russian = true
    private var shiftState = 0 // 0 выкл, 1 одна заглавная, 2 Caps Lock
    private var lastShiftTap = 0L
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var preview: PopupWindow? = null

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

    // цвета
    private var bgColor = 0
    private var keyColor = 0
    private var specialColor = 0
    private var textColor = 0
    private var pressedLetter = 0
    private var pressedSpecial = 0
    private var previewColor = 0
    private val accentColor = Color.parseColor("#0A84FF")
    private val pressedAccent = Color.parseColor("#0069D9")

    private val ruRows = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val enRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val symbolRows = listOf("[]{}#%^*+=", "_\\|~<>€£¥•", ".,?!'")

    private val repeatDelete = object : Runnable {
        override fun run() {
            deleteOne()
            handler.postDelayed(this, 50)
        }
    }

    override fun onCreate() {
        super.onCreate()
        try { clipboard.addPrimaryClipChangedListener(clipListener) } catch (_: Exception) { }
    }

    override fun onDestroy() {
        try { clipboard.removePrimaryClipChangedListener(clipListener) } catch (_: Exception) { }
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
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
        if (::root.isInitialized) build()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        hidePreview()
        handler.removeCallbacksAndMessages(null)
    }

    // ---------- размытие фона (Android 12+) ----------

    private fun supportsBlur(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (getSystemService(WINDOW_SERVICE) as WindowManager).isCrossWindowBlurEnabled

    private fun applyBlur() {
        if (!supportsBlur()) return
        val w = window?.window ?: return
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.setBackgroundBlurRadius(90)
    }

    // ---------- тема ----------

    private fun updateTheme() {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val blur = supportsBlur()
        fun c(hex: String, alpha: Int): Int {
            val base = Color.parseColor(hex)
            return if (blur) Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base)) else base
        }
        if (night) {
            bgColor = c("#1C1C1E", 150)
            keyColor = c("#4A4A4D", 225)
            specialColor = c("#2E2E31", 215)
            textColor = Color.WHITE
            pressedLetter = Color.parseColor("#6E6E72")
            pressedSpecial = Color.parseColor("#4A4A4D")
            previewColor = Color.parseColor("#6E6E72")
        } else {
            bgColor = c("#D2D5DB", 150)
            keyColor = c("#FFFFFF", 235)
            specialColor = c("#B4B9C4", 215)
            textColor = Color.BLACK
            pressedLetter = Color.parseColor("#B4B9C4")
            pressedSpecial = Color.WHITE
            previewColor = Color.WHITE
        }
    }

    // ---------- раскладки ----------

    private fun build() {
        hidePreview()
        updateTheme()
        root.setBackgroundColor(bgColor)
        root.removeAllViews()
        editView = null

        // Панель буфера обмена: только на цифрах/символах/в истории
        if (editing) root.addView(editBar())
        else if (layer != Layer.LETTERS) root.addView(toolbar())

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
        }
        root.addView(bottomRow())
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
            val label = when (shiftState) { 0 -> "⇧"; 1 -> "⬆"; else -> "⇪" }
            val st = if (shiftState == 0) Style.SPECIAL else Style.LETTER
            addView(key(label, 1.5f, st, 20f) { onShift() })
            rows[2].forEach { addView(letterKey(it)) }
            addView(backspace(1.5f))
        })
    }

    private fun buildPunct(rows: List<String>, toggleLabel: String, toggleTo: Layer) {
        root.addView(row().apply { rows[0].forEach { addView(symbolKey(it, 1f)) } })
        root.addView(row().apply { rows[1].forEach { addView(symbolKey(it, 1f)) } })
        root.addView(row().apply {
            addView(key(toggleLabel, 1.5f, Style.SPECIAL, 16f) { layer = toggleTo; build() })
            rows[2].forEach { addView(symbolKey(it, 1.4f)) }
            addView(backspace(1.5f))
        })
    }

    // История буфера: прокручиваемый список. Нажатие на текст вставляет его,
    // карандаш редактирует, корзина удаляет.
    private fun buildClip() {
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(KEY_H * 3)
            )
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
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

    private fun bottomRow() = row().apply {
        val spaceLabel = if (russian) "пробел" else "space"
        if (layer == Layer.LETTERS) {
            addView(key("123", 1.6f, Style.SPECIAL, 16f) { layer = Layer.NUMBERS; build() })
            addView(key("🌐", 1.2f, Style.SPECIAL, 18f) { russian = !russian; shiftState = 0; build() })
            addView(key(spaceLabel, 4.6f, Style.LETTER, 16f, true) { type(" ") })
            // Одна клавиша: касание даёт «?», удержание даёт «!»
            addView(key("?", 1f, Style.LETTER, 22f, altLabel = "!", onLong = { type("!") }) { type("?") })
            addView(key("↵", 1.6f, Style.ACCENT, 22f) { enter() })
        } else {
            addView(key(if (russian) "АБВ" else "ABC", 2f, Style.SPECIAL, 16f) { layer = Layer.LETTERS; build() })
            addView(key(spaceLabel, 6f, Style.LETTER, 16f, true) { type(" ") })
            addView(key("↵", 2f, Style.ACCENT, 22f) { enter() })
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
        val t = if (shiftState != 0) c.uppercaseChar().toString() else c.toString()
        return key(t, 1f, Style.LETTER, 22f, true) {
            type(t)
            if (shiftState == 1) {
                shiftState = 0
                handler.postDelayed({ build() }, 150)
            }
        }
    }

    private fun symbolKey(c: Char, weight: Float) =
        key(c.toString(), weight, Style.LETTER, 22f, true) { type(c.toString()) }

    private fun backspace(weight: Float): Button {
        val b = key("⌫", weight, Style.SPECIAL, 20f) { }
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    feedback(v)
                    deleteOne()
                    handler.postDelayed(repeatDelete, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    handler.removeCallbacks(repeatDelete)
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
        onClick: () -> Unit
    ): IconButton {
        val b = key("", weight, style, 14f, false, heightDp) { onClick() }
        b.icon = IconDrawable(kind, if (style == Style.ACCENT) Color.WHITE else textColor)
        return b
    }

    // instant = true: символ вводится в момент касания (быстро и без промахов).
    // instant = false: действие срабатывает при отпускании (для переключателей).
    // altLabel/onLong: удержание клавиши (≈0,35 с) даёт запасной символ.
    private fun key(
        label: String,
        weight: Float,
        style: Style,
        size: Float = 22f,
        instant: Boolean = false,
        heightDp: Int = KEY_H,
        altLabel: String? = null,
        onLong: (() -> Unit)? = null,
        onClick: () -> Unit
    ): IconButton = IconButton(this).apply {
        val btn = this
        var longPressed = false
        val longRunnable = Runnable {
            longPressed = true
            feedback(btn)
            if (altLabel != null) showPreview(btn, altLabel)
        }
        text = label
        isAllCaps = false
        textSize = size
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (style == Style.ACCENT) Color.WHITE else textColor)
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        val normal = when (style) {
            Style.LETTER -> keyColor
            Style.SPECIAL -> specialColor
            Style.ACCENT -> accentColor
        }
        val pressed = when (style) {
            Style.LETTER -> pressedLetter
            Style.SPECIAL -> pressedSpecial
            Style.ACCENT -> pressedAccent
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
                    feedback(v)
                    longPressed = false
                    if (instant) {
                        if (style == Style.LETTER && label.length == 1) showPreview(v, label)
                        onClick()
                    } else if (altLabel != null) {
                        showPreview(v, label)
                        handler.postDelayed(longRunnable, 350)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    handler.removeCallbacks(longRunnable)
                    hidePreview()
                    val inside = e.x >= 0f && e.x <= v.width.toFloat() &&
                        e.y >= 0f && e.y <= v.height.toFloat()
                    if (!instant && inside) {
                        if (longPressed && onLong != null) onLong() else onClick()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    handler.removeCallbacks(longRunnable)
                    hidePreview()
                }
            }
            true
        }
    }

    private fun keyBg(normal: Int, pressed: Int, vIn: Int) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), face(pressed, vIn))
        addState(intArrayOf(), face(normal, vIn))
    }

    // Видимая часть клавиши меньше ячейки: отступы рисуются внутри, а не снаружи.
    private fun face(color: Int, vIn: Int) = InsetDrawable(
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(8).toFloat()
        },
        dp(3), dp(vIn), dp(3), dp(vIn)
    )

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun spacer(weight: Float, forwardTo: View) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, dp(KEY_H), weight)
        setOnTouchListener { _, e -> forwardTo.dispatchTouchEvent(e); true }
    }

    // ---------- всплывающая буква над клавишей ----------

    private fun showPreview(v: View, label: String) {
        hidePreview()
        try {
            val w = dp(54)
            val h = dp(64)
            val tv = TextView(this).apply {
                text = label
                textSize = 30f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                background = GradientDrawable().apply {
                    setColor(previewColor)
                    cornerRadius = dp(12).toFloat()
                }
            }
            val pw = PopupWindow(tv, w, h, false).apply {
                isTouchable = false
                isClippingEnabled = false
                elevation = dp(6).toFloat()
            }
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            val screenW = resources.displayMetrics.widthPixels
            val x = (loc[0] + v.width / 2 - w / 2).coerceIn(0, screenW - w)
            val y = loc[1] - h + dp(6)
            pw.showAtLocation(root, Gravity.NO_GRAVITY, x, y)
            preview = pw
        } catch (_: Exception) {
        }
    }

    private fun hidePreview() {
        try { preview?.dismiss() } catch (_: Exception) { }
        preview = null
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

    private fun feedback(v: View) {
        @Suppress("DEPRECATION")
        v.performHapticFeedback(
            HapticFeedbackConstants.KEYBOARD_TAP,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
        (getSystemService(AUDIO_SERVICE) as AudioManager)
            .playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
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