package com.kevinrempel.worktime.desktop

import org.w3c.dom.Element
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The Android app's texts (app/src/main/res/values/strings.xml and values-de/, copied in at build time), so both
 * apps say the same. German if the computer is set to German, English otherwise; a text missing
 * in German falls back to English. Formats are Android's (%1$s, %2$d), plurals "one"/"other".
 *
 * Desktop-only texts go into strings.xml too (prefix "dt_"); they do no harm on the phone.
 */
object Strings {
    val locale: Locale = if (Locale.getDefault().language == "de") Locale.GERMAN else Locale.ENGLISH
    val german: Boolean get() = locale.language == "de"

    private class Table(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private val en: Table by lazy { load("en") }
    private val de: Table? by lazy { if (german) load("de") else null }

    private fun load(lang: String): Table {
        val input = Strings::class.java.getResourceAsStream("/strings/$lang.xml") ?: return Table(emptyMap(), emptyMap())
        val doc = input.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val root = doc.documentElement
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as? Element ?: continue
            val name = e.getAttribute("name")
            when (e.tagName) {
                "string" -> strings[name] = unescape(e.textContent)
                "plurals" -> {
                    val items = e.getElementsByTagName("item")
                    plurals[name] = (0 until items.length).associate { j ->
                        val it = items.item(j) as Element
                        it.getAttribute("quantity") to unescape(it.textContent)
                    }
                }
            }
        }
        return Table(strings, plurals)
    }

    /** Android's resource escapes: \' \" \n \t \\ \@ \?, surrounding quotes, collapsed white space. */
    internal fun unescape(text: String): String {
        val raw = text.trim()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        var lastSpace = false
        while (i < raw.length) {
            val c = raw[i]
            when {
                c == '\\' && i + 1 < raw.length -> {
                    sb.append(when (val n = raw[i + 1]) { 'n' -> '\n'; 't' -> '\t'; else -> n })
                    i++
                    lastSpace = false
                }
                c == '"' -> quoted = !quoted
                c.isWhitespace() && !quoted -> {
                    if (!lastSpace) sb.append(' ')
                    lastSpace = true
                }
                else -> { sb.append(c); lastSpace = false }
            }
            i++
        }
        return sb.toString()
    }

    fun has(key: String): Boolean = key in en.strings || de?.strings?.containsKey(key) == true

    /** The text [key], formatted with [args]. Shows the key itself if it doesn't exist (never crashes). */
    fun get(key: String, vararg args: Any?): String {
        val s = de?.strings?.get(key) ?: en.strings[key] ?: return key
        return if (args.isEmpty()) s.replace("%%", "%") else runCatching { String.format(locale, s, *args) }.getOrDefault(s)
    }

    /** Plural [key] for [n]: Android passes n separately, so the text gets [args] (usually n itself). */
    fun plural(key: String, n: Int, vararg args: Any?): String {
        val forms = de?.plurals?.get(key) ?: en.plurals[key] ?: return key
        val s = (if (n == 1) forms["one"] else forms["other"]) ?: forms["other"] ?: return key
        return runCatching { String.format(locale, s, *args) }.getOrDefault(s)
    }
}

/** Short form for screens: `tr("tab_today")`, `tr("w_of_today", "8:00")`. */
fun tr(key: String, vararg args: Any?): String = Strings.get(key, *args)

fun trn(key: String, n: Int, vararg args: Any?): String = Strings.plural(key, n, *args)
