package com.kevinrempel.worktime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.kevinrempel.worktime.nfc.NfcUtil
import com.kevinrempel.worktime.ui.MainViewModel
import com.kevinrempel.worktime.ui.WorkTimeRoot
import com.kevinrempel.worktime.ui.WorkTimeTheme

class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {
    private val vm: MainViewModel by viewModels()
    private var nfc: NfcAdapter? = null
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        nfc = NfcAdapter.getDefaultAdapter(this)
        handleIntent(intent)
        // Needed for the "break longer than 1 hour" notification (Android 13+).
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            WorkTimeTheme { WorkTimeRoot(vm) }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshNfcStatus()
        // Pick up what was done on the other devices in the meantime.
        com.kevinrempel.worktime.backup.SyncManager.onResume(this)
        com.kevinrempel.worktime.calendar.AndroidCalendar.onResume(this)
        // While the app is open, read tags directly (no system "new tag" screen, no app chooser).
        nfc?.enableReaderMode(
            this, this,
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            null,
        )
    }

    override fun onPause() {
        super.onPause()
        nfc?.disableReaderMode(this)
    }

    override fun onTagDiscovered(tag: Tag) {
        vm.onTagScanned(NfcUtil.uid(tag))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uid = intent?.getStringExtra(EXTRA_REGISTER_UID) ?: return
        intent.removeExtra(EXTRA_REGISTER_UID)
        vm.requestRegister(uid)
    }

    companion object {
        const val EXTRA_REGISTER_UID = "register_uid"
    }
}
