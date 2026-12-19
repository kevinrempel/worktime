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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import android.net.Uri
import com.kevinrempel.worktime.backup.AutoBackup
import com.kevinrempel.worktime.backup.BackupFiles
import com.kevinrempel.worktime.backup.SyncManager
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.Contract
import com.kevinrempel.worktime.data.DayTask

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
    fun setTasks(date: LocalDate, tasks: List<DayTask>) = viewModelScope.launch { repo.setTasks(date, tasks) }

    // ---- Contracts, activities, company days off ----

    /**
     * Saves the contract unless its period overlaps another one; [onDone] gets true when saved.
     * A contract that starts while an open-ended older one runs ends that one the day before.
     */
    fun saveContract(c: Contract, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val until = c.until
        if (until != null && until.isBefore(c.from)) {
            message(ctx.getString(R.string.contract_end_before_start)); onDone(false); return@launch
        }
        val running = repo.overlappingContract(c)
        if (running != null && running.until == null && running.from.isBefore(c.from) &&
            repo.overlappingContract(c, ignore = running.id) == null
        ) {
            repo.saveContract(running.copy(validUntil = c.from.minusDays(1).toString()))
        }
        val other = repo.overlappingContract(c)
        if (other != null) {
            message(ctx.getString(R.string.contract_overlap, other.validFrom, other.validUntil ?: "…"))
            onDone(false)
        } else {
            repo.saveContract(c)
            onDone(true)
        }
    }

    fun deleteContract(c: Contract) = viewModelScope.launch { repo.deleteContract(c) }
    fun saveActivity(a: Activity) = viewModelScope.launch { repo.saveActivity(a) }
    fun addCompanyDay(monthDay: String) = viewModelScope.launch { repo.addCompanyDay(monthDay) }
    fun removeCompanyDay(monthDay: String) = viewModelScope.launch { repo.removeCompanyDay(monthDay) }

    // ---- Places ----

    fun savePlace(p: Place) = viewModelScope.launch { repo.savePlace(p) }
    fun reorderPlaces(ordered: List<Place>) = viewModelScope.launch { repo.reorderPlaces(ordered) }
    fun deletePlace(p: Place, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        onDone(repo.deletePlace(p) == DeletePlaceResult.DELETED)
    }
    suspend fun placeInUse(id: Long) = repo.placeInUse(id)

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
        runCatching { repo.restoreBackup(d) }
            .onSuccess { message(ctx.getString(R.string.bk_restored)) }
            .onFailure { message(ctx.getString(R.string.bk_restore_failed, reason(it))) }
    }

    fun setAutoBackupFolder(uri: Uri) {
        runCatching { AutoBackup.setFolder(ctx, uri) }
            .onFailure { message(ctx.getString(R.string.bk_folder_failed, reason(it))) }
    }

    fun autoBackupNow() = AutoBackup.runNowAsync(ctx)

    // ---- Profile, mail, sick leave ----

    fun mailPasswordSet() = com.kevinrempel.worktime.backup.MailSecret.isSet(ctx)
    fun setMailPassword(password: String) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        com.kevinrempel.worktime.backup.MailSecret.set(ctx, password)
    }

    private val sick get() = com.kevinrempel.worktime.backup.SickMail.service(ctx)

    /** What is still missing for the mails ("name", "secretary", "mail"), or null. */
    fun mailMissing(): String? = sick.missing()
    fun sickPreview(from: LocalDate, until: LocalDate) = sick.preview(from, until)

    fun sendTestMail() = viewModelScope.launch {
        runCatching { sick.sendTest() }
            .onSuccess { message(ctx.getString(R.string.mail_test_sent)) }
            .onFailure { message(ctx.getString(R.string.mail_failed, reason(it))) }
    }

    fun reportSick(from: LocalDate, until: LocalDate, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        runCatching { sick.reportSick(from, until) }
            .onSuccess { message(ctx.getString(R.string.sick_sent)); onDone(true) }
            .onFailure { message(ctx.getString(R.string.mail_failed, reason(it))); onDone(false) }
    }

    // ---- Calendar ----

    val calendar: StateFlow<com.kevinrempel.worktime.calendar.AndroidCalendar.Status> = com.kevinrempel.worktime.calendar.AndroidCalendar.status
    fun calendars() = com.kevinrempel.worktime.calendar.AndroidCalendar.calendars(ctx)
    fun setCalendarEnabled(on: Boolean) = com.kevinrempel.worktime.calendar.AndroidCalendar.setEnabled(ctx, on)
    fun setCalendarRole(id: Long, role: com.kevinrempel.worktime.calendar.CalendarRole) =
        com.kevinrempel.worktime.calendar.AndroidCalendar.setRole(ctx, id, role)
    fun importCalendar() = com.kevinrempel.worktime.calendar.AndroidCalendar.importAsync(ctx)

    val sync: StateFlow<SyncManager.Status> = SyncManager.status
    fun setSyncEnabled(on: Boolean) = SyncManager.setEnabled(ctx, on)
    fun syncNow() = SyncManager.syncNowAsync(ctx)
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
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        repo.updateSettings(transform)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.kevinrempel.worktime.notify.StatusNotification.update(getApplication())
        }
    }
}
