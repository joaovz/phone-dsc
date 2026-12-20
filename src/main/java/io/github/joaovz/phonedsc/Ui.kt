package io.github.joaovz.phonedsc

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The colors of one theme.
 *
 * NIGHT is red on black to keep the eyes dark-adapted; LIGHT and DARK follow
 * the phone's system theme.
 *
 * @property light true when the background is light, so the status bar icons must be dark.
 * @property text2 secondary text, dimmer than [text].
 */
class Palette(
    val light: Boolean,
    val bg: Int,
    val surface: Int,
    val outline: Int,
    val outlineStrong: Int,
    val text: Int,
    val text2: Int,
    val accent: Int,
    val button: Int,
    val onButton: Int,
    val chip: Int,
    val onChip: Int,
    val track: Int,
    val scrim: Int,
    val icon: Int,
) {
    companion object {
        private fun c(hex: String) = Color.parseColor(hex)

        val NIGHT = Palette(
            light = false, bg = c("#000000"), surface = c("#120303"), outline = c("#2E0808"),
            outlineStrong = c("#5C1414"), text = c("#FF5A5A"), text2 = c("#D64C4C"), accent = c("#FF6B6B"),
            button = c("#5C0F0F"), onButton = c("#FF6B6B"), chip = c("#2A0707"), onChip = c("#FF6B6B"),
            track = c("#2A0707"), scrim = c("#C7000000"), icon = c("#FF5A5A"),
        )
        val LIGHT = Palette(
            light = true, bg = c("#F4F5F7"), surface = c("#FFFFFF"), outline = c("#E1E4EA"),
            outlineStrong = c("#C5CBD5"), text = c("#14171C"), text2 = c("#5B6472"), accent = c("#2F5BD3"),
            button = c("#2F5BD3"), onButton = c("#FFFFFF"), chip = c("#E3EAFB"), onChip = c("#1E3F9E"),
            track = c("#E3E7EE"), scrim = c("#7314171C"), icon = c("#3A4250"),
        )
        val DARK = Palette(
            light = false, bg = c("#111318"), surface = c("#1B1E25"), outline = c("#2B303A"),
            outlineStrong = c("#3E4552"), text = c("#E6E8EC"), text2 = c("#A5ADBA"), accent = c("#8AB4FF"),
            button = c("#8AB4FF"), onButton = c("#0B1B3D"), chip = c("#22304F"), onChip = c("#BCD2FF"),
            track = c("#2B303A"), scrim = c("#99000000"), icon = c("#C9CED6"),
        )
    }
}

/** How a button is drawn: solid, outlined, or text only. */
enum class ButtonStyle { FILLED, OUTLINED, TEXT }

/** Makes a view take the remaining width of its row; returns it for chaining. */
fun <T : View> T.grow(): T = apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }

/**
 * Creates the app's views in one theme: text, cards, rows and columns, buttons and chips.
 *
 * Plain Android views styled in code, so the app needs no UI library and stays tiny.
 *
 * @param context the activity.
 * @param p       colors of the theme.
 */
class Ui(private val context: Context, val p: Palette) {
    private val density = context.resources.displayMetrics.density

    /** Medium-weight (500) system font, for titles and buttons. */
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /** Converts density-independent pixels to pixels. */
    fun dp(value: Int) = (value * density + 0.5f).toInt()

    /**
     * Creates a text view.
     * @param size     text size in sp.
     * @param color    text color.
     * @param typeface font.
     * @param value    initial text.
     * @return the text view.
     */
    fun text(size: Float, color: Int = p.text, typeface: Typeface = Typeface.DEFAULT, value: CharSequence = "") =
        TextView(context).apply {
            textSize = size
            setTextColor(color)
            this.typeface = typeface
            text = value
        }

    /** Small upper-case caption shown above a value. */
    fun label(value: String) = text(11f, p.text2, medium, value.uppercase()).apply { letterSpacing = 0.08f }

    /** Large monospaced readout. */
    fun readout() = text(32f, p.text, Typeface.MONOSPACE)

    /**
     * Caption plus value, as used in the server card.
     * @param caption label above the value.
     * @param value   the value.
     * @param mono    true for a monospaced value (numbers).
     * @return the stacked pair.
     */
    fun field(caption: String, value: String, mono: Boolean = true) =
        column(3, label(caption), text(15f, p.text, if (mono) Typeface.MONOSPACE else Typeface.DEFAULT, value))

    /**
     * Lays views out left to right with a fixed gap between them, centred vertically.
     * @param gap      space between children, in dp.
     * @param children the views, in order.
     * @return the row.
     */
    fun row(gap: Int, vararg children: View) =
        line(LinearLayout.HORIZONTAL, gap, children).apply { gravity = Gravity.CENTER_VERTICAL }

