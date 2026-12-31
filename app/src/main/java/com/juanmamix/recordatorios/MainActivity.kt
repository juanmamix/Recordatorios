package com.juanmamix.recordatorios

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.CalendarContract
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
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
    private lateinit var header: TextView
    private lateinit var tabBar: GlassView
    private lateinit var listsAdapter: ListsAdapter
    private lateinit var recycler: RecyclerView
    private var reminders: List<Reminder> = emptyList()
    private var lists: List<Checklist> = emptyList()
    private var newListRequested = false

    private var showingLists = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dibujar detrás de las barras del sistema también antes de Android 15.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        Glass.applyInsets(
            findViewById(R.id.root), findViewById(R.id.backdrop),
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            findViewById(R.id.tabBar), findViewById(R.id.fab),
        )

        banner = findViewById(R.id.banner)
        bannerText = findViewById(R.id.bannerText)
        bannerButton = findViewById(R.id.bannerButton)
        empty = findViewById(R.id.empty)
        fab = findViewById(R.id.fab)

        adapter = ReminderAdapter(onCheck = ::markDone, onClick = ::showOptions)
        listsAdapter = ListsAdapter { startActivity(ListActivity.intent(this, it.eventId)) }
        recycler = findViewById(R.id.list)
        recycler.layoutManager = LinearLayoutManager(this)
        fab.setOnClickListener { if (showingLists) newList() else showEditor(null) }
        header = findViewById(R.id.header)
        tabBar = findViewById(R.id.tabBar)
        tabBar.attach(findViewById(R.id.backdrop))
        findViewById<View>(R.id.tabReminders).setOnClickListener { selectTab(false) }
        findViewById<View>(R.id.tabLists).setOnClickListener { selectTab(true) }
        findViewById<View>(R.id.menuButton).setOnClickListener(::showMenu)
        setUpThemeButton()
        selectTab(savedInstanceState?.getBoolean("lists") == true)
        if (savedInstanceState == null) handleIntent(intent)

        askPermissionsIfNeeded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
        refresh()
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_LISTS, false)) selectTab(true)
        newListRequested = intent.getBooleanExtra(EXTRA_NEW_LIST, false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("lists", showingLists)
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

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.main, popup.menu)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_sync -> {
                    calendar?.let { cal -> io.execute { CalendarRepo.requestSync(cal) } }
                    refresh()
                    Toast.makeText(this, "Sincronizando con Google…", Toast.LENGTH_SHORT).show()
                }
                R.id.action_repeat -> showRepeatDialog()
                R.id.action_theme -> showThemeDialog()
                R.id.action_waiting -> showWaitingDialog()
                R.id.action_battery -> openBatterySettings()
            }
            true
        }
        popup.show()
    }

    /** Sol / luna: alterna entre claro y oscuro con un toque. */
    private fun setUpThemeButton() {
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        findViewById<ImageButton>(R.id.themeButton).apply {
            setImageResource(if (dark) R.drawable.ic_sun else R.drawable.ic_moon)
            contentDescription = if (dark) "Cambiar a tema claro" else "Cambiar a tema oscuro"
            setOnClickListener {
                Prefs.setTheme(
                    this@MainActivity,
                    if (dark) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES,
                )
            }
        }
    }

    /** Cada cuánto preguntar por lo que está en espera, y a qué hora. */
    private fun showWaitingDialog() {
        val options = WaitingFrequency.entries
        val time = Prefs.waitingTime(this)
        val labels = options.map { if (it == WaitingFrequency.OFF) it.label else "${it.label} a las $time" }
        MaterialAlertDialogBuilder(this)
            .setTitle("Aviso de en espera")
            .setSingleChoiceItems(labels.toTypedArray(), Prefs.waitingFrequency(this).ordinal) { d, which ->
                d.dismiss()
                val frequency = options[which]
                saveWaiting(frequency, time)
                if (frequency != WaitingFrequency.OFF) {
                    TimePickerDialog(this, { _, h, m -> saveWaiting(frequency, LocalTime.of(h, m)) },
                        time.hour, time.minute, true).show()
                }
            }
            .setNeutralButton("Ver ahora") { _, _ -> showWaitingNow() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun saveWaiting(frequency: WaitingFrequency, time: LocalTime) {
        Prefs.setWaitingSchedule(this, frequency, time)
        io.execute { Reconciler.run(this) }
    }

    private fun showWaitingNow() {
        val items = WaitingNotifier.waiting(reminders)
        if (items.isEmpty()) Toast.makeText(this, "No hay nada en espera", Toast.LENGTH_SHORT).show()
        else WaitingNotifier.show(this, items, silent = false)
    }

    private fun showThemeDialog() {
        val current = Prefs.THEMES.indexOfFirst { it.first == Prefs.theme(this) }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle("Tema")
            .setSingleChoiceItems(Prefs.THEMES.map { it.second }.toTypedArray(), current) { d, which ->
                d.dismiss()
                Prefs.setTheme(this, Prefs.THEMES[which].first)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun selectTab(lists: Boolean) {
        showingLists = lists
        listOf(R.id.tabReminders to !lists, R.id.tabLists to lists).forEach { (id, selected) ->
            val tab = findViewById<ViewGroup>(id)
            tab.isSelected = selected
            val color = ContextCompat.getColor(this, if (selected) R.color.accent else R.color.label_secondary)
            (tab.getChildAt(0) as ImageView).setColorFilter(color)
            (tab.getChildAt(1) as TextView).setTextColor(color)
        }
        show(lists)
        recycler.scrollToPosition(0)
        tabBar.invalidate()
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
        tabBar.post { tabBar.invalidate() }
        val wanted = if (listsTab) listsAdapter else adapter
        if (recycler.adapter !== wanted) recycler.adapter = wanted
        empty.text = if (listsTab) "No hay listas todavía.\nTocá + para crear una." else "Nada pendiente 🎉"
        empty.visibility = if (wanted.itemCount == 0) View.VISIBLE else View.GONE
        fab.contentDescription = if (listsTab) "Nueva lista" else "Agregar recordatorio"
        fab.isEnabled = calendar?.writable == true
        header.text = getString(if (listsTab) R.string.tab_lists else R.string.app_name)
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

    private fun showOptions(r: Reminder) {
        showReminderSheet(r, canEdit = true) { choice ->
            when (choice) {
                SheetChoice.Edit -> showEditor(r)
                is SheetChoice.State -> changeState(r, choice.state)
                is SheetChoice.Snoozed -> io.execute {
                    val result = runCatching { ReminderActions.snoozeUntil(this, r, choice.until) }
                    Reconciler.run(this)
                    main.post {
                        result.onFailure { toastError(it) }
                        refresh()
                    }
                }
            }
        }
    }

    private fun markDone(r: Reminder) = changeState(r, ReminderState.DONE)

    private fun changeState(r: Reminder, state: ReminderState) {
        io.execute {
            val result = runCatching { ReminderActions.setState(this, r, state) }
            Reconciler.run(this)
            main.post {
                result.onSuccess { id ->
                    Snackbar.make(findViewById(R.id.root), "${state.label}: ${r.text}", Snackbar.LENGTH_LONG)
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
        titleInput.setText(existing?.text ?: "")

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
