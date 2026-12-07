package com.simbuild.plyra

import android.content.Context
import android.content.Intent
import android.net.Uri

/** In-memory playlist for previous/next. Kept out of Intents so large folders cannot overflow them. */
object PlayQueue {
    var items: List<Uri> = emptyList()
        private set
    var index = 0
        private set

    fun set(list: List<Uri>, start: Int) {
        items = list
        index = start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    }

    /** Back to the first file, for "repeat playlist". */
    fun restart(): Uri? {
        index = 0
        return items.firstOrNull()
    }

    fun move(step: Int): Uri? {
        val target = index + step
        if (target !in items.indices) return null
        index = target
        return items[target]
    }

    fun play(context: Context, uri: Uri, queue: List<Uri> = listOf(uri)) {
        set(queue, queue.indexOf(uri).coerceAtLeast(0))
        context.startActivity(
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }
}
