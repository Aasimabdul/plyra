package com.simbuild.plyra

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SheetItem(
    val label: String,
    val icon: Int = 0,
    val checked: Boolean = false,
    /** Theme preview colours: background, surface, accent. */
    val swatch: IntArray? = null,
    val onClick: () -> Unit
)

class SheetButton(val label: String, val dismiss: Boolean = true, val onClick: () -> Unit = {})

private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

/**
 * Plyra's menu and dialog style: a translucent panel rising from the bottom, with two thinner layers stacked
 * behind it. Android 12+ devices that allow it also blur what is underneath.
 */
class GlassSheet(
    private val context: Context,
    title: String,
    message: String? = null,
    content: View? = null,
    items: List<SheetItem> = emptyList(),
    buttons: List<SheetButton> = listOf(SheetButton("Close"))
) {
    val dialog = Dialog(context)
    private val messageView = text(message.orEmpty(), 14f, R.attr.plyraMuted)
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    init {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            glass(28, 0.82f)
            setPadding(context.dp(12), context.dp(16), context.dp(12), context.dp(8))
        }
        panel.addView(text(title, 19f, R.attr.plyraText).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(context.dp(10), 0, context.dp(10), context.dp(8))
        })
        messageView.setPadding(context.dp(10), 0, context.dp(10), context.dp(8))
        messageView.visibility = if (message == null) View.GONE else View.VISIBLE
        panel.addView(messageView)
        content?.let { panel.addView(it, LinearLayout.LayoutParams(-1, -2)) }
        items.forEach { add(it) }
        panel.addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(context).apply { gravity = Gravity.END }
        buttons.forEach { button ->
            bar.addView(text(button.label, 14f, R.attr.plyraAccent).apply {
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                minWidth = context.dp(64)
                minHeight = context.dp(48)
                setPadding(context.dp(12), 0, context.dp(12), 0)
                ripple(this)
                setOnClickListener {
                    if (button.dismiss) dialog.dismiss()
                    button.onClick()
                }
            })
        }
        panel.addView(bar)

        // The stack: two narrower layers peeking out above the panel.
        val stack = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(10))
        }
        for ((inset, opacity) in listOf(28 to 0.25f, 14 to 0.45f)) {
            stack.addView(View(context).apply { glass(18, opacity) }, LinearLayout.LayoutParams(-1, context.dp(18)).apply {
                setMargins(context.dp(inset), 0, context.dp(inset), -context.dp(9))
            })
        }
        stack.addView(panel, LinearLayout.LayoutParams(-1, -2, 0f))

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(stack)
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val screen = context.resources.displayMetrics.widthPixels
            window.setLayout(minOf(screen, context.dp(480)), WindowManager.LayoutParams.WRAP_CONTENT)
            window.setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            window.setDimAmount(0.45f)
            window.setWindowAnimations(androidx.appcompat.R.style.Animation_AppCompat_Dialog)
            if (Build.VERSION.SDK_INT >= 31 && Store(context).glass) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.also { it.blurBehindRadius = context.dp(16) }
            }
        }
    }

    fun show(): GlassSheet {
        dialog.show()
        return this
    }

    fun dismiss() = dialog.dismiss()

    fun setMessage(value: String) {
        messageView.text = value
        messageView.visibility = View.VISIBLE
    }

    fun add(item: SheetItem) {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(48)
            setPadding(context.dp(10), context.dp(4), context.dp(10), context.dp(4))
            if (item.checked) background = GradientDrawable().apply {
                cornerRadius = context.dp(14).toFloat()
                setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(context.themeColor(R.attr.plyraAccent), 45))
            }
            ripple(this)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                dialog.dismiss()
                item.onClick()
            }
        }
        item.swatch?.let { colors ->
            row.addView(View(context).apply { background = swatch(colors) }, LinearLayout.LayoutParams(context.dp(28), context.dp(28)))
        }
        if (item.icon != 0) {
            row.addView(ImageView(context).apply {
                setImageResource(item.icon)
                setColorFilter(context.themeColor(R.attr.plyraAccent))
            }, LinearLayout.LayoutParams(context.dp(24), context.dp(24)))
        }
        row.addView(text(item.label, 15f, if (item.checked) R.attr.plyraAccent else R.attr.plyraText).apply {
            if (item.icon != 0 || item.swatch != null) setPadding(context.dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (item.checked) row.addView(text("✓", 16f, R.attr.plyraAccent).apply { contentDescription = "Selected" })
        list.addView(row)
    }

    private fun swatch(colors: IntArray): LayerDrawable {
        fun circle(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        val outer = circle(colors[0]).apply { setStroke(context.dp(1), context.themeColor(R.attr.plyraMuted)) }
        return LayerDrawable(arrayOf(outer, circle(colors[1]), circle(colors[2]))).apply {
            setLayerInset(1, context.dp(4), context.dp(4), context.dp(4), context.dp(4))
            setLayerInset(2, context.dp(9), context.dp(9), context.dp(9), context.dp(9))
        }
    }

    private fun text(value: String, size: Float, color: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(context.themeColor(color))
    }

    private fun ripple(view: View) {
        val value = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        view.foreground = context.getDrawable(value.resourceId)
    }
}

/** A single-choice (or, with [checked] = -1, plain action) menu in the glass style. */
fun Context.glassMenu(title: String, labels: List<String>, checked: Int = -1, icons: List<Int> = emptyList(), onPick: (Int) -> Unit) =
    GlassSheet(this, title, items = labels.mapIndexed { index, label ->
        SheetItem(label, icons.getOrElse(index) { 0 }, index == checked) { onPick(index) }
    }).show()
