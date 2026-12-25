package com.kevinrempel.worktime.desktop.mail

import com.kevinrempel.worktime.mail.Mail
import com.kevinrempel.worktime.mail.SecretStore
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Birth date and insurance number in the GNOME keyring (Secret Service, unlocked with your login),
 * through `secret-tool` from the package libsecret-tools. Without it, nothing is stored: never in a
 * plain file.
 */
class KeyringSecrets(private val tool: String? = findTool()) : SecretStore {
    class Unavailable(message: String) : Exception(message)

    val available: Boolean get() = tool != null

    private fun run(vararg args: String, input: String? = null): Pair<Int, String> {
        val t = tool ?: throw Unavailable("secret-tool not found (sudo apt install libsecret-tools)")
        val p = ProcessBuilder(listOf(t) + args).redirectErrorStream(false).start()
        p.outputStream.use { o -> input?.let { o.write(it.toByteArray()) } }
        val out = p.inputStream.bufferedReader().readText()
        val err = p.errorStream.bufferedReader().readText()
        if (!p.waitFor(20, TimeUnit.SECONDS)) { p.destroyForcibly(); throw Unavailable("the keyring didn't answer") }
        return p.exitValue() to (if (p.exitValue() == 0) out else err.trim())
    }

    override fun get(key: String): String? {
        if (tool == null) return null
        val (code, out) = runCatching { run("lookup", "application", APP, "key", key) }.getOrNull() ?: return null
        return if (code == 0) out.trimEnd('\n').ifEmpty { null } else null
    }

    override fun set(key: String, value: String?) {
        if (value.isNullOrBlank()) {
            run("clear", "application", APP, "key", key)
            return
        }
        val (code, err) = run("store", "--label=WorkTime: $key", "application", APP, "key", key, input = value.trim())
        if (code != 0) throw Unavailable(err.ifBlank { "the keyring refused it" })
    }

    companion object {
        private const val APP = "worktime"
        fun findTool(): String? = System.getenv("PATH").orEmpty().split(':')
            .map { File(it, "secret-tool") }.firstOrNull { it.canExecute() }?.path
    }
}

/**
 * Opens [mail] in your mail program, filled in, for you to send: the system's mail handler
 * (xdg-open mailto:, e.g. Thunderbird), else Thunderbird directly. False if neither worked.
 */
object MailOpener {
    fun open(mail: Mail): Boolean {
        val uri = mail.mailto()
        for (cmd in listOf(listOf("xdg-open", uri), listOf("thunderbird", "-compose", uri))) {
            val ok = runCatching {
                val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
                // xdg-open returns quickly; a still running Thunderbird means it took over.
                !p.waitFor(5, TimeUnit.SECONDS) || p.exitValue() == 0
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }
}
