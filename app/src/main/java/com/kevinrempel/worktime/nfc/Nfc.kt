package com.kevinrempel.worktime.nfc

import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime

enum class NfcStatus { OK, DISABLED, UNAVAILABLE }

object NfcUtil {
    fun uid(tag: Tag): String = tag.id.joinToString(":") { "%02X".format(it) }

    fun status(context: Context): NfcStatus {
        val adapter = NfcAdapter.getDefaultAdapter(context) ?: return NfcStatus.UNAVAILABLE
        return if (adapter.isEnabled) NfcStatus.OK else NfcStatus.DISABLED
    }
}

object Feedback {
    fun message(r: ScanResult): String = when (r) {
        is ScanResult.SignedIn -> "Signed in · ${r.place.label}"
        is ScanResult.SignedOut -> "Signed out at ${fmtTime(r.at)} · today ${fmtDur(r.workedToday)} h"
        is ScanResult.Switched ->
            if (r.travel >= 60_000) "Switched to ${r.to.label} · ${fmtDur(r.travel)} travel not counted"
            else "Switched to ${r.to.label} (${r.from.label} ${fmtDur(r.fromWorked)} h)"
        is ScanResult.Unknown -> "Unknown tag ${r.uid}"
        ScanResult.TooSoon -> "Scan ignored: you just signed in/out a moment ago"
        ScanResult.NotSignedIn -> "You are not signed in"
    }

    fun toast(context: Context, r: ScanResult) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, message(r), Toast.LENGTH_LONG).show()
        }
    }

    fun vibrate(context: Context, r: ScanResult) = vibrate(
        context,
        when (r) {
            is ScanResult.SignedIn -> longArrayOf(0, 80)
            is ScanResult.SignedOut -> longArrayOf(0, 80, 120, 80)
            is ScanResult.Switched -> longArrayOf(0, 60, 90, 60, 90, 60)
            else -> longArrayOf(0, 350)
        },
    )

    fun vibrate(context: Context, pattern: LongArray) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }
}
