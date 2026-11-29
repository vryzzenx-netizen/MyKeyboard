package com.example.mykeyboard

import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout

class KeyboardService : InputMethodService() {

    private var russian = true
    private var shift = false
    private lateinit var root: LinearLayout

    private val ruRows = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val enRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#202124"))
            setPadding(dp(3), dp(6), dp(3), dp(6))
        }
        build()
        return root
    }

    private fun build() {
        root.removeAllViews()
        val rows = if (russian) ruRows else enRows

        root.addView(row().apply { rows[0].forEach { addView(letter(it)) } })
        root.addView(row().apply { rows[1].forEach { addView(letter(it)) } })
        root.addView(row().apply {
            addView(key(if (shift) "⬆" else "⇧", 1.5f) { shift = !shift; build() })
            rows[2].forEach { addView(letter(it)) }
            addView(key("⌫", 1.5f) { currentInputConnection?.deleteSurroundingText(1, 0) })
        })
        root.addView(row().apply {
            addView(key(if (russian) "RU" else "EN", 1.5f) { russian = !russian; build() })
            addView(key(",", 1f) { type(",") })
            addView(key("пробел", 5f) { type(" ") })
            addView(key(".", 1f) { type(".") })
            addView(key("⏎", 1.5f) { enter() })
        })
    }

    private fun letter(c: Char): Button {
        val text = if (shift) c.uppercaseChar().toString() else c.toString()
        return key(text, 1f) {
            type(text)
            if (shift) { shift = false; build() }
        }
    }

    private fun type(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun key(label: String, weight: Float, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 18f
        typeface = Typeface.DEFAULT
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.parseColor("#3C4043"))
        layoutParams = LinearLayout.LayoutParams(0, dp(48), weight).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        }
        setPadding(0, 0, 0, 0)
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}