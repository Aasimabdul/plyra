package com.simbuild.plyra

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import org.videolan.libvlc.MediaPlayer
import java.util.Locale
import kotlin.math.roundToInt

private fun Activity.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

private fun Activity.label(text: String) = TextView(this).apply {
    this.text = text
    textSize = 13f
    setTextColor(themeColor(R.attr.plyraMuted))
    setPadding(dp(10), dp(10), dp(10), 0)
}

/** A scrolling area of at most [height] dp and at most 55% of the screen, so landscape phones keep room for buttons. */
private fun Activity.scrollBox(height: Int, content: LinearLayout) = ScrollView(this).apply {
    addView(content)
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, minOf(dp(height), (resources.displayMetrics.heightPixels * 0.55).toInt())
    )
}

private fun onChanged(done: (Int) -> Unit, live: ((Int) -> Unit)? = null) = object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser) live?.invoke(progress)
    }
    override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
    override fun onStopTrackingTouch(seekBar: SeekBar) = done(seekBar.progress)
}

/** Equalizer on/off and the libVLC presets; "Custom bands" opens one slider per band. */
fun Activity.showEqualizer(store: Store, onChange: () -> Unit) {
    val items = mutableListOf<SheetItem>()
    items += SheetItem("Equalizer: " + if (store.eqOn) "On" else "Off", R.drawable.ic_equalizer, store.eqOn) {
        store.eqOn = !store.eqOn
        onChange()
        showEqualizer(store, onChange)
    }
    items += SheetItem("Custom bands…", checked = store.eqOn && store.eqPreset < 0) { showBands(store, onChange) }
    for (index in 0 until MediaPlayer.Equalizer.getPresetCount()) {
        items += SheetItem(MediaPlayer.Equalizer.getPresetName(index), checked = store.eqOn && store.eqPreset == index) {
            store.eqPreset = index
            store.eqOn = true
            onChange()
        }
    }
    GlassSheet(this, "Equalizer", items = items).show()
}

private fun Activity.showBands(store: Store, onChange: () -> Unit) {
    val count = MediaPlayer.Equalizer.getBandCount()
    val values = FloatArray(count + 1) // pre-amp, then one value per band, in dB
    if (store.eqPreset >= 0) {
        val preset = MediaPlayer.Equalizer.createFromPreset(store.eqPreset)
        values[0] = preset.preAmp
        for (band in 0 until count) values[band + 1] = preset.getAmp(band)
    } else {
        store.eqValues().copyInto(values, 0, 0, minOf(values.size, store.eqValues().size))
    }
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun slider(title: String, index: Int) {
        val caption = label("")
        fun show() { caption.text = String.format(Locale.US, "%s   %+.1f dB", title, values[index]) }
        show()
        box.addView(caption)
        box.addView(SeekBar(this).apply {
            max = 400
            progress = ((values[index] + 20f) * 10).roundToInt().coerceIn(0, 400)
            contentDescription = title
            setOnSeekBarChangeListener(onChanged(done = {
                store.eqPreset = -1
                store.eqOn = true
                store.setEqValues(values)
                onChange()
            }, live = { values[index] = it / 10f - 20f; show() }))
        })
    }
    slider("Pre-amp", 0)
    for (band in 0 until count) {
        val hz = MediaPlayer.Equalizer.getBandFrequency(band)
        slider(if (hz >= 1000) String.format(Locale.US, "%.0f kHz", hz / 1000) else String.format(Locale.US, "%.0f Hz", hz), band + 1)
    }
    GlassSheet(this, "Equalizer bands", content = scrollBox(330, box)).show()
}

/** Brightness, contrast, saturation and gamma of the picture itself, applied with libVLC's "adjust" video filter. */
fun Activity.showAdjust(store: Store, apply: () -> Unit) {
    val values = floatArrayOf(store.adjBrightness, store.adjContrast, store.adjSaturation, store.adjGamma)
    val names = listOf("Brightness", "Contrast", "Saturation", "Gamma")
    val ranges = listOf(0f..2f, 0f..2f, 0f..3f, 0.1f..3f)
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    var sheet: GlassSheet? = null
    fun save(brightness: Float, contrast: Float, saturation: Float, gamma: Float) {
        store.adjBrightness = brightness
        store.adjContrast = contrast
        store.adjSaturation = saturation
        store.adjGamma = gamma
        apply()
    }
    // Presets first, so they are visible without scrolling even on a landscape phone.
    for ((title, v) in listOf(
        "Black and white" to floatArrayOf(1f, 1f, 0f, 1f),
        "Vivid colours" to floatArrayOf(1f, 1.15f, 1.5f, 1f),
        "Reset adjustments" to floatArrayOf(1f, 1f, 1f, 1f)
    )) {
        box.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(themeColor(R.attr.plyraAccent))
            minimumHeight = dp(44)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            val ripple = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            setBackgroundResource(ripple.resourceId)
            isClickable = true
            setOnClickListener {
                sheet?.dismiss()
                save(v[0], v[1], v[2], v[3])
            }
        })
    }
    names.forEachIndexed { index, name ->
        val caption = label("")
        fun show() { caption.text = String.format(Locale.US, "%s   %.2f", name, values[index]) }
        show()
        box.addView(caption)
        box.addView(SeekBar(this).apply {
            max = 300
            progress = (values[index] * 100).roundToInt().coerceIn(0, 300)
            contentDescription = name
            setOnSeekBarChangeListener(onChanged(done = {}, live = {
                values[index] = (it / 100f).coerceIn(ranges[index].start, ranges[index].endInclusive)
                show()
            }))
        })
    }
    sheet = GlassSheet(
        this, "Video adjustments",
        message = "Applying restarts the picture at the same position. Adjustments use software decoding.",
        content = scrollBox(300, box),
        buttons = listOf(SheetButton("Close"), SheetButton("Apply") { save(values[0], values[1], values[2], values[3]) })
    ).show()
}
