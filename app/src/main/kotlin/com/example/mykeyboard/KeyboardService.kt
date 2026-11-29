package com.example.mykeyboard

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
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

class KeyboardService : InputMethodService() {

    private enum class Layer { LETTERS, NUMBERS, SYMBOLS }

    private var layer = Layer.LETTERS
    private var russian = true
    private var shiftState = 0 // 0 выкл, 1 одна заглавная, 2 Caps Lock
    private var lastShiftTap = 0L
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    private var bgColor = 0
    private var keyColor = 0
    private var specialColor = 0
    private var shadowColor = 0
    private var textColor = 0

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
            setPadding(dp(3), dp(6), dp(3), dp(10))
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
        if (night) {
            bgColor = Color.parseColor("#2B2B2D")
            keyColor = Color.parseColor("#6A6A6C")
            specialColor = Color.parseColor("#454547")
            shadowColor = Color.parseColor("#0E0E0F")
            textColor = Color.WHITE
        } else {
            bgColor = Color.parseColor("#D2D5DB")
            keyColor = Color.WHITE
            specialColor = Color.parseColor("#AEB3BE")
            shadowColor = Color.parseColor("#898A8D")
            textColor = Color.BLACK
        }
        if (supportsBlur()) {
            bgColor = Color.argb(150, Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor))
        }
    }

    // ---------- раскладки ----------

    private fun build() {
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
            addView(key(label, 1.5f, shiftState == 0, 20f) { onShift() })
            rows[2].forEach { addView(letterKey(it)) }
            addView(backspace(1.5f))
        })
    }

    private fun buildPunct(rows: List<String>, toggleLabel: String, toggleTo: Layer) {
        root.addView(row().apply { rows[0].forEach { addView(symbolKey(it, 1f)) } })
        root.addView(row().apply { rows[1].forEach { addView(symbolKey(it, 1f)) } })
        root.addView(row().apply {
            addView(key(toggleLabel, 1.5f, true, 16f) { layer = toggleTo; build() })
            rows[2].forEach { addView(symbolKey(it, 1.4f)) }
            addView(backspace(1.5f))
        })
    }

    private fun bottomRow() = row().apply {
        val spaceLabel = if (russian) "пробел" else "space"
        if (layer == Layer.LETTERS) {
            addView(key("123", 2f, true, 16f) { layer = Layer.NUMBERS; build() })
            addView(key("🌐", 1.5f, true, 18f) { russian = !russian; shiftState = 0; build() })
            addView(key(spaceLabel, 4.5f, false, 16f) { type(" ") })
        } else {
            addView(key(if (russian) "АБВ" else "ABC", 2f, true, 16f) { layer = Layer.LETTERS; build() })
            addView(key(spaceLabel, 6f, false, 16f) { type(" ") })
        }
        addView(key("⏎", 2f, true, 20f) { enter() })
    }

    private fun letterRow(chars: String, pad: Float) = row().apply {
        if (pad > 0f) addView(spacer(pad))
        chars.forEach { addView(letterKey(it)) }
        if (pad > 0f) addView(spacer(pad))
    }

    // ---------- клавиши ----------

    private fun letterKey(c: Char): Button {
        val t = if (shiftState != 0) c.uppercaseChar().toString() else c.toString()
        return key(t, 1f, false, 22f) {
            type(t)
            if (shiftState == 1) { shiftState = 0; build() }
        }
    }

    private fun symbolKey(c: Char, weight: Float) =
        key(c.toString(), weight, false, 22f) { type(c.toString()) }

    private fun backspace(weight: Float): Button {
        val b = key("⌫", weight, true, 20f) { }
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    feedback(v)
                    deleteOne()
                    handler.postDelayed(repeatDelete, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    handler.removeCallbacks(repeatDelete)
            }
            false
        }
        return b
    }

    private fun key(
        label: String,
        weight: Float,
        special: Boolean,
        size: Float = 22f,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = size
        setTextColor(textColor)
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(0, 0, 0, 0)
        val normal = if (special) specialColor else keyColor
        val pressed = if (special) keyColor else specialColor
        background = keyBg(normal, pressed)
        layoutParams = LinearLayout.LayoutParams(0, dp(50), weight).apply {
            setMargins(dp(3), dp(5), dp(3), dp(5))
        }
        setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) feedback(v)
            false
        }
        setOnClickListener { onClick() }
    }

    private fun keyBg(normal: Int, pressed: Int) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), face(pressed))
        addState(intArrayOf(), face(normal))
    }

    private fun face(color: Int): LayerDrawable {
        val r = dp(5).toFloat()
        val shadow = GradientDrawable().apply { setColor(shadowColor); cornerRadius = r }
        val top = GradientDrawable().apply { setColor(color); cornerRadius = r }
        return LayerDrawable(arrayOf(shadow, top)).apply { setLayerInset(1, 0, 0, 0, dp(1)) }
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun spacer(weight: Float) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, 1, weight)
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
