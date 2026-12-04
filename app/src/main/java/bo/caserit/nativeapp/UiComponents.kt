// app/src/main/java/bo/caserit/nativeapp/UiComponents.kt
package bo.caserit.nativeapp

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

enum class Tone { POSITIVE, NEUTRAL, WARNING, ACCENT }

fun tone(positive: Boolean) = if (positive) Tone.POSITIVE else Tone.WARNING

fun NativeUi.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun NativeUi.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun stretch() = LinearLayout.LayoutParams(-1, -2)

fun weighted(weight: Float = 1f) = LinearLayout.LayoutParams(0, -2, weight)

fun NativeUi.rounded(color: Int, radius: Int = 18, stroke: Int? = null) = GradientDrawable().apply {
    setColor(color); cornerRadius = dp(radius).toFloat(); stroke?.let { setStroke(dp(1), it) }
}

fun NativeUi.roundedTop(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    val value = dp(radius).toFloat()
    cornerRadii = floatArrayOf(value, value, value, value, 0f, 0f, 0f, 0f)
}

fun NativeUi.gradient(radius: Int, vararg colors: Int) = GradientDrawable(
    GradientDrawable.Orientation.TL_BR, colors
).apply { cornerRadius = dp(radius).toFloat() }

fun NativeUi.label(text: String, size: Float = 15f, bold: Boolean = false, color: Int = Palette.ink) = TextView(this).apply {
    this.text = text; textSize = size; setTextColor(color)
    typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    setLineSpacing(dp(2).toFloat(), 1.05f)
    setPadding(0, dp(4), 0, dp(4))
}

fun NativeUi.display(text: String, size: Float = 27f, color: Int = Palette.ink) = label(text, size, true, color).apply {
    typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    letterSpacing = -0.025f
    setPadding(0, dp(6), 0, dp(6))
}

fun NativeUi.overline(text: String, color: Int = Palette.muted) = label(text.uppercase(), 11f, true, color).apply {
    letterSpacing = 0.09f
}

fun NativeUi.caption(text: String, color: Int = Palette.muted) = label(text, 13f, false, color)

fun NativeUi.iconView(name: String, color: Int = Palette.forest, size: Int = 20) = ImageView(this).apply {
    setImageDrawable(UiIcon(name, color))
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}

fun NativeUi.card(parent: LinearLayout, block: LinearLayout.() -> Unit): LinearLayout = column().apply {
    setPadding(dp(18), dp(16), dp(18), dp(18))
    background = rounded(Palette.surface, 22, Palette.line)
    elevation = dp(2).toFloat()
    parent.addView(this, stretch().apply { topMargin = dp(5); bottomMargin = dp(13) })
    block()
}

fun NativeUi.tintedCard(parent: LinearLayout, fill: Int, block: LinearLayout.() -> Unit): LinearLayout = column().apply {
    setPadding(dp(16), dp(14), dp(16), dp(14))
    background = rounded(fill, 20)
    parent.addView(this, stretch().apply { topMargin = dp(4); bottomMargin = dp(12) })
    block()
}

fun NativeUi.hero(parent: LinearLayout, top: String, title: String, subtitle: String) {
    column().apply {
        setPadding(dp(22), dp(22), dp(22), dp(24))
        background = gradient(26, Palette.forest, Palette.forestDeep)
        elevation = dp(3).toFloat()
        addView(overline(top, Palette.amber))
        addView(display(title, 29f, Palette.onDark))
        addView(label(subtitle, 15f, false, Palette.onDarkMuted))
        parent.addView(this, stretch().apply { topMargin = dp(4); bottomMargin = dp(16) })
    }
}

fun NativeUi.sectionTitle(parent: LinearLayout, title: String, subtitle: String = "") {
    parent.addView(display(title, 23f), stretch().apply { topMargin = dp(8) })
    if (subtitle.isNotEmpty()) parent.addView(caption(subtitle), stretch().apply { bottomMargin = dp(6) })
}

fun NativeUi.divider(parent: LinearLayout) {
    parent.addView(View(this).apply { setBackgroundColor(Palette.line) },
        LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(10); bottomMargin = dp(10) })
}

fun NativeUi.metaLine(parent: LinearLayout, icon: String, text: String) {
    row().apply {
        addView(iconView(icon, Palette.muted, 15), LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(8) })
        addView(caption(text), weighted())
        parent.addView(this, stretch().apply { topMargin = dp(2); bottomMargin = dp(2) })
    }
}

