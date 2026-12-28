package com.juanmamix.recordatorios

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Los pendientes agrupados en secciones: Vencidos, Hoy, Mañana, Próximos y En espera. */
class ReminderAdapter(
    private val onCheck: (Reminder) -> Unit,
    private val onClick: (Reminder) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed interface Row {
        data class Header(val title: String) : Row
        data class Item(val reminder: Reminder, val first: Boolean, val last: Boolean) : Row
    }

    private var rows: List<Row> = emptyList()

    var items: List<Reminder> = emptyList()
        set(value) {
            field = value
            rows = value.groupBy(::section).toSortedMap().flatMap { (section, list) ->
                listOf(Row.Header(SECTIONS[section])) +
                    list.mapIndexed { i, r -> Row.Item(r, i == 0, i == list.lastIndex) }
            }
            notifyDataSetChanged()
        }

    private fun section(r: Reminder): Int {
        if (r.state == ReminderState.WAITING) return 4
        val today = LocalDate.now()
        val day = Instant.ofEpochMilli(r.alertTime).atZone(ZoneId.systemDefault()).toLocalDate()
        return when {
            r.alertTime <= System.currentTimeMillis() -> 0
            day == today -> 1
            day == today.plusDays(1) -> 2
            else -> 3
        }
    }

    private class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v as TextView
    }

    private class ItemVH(v: View) : RecyclerView.ViewHolder(v) {
        val check: CheckBox = v.findViewById(R.id.check)
        val title: TextView = v.findViewById(R.id.title)
        val time: TextView = v.findViewById(R.id.time)
        val state: TextView = v.findViewById(R.id.state)
        val divider: View = v.findViewById(R.id.divider)
    }

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) HeaderVH(inflater.inflate(R.layout.item_section, parent, false))
        else ItemVH(inflater.inflate(R.layout.item_reminder, parent, false))
    }

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> (h as HeaderVH).title.text = row.title
            is Row.Item -> bind(h as ItemVH, row)
        }
    }

    private fun bind(h: ItemVH, row: Row.Item) {
        val r = row.reminder
        val ctx = h.itemView.context
        h.itemView.groupedBackground(row.first, row.last)
        h.divider.visibility = if (row.last) View.GONE else View.VISIBLE
        h.title.text = r.text
        h.time.text = buildString {
            append(TimeFormat.describe(r.alertTime))
            if (r.allDay) append(" · todo el día")
            if (r.recurring) append(" · se repite")
        }
        val overdue = r.alertTime <= System.currentTimeMillis() && r.state != ReminderState.WAITING
        h.time.setTextColor(ContextCompat.getColor(ctx, if (overdue) R.color.overdue else R.color.label_secondary))
        h.state.visibility = if (r.state == ReminderState.PENDING) View.GONE else View.VISIBLE
        h.state.text = r.state.label
        val color = if (r.state == ReminderState.WAITING) R.color.waiting else R.color.in_progress
        h.state.setTextColor(ContextCompat.getColor(ctx, color))
        h.check.setOnCheckedChangeListener(null)
        h.check.isChecked = false
        h.check.setOnCheckedChangeListener { _, checked -> if (checked) onCheck(r) }
        h.itemView.setOnClickListener { onClick(r) }
    }

    private companion object {
        val SECTIONS = listOf("Vencidos", "Hoy", "Mañana", "Próximos", "En espera")
    }
}
