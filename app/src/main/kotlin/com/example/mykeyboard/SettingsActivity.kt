package com.example.mykeyboard

import android.app.Activity
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

// Окно настроек клавиатуры на весь экран
class SettingsActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var fxView: ParticleView

    private var dark = true
    private var bg = 0
    private var card = 0
    private var textC = 0
    private var subC = 0
    private var lineC = 0
    private val accent = Color.parseColor("#0A84FF")
    private var lastMove = 0L

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("keyboard_prefs", MODE_PRIVATE)
        render()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    private fun render() {
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        dark = when (prefs.getInt("theme", 0)) { 1 -> false; 2 -> true; else -> systemDark }
        if (dark) {
            bg = Color.parseColor("#0E0E10")
            card = Color.parseColor("#1C1C1F")
            textC = Color.WHITE
            subC = Color.parseColor("#9A9AA2")
            lineC = Color.parseColor("#2C2C30")
        } else {
            bg = Color.parseColor("#F2F2F7")
            card = Color.WHITE
            textC = Color.BLACK
            subC = Color.parseColor("#6C6C70")
            lineC = Color.parseColor("#E3E3E8")
        }
        try {
            window.statusBarColor = bg
            window.navigationBarColor = bg
            var flags = 0
            if (!dark) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                if (Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            window.decorView.systemUiVisibility = flags
        } catch (_: Exception) {
        }
        setContentView(buildUi())
    }

    // ---------------- интерфейс ----------------

    private fun buildUi(): View {
        val frame = FrameLayout(this)
        frame.setBackgroundColor(bg)

        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(8), dp(16), dp(48))
        scroll.addView(col)
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        // слой частиц поверх всего окна; касания он не перехватывает
        fxView = ParticleView(this)
        frame.addView(fxView, FrameLayout.LayoutParams(MATCH, MATCH))

        col.addView(header())
        col.addView(tester())

        col.addView(
            section(
                "Внешний вид",
                switchRow(
                    "Liquid Glass",
                    "Стеклянные клавиши с преломлением и бликами. Нужен Android 13 или новее",
                    prefs.getBoolean("glass", true)
                ) { on, _ -> prefs.edit().putBoolean("glass", on).apply() },
                segRow("Тема", listOf("Авто", "Светлая", "Тёмная"), "theme", 0, false) { render() },
                segRow("Высота клавиатуры", listOf("Низкая", "Средняя", "Высокая"), "height", 1, false, null)
            )
        )

        val fxRows = ArrayList<View>()
        fxRows.add(effectRow("✨", "Искры", "Яркие искры разлетаются во все стороны", Fx.SPARKS))
        fxRows.add(effectRow("🎉", "Конфетти", "Разноцветные кусочки взлетают и падают", Fx.CONFETTI))
        fxRows.add(effectRow("🫧", "Пузыри", "Лёгкие пузырьки поднимаются вверх", Fx.BUBBLES))
        fxRows.add(effectRow("🌊", "Волна", "От клавиши расходятся круги", Fx.RIPPLE))
        fxRows.add(effectRow("⭐", "Звёзды", "Вращающиеся звёзды разлетаются", Fx.STARS))
        fxRows.add(effectRow("💖", "Сердечки", "Сердца плавно плывут вверх", Fx.HEARTS))
        fxRows.add(effectRow("🔥", "Огонь", "Горячие искорки поднимаются столбом", Fx.EMBERS))
        fxRows.add(effectRow("💡", "Неон", "Мягкая цветная вспышка под пальцем", Fx.GLOW))
        fxRows.add(effectRow("👻", "Улетающая буква", "Напечатанная буква поднимается и тает", Fx.GHOST))
        fxRows.add(segRow("Сила эффектов", listOf("Лёгкие", "Средние", "Мощные"), "fx_power", 1, false, null))
        fxRows.add(segRow("Цвет частиц", listOf("Авто", "Белый", "Радуга", "Синий"), "fx_color", 0, false, null))
        col.addView(section("Эффекты печатания", *fxRows.toTypedArray()))

        col.addView(
            section(
                "Отклик",
                segRow(
                    "Вибрация",
                    listOf("Системная", "Мягкая", "Нежная", "Чёткая", "Выкл."), "hap", 1, true, null
                ),
                switchRow("Звук нажатий", null, prefs.getBoolean("sound", true)) { on, _ ->
                    prefs.edit().putBoolean("sound", on).apply()
                }
            )
        )

        col.addView(
            section(
                "Ввод",
                switchRow(
                    "Буква над клавишей",
                    "Пузырь с крупной буквой при нажатии",
                    prefs.getBoolean("preview", true)
                ) { on, _ -> prefs.edit().putBoolean("preview", on).apply() },
                switchRow(
                    "Двойной пробел",
                    "Ставит точку и пробел",
                    prefs.getBoolean("dblspace", true)
                ) { on, _ -> prefs.edit().putBoolean("dblspace", on).apply() }
            )
        )

        val reset = label("Сбросить настройки", 15f, Color.parseColor("#FF453A"), true)
        reset.gravity = Gravity.CENTER
        reset.background = round(card, 14)
        reset.setPadding(0, dp(14), 0, dp(14))
        val rp = LinearLayout.LayoutParams(MATCH, WRAP)
        rp.topMargin = dp(22)
        reset.layoutParams = rp
        reset.setOnClickListener {
            prefs.edit().clear().apply()
            render()
        }
        col.addView(reset)
        return frame
    }

    private fun header(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(8), 0, dp(4))
        val back = label("‹", 36f, textC, false)
        back.setPadding(dp(6), 0, dp(14), dp(4))
        back.setOnClickListener { finish() }
        row.addView(back)
        row.addView(label("Настройки клавиатуры", 22f, textC, true))
        return row
    }

    // Площадка для проверки эффектов
    private fun tester(): View {
        val box = FrameLayout(this)
        val g = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#5E5CE6"), Color.parseColor("#0A84FF"), Color.parseColor("#64D2FF"))
        )
        g.cornerRadius = dp(22).toFloat()
        box.background = g
        val lp = LinearLayout.LayoutParams(MATCH, dp(150))
        lp.topMargin = dp(8)
        box.layoutParams = lp
        val t = label("Коснись и води пальцем,\nчтобы попробовать эффекты", 16f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        box.addView(t, FrameLayout.LayoutParams(MATCH, MATCH))
        box.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    if (prefs.getInt("fx_mask", 0) == 0) {
                        Toast.makeText(this, "Сначала включи эффекты ниже", Toast.LENGTH_SHORT).show()
                    }
                    spawnAt(e.rawX, e.rawY)
                }
                MotionEvent.ACTION_MOVE -> {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastMove > 70) {
                        lastMove = now
                        spawnAt(e.rawX, e.rawY)
                    }
                }
            }
            true
        }
        return box
    }

    private fun spawnAt(rawX: Float, rawY: Float) {
        val mask = prefs.getInt("fx_mask", 0)
        if (mask == 0) return
        val f = IntArray(2)
        fxView.getLocationOnScreen(f)
        fxView.spawn(
            mask, prefs.getInt("fx_power", 1), prefs.getInt("fx_color", 0), accent,
            rawX - f[0], rawY - f[1], randomLetter()
        )
    }

    private fun randomLetter(): String = "ЙЦУКЕНГШАБВQWERTY".random().toString()

    // ---------------- элементы ----------------

    private fun round(color: Int, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = size
        tv.setTextColor(color)
        if (bold) tv.typeface = Typeface.DEFAULT_BOLD
        return tv
    }

    private fun section(title: String, vararg rows: View): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.topMargin = dp(18)
        box.layoutParams = lp
        val head = label(title.uppercase(), 12f, subC, true)
        head.setPadding(dp(6), 0, 0, dp(8))
        box.addView(head)
        val cardView = LinearLayout(this)
        cardView.orientation = LinearLayout.VERTICAL
        cardView.background = round(card, 18)
        rows.forEachIndexed { i, r ->
            if (i > 0) {
                val line = View(this)
                line.setBackgroundColor(lineC)
                val llp = LinearLayout.LayoutParams(MATCH, 1)
                llp.leftMargin = dp(16)
                line.layoutParams = llp
                cardView.addView(line)
            }
            cardView.addView(r)
        }
        box.addView(cardView)
        return box
    }

    private fun switchRow(
        title: String,
        sub: String?,
        checked: Boolean,
        onChange: (Boolean, View) -> Unit
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(12), dp(12), dp(12))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        texts.addView(label(title, 16f, textC, false))
        if (sub != null) {
            val st = label(sub, 12.5f, subC, false)
            st.setPadding(0, dp(2), dp(8), 0)
            texts.addView(st)
        }

        val sw = Switch(this)
        sw.isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(Color.WHITE, Color.parseColor("#C7C7CC")))
        sw.trackTintList = ColorStateList(states, intArrayOf(accent, Color.parseColor("#8E8E93")))
        sw.setOnCheckedChangeListener { _, on -> onChange(on, sw) }
        row.setOnClickListener { sw.toggle() }

        row.addView(texts)
        row.addView(sw)
        return row
    }

    private fun effectRow(icon: String, title: String, sub: String, bit: Int): View {
        val mask = prefs.getInt("fx_mask", 0)
        return switchRow("$icon  $title", sub, (mask and bit) != 0) { on, anchor ->
            val cur = prefs.getInt("fx_mask", 0)
            val next = if (on) (cur or bit) else (cur and bit.inv())
            prefs.edit().putInt("fx_mask", next).apply()
            if (on) demo(bit, anchor)
        }
    }

    // Короткая демонстрация эффекта прямо у переключателя
    private fun demo(mask: Int, anchor: View) {
        val a = IntArray(2)
        anchor.getLocationOnScreen(a)
        val f = IntArray(2)
        fxView.getLocationOnScreen(f)
        fxView.spawn(
            mask, prefs.getInt("fx_power", 1), prefs.getInt("fx_color", 0), accent,
            a[0] + anchor.width / 2f - f[0], a[1] + anchor.height / 2f - f[1], randomLetter()
        )
    }

    private fun segRow(
        title: String,
        options: List<String>,
        key: String,
        def: Int,
        small: Boolean,
        after: (() -> Unit)?
    ): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(16), dp(12), dp(16), dp(14))
        val t = label(title, 16f, textC, false)
        t.setPadding(0, 0, 0, dp(10))
        wrap.addView(t)

        val seg = LinearLayout(this)
        seg.orientation = LinearLayout.HORIZONTAL
        seg.background = round(lineC, 12)
        seg.setPadding(dp(3), dp(3), dp(3), dp(3))

        val items = ArrayList<TextView>()
        options.forEach { o ->
            val tv = TextView(this)
            tv.text = o
            tv.gravity = Gravity.CENTER
            tv.textSize = if (small) 11.5f else 13f
            tv.maxLines = 1
            tv.layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            items.add(tv)
            seg.addView(tv)
        }

        fun paint(sel: Int) {
            items.forEachIndexed { i, tv ->
                if (i == sel) {
                    tv.background = round(accent, 10)
                    tv.setTextColor(Color.WHITE)
                } else {
                    tv.background = null
                    tv.setTextColor(textC)
                }
            }
        }
        paint(prefs.getInt(key, def))
        items.forEachIndexed { i, tv ->
            tv.setOnClickListener {
                prefs.edit().putInt(key, i).apply()
                paint(i)
                after?.invoke()
            }
        }
        wrap.addView(seg)
        return wrap
    }
}