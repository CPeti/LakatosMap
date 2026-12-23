package com.pczumbel.navigator.ui

import com.pczumbel.navigator.R
import com.pczumbel.navigator.Strings
import com.pczumbel.navigator.str
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun formatDate(date: LocalDate): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Strings.locale))

/** 95 → "1 h 35 min". */
fun formatMinutes(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return listOfNotNull(if (h > 0) str(R.string.hours, h) else null, if (m > 0 || h == 0) str(R.string.minutes, m) else null).joinToString(" ")
}

/** Cave lengths and depths: "8.5 m", "177 m", "22.0 km". */
fun formatMetres(metres: Double): String = when {
    metres >= 10_000 -> "%.1f km".format(Strings.locale, metres / 1000)
    metres >= 20 || metres % 1.0 == 0.0 -> "%.0f m".format(Strings.locale, metres)
    else -> "%.1f m".format(Strings.locale, metres)
}
