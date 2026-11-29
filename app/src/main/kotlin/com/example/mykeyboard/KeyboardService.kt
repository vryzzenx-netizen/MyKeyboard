package com.example.mykeyboard

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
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
import android.widget.TextView

class KeyboardService : InputMethodService() {

    private enum class Layer { LETTERS, NUMBERS, SYMBOLS }
    private enum class Style { LETTER, SPECIAL, ACCENT }

    private var layer = Layer.LETTERS
    private var russian = true
    private var shiftState = 0 // 0 выкл, 1 одна заглавная, 2 Caps Lock
    private var lastShiftTap = 0L
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var preview: PopupWindow? = null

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
        }
        root.addView(bottomRow())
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

    private fun bottomRow() = row().apply {
        val spaceLabel = if (russian) "пробел" else "space"
        if (layer == Layer.LETTERS) {
            addView(key("123", 2f, Style.SPECIAL, 16f) { layer = Layer.NUMBERS; build() })
            addView(key("🌐", 1.5f, Style.SPECIAL, 18f) { russian = !russian; shiftState = 0; build() })
            addView(key(spaceLabel, 4.5f, Style.LETTER, 16f, true) { type(" ") })
        } else {
            addView(key(if (russian) "АБВ" else "ABC", 2f, Style.SPECIAL, 16f) { layer = Layer.LETTERS; build() })
            addView(key(spaceLabel, 6f, Style.LETTER, 16f, true) { type(" ") })
        }
        addView(key("↵", 2f, Style.ACCENT, 22f) { enter() })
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

    // instant = true: символ вводится в момент касания (быстро и без промахов).
    // instant = false: действие срабатывает при отпускании (для переключателей).
    private fun key(
        label: String,
        weight: Float,
        style: Style,
        size: Float = 22f,
        instant: Boolean = false,
        onClick: () -> Unit
    ): Button = Button(this).apply {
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
        setPadding(0, 0, 0, 0)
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
        background = keyBg(normal, pressed)
        // Клавиша занимает всю свою ячейку: между клавишами нет промежутков.
        layoutParams = LinearLayout.LayoutParams(0, dp(56), weight)
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    feedback(v)
                    if (instant) {
                        if (style == Style.LETTER && label.length == 1) showPreview(v, label)
                        onClick()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    hidePreview()
                    val inside = e.x >= 0f && e.x <= v.width.toFloat() &&
                        e.y >= 0f && e.y <= v.height.toFloat()
                    if (!instant && inside) onClick()
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    hidePreview()
                }
            }
            true
        }
    }

    private fun keyBg(normal: Int, pressed: Int) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), face(pressed))
        addState(intArrayOf(), face(normal))
    }

    // Видимая часть клавиши меньше ячейки: отступы рисуются внутри, а не снаружи.
    private fun face(color: Int) = InsetDrawable(
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(8).toFloat()
        },
        dp(3), dp(5), dp(3), dp(5)
    )

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun spacer(weight: Float, forwardTo: View) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, dp(56), weight)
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
        try {
            preview?.dismiss()
        } catch (_: Exception) {
        }
        preview = null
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

    private fun type(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun deleteOne() {
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)
        if (sel != null && sel.isNotEmpty()) ic.commitText("", 1)
        else ic.deleteSurroundingText(1, 0)
    }

    private fun enter() {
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