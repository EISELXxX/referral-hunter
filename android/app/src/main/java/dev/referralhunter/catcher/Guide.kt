package dev.referralhunter.catcher

/** Инструкция из поста. [before] и [after] - текст вокруг шагов. */
data class Guide(val before: String, val steps: List<String>, val after: String)

/** "1. ", "2) ", "Step 3:", "Шаг 4." и цифра в квадрате. Но не "1.5 млн" и не "12:45". */
private val STEP = anyCase("^$SPACE*(?:(?:step|шаг)$SPACE*)?([0-9]{1,2})(?:\\uFE0F?\\u20E3|[.):](?![0-9]))$SPACE*(.+)$")

/** null, если шагов по порядку в тексте нет. Список одних [codes] - не инструкция. */
fun guideIn(text: String, codes: List<String> = emptyList()): Guide? {
    val before = mutableListOf<String>()
    val steps = mutableListOf<String>()
    val after = mutableListOf<String>()
    var gap = false
    for (line in text.lines()) {
        val step = STEP.matchEntire(line)?.takeIf { it.groupValues[1].toInt() == steps.size + 1 }
        when {
            // Пустая строка перед следующим номером ничего не закончила.
            step != null && after.all { it.isBlank() } -> {
                steps += step.groupValues[2].trim()
                gap = false
            }
            steps.isEmpty() -> before += line
            line.isBlank() || gap -> {
                after += line
                gap = true
            }
            else -> steps[steps.lastIndex] += "\n" + line.trim()
        }
    }
    if (steps.size < 2 || steps.any { it in codes }) return null
    return Guide(before.joinToString("\n").trim(), steps, after.joinToString("\n").trim())
}
