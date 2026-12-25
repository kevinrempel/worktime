package com.kevinrempel.worktime.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.DeletePlaceResult
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.nfc.Feedback
import com.kevinrempel.worktime.nfc.NfcStatus
import com.kevinrempel.worktime.nfc.NfcUtil
import com.kevinrempel.worktime.repo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import android.net.Uri
import com.kevinrempel.worktime.backup.AutoBackup
import com.kevinrempel.worktime.backup.BackupFiles
import com.kevinrempel.worktime.backup.SyncManager
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.mail.BackAtWork
import com.kevinrempel.worktime.mail.KeystoreSecrets
import com.kevinrempel.worktime.mail.MailIntent
import com.kevinrempel.worktime.mail.MailTexts
import com.kevinrempel.worktime.mail.SecretStore
import kotlinx.coroutines.flow.first

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo

    val snapshot: StateFlow<Snapshot?> =
        repo.snapshot.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Ticks every second so running times update live. */
    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, System.currentTimeMillis())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    /** True while the "hold the new tag to the phone" dialog is open. */
    var awaitingTag by mutableStateOf(false)
    /** UID of a scanned tag that should be named and saved. */
    var registerUid by mutableStateOf<String?>(null)
        private set
    var nfcStatus by mutableStateOf(NfcStatus.OK)
        private set

    fun refreshNfcStatus() {
        nfcStatus = NfcUtil.status(getApplication())
    }

    fun message(text: String) {
        _messages.tryEmit(text)
    }

    fun onTagScanned(uid: String) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        if (awaitingTag) {
            awaitingTag = false
            Feedback.vibrate(ctx, longArrayOf(0, 80))
            val existing = repo.tag(uid)
            if (existing != null) message(ctx.getString(R.string.msg_tag_known, existing.name))
            else registerUid = uid
            return@launch
        }
        if (registerUid != null) return@launch
        val result = repo.handleScan(uid)
        Feedback.vibrate(ctx, result)
        if (result is ScanResult.Unknown) registerUid = uid else message(Feedback.message(ctx, result))
    }

    fun requestRegister(uid: String) {
        registerUid = uid
    }

    fun dismissRegister() {
        registerUid = null
    }

    fun registerTag(uid: String, name: String, place: Place) = viewModelScope.launch {
        repo.saveTag(uid, name.trim(), place.id)
        registerUid = null
        val ctx = getApplication<Application>()
        message(ctx.getString(R.string.msg_tag_saved, name.trim(), ctx.placeName(place)))
    }

    fun updateTag(tag: NfcTag, name: String, place: Place) = viewModelScope.launch { repo.saveTag(tag.uid, name.trim(), place.id) }
    fun deleteTag(tag: NfcTag) = viewModelScope.launch { repo.deleteTag(tag) }

    fun signIn(place: Place) = viewModelScope.launch { message(Feedback.message(getApplication(), repo.signInAt(place.id))) }
    fun signOut() = viewModelScope.launch { message(Feedback.message(getApplication(), repo.signOut())) }
    fun startBreak() = viewModelScope.launch { repo.startBreak() }
    fun endBreak() = viewModelScope.launch { repo.endBreak() }

    fun addSession(date: LocalDate, start: LocalTime, end: LocalTime, place: Place) =
        viewModelScope.launch { repo.addSession(date, start, end, place.id) }

    fun updateSession(s: WorkSession) = viewModelScope.launch {
        if (s.endTime != null && s.endTime <= s.startTime) message(getApplication<Application>().getString(R.string.msg_end_after_start))
        else repo.updateSession(s)
    }

    fun deleteSession(s: WorkSession) = viewModelScope.launch { repo.deleteSession(s) }

    fun addBreak(sessionId: Long, start: Long, end: Long) = viewModelScope.launch {
        repo.addBreak(sessionId, start, end)
    }

    fun updateBreak(b: BreakEntry) = viewModelScope.launch {
        if (b.endTime != null && b.endTime <= b.startTime) message(getApplication<Application>().getString(R.string.msg_break_end_after_start))
        else repo.updateBreak(b)
    }

    fun deleteBreak(b: BreakEntry) = viewModelScope.launch { repo.deleteBreak(b) }
    fun setDayType(date: LocalDate, type: DayType) = viewModelScope.launch { repo.setDayType(date, type) }
    fun bookDays(dates: List<LocalDate>, type: DayType) = viewModelScope.launch {
        repo.bookDays(dates, type)
        val ctx = getApplication<Application>()
        message(ctx.resources.getQuantityString(R.plurals.msg_booked, dates.size, dates.size, ctx.dayTypeLabel(type)))
    }
    fun addCompanyDay(d: MonthDay) = viewModelScope.launch { repo.addCompanyDay(d) }
    fun deleteCompanyDay(d: MonthDay) = viewModelScope.launch { repo.deleteCompanyDay(d) }
    fun setTasks(date: LocalDate, points: List<DayTask>) = viewModelScope.launch { repo.setTasks(date, points) }

    // ---- Working hours and activities ----

    fun saveHoursChange(c: HoursChange) = viewModelScope.launch { repo.saveHoursChange(c) }
    fun deleteHoursChange(c: HoursChange) = viewModelScope.launch { repo.deleteHoursChange(c) }
    fun saveActivity(a: Activity) = viewModelScope.launch { repo.saveActivity(a) }
    fun deleteActivity(a: Activity, onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(repo.deleteActivity(a)) }
    suspend fun activityInUse(id: Long) = repo.activityInUse(id)

    // ---- Places ----

    fun savePlace(p: Place) = viewModelScope.launch { repo.savePlace(p) }
    fun reorderPlaces(ordered: List<Place>) = viewModelScope.launch { repo.reorderPlaces(ordered) }
    fun deletePlace(p: Place, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        onDone(repo.deletePlace(p) == DeletePlaceResult.DELETED)
    }
    suspend fun placeInUse(id: Long) = repo.placeInUse(id)

    /** A month tapped in the Year tab, for the Month tab to show. */
    var openMonth by mutableStateOf<java.time.YearMonth?>(null)

    // ---- Backup ----

    val autoBackup: StateFlow<AutoBackup.Status> = AutoBackup.status

    /** A backup that was read and checked, waiting for the user to confirm the restore. */
    var pendingRestore by mutableStateOf<BackupData?>(null)
        private set

    private val ctx get() = getApplication<Application>()

    private fun reason(e: Throwable) = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

    fun exportBackup(uri: Uri) = viewModelScope.launch {
        runCatching { BackupFiles.writeTo(ctx, uri) }
            .onSuccess { message(ctx.getString(R.string.bk_saved)) }
            .onFailure { message(ctx.getString(R.string.bk_save_failed, reason(it))) }
    }

    fun loadBackup(uri: Uri) = viewModelScope.launch {
        runCatching { BackupFiles.read(ctx, uri) }
            .onSuccess { pendingRestore = it }
            .onFailure { message(ctx.getString(R.string.bk_read_failed, reason(it))) }
    }

    fun cancelRestore() {
        pendingRestore = null
    }

    fun confirmRestore() = viewModelScope.launch {
        val d = pendingRestore ?: return@launch
        pendingRestore = null
        // With sync on, get everything the other devices have first, so the restore replaces that too.
        SyncManager.syncNow(ctx)
        runCatching { repo.restoreBackup(d) }
            .onSuccess {
                message(ctx.getString(R.string.bk_restored))
                SyncManager.syncNowAsync(ctx) // the restored state goes to the other devices right away
                com.kevinrempel.worktime.notify.StatusNotification.update(ctx)
            }
            .onFailure { message(ctx.getString(R.string.bk_restore_failed, reason(it))) }
    }

    fun setAutoBackupFolder(uri: Uri) {
        runCatching { AutoBackup.setFolder(ctx, uri) }
            .onFailure { message(ctx.getString(R.string.bk_folder_failed, reason(it))) }
    }

    fun autoBackupNow() = AutoBackup.runNowAsync(ctx)

    val sync: StateFlow<SyncManager.Status> = SyncManager.status
    fun setSyncEnabled(on: Boolean) = SyncManager.setEnabled(ctx, on)
    fun syncNow() = SyncManager.syncNowAsync(ctx)
    fun takeBackConflict(note: com.kevinrempel.worktime.sync.ConflictNote) = viewModelScope.launch {
        val ok = SyncManager.takeBack(ctx, note)
        message(ctx.getString(if (ok) R.string.sy_taken_back else R.string.sy_take_back_failed))
    }
    fun dismissConflict(note: com.kevinrempel.worktime.sync.ConflictNote) = SyncManager.dismiss(ctx, note)
    fun dismissAllConflicts() = SyncManager.dismissAll(ctx)
    fun markConflictsSeen() = SyncManager.markConflictsSeen(ctx)
    fun turnOffAutoBackup() = AutoBackup.turnOff(ctx)

    init {
        // Tell once per app start if the last automatic backup failed, so it doesn't go unnoticed.
        // Messages are only shown while the screen listens, so wait for it.
        AutoBackup.status.value.error?.let { err ->
            viewModelScope.launch {
                _messages.subscriptionCount.first { it > 0 }
                message(ctx.getString(R.string.bk_auto_failed_msg, err))
            }
        }
        // A sync while the app is open replaced changes: say so (the list is in Settings › Backup).
        viewModelScope.launch {
            SyncManager.newConflicts.collect { n -> message(ctx.resources.getQuantityString(R.plurals.sy_conflict_msg, n, n)) }
        }
    }

    // ---- Sick leave ----

    /** Birth date and insurance number, on this phone only (Android Keystore). */
    val secrets = KeystoreSecrets(app)

    /** The sick leave ended: offer "back at work" (also after a tag scan with the app closed). */
    val backAtWork: StateFlow<LocalDate?> = BackAtWork.pending

    fun sickMail(from: LocalDate, until: LocalDate) = MailTexts.sickLeave(
        repo.settings.state.value.sickProfile, secrets.get(SecretStore.BIRTH_DATE),
        secrets.get(SecretStore.INSURANCE), from, until,
    )

    /** Opens the sick note in the mail app and marks the working days as sick. */
    fun reportSick(from: LocalDate, until: LocalDate) = viewModelScope.launch {
        if (!MailIntent.open(ctx, sickMail(from, until))) message(ctx.getString(R.string.sick_no_mail_app))
        repo.reportSick(from, until)
    }

    /** Back today without having signed in yet. */
    fun endSickLeaveNow() = viewModelScope.launch {
        val today = LocalDate.now()
        if (repo.endSickLeave(today)) BackAtWork.offer(
            ctx, today, MailTexts.backAtWork(repo.settings.state.value.sickProfile, today),
        )
    }

    fun openBackAtWorkMail(day: LocalDate) {
        BackAtWork.done(ctx)
        val mail = MailTexts.backAtWork(repo.settings.state.value.sickProfile, day)
        if (!MailIntent.open(ctx, mail)) message(ctx.getString(R.string.sick_no_mail_app))
    }

    fun dismissBackAtWork() = BackAtWork.done(ctx)

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        repo.settings.update(transform)
        AutoBackup.onDataChanged(getApplication())
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.kevinrempel.worktime.notify.StatusNotification.update(getApplication())
        }
    }
}
