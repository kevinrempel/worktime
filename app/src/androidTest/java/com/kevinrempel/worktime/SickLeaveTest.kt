package com.kevinrempel.worktime

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.mail.KeystoreSecrets
import com.kevinrempel.worktime.mail.SecretStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Sick leave: details typed in, birth date + insurance number only in the encrypted store (never in
 * settings, backup or any file), the mail handed to the mail app with everything in it, and
 * "Back at work today" ends the leave. The mail app is replaced by Espresso-Intents.
 */
@RunWith(AndroidJUnit4::class)
class SickLeaveTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val permission = notificationPermission()

    private val name = "Test Person"
    private val secretary = "secretary@example.org"
    private val birth = "1990-01-01" // the date picker's default; OK keeps it
    private val insurance = "Z123456789"

    @Before
    fun setUp() {
        TestData.reset()
        Intents.init()
        intending(hasAction(Intent.ACTION_SENDTO)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
    }

    @After
    fun tearDown() = Intents.release()

    private val settings get() = TestData.repo.settings.state.value

    private fun type(@androidx.annotation.StringRes row: Int, text: String) {
        compose.click(row)
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.click(R.string.save)
    }

    @Test
    fun detailsStayOnThePhone_andTheMailIsFilledIn() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.settingsPage(R.string.sick_title)
            type(R.string.sick_name, name)
            type(R.string.sick_secretary, secretary)
            compose.click(R.string.sick_birth)
            compose.click("OK")
            type(R.string.sick_insurance, insurance)
            compose.waitFor { settings.sickProfile.name == name && settings.sickProfile.secretaryEmail == secretary }

            val secrets = KeystoreSecrets(TestData.context)
            assertEquals(birth, secrets.get(SecretStore.BIRTH_DATE))
            assertEquals(insurance, secrets.get(SecretStore.INSURANCE))
            val backup = BackupCodec.encode(runBlocking { TestData.repo.exportBackup("test") })
            assertTrue("backup holds the name", name in backup)
            assertSecretsNowhere(backup, "the backup")
            // Files can vanish while we read (SharedPreferences' .bak), so skip those.
            dataFiles().forEach { f -> runCatching { f.readBytes() }.onSuccess { assertSecretsNowhere(String(it, Charsets.ISO_8859_1), f.path) } }

            compose.back()
            compose.tab(R.string.tab_today)
            compose.click(R.string.sick_report)
            compose.click(R.string.sick_open_mail)
            compose.waitFor { Intents.getIntents().any { it.action == Intent.ACTION_SENDTO } }
            val mail = Intents.getIntents().last { it.action == Intent.ACTION_SENDTO }
            assertEquals(listOf(secretary), mail.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList())
            val body = mail.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            assertTrue("mail has the name: $body", name in body)
            assertTrue("mail has the insurance number: $body", insurance in body)
            compose.waitFor { settings.sickLeave != null }

            compose.click(R.string.sick_back_now)
            compose.waitFor { settings.sickLeave == null }
        }
    }

    private fun assertSecretsNowhere(text: String, where: String) {
        for (s in listOf(birth, "01.01.1990", insurance)) assertTrue("$s found in $where", s !in text)
    }

    /** Every file of the app (settings, database, sync and backup state), not the code caches. */
    private fun dataFiles(): List<File> =
        File(TestData.context.applicationInfo.dataDir).walkTopDown()
            .filter { it.isFile && "code_cache" !in it.path && "/cache/" !in it.path && !it.name.endsWith(".so") }
            .toList()
}
