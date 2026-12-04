package com.simbuild.plyra

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale

fun formatTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0)
    return if (total >= 3600) String.format(Locale.US, "%d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60)
    else String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
}

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

/** Keeps content clear of status bar, navigation bar, cutouts and keyboard (edge-to-edge on Android 15+). */
fun View.padForSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
        )
        v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
}

fun Context.displayName(uri: Uri): String {
    if (uri.scheme == "content") {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { return it }
            }
        } catch (_: Exception) {
            // Fall through to the path segment.
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: uri.host ?: "Media"
}

/** Removes user:password from a URL so it is never written to history. */
fun Uri.withoutCredentials(): Uri {
    val authority = encodedAuthority ?: return this
    return if (authority.contains('@')) buildUpon().encodedAuthority(authority.substringAfterLast('@')).build() else this
}

fun Context.prompt(title: String, hint: String, initial: String = "", onValue: (String) -> Unit) {
    val input = EditText(this).apply {
        this.hint = hint
        setText(initial)
        setSingleLine(true)
    }
    AlertDialog.Builder(this).setTitle(title).setView(input)
        .setPositiveButton("OK") { _, _ -> input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onValue) }
        .setNegativeButton("Cancel", null).show()
}
