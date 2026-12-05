package com.simbuild.plyra

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat

data class MediaItem(
    val uri: Uri,
    val name: String,
    val folder: String,
    val path: String,
    val duration: Long,
    val added: Long,
    val isAudio: Boolean
)

/** Reads Android's media index; Plyra never walks the file system itself. */
object Library {
    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun hasAccess(context: Context): Boolean =
        permissions().any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    fun scan(context: Context): List<MediaItem> =
        query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, false) +
            query(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true)

    @Suppress("DEPRECATION")
    private fun query(context: Context, collection: Uri, audio: Boolean): List<MediaItem> {
        val columns = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATA, "duration", MediaStore.MediaColumns.DATE_ADDED
        )
        val items = mutableListOf<MediaItem>()
        try {
            context.contentResolver.query(collection, columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(2).orEmpty()
                    val directory = path.substringBeforeLast('/', "")
                    items.add(
                        MediaItem(
                            ContentUris.withAppendedId(collection, c.getLong(0)),
                            c.getString(1) ?: path.substringAfterLast('/'),
                            directory.substringAfterLast('/').ifEmpty { "Storage" },
                            directory,
                            c.getLong(3), c.getLong(4), audio
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            // Partial or revoked permission: show what we could read.
        }
        return items
    }
}