    /**
     * Lays views out top to bottom with a fixed gap between them.
     * @param gap      space between children, in dp.
     * @param children the views, in order.
     * @return the column.
     */
    fun column(gap: Int, vararg children: View) = line(LinearLayout.VERTICAL, gap, children)

    /**
     * Lays views out in a line with a fixed gap between them; [row] and [column] use it.
     * @param orientation LinearLayout.HORIZONTAL or LinearLayout.VERTICAL.
     * @param gap         space between children, in dp.
     * @param children    the views, in order.
     * @return the layout.
     */
    private fun line(orientation: Int, gap: Int, children: Array<out View>) = LinearLayout(context).apply {
        this.orientation = orientation
        dividerDrawable = GradientDrawable().apply { setSize(dp(gap), dp(gap)) } // transparent spacer
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        children.forEach { addView(it) }
    }

    /**
     * Equal-width columns.
     * @param gap      space between columns, in dp.
     * @param children one view per column.
     * @return the row.
     */
    fun columns(gap: Int, vararg children: View) = row(gap).apply {
        gravity = Gravity.TOP
        children.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }
    }

    /**
     * Rounded panel holding a column of views.
     * @param gap      space between children, in dp.
     * @param children the views, top to bottom.
     * @return the card.
     */
    fun card(gap: Int, vararg children: View) = column(gap, *children).apply {
        background = shape(p.surface, 20, p.outline)
        setPadding(dp(18), dp(16), dp(18), dp(16))
    }

    /** Thin horizontal line. */
    fun divider() = View(context).apply {
        setBackgroundColor(p.outline)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
    }

    /**
     * Rounded rectangle (or circle) drawable.
     * @param fill   fill color.
     * @param radius corner radius in dp.
     * @param stroke outline color, or null for none.
     * @return the drawable.
     */
    fun shape(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    /** Wraps a shape in a touch ripple of the accent color. */
    private fun pressable(content: Drawable, radius: Int) =
        RippleDrawable(ColorStateList.valueOf(p.accent and 0x33FFFFFF), content, shape(Color.WHITE, radius))

    /**
     * Pill-shaped button.
     * @param label   button text.
     * @param style   how it is drawn.
     * @param onClick action on tap.
     * @return the button.
     */
    fun button(label: String, style: ButtonStyle, onClick: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        typeface = medium
        stateListAnimator = null // no raised shadow
        minWidth = 0
        minimumWidth = 0
        minHeight = dp(48) // Android's minimum touch target
        minimumHeight = dp(48)
        restyle(this, style)
        setOnClickListener { onClick() }
    }

    /**
     * Changes how an existing button is drawn.
     * @param button the button.
     * @param style  the new style.
     */
    fun restyle(button: Button, style: ButtonStyle) {
        val padding = dp(if (style == ButtonStyle.TEXT) 16 else 22)
        button.setPadding(padding, 0, padding, 0)
        button.setTextColor(if (style == ButtonStyle.FILLED) p.onButton else p.accent)
        button.background = pressable(
            when (style) {
                ButtonStyle.FILLED -> shape(p.button, 22)
                ButtonStyle.OUTLINED -> shape(Color.TRANSPARENT, 22, p.outlineStrong)
                ButtonStyle.TEXT -> shape(Color.TRANSPARENT, 22)
            }, 22
        )
    }

    /**
     * Round 48 dp button showing an icon.
     * @param icon        drawable resource.
     * @param description what it does, for screen readers.
     * @param on          for an on/off button, its state: on draws a filled circle behind the icon, and
     *                    screen readers say "On" or "Off" (Android 11+); null for a plain button.
     * @param onClick     action on tap.
     * @return the button.
     */
    fun iconButton(icon: Int, description: String, on: Boolean?, onClick: () -> Unit) =
        ImageButton(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(p.icon)
            contentDescription = description
            if (on != null && Build.VERSION.SDK_INT >= 30) stateDescription = if (on) "On" else "Off"
            background = pressable(shape(if (on == true) p.chip else Color.TRANSPARENT, 24), 24)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            setOnClickListener { onClick() }
        }

    /**
     * Small rounded tag.
     * @param value text.
     * @param icon  drawable resource shown before the text, or 0 for none.
     * @return the chip.
     */
    fun chip(value: String, icon: Int = 0) = text(12f, p.onChip, medium, value).apply {
        background = shape(p.chip, 12)
        setPadding(dp(if (icon == 0) 10 else 8), dp(4), dp(10), dp(4))
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        compoundDrawablePadding = dp(4)
        compoundDrawableTintList = ColorStateList.valueOf(p.onChip)
    }

    /**
     * Small filled circle.
     * @param color fill color.
     * @return the dot, 10 dp wide.
     */
    fun dot(color: Int) = View(context).apply {
        background = GradientDrawable().apply { setShape(GradientDrawable.OVAL); setColor(color) }
        layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
    }
}
