package dev.referralhunter.catcher

/*
 * В правилах нет \b, \w и \s. На телефоне они понимают русские буквы и неразрывный пробел, а на ПК,
 * где идут тесты, нет. Явные наборы знаков работают одинаково, поэтому тестам можно верить.
 */

/** Буква, цифра или подчёркивание. */
const val LETTER = """[\p{L}\p{N}_]"""

/** Любой пробел, в том числе неразрывный и перенос строки. */
const val SPACE = """[\s\p{Z}]"""

/** Слово целиком, а не часть другого: "pass", но не "passage". */
fun word(pattern: String) = "(?<!$LETTER)(?:$pattern)(?!$LETTER)"

fun anyCase(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
