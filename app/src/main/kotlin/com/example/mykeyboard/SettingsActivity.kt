package com.example.mykeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

// ======================================================================
//  Общий набор элементов оформления для обоих экранов приложения
// ======================================================================
internal class UiKit(val ctx: Context, val prefs: SharedPreferences) {
    val dark: Boolean
    val bg: Int
    val card: Int
    val card2: Int
    val textC: Int
    val subC: Int
    val lineC: Int
    val accent = Color.parseColor("#0A84FF")
    val green = Color.parseColor("#30D158")
    val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    init {
        val systemDark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        dark = when (prefs.getInt("theme", 0)) { 1 -> false; 2 -> true; else -> systemDark }
        if (dark) {
            bg = Color.parseColor("#0B0B0E")
            card = Color.parseColor("#17171B")
            card2 = Color.parseColor("#232329")
            textC = Color.WHITE
            subC = Color.parseColor("#9A9AA3")
            lineC = Color.parseColor("#2A2A30")
        } else {
            bg = Color.parseColor("#F2F2F7")
            card = Color.WHITE
            card2 = Color.parseColor("#ECECF2")
            textC = Color.BLACK
            subC = Color.parseColor("#6C6C70")
            lineC = Color.parseColor("#E3E3E8")
        }
    }

    fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun round(color: Int, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    fun label(text: String, size: Float, color: Int, bold: Boolean): TextView {
        val tv = TextView(ctx)
        tv.text = text
        tv.textSize = size
        tv.setTextColor(color)
        if (bold) tv.typeface = Typeface.DEFAULT_BOLD
        return tv
    }

    // Карточка, в которую складываются строки
    fun cardBox(): LinearLayout {
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.background = round(card, 20)
        return box
    }

    fun divider(): View {
        val line = View(ctx)
        line.setBackgroundColor(lineC)
        val lp = LinearLayout.LayoutParams(MATCH, 1)
        lp.leftMargin = dp(16)
        line.layoutParams = lp
        return line
    }

    // Заголовок блока над карточкой
    fun sectionHead(title: String): TextView {
        val head = label(title.uppercase(), 12f, subC, true)
        head.letterSpacing = 0.08f
        head.setPadding(dp(8), dp(22), 0, dp(8))
        return head
    }

    fun primaryButton(text: String, onClick: () -> Unit): TextView {
        val b = label(text, 14.5f, Color.WHITE, true)
        b.gravity = Gravity.CENTER
        b.background = round(accent, 14)
        b.setPadding(dp(18), dp(11), dp(18), dp(11))
        b.setOnClickListener { onClick() }
        return b
    }

    @Suppress("DEPRECATION")
    fun applySystemBars(window: Window) {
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
    }
}

// ======================================================================
//  Главный экран приложения
// ======================================================================
class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var ui: UiKit

