package com.simbuild.plyra

import android.app.Activity
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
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
                GlassSheet(
                    activity, dialog.title, content = box,
                    buttons = listOf(
                        SheetButton("Cancel") { dialog.dismiss() },
                        SheetButton("Sign in") { dialog.postLogin(user.text.toString(), password.text.toString(), false) }
                    )
                ).show().dialog.setOnCancelListener { dialog.dismiss() }
            }

            override fun onDisplay(dialog: Dialog.QuestionDialog) {
                val buttons = mutableListOf(SheetButton("Cancel") { dialog.dismiss() })
                dialog.action1Text?.takeIf { it.isNotEmpty() }?.let { buttons.add(SheetButton(it) { dialog.postAction(1) }) }
                dialog.action2Text?.takeIf { it.isNotEmpty() }?.let { buttons.add(SheetButton(it) { dialog.postAction(2) }) }
                GlassSheet(activity, dialog.title, dialog.text, buttons = buttons).show().dialog.setOnCancelListener { dialog.dismiss() }
            }

            override fun onDisplay(dialog: Dialog.ProgressDialog) = Unit
            override fun onCanceled(dialog: Dialog?) = Unit
            override fun onProgressUpdate(dialog: Dialog.ProgressDialog) = Unit
        })
    }
}
