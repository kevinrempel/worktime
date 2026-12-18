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
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.ui.placeName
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
    fun message(c: Context, r: ScanResult): String = when (r) {
        is ScanResult.SignedIn -> c.getString(R.string.fb_signed_in, c.placeName(r.place))
        is ScanResult.SignedOut -> c.getString(R.string.fb_signed_out, fmtTime(r.at), fmtDur(r.workedToday))
        is ScanResult.Switched -> when {
            r.back && r.travel >= 60_000 -> c.getString(R.string.fb_back_travel, c.placeName(r.to), fmtDur(r.travel))
            r.back -> c.getString(R.string.fb_back, c.placeName(r.to), c.placeName(r.from), fmtDur(r.fromWorked))
            r.travel >= 60_000 -> c.getString(R.string.fb_switched_travel, c.placeName(r.to), fmtDur(r.travel))
            else -> c.getString(R.string.fb_switched, c.placeName(r.to), c.placeName(r.from), fmtDur(r.fromWorked))
        }
        is ScanResult.Unknown -> c.getString(R.string.fb_unknown_tag, r.uid)
        ScanResult.TooSoon -> c.getString(R.string.fb_too_soon)
        ScanResult.NotSignedIn -> c.getString(R.string.fb_not_signed_in)
    }

    fun toast(context: Context, r: ScanResult) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, message(context, r), Toast.LENGTH_LONG).show()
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
