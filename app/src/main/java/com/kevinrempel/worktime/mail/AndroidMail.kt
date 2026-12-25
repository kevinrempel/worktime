package com.kevinrempel.worktime.mail

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.kevinrempel.worktime.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Birth date and insurance number on this phone only: AES-GCM with a key in the Android Keystore
 * (it never leaves the phone's secure hardware where there is one). Never synced, never in a
 * WorkTime backup. Android's own cloud backup could copy only the encrypted text, never the key,
 * so it can't be read anywhere else.
 */
class KeystoreSecrets(context: Context) : SecretStore {
    private val prefs = context.applicationContext.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    override fun get(key: String): String? = runCatching {
        val stored = prefs.getString(key, null) ?: return null
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }.getOrNull()

    override fun set(key: String, value: String?) {
        if (value.isNullOrBlank()) { prefs.edit { remove(key) }; return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        prefs.edit { putString(key, Base64.encodeToString(out, Base64.NO_WRAP)) }
    }

    private companion object {
        const val ALIAS = "worktime_secrets"
    }
}

/** The phone's mail app, filled in: you send it there. WorkTime itself never goes online. */
object MailIntent {
    fun intent(mail: Mail): Intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
        putExtra(Intent.EXTRA_EMAIL, mail.to.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray())
        putExtra(Intent.EXTRA_SUBJECT, mail.subject)
        putExtra(Intent.EXTRA_TEXT, mail.body)
    }

    /** False if no mail app is installed. */
    fun open(context: Context, mail: Mail): Boolean = try {
        context.startActivity(intent(mail).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/**
 * "Back at work" after a sick leave: [pending] for the app while it is open (a dialog), and a
 * notification for when the leave ended by a tag scan with the app closed.
 */
object BackAtWork {
    private const val CHANNEL = "sick_leave"
    private const val NOTIFICATION_ID = 31

    private val _pending = MutableStateFlow<LocalDate?>(null)
    val pending: StateFlow<LocalDate?> = _pending

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.ch_sick), NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** The sick leave ended on [day]: offer the mail in the app and as a notification. */
    fun offer(context: Context, day: LocalDate, mail: Mail) {
        _pending.value = day
        val tap = PendingIntent.getActivity(
            context, 31, Intent.createChooser(MailIntent.intent(mail), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_worktime)
            .setContentTitle(context.getString(R.string.sick_back_title))
            .setContentText(context.getString(R.string.sick_back_text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.sick_open_mail), tap)
            .build()
        // Without the notification permission only the dialog shows (when the app is opened).
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
    }

    /** Mail opened or "not now": gone from the app and the notification shade. */
    fun done(context: Context) {
        _pending.value = null
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
