package com.simbuild.plyra

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.simbuild.plyra.databinding.ActivityHomeBinding

/** Backdrop, search pill and floating tab bar, as in MuPlayer. */
fun styleHome(binding: ActivityHomeBinding) {
    binding.root.background = BackdropDrawable(binding.root.context)
    val density = binding.root.resources.displayMetrics.density
    binding.search.glass(24)
    binding.search.setPadding((18 * density).toInt(), 0, (18 * density).toInt(), 0)
    binding.tabBar.glass(28, 0.72f)
}

/** The selected tab gets a tinted circle behind its icon and a bold label. */
fun highlightTab(tabs: List<TextView>, icons: List<Int>, selected: Int) {
    tabs.forEachIndexed { index, view ->
        val context = view.context
        val density = context.resources.displayMetrics.density
        val chosen = index == selected
        val color = context.themeColor(if (chosen) R.attr.plyraAccent else R.attr.plyraMuted)
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize((34 * density).toInt(), (34 * density).toInt())
            setColor(
                if (chosen) ColorUtils.setAlphaComponent(context.themeColor(R.attr.plyraAccent), 56)
                else android.graphics.Color.TRANSPARENT
            )
        }
        val icon = context.getDrawable(icons[index])!!.mutate().apply { setTint(color) }
        val inset = (7 * density).toInt()
        val layers = LayerDrawable(arrayOf(circle, icon)).apply { setLayerInset(1, inset, inset, inset, inset) }
        view.setCompoundDrawablesWithIntrinsicBounds(null, layers, null, null)
        view.setTextColor(color)
        view.typeface = if (chosen) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        view.isSelected = chosen
    }
}
