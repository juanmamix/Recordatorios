package com.juanmamix.recordatorios

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.time.LocalDateTime
import java.time.ZoneId

/** Lo que se eligió en la hoja de opciones. */
sealed interface SheetChoice {
    data class State(val state: ReminderState) : SheetChoice
    data class Snoozed(val until: Long) : SheetChoice
    data object Edit : SheetChoice
}

/** Hoja inferior de un recordatorio: posponer, cambiar estado y (en la app) editar. */
fun AppCompatActivity.showReminderSheet(
    r: Reminder,
    canEdit: Boolean,
    onDismiss: () -> Unit = {},
    onChoice: (SheetChoice) -> Unit,
) {
    val dialog = BottomSheetDialog(this, R.style.Sheet)
    val view = layoutInflater.inflate(R.layout.sheet_reminder, null)
    dialog.setContentView(view)

    fun choose(choice: SheetChoice) {
        onChoice(choice)
        dialog.dismiss()
    }

    view.findViewById<TextView>(R.id.sheetTitle).text = r.text
    view.findViewById<TextView>(R.id.sheetTime).text =
        listOfNotNull(TimeFormat.describe(r.alertTime), r.state.takeIf { it != ReminderState.PENDING }?.label)
            .joinToString(" · ")

    val zone = ZoneId.systemDefault()
    fun millis(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    fun chip(group: ChipGroup, label: String, selected: Boolean = false, onClick: () -> Unit) {
        val c = layoutInflater.inflate(R.layout.chip_option, group, false) as Chip
        c.text = label
        c.isChecked = selected
        c.setOnClickListener { onClick() }
        group.addView(c)
    }

    val snooze = view.findViewById<ChipGroup>(R.id.snoozeGroup)
    Snooze.options(LocalDateTime.now()).forEach { o ->
        chip(snooze, o.label) { choose(SheetChoice.Snoozed(millis(o.until))) }
    }
    chip(snooze, "Elegir…") {
        val start = LocalDateTime.now().plusDays(1).withHour(9).withMinute(0)
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, h, min ->
                choose(SheetChoice.Snoozed(millis(LocalDateTime.of(y, m + 1, d, h, min))))
            }, start.hour, start.minute, true).show()
        }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000
        }.show()
    }

    val states = view.findViewById<ChipGroup>(R.id.stateGroup)
    listOf(ReminderState.PENDING, ReminderState.IN_PROGRESS, ReminderState.WAITING).forEach { s ->
        chip(states, s.label, selected = r.state == s) { choose(SheetChoice.State(s)) }
    }

    view.findViewById<View>(R.id.sheetDone).setOnClickListener { choose(SheetChoice.State(ReminderState.DONE)) }
    view.findViewById<View>(R.id.sheetCancel).setOnClickListener { choose(SheetChoice.State(ReminderState.CANCELLED)) }
    view.findViewById<View>(R.id.sheetEdit).apply {
        visibility = if (canEdit) View.VISIBLE else View.GONE
        setOnClickListener { choose(SheetChoice.Edit) }
    }

    dialog.setOnDismissListener { onDismiss() }
    dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    dialog.behavior.skipCollapsed = true
    dialog.window?.let { Glass.blurBehind(it) }
    dialog.show()
    (view.parent as? ViewGroup)?.setBackgroundResource(android.R.color.transparent)
}
