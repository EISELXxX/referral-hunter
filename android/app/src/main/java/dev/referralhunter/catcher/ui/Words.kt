package dev.referralhunter.catcher.ui

import dev.referralhunter.catcher.Entry

/** Что это за запись, если не обычный пост. */
fun about(entry: Entry): String? = entry.replyTo?.let { "В ответ $it" } ?: entry.action

/** X обрывает текст без многоточия, Threads иногда ставит три точки. */
fun String.withDots(): String = trimEnd().removeSuffix("...").removeSuffix("…").trimEnd() + "…"

private val SHORT_WORD = Regex("""(?<![\p{L}\d])(\p{L}{1,2}|[Бб]ез|⋮) """)

/** Приклеивает предлоги к следующему слову, чтобы они не повисали в конце строки. */
fun String.glued(): String = replace(SHORT_WORD, "$1\u00A0").replace(" ⋮", "\u00A0⋮")

/** Причина внутри фразы пишется с маленькой буквы, а отдельной строкой - с большой. */
fun String.sentence(): String = replaceFirstChar { it.uppercase() }
