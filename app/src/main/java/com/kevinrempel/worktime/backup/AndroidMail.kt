package com.kevinrempel.worktime.backup

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.widget.Toast
import androidx.core.content.edit
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.mail.SickLeaveService
import com.kevinrempel.worktime.repo
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The mail password, encrypted with a key in the Android Keystore (the key never leaves the
 * phone's secure hardware where there is one). It is never synced and never in a backup.
 */
object MailSecret {
    private const val ALIAS = "worktime_mail"
    private const val KEY = "password"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("mail_secret", Context.MODE_PRIVATE)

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

    fun isSet(c: Context): Boolean = prefs(c).contains(KEY)

    fun get(c: Context): String? = runCatching {
        val stored = prefs(c).getString(KEY, null) ?: return null
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }.getOrNull()

    fun set(c: Context, password: String?) {
        if (password.isNullOrEmpty()) { prefs(c).edit { remove(KEY) }; return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        prefs(c).edit { putString(KEY, Base64.encodeToString(out, Base64.NO_WRAP)) }
    }
}

/** Sick leave mails on the phone. */
object SickMail {
    fun service(c: Context) = SickLeaveService(c.repo) { MailSecret.get(c) }

    private fun toast(c: Context, text: String) =
        Handler(Looper.getMainLooper()).post { Toast.makeText(c.applicationContext, text, Toast.LENGTH_LONG).show() }

    /** The first entry after a sick leave: send "back at work" and say so. */
    suspend fun onWorkAdded(c: Context, day: LocalDate) {
        runCatching { service(c).onWorkAdded(day) }
            .onSuccess { sent -> if (sent) toast(c, c.getString(R.string.sick_back_sent, c.repo.settings.state.value.profile.secretaryEmail.ifBlank { "?" })) }
            .onFailure { e -> toast(c, c.getString(R.string.sick_back_failed, e.message ?: e.javaClass.simpleName)) }
    }
}
