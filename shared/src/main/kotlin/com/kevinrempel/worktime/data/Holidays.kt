package com.kevinrempel.worktime.data

import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Public holidays of Lower Saxony. [english] is used in the CSV export and tests; the UI translates by key. */
enum class Holiday(val english: String) {
    NEW_YEAR("New Year's Day"),
    GOOD_FRIDAY("Good Friday"),
    EASTER_MONDAY("Easter Monday"),
    LABOUR_DAY("Labour Day"),
    ASCENSION("Ascension Day"),
    WHIT_MONDAY("Whit Monday"),
    GERMAN_UNITY("German Unity Day"),
    REFORMATION("Reformation Day"),
    CHRISTMAS("Christmas Day"),
    CHRISTMAS_2("2nd Day of Christmas"),
}

/** Public holidays in Lower Saxony (Niedersachsen). */
object Holidays {
    private val cache = ConcurrentHashMap<Int, Map<LocalDate, Holiday>>()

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

    fun lowerSaxony(year: Int): Map<LocalDate, Holiday> = cache.getOrPut(year) {
        val e = easter(year)
        sortedMapOf(
            LocalDate.of(year, 1, 1) to Holiday.NEW_YEAR,
            e.minusDays(2) to Holiday.GOOD_FRIDAY,
            e.plusDays(1) to Holiday.EASTER_MONDAY,
            LocalDate.of(year, 5, 1) to Holiday.LABOUR_DAY,
            e.plusDays(39) to Holiday.ASCENSION,
            e.plusDays(50) to Holiday.WHIT_MONDAY,
            LocalDate.of(year, 10, 3) to Holiday.GERMAN_UNITY,
            LocalDate.of(year, 10, 31) to Holiday.REFORMATION,
            LocalDate.of(year, 12, 25) to Holiday.CHRISTMAS,
            LocalDate.of(year, 12, 26) to Holiday.CHRISTMAS_2,
        )
    }
}
