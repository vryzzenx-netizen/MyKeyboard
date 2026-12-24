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

internal class EmojiCat(val icon: String, val items: List<String>)

// ============================================================
//  Клавиатура
// ============================================================

class KeyboardService : InputMethodService() {

    private enum class Layer { LETTERS, NUMBERS, SYMBOLS, CLIP, EMOJI }
    private enum class Style { LETTER, MOD, SPECIAL, LIGHT, ENTER, ACCENT, PLAIN }

    private companion object {
        const val KEY_H = 56   // высота ряда клавиш на буквах, dp
        const val COMPACT_H = 46 // на цифрах/смайлах/буфере: ряды ниже, но общая высота та же
        const val BAR_H = 40   // высота верхней панели, dp
        const val EMOJI_H = 46 // высота ячейки смайла, dp
        const val EMOJI_COLS = 8
        // Сила отклика (0.3 мягко … 1.0 сильно). Меняй это число, чтобы подобрать на вкус
        const val HAPTIC_STRENGTH = 1.0f
    }

    private var layer = Layer.LETTERS
    private var russian = true
    private var shiftState = 0 // 0 выкл, 1 одна заглавная, 2 Caps Lock
    private var lastShiftTap = 0L
    private var lastSpaceTime = 0L
    private var glassMode = true          // Liquid Glass (переключается на панели буфера)
    private var pendingBounce = 0         // 1: Shift, 2: Caps Lock, 3: сброс Shift
    private var pendingLangDir = 0        // направление анимации смены языка (+1 / -1)

    // Настройки (меняются в окне «Настройки клавиатуры»)
    private var themePref = 0             // 0 авто, 1 светлая, 2 тёмная
    private var heightLevel = 1           // 0 низкая, 1 средняя, 2 высокая
    private var fxMask = 0                // включённые эффекты печатания (биты Fx)
    private var fxPower = 1
    private var fxColor = 0
    private var soundOn = true
    private var previewOn = true
    private var dblSpace = true
    private var springPress = 50          // сжатие клавиши при нажатии, 0..100
    private var springBounce = 50         // «пружинистость» при отпускании, 0..100
    private var shiftBounceAmt = 50       // прыжок стрелки Shift, 0..100
    private var animMode = 1              // переходы: 0 выкл, 1 быстрые, 2 плавные
    private var keyRadius = 8             // скругление клавиш, dp
    private var keyGapH = 2               // расстояние между клавишами, dp
    private var letterSize = 26           // размер букв, sp
    private var panelPct = 50             // прозрачность панели
    private var blurPct = 35              // сила размытия фона
    private var glassSpec = 50            // яркость бликов стекла
    private var glassThick = 50           // толщина стекла (сила преломления)
    private var fxSize = 50               // размер частиц
    private var hapStrengthPct = 100      // сила вибрации
    private var hintsOn = true            // подсказки в углах клавиш
    private var glassStyle = 0            // 0 обычное стекло, 1 алмаз
    private var pendingDiamond: DiamondKeyDrawable? = null
    private var settingsSig = ""

