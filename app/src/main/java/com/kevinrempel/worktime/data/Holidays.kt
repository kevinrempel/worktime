package com.kevinrempel.worktime.data

import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Public holidays in Lower Saxony (Niedersachsen). */
object Holidays {
    private val cache = ConcurrentHashMap<Int, Map<LocalDate, String>>()

    /** Easter Sunday, Gregorian calendar (Meeus/Jones/Butcher). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    fun lowerSaxony(year: Int): Map<LocalDate, String> = cache.getOrPut(year) {
        val e = easter(year)
        sortedMapOf(
            LocalDate.of(year, 1, 1) to "New Year's Day",
            e.minusDays(2) to "Good Friday",
            e.plusDays(1) to "Easter Monday",
            LocalDate.of(year, 5, 1) to "Labour Day",
            e.plusDays(39) to "Ascension Day",
            e.plusDays(50) to "Whit Monday",
            LocalDate.of(year, 10, 3) to "German Unity Day",
            LocalDate.of(year, 10, 31) to "Reformation Day",
            LocalDate.of(year, 12, 25) to "Christmas Day",
            LocalDate.of(year, 12, 26) to "2nd Day of Christmas",
        )
    }
}
