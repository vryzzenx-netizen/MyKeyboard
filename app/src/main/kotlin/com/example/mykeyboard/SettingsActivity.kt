private fun hero(): View {
    val box = LinearLayout(this)
    box.orientation = LinearLayout.HORIZONTAL
    box.gravity = Gravity.CENTER_VERTICAL
    box.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18))

    val g = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (ui.dark) intArrayOf(
            Color.parseColor("#1C1C24"),
            Color.parseColor("#0F0F14")
        ) else intArrayOf(
            Color.WHITE,
            Color.parseColor("#E8EAF2")
        )
    )
    g.cornerRadius = ui.dp(26).toFloat()
    box.background = g

    // Значок Android — эмодзи вместо отсутствующей картинки
    val iconBox = FrameLayout(this)
    iconBox.background = ui.round(Color.BLACK, 22)

    val emoji = TextView(this)
    emoji.text = "🤖"
    emoji.textSize = 42f
    emoji.gravity = Gravity.CENTER

    val ip = FrameLayout.LayoutParams(
        ui.dp(60),
        ui.dp(60)
    )
    ip.gravity = Gravity.CENTER
    iconBox.addView(emoji, ip)

    box.addView(
        iconBox,
        LinearLayout.LayoutParams(ui.dp(84), ui.dp(84))
    )

    val texts = LinearLayout(this)
    texts.orientation = LinearLayout.VERTICAL

    val tp = LinearLayout.LayoutParams(0, ui.WRAP, 1f)
    tp.leftMargin = ui.dp(16)
    texts.layoutParams = tp

    texts.addView(
        ui.label("Моя клавиатура", 23f, ui.textC, true)
    )

    val sub = ui.label(
        "Красивая клавиатура с Liquid Glass, эффектами печатания и тонкой настройкой",
        13.5f,
        ui.subC,
        false
    )

    sub.setPadding(0, ui.dp(4), 0, 0)
    texts.addView(sub)

    box.addView(texts)

    return box
}