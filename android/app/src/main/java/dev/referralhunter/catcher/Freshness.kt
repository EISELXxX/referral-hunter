package dev.referralhunter.catcher

import kotlin.math.ln

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** Столько свежая находка стоит над лентой. */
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

/** То, чем можно воспользоваться прямо сейчас: ссылка или промокод из поста. */
data class Find(val entry: Entry, val link: Link?, val codes: List<String>) {
    val title: String get() = link?.title ?: entry.verdict?.services?.firstOrNull() ?: "Промокод"
}

/** null, если в посте нет раздачи или сначала её нужно проверить. */
fun findIn(entry: Entry): Find? {
    val verdict = entry.verdict?.takeIf { it.isReady } ?: return null
    return Find(entry, verdict.bestLink ?: verdict.codes.firstOrNull()?.let(verdict.codeLinks::get), verdict.codes)
}

/** Самая свежая находка: она стоит над лентой. */
fun freshFind(entries: List<Entry>, now: Long): Find? =
    entries.filter { now - it.capture.postedAt < FRESH_FOR }.firstNotNullOfOrNull(::findIn)
