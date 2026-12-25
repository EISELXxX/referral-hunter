package dev.referralhunter.catcher

/** Ответ на текст, которым поделились из другого приложения. */
data class Answer(val title: String, val reasons: List<String>, val links: List<Link>, val verdict: Verdict?)

private val POST_SITES = setOf("threads.com", "threads.net", "x.com", "twitter.com", "instagram.com", "t.me")

/** Распознавание путает похожие знаки, а с одной ошибкой код уже не сработает. */
const val PICTURE_NOTE = "прочитано со снимка, сверь похожее: букву O и ноль, большую i и маленькую L"

fun answerTo(text: String, fromPicture: Boolean = false): Answer {
    val answer = decide(text)
    val exact = answer.verdict?.codes.orEmpty().isNotEmpty() || answer.links.isNotEmpty()
    return if (fromPicture && exact) answer.copy(reasons = listOf(PICTURE_NOTE) + answer.reasons) else answer
}

private fun decide(text: String): Answer {
    val found = findLinks(text)
    val verdict = judge(text, truncated = false, found, asked = true)
    // Адрес поста - не раздача, решать о нём как о незнакомом сайте незачем.
    val links = found.filter { it.host !in POST_SITES && (!it.bare || it in verdict?.links.orEmpty()) }
    val alone = if (verdict == null) codesAlone(plainWords(text), found) else emptyList()
    return when {
        // Скопированы одни комментарии, без самого поста.
        alone.isNotEmpty() -> Answer(
            if (alone.size > 1) "Промокоды" else "Промокод", listOf("непонятно, от какого сервиса"), links,
            Verdict(Priority.CHECK, emptyList(), emptyList(), alone, emptyList(), emptyList()),
        )
        verdict != null -> Answer(verdict.title, verdict.explanation, links, verdict)
        links.isNotEmpty() -> Answer(NOTHING, links.map { it.safety.reason }.distinct(), links, null)
        found.any { it.host in POST_SITES } ->
            Answer("Это ссылка на пост", listOf("текста поста в ней нет", "выдели сам текст и выбери в меню «Проверить раздачу»"), links, null)
        else -> Answer(NOTHING, listOf("в тексте не нашлось ни раздачи, ни ссылки"), links, null)
    }
}

private const val NOTHING = "Раздачи не видно"
