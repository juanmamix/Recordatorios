package com.juanmamix.recordatorios

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.CalendarContract
import android.provider.Settings
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_LISTS = "lists"
        private const val EXTRA_NEW_LIST = "newList"

        /** Abrir directo en la pestaña de listas (desde el widget). */
        fun listsIntent(ctx: Context, newList: Boolean = false): Intent =
            Intent(ctx, MainActivity::class.java)
                .putExtra(EXTRA_LISTS, true)
                .putExtra(EXTRA_NEW_LIST, newList)
    }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var adapter: ReminderAdapter
    private lateinit var banner: View
    private lateinit var bannerText: TextView
    private lateinit var bannerButton: Button
    private lateinit var empty: TextView
    private lateinit var fab: FloatingActionButton
    private var calendar: CalendarInfo? = null
    private lateinit var nav: BottomNavigationView
    private lateinit var listsAdapter: ListsAdapter
    private lateinit var recycler: RecyclerView
    private var reminders: List<Reminder> = emptyList()
    private var lists: List<Checklist> = emptyList()
    private var newListRequested = false

    private val showingLists: Boolean get() = nav.selectedItemId == R.id.tab_lists

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))

        banner = findViewById(R.id.banner)
        bannerText = findViewById(R.id.bannerText)
        bannerButton = findViewById(R.id.bannerButton)
        empty = findViewById(R.id.empty)
        fab = findViewById(R.id.fab)

        adapter = ReminderAdapter(onCheck = ::markDone, onClick = { showEditor(it) })
        listsAdapter = ListsAdapter { startActivity(ListActivity.intent(this, it.eventId)) }
        recycler = findViewById(R.id.list)
        recycler.layoutManager = LinearLayoutManager(this)
        fab.setOnClickListener { if (showingLists) newList() else showEditor(null) }
        nav = findViewById(R.id.nav)
        nav.setOnItemSelectedListener {
            // selectedItemId recién cambia después de este callback.
            show(it.itemId == R.id.tab_lists)
            true
        }
        if (savedInstanceState != null) {
            nav.selectedItemId = savedInstanceState.getInt("tab", R.id.tab_reminders)
        }
        show(showingLists)
        if (savedInstanceState == null) handleIntent(intent)

        askPermissionsIfNeeded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
        refresh()
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_LISTS, false)) nav.selectedItemId = R.id.tab_lists
        newListRequested = intent.getBooleanExtra(EXTRA_NEW_LIST, false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", nav.selectedItemId)
    }

    override fun onResume() {
        super.onResume()
        if (CalendarRepo.hasPermission(this)) {
            contentResolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, observer)
        }
        refresh()
    }

    override fun onPause() {
        super.onPause()
        contentResolver.unregisterContentObserver(observer)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_sync -> {
            calendar?.let { cal -> io.execute { CalendarRepo.requestSync(cal) } }
            refresh()
            Toast.makeText(this, "Sincronizando con Google…", Toast.LENGTH_SHORT).show()
            true
        }
        R.id.action_repeat -> {
            showRepeatDialog()
            true
        }
        R.id.action_battery -> {
            openBatterySettings()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    /** Elegir cada cuánto vuelve a sonar un recordatorio vencido que no se marcó como hecho. */
    private fun showRepeatDialog() {
        val options = Prefs.REPEAT_OPTIONS
        val current = options.indexOf(Prefs.repeatMinutes(this)).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle("Repetir aviso si no está hecho")
            .setSingleChoiceItems(options.map { Prefs.describeRepeat(it) }.toTypedArray(), current) { d, which ->
                Prefs.setRepeatMinutes(this, options[which])
                io.execute { Reconciler.run(this) }
                d.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askPermissionsIfNeeded() {
        val perms = mutableListOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        permissionLauncher.launch(perms.toTypedArray())
    }

    /** Recarga recordatorios y listas, y revisa notificaciones/alarma. */
    private fun refresh() {
        if (!CalendarRepo.hasPermission(this)) {
            reminders = emptyList()
            lists = emptyList()
            show(showingLists)
            updateBanner(null, calendarChecked = false)
            return
        }
        io.execute {
            val cal = CalendarRepo.findCalendar(this)
            val pending = cal?.let { CalendarRepo.pending(this, it.id) } ?: emptyList()
            val all = cal?.let { ListRepo.all(this, it.id) } ?: emptyList()
            Reconciler.run(this)
            main.post {
                calendar = cal
                reminders = pending
                lists = all
                show(showingLists)
                updateBanner(cal, calendarChecked = true)
                if (newListRequested && cal?.writable == true) {
                    newListRequested = false
                    newList()
                }
            }
        }
    }

    /** Dibuja la pestaña elegida. */
    private fun show(listsTab: Boolean) {
        adapter.items = reminders
        listsAdapter.items = lists
        val wanted = if (listsTab) listsAdapter else adapter
        if (recycler.adapter !== wanted) recycler.adapter = wanted
        empty.text = if (listsTab) "No hay listas todavía.\nTocá + para crear una." else "Nada pendiente 🎉"
        empty.visibility = if (wanted.itemCount == 0) View.VISIBLE else View.GONE
        fab.contentDescription = if (listsTab) "Nueva lista" else "Agregar recordatorio"
        fab.isEnabled = calendar?.writable == true
        supportActionBar?.title = getString(if (listsTab) R.string.tab_lists else R.string.app_name)
    }

    private fun newList() {
        val cal = calendar ?: return
        promptText("Nueva lista", "") { name ->
            io.execute {
                val result = runCatching { ListRepo.create(this, cal.id, name) }
                ListWidget.refresh(applicationContext)
                main.post {
                    result.onSuccess { startActivity(ListActivity.intent(this, it, add = true)) }
                        .onFailure { toastError(it) }
                    refresh()
                }
            }
        }
    }

    /** Muestra el primer problema que impide que la app funcione bien, con un botón para arreglarlo. */
    private fun updateBanner(cal: CalendarInfo?, calendarChecked: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        val pm = getSystemService(PowerManager::class.java)
        class Issue(val text: String, val button: String, val action: () -> Unit)
        val name = CalendarRepo.CALENDAR_NAME
        val issue: Issue? = when {
            !CalendarRepo.hasPermission(this) ->
                Issue("Necesito permiso para leer y escribir el calendario.", "Dar permiso") { askPermissionsIfNeeded() }
            calendarChecked && cal == null ->
                Issue(
                    "No encuentro el calendario \"$name\". Crealo en Google Calendar y, en la app de " +
                        "Google Calendar del teléfono, activá su sincronización.", "Actualizar"
                ) { refresh() }
            cal != null && !cal.syncing ->
                Issue(
                    "El calendario \"$name\" no se está sincronizando en este teléfono. Activalo en " +
                        "Google Calendar → Configuración → tu cuenta → $name.", "Actualizar"
                ) { refresh() }
            cal != null && !cal.writable ->
                Issue("El calendario \"$name\" es de solo lectura en este teléfono.", "Actualizar") { refresh() }
            !nm.areNotificationsEnabled() ->
                Issue("Las notificaciones están desactivadas.", "Activar") { openNotificationSettings() }
            !AlarmScheduler.canScheduleExact(this) ->
                Issue("Falta el permiso de alarmas exactas: los avisos pueden llegar tarde.", "Permitir") { openExactAlarmSettings() }
            !pm.isIgnoringBatteryOptimizations(packageName) ->
                Issue(
                    "Recomendado: sacar la app de la optimización de batería para que los avisos no se atrasen.", "Ajustar"
                ) { openBatterySettings() }
            else -> null
        }
        if (issue == null) {
            banner.visibility = View.GONE
        } else {
            banner.visibility = View.VISIBLE
            bannerText.text = issue.text
            bannerButton.text = issue.button
            bannerButton.setOnClickListener { issue.action() }
        }
    }

    private fun openNotificationSettings() {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
    }

    @SuppressLint("BatteryLife")
    private fun openBatterySettings() {
        val pm = getSystemService(PowerManager::class.java)
        val intent = if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun markDone(r: Reminder) {
        io.execute {
            val result = runCatching { CalendarRepo.markDone(this, r) }
            Reconciler.run(this)
            main.post {
                result.onSuccess { id ->
                    Snackbar.make(findViewById(R.id.root), "Hecho: ${r.title}", Snackbar.LENGTH_LONG)
                        .setAnchorView(fab)
                        .setAction("Deshacer") {
                            io.execute {
                                runCatching { CalendarRepo.setTitle(this, id, r.title) }
                                Reconciler.run(this)
                                main.post { refresh() }
                            }
                        }.show()
                }.onFailure { toastError(it) }
                refresh()
            }
        }
    }

    private fun toastError(e: Throwable) {
        Toast.makeText(this, "No pude guardar en el calendario: ${e.message}", Toast.LENGTH_LONG).show()
    }

    /** Diálogo para agregar ([existing] == null) o editar título, fecha y hora. */
    private fun showEditor(existing: Reminder?) {
        val cal = calendar ?: return
        val zone = ZoneId.systemDefault()
        var when_: LocalDateTime = if (existing != null) {
            LocalDateTime.ofInstant(Instant.ofEpochMilli(existing.alertTime), zone)
        } else {
            LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1)
        }

        val view = layoutInflater.inflate(R.layout.dialog_edit, null)
        val titleInput = view.findViewById<EditText>(R.id.titleInput)
        val dateButton = view.findViewById<Button>(R.id.dateButton)
        val timeButton = view.findViewById<Button>(R.id.timeButton)
        titleInput.setText(existing?.title ?: "")

        fun updateButtons() {
            dateButton.text = when_.toLocalDate().format(TimeFormat.dateOnly)
            timeButton.text = when_.toLocalTime().toString().take(5)
        }
        updateButtons()

        dateButton.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                when_ = LocalDateTime.of(LocalDate.of(y, m + 1, d), when_.toLocalTime())
                updateButtons()
            }, when_.year, when_.monthValue - 1, when_.dayOfMonth).show()
        }
        timeButton.setOnClickListener {
            TimePickerDialog(this, { _, h, min ->
                when_ = LocalDateTime.of(when_.toLocalDate(), LocalTime.of(h, min))
                updateButtons()
            }, when_.hour, when_.minute, true).show()
        }
        listOf(R.id.quick15 to 15L, R.id.quick60 to 60L, R.id.quick180 to 180L).forEach { (id, mins) ->
            view.findViewById<Button>(id).setOnClickListener {
                when_ = LocalDateTime.now().withSecond(0).withNano(0).plusMinutes(mins)
                updateButtons()
            }
        }
        view.findViewById<Button>(R.id.quickTomorrow).setOnClickListener {
            when_ = LocalDate.now().plusDays(1).atTime(9, 0)
            updateButtons()
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "Nuevo recordatorio" else "Editar recordatorio")
            .setView(view)
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Cancelar", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = titleInput.text.toString().trim()
                if (title.isEmpty()) {
                    titleInput.error = "Escribí algo"
                    return@setOnClickListener
                }
                val start = when_.atZone(zone).toInstant().toEpochMilli()
                dialog.dismiss()
                io.execute {
                    val result = runCatching {
                        if (existing == null) CalendarRepo.add(this, cal.id, title, start)
                        else CalendarRepo.update(this, existing, title, start)
                    }
                    Reconciler.run(this)
                    main.post {
                        result.onFailure { toastError(it) }
                        refresh()
                    }
                }
            }
        }
        dialog.show()
    }
}
