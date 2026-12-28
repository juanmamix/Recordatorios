package com.juanmamix.recordatorios

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ListsAdapter(private val onClick: (Checklist) -> Unit) : RecyclerView.Adapter<ListsAdapter.VH>() {

    var items: List<Checklist> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.name)
        val summary: TextView = v.findViewById(R.id.summary)
        val divider: View = v.findViewById(R.id.divider)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_list, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val l = items[position]
        h.itemView.groupedBackground(position == 0, position == items.lastIndex)
        h.divider.visibility = if (position == items.lastIndex) View.GONE else View.VISIBLE
        h.name.text = l.name
        h.summary.text = when {
            l.items.isEmpty() -> "Vacía"
            l.pendingCount == 0 -> "Todo hecho"
            else -> "${l.pendingCount} de ${l.items.size} pendientes"
        }
        h.itemView.setOnClickListener { onClick(l) }
    }
}
