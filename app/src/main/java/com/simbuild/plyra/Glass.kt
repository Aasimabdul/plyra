package com.simbuild.plyra

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewOutlineProvider
import androidx.core.graphics.ColorUtils

private fun alpha(color: Int, fraction: Float) = ColorUtils.setAlphaComponent(color, (fraction.coerceIn(0f, 1f) * 255).toInt())

/**
 * MuPlayer's "Liquid Glass" surface: a translucent vertical gradient with a bright top-left edge that fades
 * through the accent colour. With Liquid Glass off it is a plain solid card.
 */
class GlassDrawable(context: Context, radiusDp: Int, private val opacity: Float) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val radius = radiusDp * density
    private val glass = Store(context).glass
    private val light = context.isLightTheme()
    private val surface = context.themeColor(R.attr.plyraSurface)
    private val elevated = context.themeColor(R.attr.plyraElevated)
    private val accent = context.themeColor(R.attr.plyraAccent)
    private val border = context.themeColor(R.attr.plyraBorder)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val rect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        rect.inset(density / 2, density / 2)
        if (!glass) {
            fill.shader = null
            fill.color = surface
            stroke.shader = null
            stroke.color = border
            return
        }
        fill.color = -0x1000000
        fill.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            alpha(surface, opacity + 0.15f), alpha(elevated, opacity - 0.05f), Shader.TileMode.CLAMP
        )
        val edge = if (light) intArrayOf(alpha(-1, 0.8f), alpha(-1, 0.2f), alpha(-0x1000000, 0.08f))
        else intArrayOf(alpha(-1, 0.4f), alpha(accent, 0.2f), alpha(-1, 0.05f))
        stroke.color = -0x1000000
        stroke.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, edge, null, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val r = minOf(radius, rect.height() / 2)
        canvas.drawRoundRect(rect, r, r, fill)
        canvas.drawRoundRect(rect, r, r, stroke)
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, minOf(radius, bounds.height() / 2f))
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Screen background: soft accent glows, so the translucent surfaces on top have something to show through. */
class BackdropDrawable(context: Context) : Drawable() {
    private val base = context.themeColor(R.attr.plyraBg)
    private val accent = context.themeColor(R.attr.plyraAccent)
    private val secondary = context.themeColor(R.attr.plyraSecondary)
    private val glass = Store(context).glass
    private val top = Paint()
    private val bottom = Paint()

    override fun onBoundsChange(bounds: Rect) {
        val size = maxOf(bounds.width(), bounds.height()).coerceAtLeast(1).toFloat()
        top.shader = RadialGradient(
            bounds.width() * 0.9f, bounds.height() * 0.08f, size * 0.55f,
            alpha(accent, 0.22f), alpha(accent, 0f), Shader.TileMode.CLAMP
        )
        bottom.shader = RadialGradient(
            bounds.width() * 0.05f, bounds.height() * 0.85f, size * 0.6f,
            alpha(secondary, 0.35f), alpha(secondary, 0f), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        canvas.drawColor(base)
        if (!glass) return
        canvas.drawRect(bounds, top)
        canvas.drawRect(bounds, bottom)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/** Gives a view the glass surface and clips its children to the same rounded shape. */
fun View.glass(radiusDp: Int, opacity: Float = 0.65f) {
    background = GlassDrawable(context, radiusDp, opacity)
    outlineProvider = ViewOutlineProvider.BACKGROUND
    clipToOutline = true
}

/**
 * Content surfaces (rows, cards, tiles) are solid tonal cards, not glass: glass is for things that float over other
 * content (player controls, menus, the tab bar). With [stack] the card sits on two thinner layers, like a pile.
 */
class CardDrawable(context: Context, private val radiusDp: Int, private val stack: Boolean) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val surface = context.themeColor(R.attr.plyraSurface)
    private val elevated = context.themeColor(R.attr.plyraElevated)
    private val border = context.themeColor(R.attr.plyraBorder)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density; color = border }
    private val rect = RectF()

    /** Space the pile needs below the card. */
    val pile get() = if (stack) (STEP * 2 * density).toInt() else 0

    override fun draw(canvas: Canvas) {
        val radius = radiusDp * density
        val b = bounds
        if (stack) {
            for (layer in 2 downTo 1) {
                val inset = layer * 7 * density
                rect.set(b.left + inset, b.top + layer * STEP * density, b.right - inset, b.bottom - (2 - layer) * STEP * density)
                fill.color = if (layer == 2) alpha(elevated, 0.55f) else alpha(elevated, 0.85f)
                canvas.drawRoundRect(rect, radius, radius, fill)
                canvas.drawRoundRect(rect, radius, radius, line)
            }
        }
        rect.set(b.left + density / 2, b.top + density / 2, b.right - density / 2, b.bottom - pile - density / 2)
        fill.color = surface
        canvas.drawRoundRect(rect, radius, radius, fill)
        canvas.drawRoundRect(rect, radius, radius, line)
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom - pile, radiusDp * density)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object { const val STEP = 4 }
}

fun View.card(radiusDp: Int, stack: Boolean = false) {
    val drawable = CardDrawable(context, radiusDp, stack)
    background = drawable
    // Pile layers must stay outside the content, so the content never clips them.
    setPadding(paddingLeft, paddingTop, paddingRight, paddingBottom + drawable.pile)
    clipToOutline = false
}
