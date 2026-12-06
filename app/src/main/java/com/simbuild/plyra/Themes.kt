package com.simbuild.plyra

import android.content.Context
import android.content.res.Configuration
import android.util.TypedValue

/** The ten themes of MuPlayer. [swatch] is background, surface and accent for the theme chooser. */
data class ThemeChoice(val id: String, val name: String, val style: Int, val swatch: IntArray)

object Themes {
    val all: List<ThemeChoice> = listOf(
        ThemeChoice("navy_blue", "Navy Blue", R.style.Theme_Plyra_NavyBlue, intArrayOf(0xFF101820.toInt(), 0xFF1B2938.toInt(), 0xFF4D8DFF.toInt())),
        ThemeChoice("system_adaptive", "System Adaptive", R.style.Theme_Plyra_SystemDark, intArrayOf(0xFF000000.toInt(), 0xFF161616.toInt(), 0xFFFFFFFF.toInt())),
        ThemeChoice("neon_blue", "Neon Blue", R.style.Theme_Plyra_NeonBlue, intArrayOf(0xFF050B14.toInt(), 0xFF0D1828.toInt(), 0xFF36D9FF.toInt())),
        ThemeChoice("amoled_black", "AMOLED Black", R.style.Theme_Plyra_Amoled, intArrayOf(0xFF000000.toInt(), 0xFF080808.toInt(), 0xFFFFFFFF.toInt())),
        ThemeChoice("pure_white", "Pure White", R.style.Theme_Plyra_PureWhite, intArrayOf(0xFFFAFAFC.toInt(), 0xFFFFFFFF.toInt(), 0xFF2858D8.toInt())),
        ThemeChoice("purple_galaxy", "Purple Galaxy", R.style.Theme_Plyra_PurpleGalaxy, intArrayOf(0xFF100B1B.toInt(), 0xFF1D1530.toInt(), 0xFFD6BFFF.toInt())),
        ThemeChoice("emerald_forest", "Emerald Forest", R.style.Theme_Plyra_EmeraldForest, intArrayOf(0xFF0A1713.toInt(), 0xFF14251F.toInt(), 0xFF75F0C8.toInt())),
        ThemeChoice("sunset_amber", "Sunset Amber", R.style.Theme_Plyra_SunsetAmber, intArrayOf(0xFF17100D.toInt(), 0xFF291C16.toInt(), 0xFFFFD27D.toInt())),
        ThemeChoice("crimson_red", "Crimson Red", R.style.Theme_Plyra_CrimsonRed, intArrayOf(0xFF160C10.toInt(), 0xFF26151B.toInt(), 0xFFFF8494.toInt())),
        ThemeChoice("arctic_cyan", "Arctic Cyan", R.style.Theme_Plyra_ArcticCyan, intArrayOf(0xFF09151A.toInt(), 0xFF12252C.toInt(), 0xFF8CEEFF.toInt()))
    )

    fun current(context: Context): ThemeChoice {
        val id = Store(context).theme
        return all.firstOrNull { it.id == id } ?: all.first()
    }

    /** Call before the activity inflates anything. */
    fun apply(context: Context) {
        val choice = current(context)
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val light = choice.id == "system_adaptive" && night != Configuration.UI_MODE_NIGHT_YES
        context.setTheme(if (light) R.style.Theme_Plyra_SystemLight else choice.style)
    }
}

fun Context.themeColor(attribute: Int): Int {
    val value = TypedValue()
    theme.resolveAttribute(attribute, value, true)
    return value.data
}

fun Context.isLightTheme(): Boolean = themeColor(R.attr.plyraLight) != 0
