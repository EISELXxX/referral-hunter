package dev.referralhunter.catcher.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Russian = Locale.forLanguageTag("ru")
private val HoursMinutes = DateTimeFormatter.ofPattern("HH:mm", Russian)
private val Day = DateTimeFormatter.ofPattern("d MMMM", Russian)
private val DayWithYear = DateTimeFormatter.ofPattern("d MMMM yyyy", Russian)

private fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

fun dayOf(millis: Long): LocalDate = at(millis).toLocalDate()

fun timeOf(millis: Long): String = at(millis).format(HoursMinutes)

fun dayTitle(day: LocalDate, today: LocalDate): String = when {
    day == today -> "Сегодня"
    day == today.minusDays(1) -> "Вчера"
    day.year == today.year -> day.format(Day)
    else -> day.format(DayWithYear)
}

/** "сегодня в 21:43" */
fun dateAndTime(millis: Long, now: Long): String =
    "${dayTitle(dayOf(millis), dayOf(now)).replaceFirstChar { it.lowercase(Russian) }} в ${timeOf(millis)}"