fun NativeUi.statRow(parent: LinearLayout, items: List<Triple<String, String, Int>>) {
    val holder = row().apply { gravity = Gravity.TOP }
    items.forEachIndexed { index, (title, value, fill) ->
        val tile = column().apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(fill, 18)
            addView(display(value, 24f))
            addView(overline(title))
        }
        holder.addView(tile, weighted().apply { if (index > 0) marginStart = dp(10) })
    }
    parent.addView(holder, stretch().apply { topMargin = dp(4); bottomMargin = dp(12) })
}

private fun NativeUi.baseButton(text: String, action: () -> Unit) = Button(this).apply {
    this.text = text; isAllCaps = false; minHeight = dp(52); minimumWidth = 0; minWidth = 0
    textSize = 15f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setPadding(dp(16), dp(12), dp(16), dp(12))
    backgroundTintList = null
    stateListAnimator = null
    layoutParams = stretch().apply { topMargin = dp(6); bottomMargin = dp(4) }
    setOnClickListener { if (canInteract()) action() }
}

fun NativeUi.primaryButton(text: String, action: () -> Unit) = baseButton(text, action).apply {
    background = RippleDrawable(ColorStateList.valueOf(Palette.rippleLight), rounded(Palette.accent, 16), null)
    setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(Palette.disabledInk, Palette.onDark)))
}

fun NativeUi.brandButton(text: String, action: () -> Unit) = baseButton(text, action).apply {
    background = RippleDrawable(ColorStateList.valueOf(Palette.rippleLight), rounded(Palette.forest, 16), null)
    setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(Palette.disabledInk, Palette.onDark)))
}

fun NativeUi.button(text: String, action: () -> Unit) = baseButton(text, action).apply {
    background = RippleDrawable(ColorStateList.valueOf(Palette.rippleDark), rounded(Palette.surface, 16, Palette.line), null)
    setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(Palette.disabledInk, Palette.forest)))
}

fun NativeUi.quietButton(text: String, action: () -> Unit) = baseButton(text, action).apply {
    background = RippleDrawable(ColorStateList.valueOf(Palette.rippleDark), rounded(Color.TRANSPARENT, 16), null)
    setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(Palette.disabledInk, Palette.muted)))
}

fun NativeUi.badge(text: String, tone: Tone = Tone.NEUTRAL) = label(text, 12f, true).apply {
    val fill = when (tone) {
        Tone.POSITIVE -> Palette.positiveSoft
        Tone.WARNING -> Palette.warningSoft
        Tone.ACCENT -> Palette.accentSoft
        Tone.NEUTRAL -> Palette.sage
    }
    setTextColor(when (tone) {
        Tone.POSITIVE -> Palette.positive
        Tone.WARNING -> Palette.warningInk
        Tone.ACCENT -> Palette.accent
        Tone.NEUTRAL -> Palette.forest
    })
    setPadding(dp(11), dp(7), dp(11), dp(7))
    background = rounded(fill, 10)
    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4); bottomMargin = dp(8) }
}

fun NativeUi.pricePill(text: String) = label(text, 17f, true, Palette.onDark).apply {
    setPadding(dp(13), dp(7), dp(13), dp(7))
    background = rounded(Palette.forest, 12)
    layoutParams = LinearLayout.LayoutParams(-2, -2)
}

fun NativeUi.chips(parent: LinearLayout, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    val strip = row().apply { setPadding(0, dp(4), 0, dp(6)) }
    options.forEach { option ->
        val active = option == selected
        strip.addView(label(option, 13f, true, if (active) Palette.onDark else Palette.forest).apply {
            setPadding(dp(15), dp(10), dp(15), dp(10))
            background = RippleDrawable(ColorStateList.valueOf(Palette.rippleDark),
                rounded(if (active) Palette.forest else Palette.surface, 14, if (active) null else Palette.line), null)
            isClickable = true; isFocusable = true
            setOnClickListener { if (canInteract()) onSelect(option) }
        }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
    }
    parent.addView(HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false; clipToPadding = false; addView(strip)
    }, stretch())
}