    private var badge1: TextView? = null
    private var action1: TextView? = null
    private var badge2: TextView? = null
    private var action2: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("keyboard_prefs", MODE_PRIVATE)
        ui = UiKit(this, prefs)
        ui.applySystemBars(window)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        refreshSteps()
    }

    private fun isEnabled(): Boolean = try {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.enabledInputMethodList.any { it.packageName == packageName }
    } catch (_: Exception) {
        false
    }

    private fun isDefault(): Boolean = try {
        val id = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        id != null && id.startsWith("$packageName/")
    } catch (_: Exception) {
        false
    }

    private fun refreshSteps() {
        paintStep(badge1, action1, 1, isEnabled(), "Открыть")
        paintStep(badge2, action2, 2, isDefault(), "Выбрать")
    }

    private fun paintStep(badge: TextView?, action: TextView?, n: Int, done: Boolean, actionText: String) {
        if (badge == null || action == null) return
        if (done) {
            badge.text = "✓"
            badge.background = ui.round(ui.green, 18)
            action.text = "Готово"
            action.setTextColor(ui.subC)
            action.background = ui.round(ui.card2, 14)
        } else {
            badge.text = n.toString()
            badge.background = ui.round(ui.accent, 18)
            action.text = actionText
            action.setTextColor(Color.WHITE)
            action.background = ui.round(ui.accent, 14)
        }
    }

    private fun openSettings(section: String?) {
        val i = Intent(this, SettingsActivity::class.java)
        if (section != null) i.putExtra("section", section)
        startActivity(i)
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(ui.bg)
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(40))
        scroll.addView(col)

        col.addView(hero())

        col.addView(ui.sectionHead("Подключение"))
        val steps = ui.cardBox()
        steps.addView(
            stepRow(1, "Включить клавиатуру", "Отметь «Моя клавиатура» в списке") {
                try {
                    startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(this, "Открой Настройки → Язык и ввод", Toast.LENGTH_LONG).show()
                }
            }
        )
        steps.addView(ui.divider())
        steps.addView(
            stepRow(2, "Выбрать её для набора", "Переключи ввод на эту клавиатуру") {
                try {
                    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
                } catch (_: Exception) {
                }
            }
        )
        col.addView(steps)

        col.addView(ui.sectionHead("Попробуй"))
        col.addView(tryBox())

        col.addView(ui.sectionHead("Настроить под себя"))
        col.addView(tiles())

        val all = ui.primaryButton("Все настройки") { openSettings(null) }
        val lp = LinearLayout.LayoutParams(ui.MATCH, ui.WRAP)
        lp.topMargin = ui.dp(18)
        all.layoutParams = lp
        col.addView(all)

        val foot = ui.label("Моя клавиатура · v1.0", 12f, ui.subC, false)
        foot.gravity = Gravity.CENTER
        foot.setPadding(0, ui.dp(22), 0, 0)
        col.addView(foot)
        return scroll
    }

    private fun hero(): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER_VERTICAL
        box.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18))
        val heroColors: IntArray = if (ui.dark) {
            intArrayOf(Color.parseColor("#1C1C24"), Color.parseColor("#0F0F14"))
        } else {
            intArrayOf(Color.WHITE, Color.parseColor("#E8EAF2"))
        }
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, heroColors)
        g.cornerRadius = ui.dp(26).toFloat()
        box.background = g

        // значок: клавиатура на чёрном
        val iconBox = FrameLayout(this)
        iconBox.background = ui.round(Color.BLACK, 22)
        val glyph = ui.label("⌨", 36f, Color.WHITE, true)
        glyph.gravity = Gravity.CENTER
        iconBox.addView(glyph, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))
        box.addView(iconBox, LinearLayout.LayoutParams(ui.dp(84), ui.dp(84)))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val tp = LinearLayout.LayoutParams(0, ui.WRAP, 1f)
        tp.leftMargin = ui.dp(16)
        texts.layoutParams = tp
        texts.addView(ui.label("Моя клавиатура", 23f, ui.textC, true))
        val sub = ui.label(
            "Красивая клавиатура с Liquid Glass, эффектами печатания и тонкой настройкой",
            13.5f, ui.subC, false
        )
        sub.setPadding(0, ui.dp(4), 0, 0)
        texts.addView(sub)
        box.addView(texts)
        return box
    }

    private fun stepRow(n: Int, title: String, sub: String, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))

        val badge = ui.label(n.toString(), 15f, Color.WHITE, true)
        badge.gravity = Gravity.CENTER
        badge.background = ui.round(ui.accent, 18)
        row.addView(badge, LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val tp = LinearLayout.LayoutParams(0, ui.WRAP, 1f)
        tp.leftMargin = ui.dp(14)
        tp.rightMargin = ui.dp(8)
        texts.layoutParams = tp
        texts.addView(ui.label(title, 16f, ui.textC, false))
        val st = ui.label(sub, 12.5f, ui.subC, false)
        st.setPadding(0, ui.dp(2), 0, 0)
        texts.addView(st)
        row.addView(texts)

        val action = ui.label("", 13.5f, Color.WHITE, true)
        action.gravity = Gravity.CENTER
        action.setPadding(ui.dp(16), ui.dp(9), ui.dp(16), ui.dp(9))
        action.setOnClickListener { onClick() }
        row.addView(action)

        if (n == 1) {
            badge1 = badge
            action1 = action
        } else {
            badge2 = badge
            action2 = action
        }
        paintStep(badge, action, n, false, if (n == 1) "Открыть" else "Выбрать")
        return row
    }

    private fun tryBox(): View {
        val box = ui.cardBox()
        box.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14))
        val et = EditText(this)
        et.hint = "Нажми сюда и напиши что-нибудь…"
        et.setHintTextColor(ui.subC)
        et.setTextColor(ui.textC)
        et.textSize = 16f
        et.minLines = 3
        et.gravity = Gravity.TOP
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        et.background = ui.round(ui.card2, 14)
        et.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        box.addView(et, LinearLayout.LayoutParams(ui.MATCH, ui.WRAP))
        val tip = ui.label(
            "Эффекты и анимации видно, когда выбрана эта клавиатура",
            12.5f, ui.subC, false
        )
        tip.setPadding(ui.dp(4), ui.dp(10), 0, 0)
        box.addView(tip)
        return box
    }

    private fun tiles(): View {
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        grid.addView(tileRow(
            tile("🎨", "Внешний вид", "Стекло, тема, размеры", "Внешний вид"),
            tile("✨", "Эффекты", "Частицы при печати", "Эффекты печатания")
        ))
        grid.addView(tileRow(
            tile("🌀", "Анимации", "Пружина и переходы", "Анимации"),
            tile("📳", "Отклик", "Вибрация и звук", "Отклик")
        ))
        return grid
    }

    private fun tileRow(a: View, b: View): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val pa = LinearLayout.LayoutParams(0, ui.WRAP, 1f)
        pa.rightMargin = ui.dp(6)
        pa.topMargin = ui.dp(6)
        val pb = LinearLayout.LayoutParams(0, ui.WRAP, 1f)
        pb.leftMargin = ui.dp(6)
        pb.topMargin = ui.dp(6)
        row.addView(a, pa)
        row.addView(b, pb)
        return row
    }

    private fun tile(icon: String, title: String, sub: String, section: String): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.background = ui.round(ui.card, 20)
        box.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
        box.addView(ui.label(icon, 28f, ui.textC, false))
        val t = ui.label(title, 16f, ui.textC, true)
        t.setPadding(0, ui.dp(10), 0, 0)
        box.addView(t)
        val s = ui.label(sub, 12.5f, ui.subC, false)
        s.setPadding(0, ui.dp(2), 0, 0)
        box.addView(s)
        box.setOnClickListener { openSettings(section) }
        return box
    }
}

