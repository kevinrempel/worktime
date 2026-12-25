package com.kevinrempel.worktime.desktop.ui

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.desktop.data.Paths
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.mail.SecretStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Sick leave: details typed in, birth date + insurance number only in the keyring (never in settings,
 * backup or any file of the data folder), the mail handed to the mail program with everything in it,
 * and "Back at work today" ends the leave and offers the back-at-work mail. The phone's SickLeaveTest
 * does the same.
 */
class SickPaneTest {
    @get:Rule val compose = createComposeRule()

    @Before fun seed() = TestDesktop.reset()

    private val d = TestDesktop
    private val name = "Test Person"
    private val secretary = "secretary@example.org"
    private val birthTyped = "01.01.1990"
    private val birth = "1990-01-01"
    private val insurance = "Z123456789"

    /** Types into the field labelled [label]; it takes the text when it loses focus (the next field is clicked). */
    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label, substring = true))

    private fun type(label: String, text: String) {
        compose.waitFor { compose.onAllNodes(hasSetTextAction() and hasText(label, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        field(label).performClick()
        field(label).performTextReplacement(text)
    }

    @Test
    fun detailsStayOnThisComputer_andTheMailIsFilledIn() {
        compose.show(Pane.SICK)
        type(tr("sick_name"), name)
        type(tr("sick_secretary"), secretary)
        type(tr("sick_birth"), birthTyped)
        type(tr("sick_insurance"), insurance)
        field(tr("sick_name")).performClick() // the insurance field loses focus and takes its text
        compose.waitFor { d.settings.sickProfile.name == name && d.settings.sickProfile.secretaryEmail == secretary }
        compose.waitFor { d.secrets.get(SecretStore.INSURANCE) == insurance }
        assertEquals(birth, d.secrets.get(SecretStore.BIRTH_DATE))

        val backup = BackupCodec.encode(runBlocking { d.repo.exportBackup("test") })
        assertTrue("backup holds the name", name in backup)
        assertSecretsNowhere(backup, "the backup")
        Paths.dataDir.walkTopDown().filter { it.isFile }.forEach { f ->
            runCatching { f.readBytes() }.onSuccess { assertSecretsNowhere(String(it, Charsets.ISO_8859_1), f.path) }
        }

        compose.clickKey("sick_open_mail")
        compose.waitFor { d.mails.isNotEmpty() }
        val mail = d.mails.last()
        assertEquals(secretary, mail.to)
        assertTrue("mail has the name: ${mail.body}", name in mail.body)
        assertTrue("mail has the birth date: ${mail.body}", birthTyped in mail.body)
        assertTrue("mail has the insurance number: ${mail.body}", insurance in mail.body)
        compose.waitFor { d.settings.sickLeave != null }

        compose.clickKey("sick_back_now")
        compose.waitFor { d.settings.sickLeave == null }
        compose.clickKey("sick_open_mail", inDialog = true)
        compose.waitFor { d.mails.size == 2 }
        assertEquals(d.app.backAtWorkMail(d.today).subject, d.mails.last().subject)
        compose.waitFor { d.app.backAtWork.value == null }
    }

    private fun assertSecretsNowhere(text: String, where: String) {
        for (s in listOf(birth, birthTyped, insurance)) assertTrue("$s found in $where", s !in text)
    }
}
