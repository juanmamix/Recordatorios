package com.juanmamix.recordatorios

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class ReminderAdapter(
    private val onCheck: (Reminder) -> Unit,
    private val onClick: (Reminder) -> Unit,
) : RecyclerView.Adapter<ReminderAdapter.VH>() {

    var items: List<Reminder> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val check: CheckBox = v.findViewById(R.id.check)
        val title: TextView = v.findViewById(R.id.title)
        val time: TextView = v.findViewById(R.id.time)
        val normalColor = time.textColors
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_reminder, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val r = items[position]
        val ctx = h.itemView.context
        h.title.text = r.title
        val overdue = r.alertTime <= System.currentTimeMillis()
        val text = buildString {
            append(TimeFormat.describe(r.alertTime))
            if (r.allDay) append(" · todo el día")
            if (r.recurring) append(" · se repite")
            if (overdue) append(" · vencido")
        }
        h.time.text = text
        if (overdue) h.time.setTextColor(ContextCompat.getColor(ctx, R.color.overdue))
        else h.time.setTextColor(h.normalColor)
        h.check.setOnCheckedChangeListener(null)
        h.check.isChecked = false
        h.check.setOnCheckedChangeListener { _, checked -> if (checked) onCheck(r) }
        h.itemView.setOnClickListener { onClick(r) }
    }
}