// ======================================================================
//  Настройки клавиатуры (на весь экран)
// ======================================================================
class SettingsActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var ui: UiKit
    private lateinit var fxView: ParticleView
    private lateinit var scroll: ScrollView
    private val sections = HashMap<String, View>()
    private var lastMove = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("keyboard_prefs", MODE_PRIVATE)
        render()
    }

    private fun render() {
        ui = UiKit(this, prefs)
        ui.applySystemBars(window)
        sections.clear()
        setContentView(buildUi())
        val target = intent?.getStringExtra("section")
        if (target != null) {
            scroll.post { sections[target]?.let { scroll.smoothScrollTo(0, it.top) } }
        }
    }

    // ---------------- интерфейс ----------------

    private fun buildUi(): View {
        val frame = FrameLayout(this)
        frame.setBackgroundColor(ui.bg)

        scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(48))
        scroll.addView(col)
        frame.addView(scroll, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))

        // слой частиц поверх всего окна; касания он не перехватывает
        fxView = ParticleView(this)
        frame.addView(fxView, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))

        col.addView(header())
        col.addView(tester())

        addSection(col, "Внешний вид", listOf(
            switchRow(
                "Liquid Glass",
                "Стеклянные клавиши с преломлением и бликами. Нужен Android 13 или новее",
                prefs.getBoolean("glass", true)
            ) { on, _ -> prefs.edit().putBoolean("glass", on).apply() },
            segRow("Стиль стекла", listOf("Liquid Glass", "Алмаз"), "glass_style", 0, false, null),
            sliderRow("Яркость бликов", "Блики на кромке стекла", "glass_spec", 50, 0, 100, "%"),
            sliderRow("Толщина стекла", "Сила преломления у края", "glass_thick", 50, 0, 100, "%"),
            segRow("Тема", listOf("Авто", "Светлая", "Тёмная"), "theme", 0, false) { render() },
            segRow("Высота клавиатуры", listOf("Низкая", "Средняя", "Высокая"), "height", 1, false, null),
            sliderRow("Размер букв", null, "letter_size", 26, 20, 32, " sp"),
            sliderRow("Скругление клавиш", null, "key_radius", 8, 2, 16, " dp"),
            sliderRow("Расстояние между клавишами", null, "key_gap", 2, 1, 4, " dp"),
            sliderRow("Прозрачность панели", "Больше значение — плотнее фон", "panel_pct", 50, 0, 100, "%"),
            sliderRow("Размытие фона", "Работает на Android 12 и новее", "blur_pct", 35, 0, 100, "%"),
            switchRow(
                "Подсказки на клавишах",
                "Маленькие символы в углу букв (цифры, знаки, «ё»)",
                prefs.getBoolean("hints", true)
            ) { on, _ -> prefs.edit().putBoolean("hints", on).apply() }
        ))

        addSection(col, "Анимации", listOf(
            springDemo(),
            sliderRow("Сжатие при нажатии", "Насколько клавиша «вдавливается»", "spring_press", 50, 0, 100, "%"),
            sliderRow("Пружинистость", "Отскок клавиши при отпускании", "spring_bounce", 50, 0, 100, "%"),
            shiftDemo(),
            sliderRow("Прыжок стрелки Shift", null, "shift_bounce", 50, 0, 100, "%"),
            segRow("Анимация переходов", listOf("Выкл.", "Быстрая", "Плавная"), "anim_mode", 1, false, null)
        ))

        val fx = ArrayList<View>()
        fx.add(effectRow("✨", "Искры", "Яркие искры разлетаются во все стороны", Fx.SPARKS))
        fx.add(effectRow("🎉", "Конфетти", "Разноцветные кусочки взлетают и падают", Fx.CONFETTI))
        fx.add(effectRow("🫧", "Пузыри", "Лёгкие пузырьки поднимаются вверх", Fx.BUBBLES))
        fx.add(effectRow("🌊", "Волна", "От клавиши расходятся круги", Fx.RIPPLE))
        fx.add(effectRow("⭐", "Звёзды", "Вращающиеся звёзды разлетаются", Fx.STARS))
        fx.add(effectRow("💖", "Сердечки", "Сердца плавно плывут вверх", Fx.HEARTS))
        fx.add(effectRow("🔥", "Огонь", "Горячие искорки поднимаются столбом", Fx.EMBERS))
        fx.add(effectRow("💡", "Неон", "Мягкая цветная вспышка под пальцем", Fx.GLOW))
        fx.add(effectRow("👻", "Улетающая буква", "Напечатанная буква поднимается и тает", Fx.GHOST))
        fx.add(effectRow("🔴", "Шарики", "Круглые шарики просто сыплются вниз", Fx.BEADS))
        fx.add(effectRow("❄️", "Снег", "Мягкие снежинки медленно падают", Fx.SNOW))
        fx.add(effectRow("💫", "Блёстки", "Мерцающие блёстки осыпаются вниз", Fx.GLITTER))
        fx.add(effectRow("🪙", "Монетки", "Вращающиеся монетки падают вниз", Fx.COINS))
        fx.add(segRow("Сила эффектов", listOf("Лёгкие", "Средние", "Мощные"), "fx_power", 1, false, null))
        fx.add(segRow("Цвет частиц", listOf("Авто", "Белый", "Радуга", "Синий"), "fx_color", 0, false, null))
        fx.add(sliderRow("Размер частиц", null, "fx_size", 50, 0, 100, "%"))
        addSection(col, "Эффекты печатания", fx)

        addSection(col, "Отклик", listOf(
            segRow(
                "Вибрация",
                listOf("Системная", "Мягкая", "Нежная", "Чёткая", "Выкл."), "hap", 1, true, null
            ),
            sliderRow("Сила вибрации", "Для мягкой и нежной вибрации", "hap_strength", 100, 20, 100, "%"),
            switchRow("Звук нажатий", null, prefs.getBoolean("sound", true)) { on, _ ->
                prefs.edit().putBoolean("sound", on).apply()
            }
        ))

        addSection(col, "Ввод", listOf(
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
        ))

        val reset = ui.label("Сбросить настройки", 15f, Color.parseColor("#FF453A"), true)
        reset.gravity = Gravity.CENTER
        reset.background = ui.round(ui.card, 16)
        reset.setPadding(0, ui.dp(15), 0, ui.dp(15))
        val rp = LinearLayout.LayoutParams(ui.MATCH, ui.WRAP)
        rp.topMargin = ui.dp(26)
        reset.layoutParams = rp
        reset.setOnClickListener {
            prefs.edit().clear().apply()
            render()
        }
        col.addView(reset)
        return frame
    }

    private fun addSection(col: LinearLayout, title: String, rows: List<View>) {
        val head = ui.sectionHead(title)
        col.addView(head)
        sections[title] = head
        val box = ui.cardBox()
        rows.forEachIndexed { i, r ->
            if (i > 0) box.addView(ui.divider())
            box.addView(r)
        }
        col.addView(box)
    }

    private fun header(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, ui.dp(8), 0, ui.dp(4))
        val back = ui.label("‹", 36f, ui.textC, false)
        back.setPadding(ui.dp(6), 0, ui.dp(14), ui.dp(4))
        back.setOnClickListener { finish() }
        row.addView(back)
        row.addView(ui.label("Настройки", 24f, ui.textC, true))
        return row
    }

    // Площадка для проверки эффектов
    private fun tester(): View {
        val box = FrameLayout(this)
        val testColors: IntArray = intArrayOf(
            Color.parseColor("#5E5CE6"), Color.parseColor("#0A84FF"), Color.parseColor("#64D2FF")
        )
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, testColors)
        g.cornerRadius = ui.dp(24).toFloat()
        box.background = g
        val lp = LinearLayout.LayoutParams(ui.MATCH, ui.dp(150))
        lp.topMargin = ui.dp(8)
        box.layoutParams = lp
        val t = ui.label("Коснись и води пальцем,\nчтобы попробовать эффекты", 16f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        box.addView(t, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))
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
        fxView.sizeScale = 0.4f + 1.2f * prefs.getInt("fx_size", 50) / 100f
        fxView.spawn(
            mask, prefs.getInt("fx_power", 1), prefs.getInt("fx_color", 0), ui.accent,
            rawX - f[0], rawY - f[1], randomLetter()
        )
    }

    private fun randomLetter(): String = "ЙЦУКЕНГШАБВQWERTY".random().toString()

    // ---------------- строки настроек ----------------

    private fun switchRow(
        title: String,
        sub: String?,
        checked: Boolean,
        onChange: (Boolean, View) -> Unit
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(12))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.layoutParams = LinearLayout.LayoutParams(0, ui.WRAP, 1f)
        texts.addView(ui.label(title, 16f, ui.textC, false))
        if (sub != null) {
            val st = ui.label(sub, 12.5f, ui.subC, false)
            st.setPadding(0, ui.dp(2), ui.dp(8), 0)
            texts.addView(st)
        }

        val sw = Switch(this)
        sw.isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(Color.WHITE, Color.parseColor("#C7C7CC")))
        sw.trackTintList = ColorStateList(states, intArrayOf(ui.accent, Color.parseColor("#8E8E93")))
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
        fxView.sizeScale = 0.4f + 1.2f * prefs.getInt("fx_size", 50) / 100f
        fxView.spawn(
            mask, prefs.getInt("fx_power", 1), prefs.getInt("fx_color", 0), ui.accent,
            a[0] + anchor.width / 2f - f[0], a[1] + anchor.height / 2f - f[1], randomLetter()
        )
    }

    private fun sliderRow(
        title: String,
        sub: String?,
        key: String,
        def: Int,
        minV: Int,
        maxV: Int,
        unit: String
    ): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(8))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val tl = ui.label(title, 16f, ui.textC, false)
        tl.layoutParams = LinearLayout.LayoutParams(0, ui.WRAP, 1f)
        val cur = prefs.getInt(key, def).coerceIn(minV, maxV)
        val value = ui.label("$cur$unit", 14f, ui.accent, true)
        top.addView(tl)
        top.addView(value)
        wrap.addView(top)

        if (sub != null) {
            val st = ui.label(sub, 12.5f, ui.subC, false)
            st.setPadding(0, ui.dp(2), 0, 0)
            wrap.addView(st)
        }

        val sb = SeekBar(this)
        sb.max = maxV - minV
        sb.progress = cur - minV
        sb.progressTintList = ColorStateList.valueOf(ui.accent)
        sb.thumbTintList = ColorStateList.valueOf(ui.accent)
        sb.progressBackgroundTintList = ColorStateList.valueOf(ui.lineC)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = progress + minV
                value.text = "$v$unit"
                if (fromUser) prefs.edit().putInt(key, v).apply()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                scroll.requestDisallowInterceptTouchEvent(true)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) { }
        })
        val sp = LinearLayout.LayoutParams(ui.MATCH, ui.WRAP)
        sp.topMargin = ui.dp(4)
        wrap.addView(sb, sp)
        return wrap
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
        wrap.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14))
        val t = ui.label(title, 16f, ui.textC, false)
        t.setPadding(0, 0, 0, ui.dp(10))
        wrap.addView(t)

        val seg = LinearLayout(this)
        seg.orientation = LinearLayout.HORIZONTAL
        seg.background = ui.round(ui.card2, 12)
        seg.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3))

        val items = ArrayList<TextView>()
        options.forEach { o ->
            val tv = TextView(this)
            tv.text = o
            tv.gravity = Gravity.CENTER
            tv.textSize = if (small) 11.5f else 13f
            tv.maxLines = 1
            tv.layoutParams = LinearLayout.LayoutParams(0, ui.dp(38), 1f)
            items.add(tv)
            seg.addView(tv)
        }

        fun paint(sel: Int) {
            items.forEachIndexed { i, tv ->
                if (i == sel) {
                    tv.background = ui.round(ui.accent, 10)
                    tv.setTextColor(Color.WHITE)
                } else {
                    tv.background = null
                    tv.setTextColor(ui.textC)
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

    // Клавиша для проверки пружины: те же сжатие и отскок, что на клавиатуре
    private fun springDemo(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.gravity = Gravity.CENTER_HORIZONTAL
        wrap.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(14))

        val key = ui.label("Нажми", 20f, ui.textC, true)
        key.gravity = Gravity.CENTER
        key.background = ui.round(ui.card2, 14)
        key.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val p = prefs.getInt("spring_press", 50)
                    val to = 1f - 0.14f * p / 100f
                    v.animate().cancel()
                    v.animate().scaleX(to).scaleY(to).setDuration(60)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val b = prefs.getInt("spring_bounce", 50)
                    v.animate().cancel()
                    v.animate().scaleX(1f).scaleY(1f).setDuration(240)
                        .setInterpolator(OvershootInterpolator(0.4f + 5.6f * b / 100f)).start()
                }
            }
            true
        }
        wrap.addView(key, LinearLayout.LayoutParams(ui.dp(150), ui.dp(64)))

        val tip = ui.label("Пробуй: ползунки ниже меняют эту клавишу сразу", 12.5f, ui.subC, false)
        tip.setPadding(0, ui.dp(10), 0, 0)
        wrap.addView(tip)
        return wrap
    }

    // Стрелка Shift для проверки прыжка
    private fun shiftDemo(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.gravity = Gravity.CENTER_HORIZONTAL
        wrap.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(6))

        val btn = IconButton(this)
        btn.icon = IconDrawable(Ic.SHIFT_ON, ui.textC)
        btn.background = ui.round(ui.card2, 14)
        btn.stateListAnimator = null
        btn.setOnClickListener {
            val m = prefs.getInt("shift_bounce", 50) / 50f
            if (m > 0f) btn.playBounce(11f * m)
        }
        wrap.addView(btn, LinearLayout.LayoutParams(ui.dp(84), ui.dp(64)))
        val tip = ui.label("Нажми на стрелку", 12.5f, ui.subC, false)
        tip.setPadding(0, ui.dp(8), 0, 0)
        wrap.addView(tip)
        return wrap
    }
}
