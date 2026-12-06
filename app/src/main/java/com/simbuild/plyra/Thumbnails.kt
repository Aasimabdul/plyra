package com.simbuild.plyra

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.util.Collections
import java.util.concurrent.Executors

/** Video previews from Android's media index, loaded off the UI thread and kept in a small memory cache. */
object Thumbnails {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val worker = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    /** Shows the preview in [view] when there is one; [onResult] says whether a picture is showing. */
    fun load(view: ImageView, uri: Uri, onResult: (Boolean) -> Unit) {
        val key = uri.toString()
        view.tag = key
        val cached = cache.get(key)
        view.setImageBitmap(cached)
        onResult(cached != null)
        if (cached != null || key in failed) return
        val context = view.context.applicationContext
        worker.execute {
            if (view.tag != key) return@execute // scrolled away already
            val bitmap = decode(context, uri)
            if (bitmap == null) {
                failed.add(key)
                return@execute
            }
            cache.put(key, bitmap)
            Log.i("Plyra", "thumbnail-loaded")
            main.post {
                if (view.tag == key) {
                    view.setImageBitmap(bitmap)
                    onResult(true)
                }
            }
        }
    }

    /** Forget everything, for example when files on the device changed. */
    fun clear() {
        cache.evictAll()
        failed.clear()
    }

    @Suppress("DEPRECATION")
    private fun decode(context: Context, uri: Uri): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(uri, Size(512, 384), null)
        else MediaStore.Video.Thumbnails.getThumbnail(
            context.contentResolver, ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null
        )
    } catch (_: Exception) {
        null // damaged or unsupported file: the icon stays
    }
}
