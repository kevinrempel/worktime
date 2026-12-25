package com.kevinrempel.worktime.desktop

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.DeletePlaceResult
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.desktop.backup.AutoBackup
import com.kevinrempel.worktime.desktop.backup.BackupFiles
import com.kevinrempel.worktime.desktop.backup.DesktopSync
import com.kevinrempel.worktime.desktop.calendar.CalendarSync
import com.kevinrempel.worktime.desktop.mail.KeyringSecrets
import com.kevinrempel.worktime.desktop.mail.MailOpener
import com.kevinrempel.worktime.mail.Mail
import com.kevinrempel.worktime.mail.MailTexts
import com.kevinrempel.worktime.mail.SecretStore
import com.kevinrempel.worktime.desktop.data.DesktopDatabase
import com.kevinrempel.worktime.desktop.data.DesktopPrefs
import com.kevinrempel.worktime.desktop.data.FileSettings
import com.kevinrempel.worktime.desktop.data.Paths
import com.kevinrempel.worktime.desktop.data.insertDefaultsIfEmpty
import com.kevinrempel.worktime.desktop.ui.dayTypeLabel
import com.kevinrempel.worktime.desktop.ui.scanMessage
import com.kevinrempel.worktime.export.CsvExport
import com.kevinrempel.worktime.export.ExportKind
import com.kevinrempel.worktime.sync.ConflictNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.YearMonth

/**
 * Everything the desktop screens run on: the data (same repository and rules as the phone),
 * backup, sync, and the actions the screens call (the phone's MainViewModel). Actions run in the
 * background and report back through [messages].
 */
