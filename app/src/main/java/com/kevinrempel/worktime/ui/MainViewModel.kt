package com.kevinrempel.worktime.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayType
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
            if (existing != null) message("This tag is already registered as \"${existing.name}\"")
            else registerUid = uid
            return@launch
        }
        if (registerUid != null) return@launch
        val result = repo.handleScan(uid)
        Feedback.vibrate(ctx, result)
        if (result is ScanResult.Unknown) registerUid = uid else message(Feedback.message(result))
    }

    fun requestRegister(uid: String) {
        registerUid = uid
    }

    fun dismissRegister() {
        registerUid = null
    }

    fun registerTag(uid: String, name: String, place: Place) = viewModelScope.launch {
        repo.saveTag(uid, name.trim(), place)
        registerUid = null
        message("Tag \"${name.trim()}\" saved for ${place.label}.")
    }

    fun updateTag(tag: NfcTag, name: String, place: Place) = viewModelScope.launch { repo.saveTag(tag.uid, name.trim(), place) }
    fun deleteTag(tag: NfcTag) = viewModelScope.launch { repo.deleteTag(tag) }

    fun signIn(place: Place) = viewModelScope.launch { message(Feedback.message(repo.signInAt(place))) }
    fun signOut() = viewModelScope.launch { message(Feedback.message(repo.signOut())) }
    fun startBreak() = viewModelScope.launch { repo.startBreak() }
    fun endBreak() = viewModelScope.launch { repo.endBreak() }

    fun addSession(date: LocalDate, start: LocalTime, end: LocalTime, place: Place) =
        viewModelScope.launch { repo.addSession(date, start, end, place) }

    fun updateSession(s: WorkSession) = viewModelScope.launch {
        if (s.endTime != null && s.endTime <= s.startTime) message("End must be after start")
        else repo.updateSession(s)
    }

    fun deleteSession(s: WorkSession) = viewModelScope.launch { repo.deleteSession(s) }

    fun addBreak(sessionId: Long, start: Long, end: Long) = viewModelScope.launch {
        repo.addBreak(sessionId, start, end)
    }

    fun updateBreak(b: BreakEntry) = viewModelScope.launch {
        if (b.endTime != null && b.endTime <= b.startTime) message("Break end must be after its start")
        else repo.updateBreak(b)
    }

    fun deleteBreak(b: BreakEntry) = viewModelScope.launch { repo.deleteBreak(b) }
    fun setDayType(date: LocalDate, type: DayType) = viewModelScope.launch { repo.setDayType(date, type) }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        repo.settings.update(transform)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.kevinrempel.worktime.notify.StatusNotification.update(getApplication())
        }
    }
}
