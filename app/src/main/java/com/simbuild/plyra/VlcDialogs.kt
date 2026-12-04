package com.simbuild.plyra

import android.app.Activity
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import org.videolan.libvlc.Dialog
import org.videolan.libvlc.LibVLC

/** Shows libVLC's login and question prompts. Credentials are handed to libVLC and never stored by Plyra. */
object VlcDialogs {
    fun attach(activity: Activity, libVLC: LibVLC) {
        Dialog.setCallbacks(libVLC, object : Dialog.Callbacks {
            override fun onDisplay(dialog: Dialog.ErrorMessage) {
                activity.toast(dialog.title.ifEmpty { "Network error" })
            }

            override fun onDisplay(dialog: Dialog.LoginDialog) {
                val user = EditText(activity).apply { hint = "Username"; setText(dialog.defaultUsername) }
                val password = EditText(activity).apply {
                    hint = "Password"
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                val box = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(user)
                    addView(password)
                }
                AlertDialog.Builder(activity).setTitle(dialog.title).setView(box)
                    .setPositiveButton("Sign in") { _, _ -> dialog.postLogin(user.text.toString(), password.text.toString(), false) }
                    .setNegativeButton("Cancel") { _, _ -> dialog.dismiss() }
                    .setOnCancelListener { dialog.dismiss() }
                    .show()
            }

            override fun onDisplay(dialog: Dialog.QuestionDialog) {
                val builder = AlertDialog.Builder(activity).setTitle(dialog.title).setMessage(dialog.text)
                    .setNegativeButton("Cancel") { _, _ -> dialog.dismiss() }
                    .setOnCancelListener { dialog.dismiss() }
                dialog.action1Text?.takeIf { it.isNotEmpty() }?.let { builder.setPositiveButton(it) { _, _ -> dialog.postAction(1) } }
                dialog.action2Text?.takeIf { it.isNotEmpty() }?.let { builder.setNeutralButton(it) { _, _ -> dialog.postAction(2) } }
                builder.show()
            }

            override fun onDisplay(dialog: Dialog.ProgressDialog) = Unit
            override fun onCanceled(dialog: Dialog?) = Unit
            override fun onProgressUpdate(dialog: Dialog.ProgressDialog) = Unit
        })
    }
}
