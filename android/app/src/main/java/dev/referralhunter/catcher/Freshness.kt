package dev.referralhunter.catcher

import kotlin.math.ln

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** Столько свежая ссылка стоит над лентой. */
const val FRESH_FOR = 3 * HOUR

/** 1 - только что пришла, 0 - прошли сутки. Первые часы свежесть падает быстро, потом медленнее. */
fun freshness(age: Long): Float {
    val start = 15.0 * MINUTE
    val end = 24.0 * HOUR
    return (1 - ln(age.coerceAtLeast(1) / start) / ln(end / start)).coerceIn(0.0, 1.0).toFloat()
}

fun ageText(age: Long): String {
    val minutes = (age / MINUTE).toInt()
    val hours = minutes / 60
    return when {
        minutes < 1 -> "Только что"
        minutes < 60 -> "$minutes ${plural(minutes, "минуту", "минуты", "минут")} назад"
        hours == 1 -> "Час назад"
        else -> "$hours ${plural(hours, "час", "часа", "часов")} назад"
    }
}

/** 1 пост, 2 поста, 5 постов. */
fun plural(count: Int, one: String, few: String, many: String): String {
    val lastTwo = count % 100
    val last = count % 10
    return when {
        lastTwo in 11..14 -> many
        last == 1 -> one
        last in 2..4 -> few
        else -> many
    }
}

/** Самая свежая ссылка на известный сервис. Незнакомые сайты наверх не поднимаем. */
fun freshLink(entries: List<Entry>, now: Long): Pair<Entry, Link>? = entries
    .filter { now - it.capture.postedAt < FRESH_FOR }
    .firstNotNullOfOrNull { entry ->
        entry.links.firstOrNull { it.complete && it.service != null }?.let { entry to it }
    }