class DesktopApp(
    /** Birth date and insurance number: in the GNOME keyring, never in settings, backups or sync. */
    val secrets: SecretStore = KeyringSecrets(),
    /** Opens a mail in the mail program (the UI tests replace it). */
    private val openMail: (Mail) -> Boolean = MailOpener::open,
) {
    val appVersion: String =
        DesktopApp::class.java.getResourceAsStream("/version.txt")?.use { it.readBytes().decodeToString().trim() } ?: ""

    /** UI work on the Swing thread (Compose), everything else on its own dispatcher. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs = DesktopPrefs(Paths.prefs)
    private val db = DesktopDatabase.open(Paths.database)
    val settings = FileSettings(Paths.settings)

    private lateinit var backupRef: AutoBackup

    val repo = WorkRepository(
        db.dao(), settings,
        onChanged = { backupRef.onDataChanged() },
        transaction = { block -> db.transaction(block) },
        onBackAtWork = { day -> backAtWork.value = day },
    )

    /** False if there is no keyring to keep [secrets] in. */
    val secretsAvailable: Boolean get() = (secrets as? KeyringSecrets)?.available ?: true

    /** Back at work after a sick leave on this day: the "back at work" mail is offered. */
    val backAtWork = MutableStateFlow<LocalDate?>(null)

    val backup = AutoBackup(repo, prefs, scope, appVersion).also { backupRef = it }
    val sync = DesktopSync(repo, prefs, scope, backup, appVersion)
    val calendar = CalendarSync(repo, prefs, scope, Paths.calendarImport) { tr("act_travel") }

    init {
        runBlocking { db.insertDefaultsIfEmpty() }
    }

    val snapshot: StateFlow<Snapshot?> = repo.snapshot.stateIn(scope, SharingStarted.Eagerly, null)

    /** Ticks every second so running times update live. */
    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000)
        }
    }.stateIn(scope, SharingStarted.Eagerly, System.currentTimeMillis())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Short messages for the snackbar at the bottom of the window. */
    val messages: SharedFlow<String> = _messages

    fun message(text: String) { _messages.tryEmit(text) }

    /** A month picked in the Year view, for the Month view to show. */
    val openMonth = MutableStateFlow<YearMonth?>(null)

    /** A backup that was read and checked, waiting for the user to confirm the restore. */
    val pendingRestore = MutableStateFlow<BackupData?>(null)

    fun start() {
        backup.start()
        sync.start()
        calendar.start()
        backup.status.value.error?.let { err ->
            scope.launch {
                _messages.subscriptionCount.first { it > 0 }
                message(tr("bk_auto_failed_msg", err))
            }
        }
        scope.launch { sync.newConflicts.collect { n -> message(trn("sy_conflict_msg", n, n)) } }
    }

    /** Before the window closes: last sync, so the phone sees today's changes. */
    fun shutdown() {
        runBlocking { runCatching { sync.syncNow() } }
        db.close()
    }

    private fun launch(block: suspend () -> Unit) = scope.launch {
        runCatching { block() }.onFailure { e -> message(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName) }
    }

    private fun reason(e: Throwable) = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

    // ---- Signing in and out (buttons; the desktop has no tag reader) ----

    fun signIn(place: Place) = launch { message(scanMessage(repo.signInAt(place.id))) }
    fun signOut() = launch { message(scanMessage(repo.signOut())) }
    fun startBreak() = launch { repo.startBreak() }
    fun endBreak() = launch { repo.endBreak() }

    // ---- Entries, breaks, days ----

    fun addSession(date: LocalDate, start: LocalTime, end: LocalTime, place: Place) =
        launch { repo.addSession(date, start, end, place.id) }

    fun updateSession(s: WorkSession) = launch {
        if (s.endTime != null && s.endTime!! <= s.startTime) message(tr("msg_end_after_start")) else repo.updateSession(s)
    }

    fun deleteSession(s: WorkSession) = launch { repo.deleteSession(s) }
    fun addBreak(sessionId: Long, start: Long, end: Long) = launch { repo.addBreak(sessionId, start, end) }

    fun updateBreak(b: BreakEntry) = launch {
        if (b.endTime != null && b.endTime!! <= b.startTime) message(tr("msg_break_end_after_start")) else repo.updateBreak(b)
    }

    fun deleteBreak(b: BreakEntry) = launch { repo.deleteBreak(b) }
    fun setDayType(date: LocalDate, type: DayType) = launch { repo.setDayType(date, type) }

    fun bookDays(dates: List<LocalDate>, type: DayType) = launch {
        repo.bookDays(dates, type)
        message(trn("msg_booked", dates.size, dates.size, dayTypeLabel(type)))
    }

    fun addCompanyDay(d: MonthDay) = launch { repo.addCompanyDay(d) }
    fun deleteCompanyDay(d: MonthDay) = launch { repo.deleteCompanyDay(d) }
    fun setTasks(date: LocalDate, points: List<DayTask>) = launch { repo.setTasks(date, points) }

    // ---- Working hours, activities, places, tags ----

    fun saveHoursChange(c: HoursChange) = launch { repo.saveHoursChange(c) }
    fun deleteHoursChange(c: HoursChange) = launch { repo.deleteHoursChange(c) }
    fun saveActivity(a: Activity) = launch { repo.saveActivity(a) }
    fun deleteActivity(a: Activity, onDone: (Boolean) -> Unit) = launch { onDone(repo.deleteActivity(a)) }
    suspend fun activityInUse(id: Long) = repo.activityInUse(id)

    fun savePlace(p: Place) = launch { repo.savePlace(p) }
    fun reorderPlaces(ordered: List<Place>) = launch { repo.reorderPlaces(ordered) }
    fun deletePlace(p: Place, onDone: (Boolean) -> Unit) = launch { onDone(repo.deletePlace(p) == DeletePlaceResult.DELETED) }
    suspend fun placeInUse(id: Long) = repo.placeInUse(id)

    /** Tags are registered on the phone (NFC); here they can be renamed, moved to another place or deleted. */
    fun updateTag(tag: NfcTag, name: String, place: Place) = launch { repo.saveTag(tag.uid, name.trim(), place.id) }
    fun deleteTag(tag: NfcTag) = launch { repo.deleteTag(tag) }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settings.update(transform)
        backup.onDataChanged()
    }

    // ---- Sick leave ----

    /** The sick note as it will look, with what this computer's keyring holds. */
    fun sickMail(from: LocalDate, until: LocalDate): Mail = MailTexts.sickLeave(
        settings.state.value.sickProfile, secrets.get(SecretStore.BIRTH_DATE), secrets.get(SecretStore.INSURANCE), from, until,
    )

    /** Opens the sick note in the mail program and marks the days; [onDone] gets whether the mail opened. */
    fun reportSick(from: LocalDate, until: LocalDate, onDone: (Boolean) -> Unit) = launch {
        val mail = withContext(Dispatchers.IO) { sickMail(from, until) }
        val opened = withContext(Dispatchers.IO) { openMail(mail) }
        if (!opened) message(tr("dt_sick_no_mail_program"))
        repo.reportSick(from, until)
        onDone(opened)
    }

    /** Ends the sick leave today by hand (e.g. back without signing in yet): offers the mail. */
    fun endSickLeaveNow() = launch {
        val today = LocalDate.now()
        if (repo.endSickLeave(today)) backAtWork.value = today
    }

    fun backAtWorkMail(day: LocalDate): Mail = MailTexts.backAtWork(settings.state.value.sickProfile, day)

    fun openBackAtWorkMail(day: LocalDate) = launch {
        backAtWork.value = null
        if (!withContext(Dispatchers.IO) { openMail(backAtWorkMail(day)) }) message(tr("dt_sick_no_mail_program"))
    }

    /** Stores a secret in the keyring; says why if it can't. */
    fun saveSecret(key: String, value: String?) = scope.launch {
        runCatching { withContext(Dispatchers.IO) { secrets.set(key, value) } }
            .onFailure { message(tr("dt_sick_keyring_failed", reason(it))) }
    }

    // ---- CSV export ----

    fun exportCsv(file: File, month: YearMonth, kind: ExportKind) = launch {
        val snap = repo.snapshotNow()
        val text = CsvExport.build(snap, month, kind, System.currentTimeMillis())
        withContext(Dispatchers.IO) { file.writeBytes(CsvExport.fileBytes(text)) }
        message(tr("dt_csv_saved", file.name))
    }

    // ---- Backup and sync ----

    fun saveBackup(file: File) = scope.launch {
        runCatching { withContext(Dispatchers.IO) { BackupFiles.write(file, repo.exportBackup(appVersion)) } }
            .onSuccess { message(tr("bk_saved")) }
            .onFailure { message(tr("bk_save_failed", reason(it))) }
    }

    fun loadBackup(file: File) = scope.launch {
        runCatching { withContext(Dispatchers.IO) { BackupFiles.read(file) } }
            .onSuccess { pendingRestore.value = it }
            .onFailure { message(tr("bk_read_failed", reason(it))) }
    }

    fun cancelRestore() { pendingRestore.value = null }

    fun confirmRestore() = scope.launch {
        val d = pendingRestore.value ?: return@launch
        pendingRestore.value = null
        // With sync on, get everything the other devices have first, so the restore replaces that too.
        sync.syncNow()
        runCatching { repo.restoreBackup(d) }
            .onSuccess {
                message(tr("bk_restored"))
                sync.syncNowAsync() // the restored state goes to the other devices right away
            }
            .onFailure { message(tr("bk_restore_failed", reason(it))) }
    }

    fun setBackupFolder(dir: File) {
        runCatching { backup.setFolder(dir) }.onFailure { message(tr("bk_folder_failed", reason(it))) }
    }

    fun backupNow() = backup.runNowAsync()
    fun turnOffBackup() {
        sync.setEnabled(false)
        backup.turnOff()
    }

    fun setSyncEnabled(on: Boolean) = sync.setEnabled(on)
    fun syncNow() = sync.syncNowAsync()
    fun takeBackConflict(note: ConflictNote) = scope.launch {
        message(tr(if (sync.takeBack(note)) "sy_taken_back" else "sy_take_back_failed"))
    }
    fun dismissConflict(note: ConflictNote) = sync.dismiss(note)
    fun dismissAllConflicts() = sync.dismissAll()
    fun markConflictsSeen() = sync.markConflictsSeen()
}
