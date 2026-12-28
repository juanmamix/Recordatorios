package com.juanmamix.recordatorios

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

/** Una lista: tildar, agregar, editar y borrar ítems; renombrar o borrar la lista. */
class ListActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_LIST_ID = "listId"
        private const val EXTRA_ADD = "add"

        fun intent(ctx: Context, listId: Long, add: Boolean = false): Intent =
            Intent(ctx, ListActivity::class.java)
                .putExtra(EXTRA_LIST_ID, listId)
                .putExtra(EXTRA_ADD, add)
    }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var listId = -1L
    private var checklist: Checklist? = null
    private var scrollToEnd = false
    private lateinit var input: EditText
    private lateinit var recycler: RecyclerView
    private lateinit var empty: TextView
    private val adapter = ItemAdapter()

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = reload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_list)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        title = ""

        listId = intent.getLongExtra(EXTRA_LIST_ID, -1L)
        empty = findViewById(R.id.empty)
        recycler = findViewById(R.id.items)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        input = findViewById(R.id.newItem)
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_NULL) addItem()
            true
        }
        findViewById<View>(R.id.addButton).setOnClickListener { addItem() }

        if (intent.getBooleanExtra(EXTRA_ADD, false)) {
            input.requestFocus()
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!CalendarRepo.hasPermission(this)) {
            finish()
            return
        }
        contentResolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, observer)
        reload()
    }

    override fun onPause() {
        super.onPause()
        contentResolver.unregisterContentObserver(observer)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.list, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_rename -> {
            checklist?.let { l ->
                promptText("Cambiar nombre", l.name) { name ->
                    save { ListRepo.rename(this, listId, name) }
                }
            }
            true
        }
        R.id.action_remove_done -> {
            save { ListRepo.removeDone(this, listId) }
            true
        }
        R.id.action_delete -> {
            MaterialAlertDialogBuilder(this)
                .setTitle("¿Borrar la lista \"${checklist?.name.orEmpty()}\"?")
                .setMessage("También se borra del calendario.")
                .setPositiveButton("Borrar") { _, _ -> save { ListRepo.delete(this, listId) } }
                .setNegativeButton("Cancelar", null)
                .show()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun reload() {
        io.execute {
            val l = ListRepo.get(this, listId)
            main.post {
                if (isFinishing || isDestroyed) return@post
                if (l == null) {
                    finish()
                    return@post
                }
                checklist = l
                title = l.name
                empty.visibility = if (l.items.isEmpty()) View.VISIBLE else View.GONE
                adapter.items = l.items
                if (scrollToEnd && l.items.isNotEmpty()) recycler.scrollToPosition(l.items.lastIndex)
                scrollToEnd = false
            }
        }
    }

    /** Escribe en segundo plano y después actualiza pantalla y widget. */
    private fun save(change: () -> Unit) {
        io.execute {
            val result = runCatching(change)
            ListWidget.refresh(applicationContext)
            main.post {
                result.onFailure {
                    Toast.makeText(this, "No pude guardar en el calendario: ${it.message}", Toast.LENGTH_LONG).show()
                }
                reload()
            }
        }
    }

    private fun addItem() {
        val text = ListFormat.clean(input.text.toString())
        if (text.isEmpty()) return
        input.text.clear()
        scrollToEnd = true
        save { ListRepo.addItem(this, listId, text) }
    }

    private fun editItem(index: Int, item: ListItem) {
        promptText("Editar ítem", item.text, onDelete = {
            save { ListRepo.removeItem(this, listId, index, item.text) }
        }) { text ->
            save { ListRepo.setText(this, listId, index, item.text, text) }
        }
    }

    private inner class ItemAdapter : RecyclerView.Adapter<ItemVH>() {
        var items: List<ListItem> = emptyList()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            ItemVH(LayoutInflater.from(parent.context).inflate(R.layout.item_check, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: ItemVH, position: Int) {
            val item = items[position]
            h.text.text = item.text
            h.text.paintFlags =
                if (item.done) h.text.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                else h.text.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            h.text.alpha = if (item.done) 0.55f else 1f
            h.check.setOnCheckedChangeListener(null)
            h.check.isChecked = item.done
            h.check.setOnCheckedChangeListener { _, checked ->
                save { ListRepo.setDone(this@ListActivity, listId, position, item.text, checked) }
            }
            h.itemView.setOnClickListener { editItem(position, item) }
        }
    }

    private class ItemVH(v: View) : RecyclerView.ViewHolder(v) {
        val check: CheckBox = v.findViewById(R.id.check)
        val text: TextView = v.findViewById(R.id.text)
    }
}
