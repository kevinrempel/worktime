package com.kevinrempel.worktime.nfc

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.kevinrempel.worktime.MainActivity
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.repo
import kotlinx.coroutines.launch

/**
 * Invisible activity that Android starts when a tag is held to the phone while WorkTime
 * is not open. It signs in/out, shows a short message and closes again.
 */
class NfcScanActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tag = IntentCompat.getParcelableExtra(intent, NfcAdapter.EXTRA_TAG, Tag::class.java)
        if (tag == null) {
            finish()
            return
        }
        val uid = NfcUtil.uid(tag)
        lifecycleScope.launch {
            val result = repo.handleScan(uid)
            Feedback.vibrate(applicationContext, result)
            if (result is ScanResult.Unknown) {
                startActivity(
                    Intent(this@NfcScanActivity, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_REGISTER_UID, uid)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            } else {
                Toast.makeText(applicationContext, Feedback.message(this@NfcScanActivity, result), Toast.LENGTH_LONG).show()
            }
            finish()
        }
    }
}