    // всплывающее окно для частиц и режим координат всплывающих окон
    private var fxPopup: PopupWindow? = null
    private var fxView: ParticleView? = null
    private var fxTag = ""
    private var popupMode = -1            // -1 неизвестно, 0 экранные координаты, 1 координаты окна клавиатуры
    private var pendingGlobeSpin = false
    private val prewarmQueue = ArrayDeque<() -> Unit>()
    private var prewarmRunning = false
    private var sensorOn = false
    private val sensorManager by lazy { getSystemService(SENSOR_SERVICE) as SensorManager }
    private val prefs by lazy { getSharedPreferences("keyboard_prefs", MODE_PRIVATE) }
    private var shownLayer: Layer? = null
    private lateinit var root: LinearLayout
    private lateinit var host: FrameLayout          // здесь сменяются страницы раскладок
    private lateinit var target: LinearLayout       // страница, которая сейчас собирается
    private var currentPage: View? = null
    private val pageCache = HashMap<String, LinearLayout>() // готовые страницы: переключение без пересборки
    private var themeSig = ""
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
            buzz(Hap.TICK)
            handler.postDelayed(this, 50)
        }
    }

    override fun onCreate() {
        super.onCreate()
        loadSettings()
        settingsSig = settingsSignature()
        try { clipboard.addPrimaryClipChangedListener(clipListener) } catch (_: Exception) { }
    }

    override fun onDestroy() {
        stopTilt()
        hideFx()
        try { clipboard.removePrimaryClipChangedListener(clipListener) } catch (_: Exception) { }
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            isMotionEventSplittingEnabled = true
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(2), dp(6), dp(2), dp(2))
        }
        host = FrameLayout(this).apply {
            clipChildren = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(host)
        pageCache.clear()
        currentPage = null
        themeSig = ""
        shownLayer = null
        build()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        refreshSettings()
        val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        layer = if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE)
            Layer.NUMBERS else Layer.LETTERS
        shiftState = 0
        editIndex = -1
        editBuf.setLength(0)
        rememberClip(false)
        applyBlur()
        startTilt()
        shownLayer = layer // при показе клавиатуры без анимации перехода
        if (::root.isInitialized) {
            build()
            schedulePrewarm()
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        applyBlur()
        startTilt()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        stopTilt()
        hideFx()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        stopTilt()
        hideFx()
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
        if (supportsBlur()) w.setBackgroundBlurRadius(40 + blurPct * 2 + (if (glassActive()) 30 else 0))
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
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        night = when (themePref) { 1 -> false; 2 -> true; else -> systemDark }
        val blur = supportsBlur()
        val white = Color.WHITE
        if (night) {
            bgColor = if (blur) Color.argb(((if (glassActive()) 80 else 110) * panelFactor()).toInt().coerceIn(0, 255), 18, 18, 20) else Color.parseColor("#1C1C1E")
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
            bgColor = if (blur) Color.argb(((if (glassActive()) 92 else 120) * panelFactor()).toInt().coerceIn(0, 255), 236, 238, 242) else Color.parseColor("#D2D5DB")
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
    private fun panelBg(): Drawable {
        val r = dp(24).toFloat()
        if (diamondActive()) {
            return DiamondPanelDrawable(
                bgColor, r, dp(72).toFloat(), dp(14).toFloat(), night, glassSpec / 50f
            )
        }
        return GradientDrawable().apply {
            setColor(bgColor)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
    }

    // ---------- раскладки ----------

    private fun build() {
        val firstBuild = shownLayer == null
        val prevLayer = shownLayer
        val layerChanged = shownLayer != layer
        shownLayer = layer
        activeLongs.forEach { handler.removeCallbacks(it) }
        activeLongs.clear()
        hidePreview()
        updateTheme()
        val sig = "$night|$bgColor|$keyColor|$textColor|$modColor|$glassStyle|${diamondActive()}"
        if (sig != themeSig) {
            themeSig = sig
            pageCache.clear()
            root.background = panelBg()
        }
        editView = null

        val key = pageKey()
        var page = if (key != null) pageCache[key] else null
        if (page == null) {
            page = makePage()
            if (key != null) pageCache[key] = page
        }
        val langDir = pendingLangDir
        pendingLangDir = 0
        showPage(
            page,
            animate = animMode != 0 && ((layerChanged && !firstBuild) || langDir != 0),
            forward = (prevLayer?.ordinal ?: 0) <= layer.ordinal,
            hDir = langDir
        )
        playPendingBounce()
    }

    // Высота ряда: на буквах обычная, на остальных слоях ниже, чтобы окно клавиатуры
    // не меняло высоту при переключении (иначе приложение «дёргается»)
    private fun ad(ms: Int): Long = (ms * (if (animMode == 2) 1.7f else 1f)).toLong()

    private fun panelFactor(): Float = 0.4f + 1.2f * panelPct / 100f

    private fun keyH(): Int = when (heightLevel) { 0 -> 50; 2 -> 62; else -> KEY_H }

    private fun rowH(): Int =
        if (layer == Layer.LETTERS && !editing) keyH() else (4 * keyH() - BAR_H) / 4

    // Страницы без изменяющегося содержимого кэшируются
    private fun pageKey(): String? {
        if (editing || layer == Layer.CLIP) return null
        if (layer == Layer.EMOJI && emojiCat == 0) return null
        val search = ((currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION) ==
            EditorInfo.IME_ACTION_SEARCH
        return "$layer|$russian|$shiftState|$emojiCat|$search|$hapMode|${glassActive()}|$glassStyle|$heightLevel"
    }

    private fun makePage(): LinearLayout {
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isMotionEventSplittingEnabled = true
        }
        target = p

        // Панель буфера обмена: только на цифрах/символах/в истории
        if (editing) target.addView(editBar())
        else if (layer == Layer.NUMBERS || layer == Layer.SYMBOLS || layer == Layer.CLIP)
            target.addView(toolbar())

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
        target.addView(bottomRow())
        return p
    }

    // Плавная смена страниц: новая проявляется со сдвигом и лёгким увеличением,
    // старая быстро гаснет. Обе одной высоты, поэтому окно не прыгает.
    private fun showPage(page: LinearLayout, animate: Boolean, forward: Boolean, hDir: Int = 0) {
        val old = currentPage
        if (old === page && page.parent === host) return
        resetKeys(page)
        page.animate().cancel()
        page.alpha = 1f
        page.translationX = 0f
        page.translationY = 0f
        page.scaleX = 1f
        page.scaleY = 1f
        (page.parent as? ViewGroup)?.removeView(page)
        val stale = (0 until host.childCount).map { host.getChildAt(it) }.filter { it !== old }
        stale.forEach {
            it.animate().cancel()
            host.removeView(it)
        }
        host.addView(
            page,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        currentPage = page
        if (old == null || old === page) return

        if (animate && hDir != 0) {
            // смена языка: новая раскладка выезжает сбоку, старая уезжает в другую сторону
            page.alpha = 0f
            page.translationX = hDir * dp(42).toFloat()
            page.scaleX = 0.985f
            page.scaleY = 0.985f
            page.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setDuration(ad(180)).setInterpolator(DecelerateInterpolator(1.8f)).start()
            old.animate().cancel()
            old.animate().alpha(0f).translationX(-hDir * dp(30).toFloat()).setDuration(ad(130))
                .withEndAction {
                    if (old !== currentPage && old.parent === host) host.removeView(old)
                }.start()
        } else if (animate) {
            val d = if (forward) 1 else -1
            page.alpha = 0f
            page.translationY = d * dp(10).toFloat()
            page.scaleX = 0.985f
            page.scaleY = 0.985f
            page.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(ad(150)).setInterpolator(DecelerateInterpolator(1.8f)).start()
            old.animate().cancel()
            old.animate().alpha(0f).translationY(-d * dp(6).toFloat()).setDuration(ad(110))
                .withEndAction {
                    if (old !== currentPage && old.parent === host) host.removeView(old)
                }.start()
        } else {
            host.removeView(old)
        }
    }

    private fun resetKeys(v: View) {
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) resetKeys(v.getChildAt(i))
        } else {
            v.animate().cancel()
            v.scaleX = 1f
            v.scaleY = 1f
            v.isPressed = false
            if (v is IconButton) v.stopBounce()
        }
    }

    // Заранее собираем соседние страницы в «простое», чтобы переключение было мгновенным
    private fun schedulePrewarm() {
        prewarmQueue.clear()
        prewarmQueue.add { prewarmPage(Layer.NUMBERS) }
        prewarmQueue.add { prewarmPage(Layer.EMOJI) }
        prewarmQueue.add { prewarmPage(Layer.LETTERS, ru = !russian) }
        prewarmQueue.add { prewarmPage(Layer.LETTERS, shift = 1) }
        prewarmQueue.add { prewarmPage(Layer.SYMBOLS) }
        prewarmQueue.add { prewarmPage(Layer.NUMBERS, ru = !russian) }
        prewarmQueue.add { prewarmPage(Layer.LETTERS, shift = 1, ru = !russian) }
        if (!prewarmRunning) {
            prewarmRunning = true
            // По одному шагу, когда главный поток свободен
            Looper.myQueue().addIdleHandler {
                val step = prewarmQueue.removeFirstOrNull()
                if (step == null) {
                    prewarmRunning = false
                    false
                } else {
                    try { step() } catch (_: Exception) { }
                    true
                }
            }
        }
    }

    private fun prewarmPage(l: Layer, shift: Int = shiftState, ru: Boolean = russian) {
        if (!::root.isInitialized || editing) return
        val savedLayer = layer
        val savedShift = shiftState
        val savedRu = russian
        layer = l
        shiftState = shift
        russian = ru
        try {
            val k = pageKey()
            if (k != null && !pageCache.containsKey(k)) {
                val page = makePage()
                // Заранее раскладываем тексты и эмодзи: при первом показе это уже сделано
                val w = resources.displayMetrics.widthPixels - dp(4)
                page.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                pageCache[k] = page
            }
        } catch (_: Exception) {
        } finally {
            layer = savedLayer
            shiftState = savedShift
            russian = savedRu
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
        // Режим вибрации: каждое нажатие переключает на следующий и показывает его
        addView(iconKey(Ic.VIBRO, 1f, if (hapMode == HapMode.OFF) Style.SPECIAL else Style.LIGHT, BAR_H) {
            cycleHaptic()
        })
        // Настройки клавиатуры (открываются на весь экран)
        addView(iconKey(Ic.SETTINGS, 1f, Style.SPECIAL, BAR_H) {
            openSettings()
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
        target.addView(letterRow(rows[0], 0f))
        target.addView(letterRow(rows[1], (rows[0].length - rows[1].length) / 2f))
        target.addView(row().apply {
            val kind = when (shiftState) { 0 -> Ic.SHIFT; 1 -> Ic.SHIFT_ON; else -> Ic.CAPS }
            val st = if (shiftState == 0) Style.MOD else Style.LIGHT
            val side = if (russian) 1.15f else 1.5f
            val shiftBtn = iconKey(kind, side, st) { onShift() }
            shiftBtn.tag = "shift"
            addView(shiftBtn)
            rows[2].forEach { addView(letterKey(it)) }
            addView(backspace(side))
        })
    }

    private fun buildPunct(rows: List<String>, toggleLabel: String, toggleTo: Layer) {
        target.addView(row().apply { rows[0].forEach { addView(symbolKey(it, 1f)) } })
        target.addView(row().apply { rows[1].forEach { addView(symbolKey(it, 1f)) } })
        target.addView(row().apply {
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
        target.addView(scroll)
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
        target.addView(row().apply {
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
        target.addView(scroll)
    }

    // Смайл вставляется при отпускании, чтобы прокрутка списка не вводила лишнее
    private fun emojiCell(e: String): IconButton {
        return key(e, 1f, Style.PLAIN, 26f, false, EMOJI_H) {
            type(e)
            addRecentEmoji(e)
        }
    }

    private fun addRecentEmoji(e: String) {
        emojiRecent.remove(e)
        emojiRecent.add(0, e)
        while (emojiRecent.size > 24) emojiRecent.removeAt(emojiRecent.size - 1)
    }

    private fun makeScroll() = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(rowH() * 3)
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
                val globe = iconKey(Ic.GLOBE, 1f, Style.MOD) {
                    pendingLangDir = if (russian) 1 else -1
                    pendingGlobeSpin = true
                    russian = !russian
                    shiftState = 0
                    build()
                }
                globe.tag = "globe"
                addView(globe)
                addView(key(",", 0.9f, Style.LETTER, letterSize.toFloat(), true) { type(",") })
                addView(spaceKey(3.9f))
                // Точка; удержание открывает «?» и «!»
                val dot = key(".", 0.9f, Style.LETTER, letterSize.toFloat(), true, alts = listOf("?", "!")) { type(".") }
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
        val b = key(t, 1f, Style.LETTER, letterSize.toFloat(), true, alts = alts) {
            type(t)
            if (shiftState == 1) {
                shiftState = 0
                pendingBounce = 3
                handler.postDelayed({ build() }, 150)
            }
        }
        setHint(b, alts.firstOrNull())
        return b
    }

    private fun symbolKey(c: Char, weight: Float) =
        key(c.toString(), weight, Style.LETTER, (letterSize - 2).toFloat(), true) { type(c.toString()) }

    private fun setHint(b: IconButton, hint: String?) {
        b.cornerHint = if (hintsOn) hint else null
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
                    feedback(v, AudioManager.FX_KEYPRESS_DELETE, Hap.DELETE)
                    pressAnim(v)
                    spawnFx(v, null)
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
                    feedback(v, AudioManager.FX_KEYPRESS_SPACEBAR, Hap.SPACE)
                    pressAnim(v)
                    spawnFx(v, null)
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
                                buzz(Hap.TICK)
                            }
                            while (acc <= -step) {
                                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
                                acc += step
                                buzz(Hap.TICK)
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
        heightDp: Int = rowH(),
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
        return iconKey(kind, weight, Style.ENTER, rowH(), AudioManager.FX_KEYPRESS_RETURN) { enter() }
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
        heightDp: Int = rowH(),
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
            feedback(btn, hap = Hap.POP)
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
            Style.ACCENT -> accentColor
            Style.PLAIN -> Color.TRANSPARENT
        }
        val pressed = when (style) {
            Style.LETTER, Style.SPECIAL -> pressedLetter
            Style.MOD -> pressedMod
            Style.LIGHT, Style.ENTER -> pressedLight
            Style.ACCENT -> pressedAccent
            Style.PLAIN -> plainPressed
        }
        val vIn = if (heightDp < 48) keyGapH * 2 else keyGapH * 2 + 1
        background = if (glassActive() && style != Style.PLAIN && Color.alpha(normal) != 0) {
            glassFace(style, vIn)
        } else {
            keyBg(normal, pressed, vIn)
        }
        // алмазная клавиша должна знать своё место на панели, чтобы преломлять тот же кристалл
        pendingDiamond?.let {
            it.anchor = this
            it.panelRoot = root
        }
        pendingDiamond = null
        setPadding(0, 0, 0, 0)
        // Клавиша занимает всю свою ячейку: между клавишами нет промежутков.
        layoutParams = LinearLayout.LayoutParams(0, dp(heightDp), weight)
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    feedback(v, fx, hapFor(style))
                    pressAnim(v)
                    if (heightDp >= 44) spawnFx(v, if (label.length == 1) label else null)
                    longPressed = false
                    if (instant) {
                        if (previewOn && (style == Style.LETTER || style == Style.PLAIN) && label.length == 1) showPreview(v, label)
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
        addState(intArrayOf(android.R.attr.state_pressed), face(pressed, vIn))
        addState(intArrayOf(), face(normal, vIn))
    }

    // Видимая часть клавиши меньше ячейки: отступы рисуются внутри, а не снаружи.
    // Плоское «стеклянное» скругление, как в новой клавиатуре iOS.
    private fun face(color: Int, vIn: Int): InsetDrawable {
        val g = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(keyRadius).toFloat()
        }
        return InsetDrawable(g, dp(keyGapH), dp(vIn), dp(keyGapH), dp(vIn))
    }

    // ---------- Liquid Glass ----------

    private fun glassActive(): Boolean =
        glassMode && Build.VERSION.SDK_INT >= 33 && GlassShaderHolder.shader != null

    // Оттенок «тела» стекла для каждого вида клавиши
    private fun glassTint(style: Style): Int {
        val a: Int
        val c: IntArray
        if (night) {
            when (style) {
                Style.LETTER, Style.MOD -> { a = 30; c = intArrayOf(255, 255, 255) }
                Style.SPECIAL -> { a = 18; c = intArrayOf(255, 255, 255) }
                Style.LIGHT -> { a = 58; c = intArrayOf(255, 255, 255) }
                Style.ENTER -> { a = 52; c = intArrayOf(255, 255, 255) }
                else -> { a = 140; c = intArrayOf(10, 132, 255) }
            }
        } else {
            when (style) {
                Style.LETTER, Style.MOD -> { a = 86; c = intArrayOf(255, 255, 255) }
                Style.SPECIAL -> { a = 56; c = intArrayOf(255, 255, 255) }
                Style.LIGHT -> { a = 128; c = intArrayOf(255, 255, 255) }
                Style.ENTER -> { a = 70; c = intArrayOf(120, 126, 142) }
                else -> { a = 150; c = intArrayOf(10, 132, 255) }
            }
        }
        return Color.argb(a, c[0], c[1], c[2])
    }

    // Стиль «Алмаз» включён и его шейдеры собрались
    private fun diamondActive(): Boolean =
        glassActive() && glassStyle == 1 &&
            DiamondShaders.key != null && DiamondShaders.panel != null

    private fun glassFace(style: Style, vIn: Int): Drawable {
        if (diamondActive()) {
            val dm = DiamondKeyDrawable(
                glassTint(style), dp(keyRadius + 3).toFloat(), dp(6).toFloat(),
                dp(15).toFloat() * glassThick / 50f, night, -1f, glassSpec / 50f,
                dp(72).toFloat()
            )
            pendingDiamond = dm
            return InsetDrawable(dm, dp(keyGapH), dp(vIn), dp(keyGapH), dp(vIn))
        }
        val glass = LiquidGlassDrawable(
            glassTint(style), dp(keyRadius + 3).toFloat(), dp(9).toFloat(),
            dp(15).toFloat() * glassThick / 50f, night, -1f, glassSpec / 50f
        )
        return InsetDrawable(glass, dp(keyGapH), dp(vIn), dp(keyGapH), dp(vIn))
    }

    // Подсветка следует за наклоном телефона, как у Apple
    private val tiltListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val tilt = (e.values[0] / 9.8f).coerceIn(-1f, 1f)
            val target = -2.356f + tilt * 0.6f
            val cur = GlassLight.angle
            val next = cur + (target - cur) * 0.2f
            if (abs(next - cur) > 0.004f) {
                GlassLight.angle = next
                currentPage?.let { invalidateGlass(it) }
                if (glassStyle == 1 && ::root.isInitialized) root.invalidate()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { }
    }

    private fun invalidateGlass(v: View) {
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) invalidateGlass(v.getChildAt(i))
        } else {
            v.invalidate()
        }
    }

    private fun startTilt() {
        if (sensorOn || !glassActive()) return
        try {
            val s = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            sensorOn = sensorManager.registerListener(tiltListener, s, SensorManager.SENSOR_DELAY_UI)
        } catch (_: Exception) {
        }
    }

    private fun stopTilt() {
        if (!sensorOn) return
        try { sensorManager.unregisterListener(tiltListener) } catch (_: Exception) { }
        sensorOn = false
    }

    // ---------- настройки ----------

    private fun loadSettings() {
        try {
            glassMode = prefs.getBoolean("glass", true)
            hapMode = HapMode.values().getOrElse(prefs.getInt("hap", HapMode.SOFT.ordinal)) { HapMode.SOFT }
            themePref = prefs.getInt("theme", 0).coerceIn(0, 2)
            heightLevel = prefs.getInt("height", 1).coerceIn(0, 2)
            fxMask = prefs.getInt("fx_mask", 0)
            fxPower = prefs.getInt("fx_power", 1).coerceIn(0, 2)
            fxColor = prefs.getInt("fx_color", 0).coerceIn(0, 3)
            soundOn = prefs.getBoolean("sound", true)
            previewOn = prefs.getBoolean("preview", true)
            dblSpace = prefs.getBoolean("dblspace", true)
            springPress = prefs.getInt("spring_press", 50).coerceIn(0, 100)
            springBounce = prefs.getInt("spring_bounce", 50).coerceIn(0, 100)
            shiftBounceAmt = prefs.getInt("shift_bounce", 50).coerceIn(0, 100)
            animMode = prefs.getInt("anim_mode", 1).coerceIn(0, 2)
            keyRadius = prefs.getInt("key_radius", 8).coerceIn(2, 16)
            keyGapH = prefs.getInt("key_gap", 2).coerceIn(1, 4)
            letterSize = prefs.getInt("letter_size", 26).coerceIn(20, 32)
            panelPct = prefs.getInt("panel_pct", 50).coerceIn(0, 100)
            blurPct = prefs.getInt("blur_pct", 35).coerceIn(0, 100)
            glassSpec = prefs.getInt("glass_spec", 50).coerceIn(0, 100)
            glassThick = prefs.getInt("glass_thick", 50).coerceIn(0, 100)
            fxSize = prefs.getInt("fx_size", 50).coerceIn(0, 100)
            hapStrengthPct = prefs.getInt("hap_strength", 100).coerceIn(20, 100)
            hintsOn = prefs.getBoolean("hints", true)
            glassStyle = prefs.getInt("glass_style", 0).coerceIn(0, 1)
        } catch (_: Exception) {
        }
        effects.clear()
    }

    private fun settingsSignature(): String = try {
        prefs.all.entries.sortedBy { it.key }.joinToString("|") { "${it.key}=${it.value}" }
    } catch (_: Exception) {
        ""
    }

    // Если настройки изменили в окне настроек, применяем их при показе клавиатуры
    private fun refreshSettings() {
        val sig = settingsSignature()
        if (sig == settingsSig) return
        settingsSig = sig
        loadSettings()
        pageCache.clear()
        themeSig = ""
        applyBlur()
        if (glassActive()) startTilt() else stopTilt()
    }

    private fun openSettings() {
        try {
            val i = Intent(this, SettingsActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(i)
            requestHideSelf(0)
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось открыть настройки", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- координаты всплывающих окон ----------
    // Положение дочернего окна может отсчитываться от экрана или от окна клавиатуры.
    // Определяем это один раз по факту, поэтому пузыри и частицы встают точно.

    private fun popupArgs(sx: Int, sy: Int): IntArray {
        if (popupMode == 0) return intArrayOf(sx, sy)
        val a = IntArray(2)
        val b = IntArray(2)
        root.getLocationOnScreen(a)
        root.getLocationInWindow(b)
        return intArrayOf(sx - (a[0] - b[0]), sy - (a[1] - b[1]))
    }

    private fun showAtScreen(pw: PopupWindow, sx: Int, sy: Int) {
        val args = popupArgs(sx, sy)
        pw.showAtLocation(root, Gravity.NO_GRAVITY, args[0], args[1])
        if (popupMode == -1) {
            val cv = pw.contentView ?: return
            cv.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (cv.width == 0) return
                    cv.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    if (popupMode != -1) return
                    val loc = IntArray(2)
                    cv.getLocationOnScreen(loc)
                    if (abs(loc[0] - sx) <= 3 && abs(loc[1] - sy) <= 3) {
                        popupMode = 1
                    } else {
                        popupMode = 0
                        try { pw.update(sx, sy, -1, -1) } catch (_: Exception) { }
                    }
                }
            })
        }
    }

    // ---------- эффекты печатания ----------

    // Частицы рисуются в прозрачном окне над клавиатурой и летят поверх приложения
    private fun ensureFxView(): ParticleView? {
        if (fxMask == 0) return null
        return try {
            val rootLoc = IntArray(2)
            root.getLocationOnScreen(rootLoc)
            val screenW = resources.displayMetrics.widthPixels
            val extra = dp(360)
            val h = root.height + extra + dp(70)
            val sy = rootLoc[1] - extra
            val tag = "$h|$screenW|$sy"
            val existing = fxView
            if (existing != null && fxPopup?.isShowing == true && fxTag == tag) return existing
            try { fxPopup?.dismiss() } catch (_: Exception) { }
            val view = ParticleView(this)
            view.originX = 0f
            view.originY = sy.toFloat()
            val pw = PopupWindow(view, screenW, h, false).apply {
                isTouchable = false
                isClippingEnabled = false
            }
            showAtScreen(pw, 0, sy)
            fxPopup = pw
            fxView = view
            fxTag = tag
            view
        } catch (_: Exception) {
            null
        }
    }

    private fun spawnFx(v: View, label: String?) {
        if (fxMask == 0) return
        val view = ensureFxView() ?: return
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        view.sizeScale = 0.4f + 1.2f * fxSize / 100f
        view.spawn(
            fxMask, fxPower, fxColor, accentColor,
            loc[0] + v.width / 2f - view.originX,
            loc[1] + v.height / 2f - view.originY,
            label
        )
    }

    private fun hideFx() {
        try { fxPopup?.dismiss() } catch (_: Exception) { }
        fxPopup = null
        fxView = null
        fxTag = ""
    }

    // Анимация стрелки Shift: подпрыгивает при включении, сильнее при Caps Lock
    private fun playPendingBounce() {
        if (pendingGlobeSpin) {
            pendingGlobeSpin = false
            (currentPage?.findViewWithTag<View>("globe") as? IconButton)?.playSpin()
        }
        val k = pendingBounce
        if (k == 0) return
        pendingBounce = 0
        val btn = currentPage?.findViewWithTag<View>("shift") as? IconButton ?: return
        val m = shiftBounceAmt / 50f
        if (m <= 0f) return
        when (k) {
            1 -> btn.playBounce(7f * m)
            2 -> btn.playBounce(11f * m)
            else -> btn.playBounce(-3.5f * m)
        }
    }

    // Пружинящее нажатие: клавиша слегка сжимается и мягко возвращается с «отскоком»
    // У широких клавиш (пробел, Enter) сжатие и отскок по ширине уменьшаем,
    // чтобы при пружинении они не заезжали на соседние клавиши
    private fun xScale(v: View, s: Float): Float {
        val w = v.width.toFloat()
        val ref = dp(40).toFloat()
        return if (w <= ref) s else 1f - (1f - s) * (ref / w)
    }

    private fun pressAnim(v: View) {
        if (springPress == 0 && springBounce == 0) return
        val to = 1f - 0.14f * springPress / 100f
        v.animate().cancel()
        v.animate().scaleX(xScale(v, to)).scaleY(to).setDuration(60)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun releaseAnim(v: View) {
        if (springPress == 0 && springBounce == 0) return
        v.animate().cancel()
        v.animate().scaleX(1f).scaleY(1f).setDuration(240)
            .setInterpolator(OvershootInterpolator(0.4f + 5.6f * springBounce / 100f)).start()
    }

    private fun row() = LinearLayout(this).apply {
        isMotionEventSplittingEnabled = true
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun spacer(weight: Float, forwardTo: View) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, dp(rowH()), weight)
        setOnTouchListener { _, e -> forwardTo.dispatchTouchEvent(e); true }
    }

    // ---------- всплывающие подсказки над клавишей ----------

    private fun showPreview(v: View, label: String) {
        try {
            val vIn = if (v.height < dp(48)) dp(keyGapH * 2) else dp(keyGapH * 2 + 1)
            val sideIn = dp(keyGapH)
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
            if (glassActive()) {
                // Liquid Glass: над клавишей всплывает стеклянная линза с крупной буквой
                val lensH = dp(58)
                val lensW = (v.width - sideIn * 2 + dp(22)).coerceAtLeast(dp(52))
                val lx = ((keyL + keyR) / 2 - lensW / 2).coerceIn(0, screenW - lensW)
                val ly = loc[1] + vIn - lensH + dp(8)
                var lp = previews[v]
                if (lp == null) {
                    val tvl = TextView(this).apply {
                        text = label
                        textSize = 30f
                        includeFontPadding = false
                        gravity = Gravity.CENTER
                        setTextColor(textColor)
                        background = if (diamondActive()) {
                            val rl = IntArray(2)
                            root.getLocationOnScreen(rl)
                            val dl = DiamondKeyDrawable(
                                glassTint(Style.LIGHT), dp(18).toFloat(), dp(8).toFloat(),
                                dp(26).toFloat() * glassThick / 50f, night, 1f, glassSpec / 50f,
                                dp(72).toFloat()
                            )
                            dl.fixedOx = (lx - rl[0]).toFloat()
                            dl.fixedOy = (ly - rl[1]).toFloat()
                            dl
                        } else {
                            LiquidGlassDrawable(
                                glassTint(Style.LIGHT), dp(18).toFloat(), dp(12).toFloat(),
                                dp(26).toFloat() * glassThick / 50f, night, 1f, glassSpec / 50f
                            )
                        }
                    }
                    lp = PopupWindow(tvl, lensW, lensH, false).apply {
                        isTouchable = false
                        isClippingEnabled = false
                    }
                    previews[v] = lp
                }
                if (!lp.isShowing) showAtScreen(lp, lx, ly)
                return
            }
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
                        previewColor, (keyL - x).toFloat(), (keyR - x).toFloat(),
                        headH.toFloat(), neck.toFloat(), dp(10).toFloat()
                    )
                }
                pw = PopupWindow(tv, w, h, false).apply {
                    isTouchable = false
                    isClippingEnabled = false
                }
                previews[v] = pw
            }
            if (!pw.isShowing) showAtScreen(pw, x, y)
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
            showAtScreen(pw, x, y)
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
        pendingBounce = when (shiftState) { 1 -> 1; 2 -> 2; else -> 3 }
        build()
    }

    // ---------- вибрация (настроена под линейный мотор Poco F5) ----------

    private enum class Hap { LETTER, SPACE, DELETE, RETURN, MODE, POP, TICK }

    // SYSTEM: родной отклик системы Xiaomi; SOFT/GENTLE: свои мягкие импульсы;
    // CRISP: готовые «щелчки» системы; OFF: без вибрации
    private enum class HapMode(val label: String) {
        SYSTEM("Системная"), SOFT("Мягкая"), GENTLE("Нежная"), CRISP("Чёткая"), OFF("Выключена")
    }

    private var hapMode = HapMode.SOFT

    private val vibrator: Vibrator? by lazy {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as Vibrator
            }
        } catch (_: Exception) {
            null
        }
    }
    private val effects = HashMap<Int, VibrationEffect?>()

    private fun hapFor(style: Style): Hap = when (style) {
        Style.LETTER, Style.PLAIN -> Hap.LETTER
        Style.ENTER -> Hap.RETURN
        else -> Hap.MODE
    }

    // true, если вибрацию обработали (включая «выключено»); false: нужен запасной вариант
    private fun buzz(kind: Hap): Boolean {
        if (hapMode == HapMode.OFF) return true
        val vib = vibrator ?: return false
        return try {
            if (!vib.hasVibrator()) return false
            val key = hapMode.ordinal * 10 + kind.ordinal
            val effect = effects.getOrPut(key) { makeEffect(hapMode, kind, vib) } ?: return false
            if (Build.VERSION.SDK_INT >= 33) {
                // Как системная вибрация при касании: учитывает ползунок силы в настройках
                vib.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                vib.vibrate(effect)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun makeEffect(mode: HapMode, kind: Hap, vib: Vibrator): VibrationEffect? {
        val k = hapStrengthPct / 100f
        val mul = when (kind) {
            Hap.LETTER -> 1.0f
            Hap.SPACE -> 1.2f    // пробел чуть глубже
            Hap.DELETE -> 0.8f   // стирание тише
            Hap.RETURN -> 1.35f  // Enter плотнее
            Hap.MODE -> 1.1f
            Hap.POP -> 1.5f      // всплывающий выбор («ё», «?» → «!»)
            Hap.TICK -> 0.6f     // шаг курсора, повтор стирания
        }

        // «Чёткая» и «Системная»: готовые эффекты, подобранные производителем под мотор
        if (mode == HapMode.CRISP || mode == HapMode.SYSTEM) {
            if (Build.VERSION.SDK_INT >= 29) {
                val id = when (kind) {
                    Hap.LETTER, Hap.SPACE, Hap.DELETE, Hap.TICK -> VibrationEffect.EFFECT_TICK
                    Hap.RETURN, Hap.MODE -> VibrationEffect.EFFECT_CLICK
                    Hap.POP -> VibrationEffect.EFFECT_HEAVY_CLICK
                }
                return VibrationEffect.createPredefined(id)
            }
        }

        // «Мягкая» и «Нежная»
        val soft = mode != HapMode.GENTLE
        // 1) Мягкий низкочастотный «тик» мотора (Android 11+/12+)
        if (Build.VERSION.SDK_INT >= 30) {
            val prim = if (Build.VERSION.SDK_INT >= 31)
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            else VibrationEffect.Composition.PRIMITIVE_TICK
            if (vib.areAllPrimitivesSupported(prim)) {
                val scale = ((if (soft) 0.6f else 0.35f) * mul * k).coerceIn(0.05f, 1f)
                return VibrationEffect.startComposition().addPrimitive(prim, scale).compose()
            }
        }
        // 2) Импульс с плавным нарастанием и спадом (без резкого «удара»)
        if (vib.hasAmplitudeControl()) {
            val peak = ((if (soft) 85 else 48) * mul * k).toInt().coerceIn(1, 255)
            val long = if (kind == Hap.SPACE || kind == Hap.RETURN || kind == Hap.POP) 3L else 0L
            return VibrationEffect.createWaveform(
                longArrayOf(3, 4 + long, 4),
                intArrayOf((peak * 0.45f).toInt().coerceAtLeast(1), peak, (peak * 0.3f).toInt().coerceAtLeast(1)),
                -1
            )
        }
        return VibrationEffect.createOneShot(10L, VibrationEffect.DEFAULT_AMPLITUDE)
    }

    private fun cycleHaptic() {
        hapMode = when (hapMode) {
            HapMode.SOFT -> HapMode.GENTLE
            HapMode.GENTLE -> HapMode.CRISP
            HapMode.CRISP -> HapMode.SYSTEM
            HapMode.SYSTEM -> HapMode.OFF
            HapMode.OFF -> HapMode.SOFT
        }
        effects.clear()
        try { prefs.edit().putInt("hap", hapMode.ordinal).apply() } catch (_: Exception) { }
        Toast.makeText(this, "Вибрация: " + hapMode.label, Toast.LENGTH_SHORT).show()
        build()
        // короткая «проба» нового режима
        handler.postDelayed({
            if (hapMode == HapMode.SYSTEM) {
                @Suppress("DEPRECATION")
                root.performHapticFeedback(
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                )
            } else {
                buzz(Hap.LETTER)
            }
        }, 120)
    }

    private fun feedback(
        v: View,
        fx: Int = AudioManager.FX_KEYPRESS_STANDARD,
        hap: Hap = Hap.LETTER
    ) {
        when (hapMode) {
            HapMode.OFF -> { }
            HapMode.SYSTEM -> {
                @Suppress("DEPRECATION")
                v.performHapticFeedback(
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                )
            }
            else -> if (!buzz(hap)) {
                @Suppress("DEPRECATION")
                v.performHapticFeedback(
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                )
            }
        }
        if (soundOn) audio.playSoundEffect(fx)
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
        if (dblSpace && !editing && now - lastSpaceTime < 500) {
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
