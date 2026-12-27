package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.TimeCalc
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

/** 13_500_000 ms -> "3:45" */
fun fmtDur(ms: Long): String {
    val m = abs(ms) / 60_000
    return "%d:%02d".format(Locale.ROOT, m / 60, m % 60)
}

/** "+1:05" / "−0:30" */
fun fmtSigned(ms: Long): String = (if (ms < 0 && abs(ms) >= 60_000) "−" else "+") + fmtDur(ms)

fun fmtTime(ms: Long): String = timeFormat.format(TimeCalc.timeOf(ms))

/** Accepts "6", "6:30", "6.5", "6,5", "-1:15", "+2". Returns minutes or null. */
fun parseDuration(text: String): Int? {
    val t = text.trim().replace('−', '-')
    if (t.isEmpty()) return null
    val negative = t.startsWith("-")
    val body = t.trimStart('+', '-').trim()
    val minutes = if (':' in body) {
        val parts = body.split(':')
        if (parts.size != 2) return null
        val h = parts[0].ifEmpty { "0" }.toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        h * 60 + m
    } else {
        val h = body.replace(',', '.').toDoubleOrNull() ?: return null
        Math.round(h * 60).toInt()
    }
    return if (negative) -minutes else minutes
}