fun NativeUi.edit(parent: LinearLayout, title: String, value: String = "", numeric: Boolean = false, hint: String = ""): EditText {
    parent.addView(overline(title, Palette.muted), stretch().apply { topMargin = dp(8) })
    return EditText(this).apply {
        setText(value); textSize = 16f; setTextColor(Palette.ink); minHeight = dp(52)
        setPadding(dp(15), dp(13), dp(15), dp(13))
        if (hint.isNotEmpty()) { this.hint = hint; setHintTextColor(Palette.disabledInk) }
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rounded(Palette.surface, 14, Palette.forest))
            addState(intArrayOf(), rounded(Palette.canvas, 14, Palette.line))
        }
        inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or
            InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        contentDescription = title
        parent.addView(this, stretch().apply { bottomMargin = dp(10) })
    }
}

fun NativeUi.passwordField(parent: LinearLayout, title: String): EditText =
    edit(parent, title).apply {
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        transformationMethod = PasswordTransformationMethod.getInstance()
        setSaveEnabled(false)
    }

fun NativeUi.checkbox(parent: LinearLayout, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    parent.addView(CheckBox(this).apply {
        text = title; isChecked = checked; minHeight = dp(50); textSize = 15f
        setTextColor(Palette.ink)
        buttonTintList = ColorStateList.valueOf(Palette.forest)
        setOnCheckedChangeListener { _, value -> onChange(value) }
    }, stretch())
}

fun NativeUi.photoFrame(parent: LinearLayout, height: Int, description: String, radius: Int = 18) = ImageView(this).apply {
    scaleType = ImageView.ScaleType.CENTER_INSIDE
    contentDescription = description
    setImageDrawable(UiIcon("photo", Palette.disabledInk, intrinsic = dp(38)))
    background = rounded(Palette.sage, radius)
    clipToOutline = true
    parent.addView(this, LinearLayout.LayoutParams(-1, dp(height)).apply { bottomMargin = dp(12) })
}

fun NativeUi.thumbFrame(parent: LinearLayout, size: Int, description: String) = ImageView(this).apply {
    scaleType = ImageView.ScaleType.CENTER_INSIDE
    contentDescription = description
    setImageDrawable(UiIcon("photo", Palette.disabledInk, intrinsic = dp(20)))
    background = rounded(Palette.sage, 14)
    clipToOutline = true
    parent.addView(this, LinearLayout.LayoutParams(dp(size), dp(size)).apply { marginEnd = dp(13) })
}

fun NativeUi.emptyState(parent: LinearLayout, title: String, description: String, icon: String = "dish") {
    card(parent) {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(20), dp(26), dp(20), dp(26))
        addView(column().apply {
            gravity = Gravity.CENTER
            background = rounded(Palette.sage, 22)
            addView(iconView(icon, Palette.forest, 26), LinearLayout.LayoutParams(dp(26), dp(26)))
        }, LinearLayout.LayoutParams(dp(62), dp(62)).apply { bottomMargin = dp(14) })
        addView(display(title, 20f).apply { gravity = Gravity.CENTER })
        addView(caption(description).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(4)) })
    }
}

fun NativeUi.navigationItem(icon: String, title: String, selected: Boolean, action: () -> Unit) = column().apply {
    gravity = Gravity.CENTER; minimumHeight = dp(62); setPadding(dp(2), dp(7), dp(2), dp(7))
    isFocusable = true; isClickable = true; isSelected = selected
    contentDescription = title
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    background = RippleDrawable(ColorStateList.valueOf(Palette.rippleDark),
        rounded(if (selected) Palette.sage else Color.TRANSPARENT, 16), null)
    addView(iconView(icon, if (selected) Palette.forest else Palette.muted, 22),
        LinearLayout.LayoutParams(dp(22), dp(22)))
    addView(label(title, 11f, selected, if (selected) Palette.forest else Palette.muted).apply {
        gravity = Gravity.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    })
    setOnClickListener { if (canInteract()) action() }
}

fun NativeUi.navigationBar(items: List<Triple<String, String, Boolean>>, onSelect: (String) -> Unit): LinearLayout {
    val bar = row().apply {
        setPadding(dp(10), dp(8), dp(10), dp(8))
        setBackgroundColor(Palette.surface)
        elevation = dp(10).toFloat()
    }
    items.forEach { (target, title, selected) ->
        bar.addView(navigationItem(target, title, selected) { onSelect(target) },
            weighted().apply { marginStart = dp(2); marginEnd = dp(2) })
    }
    return bar
}
