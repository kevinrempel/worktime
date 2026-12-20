package com.kevinrempel.worktime.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import com.kevinrempel.worktime.data.GermanState.*
import java.util.concurrent.ConcurrentHashMap

/** Public holidays. [english] is used in the CSV export and tests; the UI translates by key. */
enum class Holiday(val english: String) {
    NEW_YEAR("New Year's Day"),
    EPIPHANY("Epiphany"),
    WOMENS_DAY("International Women's Day"),
    GOOD_FRIDAY("Good Friday"),
    EASTER_SUNDAY("Easter Sunday"),
    EASTER_MONDAY("Easter Monday"),
    LABOUR_DAY("Labour Day"),
    LIBERATION_DAY("Liberation Day"),
    ASCENSION("Ascension Day"),
    WHIT_SUNDAY("Whit Sunday"),
    WHIT_MONDAY("Whit Monday"),
    CORPUS_CHRISTI("Corpus Christi"),
    ASSUMPTION("Assumption Day"),
    CHILDRENS_DAY("World Children's Day"),
    GERMAN_UNITY("German Unity Day"),
    REFORMATION("Reformation Day"),
    ALL_SAINTS("All Saints' Day"),
    REPENTANCE("Day of Repentance and Prayer"),
    CHRISTMAS("Christmas Day"),
    CHRISTMAS_2("2nd Day of Christmas"),
}

/** The 16 German states, by their official two-letter code. */
enum class GermanState(val english: String) {
    BW("Baden-Württemberg"),
    BY("Bavaria"),
    BE("Berlin"),
    BB("Brandenburg"),
    HB("Bremen"),
    HH("Hamburg"),
    HE("Hesse"),
    MV("Mecklenburg-Western Pomerania"),
    NI("Lower Saxony"),
    NW("North Rhine-Westphalia"),
    RP("Rhineland-Palatinate"),
    SL("Saarland"),
    SN("Saxony"),
    ST("Saxony-Anhalt"),
    SH("Schleswig-Holstein"),
    TH("Thuringia"),
}

/**
 * Public holidays that apply in a whole state. Holidays of only some towns (Assumption Day in
 * Catholic parts of Bavaria, Corpus Christi in parts of Saxony and Thuringia, the Augsburg peace
 * festival) are left out: people mark those by hand.
 */
object Holidays {
    private val cache = ConcurrentHashMap<Pair<GermanState, Int>, Map<LocalDate, Holiday>>()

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

    /** The holidays of [state] in [year], sorted by date. No state = no holidays. */
    fun of(state: GermanState?, year: Int): Map<LocalDate, Holiday> {
        if (state == null) return emptyMap()
        return cache.getOrPut(state to year) { compute(state, year) }
    }

    fun lowerSaxony(year: Int): Map<LocalDate, Holiday> = of(GermanState.NI, year)

    private fun compute(state: GermanState, year: Int): Map<LocalDate, Holiday> {
        val e = easter(year)
        val r = sortedMapOf<LocalDate, Holiday>()
        fun add(d: LocalDate, h: Holiday) { r[d] = h }
        fun date(m: Int, d: Int) = LocalDate.of(year, m, d)
        fun st(vararg s: GermanState) = state in s

        add(date(1, 1), Holiday.NEW_YEAR)
        if (st(BW, BY, ST)) add(date(1, 6), Holiday.EPIPHANY)
        if ((state == BE && year >= 2019) || (state == MV && year >= 2023)) add(date(3, 8), Holiday.WOMENS_DAY)
        add(e.minusDays(2), Holiday.GOOD_FRIDAY)
        if (state == BB) add(e, Holiday.EASTER_SUNDAY)
        add(e.plusDays(1), Holiday.EASTER_MONDAY)
        add(date(5, 1), Holiday.LABOUR_DAY)
        // One-off in Berlin: 75th and 80th anniversary of the end of the war.
        if (state == BE && (year == 2020 || year == 2025)) add(date(5, 8), Holiday.LIBERATION_DAY)
        add(e.plusDays(39), Holiday.ASCENSION)
        if (state == BB) add(e.plusDays(49), Holiday.WHIT_SUNDAY)
        add(e.plusDays(50), Holiday.WHIT_MONDAY)
        if (st(BW, BY, HE, NW, RP, SL)) add(e.plusDays(60), Holiday.CORPUS_CHRISTI)
        if (state == SL) add(date(8, 15), Holiday.ASSUMPTION)
        if (state == TH && year >= 2019) add(date(9, 20), Holiday.CHILDRENS_DAY)
        add(date(10, 3), Holiday.GERMAN_UNITY)
        // Reformation Day: in the east always, in the north since 2018, everywhere in 2017 (500 years).
        if (st(BB, MV, SN, ST, TH) || (st(HB, HH, NI, SH) && year >= 2018) || year == 2017) add(date(10, 31), Holiday.REFORMATION)
        if (st(BW, BY, NW, RP, SL)) add(date(11, 1), Holiday.ALL_SAINTS)
        // The Wednesday before 23 November.
        if (state == SN) add(date(11, 22).with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY)), Holiday.REPENTANCE)
        add(date(12, 25), Holiday.CHRISTMAS)
        add(date(12, 26), Holiday.CHRISTMAS_2)
        return r
    }
}
