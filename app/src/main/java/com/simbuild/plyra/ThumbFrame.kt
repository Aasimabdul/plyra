package com.simbuild.plyra

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/** 16:9 box for a video preview, limited to half the screen height so landscape cards stay usable. */
class ThumbFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = minOf(width * 9 / 16, resources.displayMetrics.heightPixels / 2)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }
}
