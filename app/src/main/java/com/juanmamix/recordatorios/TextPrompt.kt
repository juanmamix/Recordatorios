package com.juanmamix.recordatorios

import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Diálogo de una sola línea: nombre de lista o texto de un ítem. */
fun AppCompatActivity.promptText(
    title: String,
    initial: String,
    onDelete: (() -> Unit)? = null,
    onSave: (String) -> Unit,
) {
    val input = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setText(initial)
        setSelection(text.length)
    }
    val margin = (24 * resources.displayMetrics.density).toInt()
    val box = FrameLayout(this).apply {
        setPadding(margin, 0, margin, 0)
        addView(input)
    }
    val builder = MaterialAlertDialogBuilder(this)
        .setTitle(title)
        .setView(box)
        .setPositiveButton("Guardar", null)
        .setNegativeButton("Cancelar", null)
    if (onDelete != null) builder.setNeutralButton("Borrar") { _, _ -> onDelete() }
    val dialog = builder.create()
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    dialog.setOnShowListener {
        input.requestFocus()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val text = ListFormat.clean(input.text.toString())
            if (text.isEmpty()) {
                input.error = "Escribí algo"
            } else {
                dialog.dismiss()
                onSave(text)
            }
        }
    }
    dialog.show()
}
