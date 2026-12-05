package com.simbuild.plyra

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatSeekBar
import kotlin.math.sin

/** MuPlayer's seek bar: the played part is a wave that moves while [playing]. Touch handling is SeekBar's own. */
class WaveSeekBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : AppCompatSeekBar(context, attrs) {
    private val density = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val accent = context.themeColor(R.attr.plyraAccent)
    private val rest = context.themeColor(R.attr.plyraInactive)
    private var phase = 0f

    var playing = false
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val start = paddingLeft.toFloat()
        val end = (width - paddingRight).toFloat()
        val middle = height / 2f
        val at = start + (end - start) * (if (max > 0) progress.toFloat() / max else 0f)
        val waving = playing && !isPressed
        line.strokeWidth = (if (isPressed) 8 else 4) * density

        line.color = rest
        canvas.drawLine(at, middle, end, middle, line)

        path.reset()
        path.moveTo(start, middle)
        val amplitude = if (waving) 4 * density else 0f
        var x = start
        while (x < at) {
            path.lineTo(x, middle + sin((x - start) / (10 * density) + phase) * amplitude)
            x += 2 * density
        }
        path.lineTo(at, middle)
        line.color = accent
        canvas.drawPath(path, line)

        dot.color = accent
        canvas.drawCircle(at, middle, (if (isPressed) 11 else 7) * density, dot)

        if (waving) {
            phase = (phase + 0.25f) % (2 * Math.PI.toFloat())
            postInvalidateDelayed(50) // 20 frames a second is smooth enough and easy on the battery
        }
    }
}
