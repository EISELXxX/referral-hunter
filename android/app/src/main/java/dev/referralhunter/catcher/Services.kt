package dev.referralhunter.catcher

/**
 * [sites] - "домен" или "домен/раздел". [userPages] лежат на том же сайте, но создают их сами пользователи.
 * [words] - как сервис называют в тексте. [exact] нужен названию, которое бывает обычным словом: Cursor с большой
 * буквы. [conditions] и [inviteConditions] - только проверенное по условиям сервиса.
 * [codeLink] - адрес, к которому дописывают код, если он вида [codeShape].
 */
class Service(
    val name: String,
    val sites: List<String>,
    val words: String,
    exact: String? = null,
    val userPages: List<String> = emptyList(),
    val conditions: List<String> = emptyList(),
    val inviteConditions: List<String> = emptyList(),
    val codeLink: String? = null,
    val codeShape: String? = null,
) {
    private val mention = if (exact == null) anyCase(word(words)) else Regex(word(exact))

    fun isMentionedIn(text: String): Boolean = mention.containsMatchIn(text)
}

/** Тот же список, что у бота в services.py: совпадение проверяют ServicesTest и RulesTest. Откуда взяты условия, указано там. */
val SERVICES = listOf(
    Service(
        "Claude",
        listOf("claude.ai", "claude.com", "claude.dev", "anthropic.com"),
        "claude|anthropic|клод[а-яё]*",
        userPages = listOf("claude.ai/public", "claude.ai/share", "claude.ai/artifact", "claude.site"),
        conditions = listOf("Claude доступен с 18 лет"),
        inviteConditions = listOf(
            "пропуск сработает, только если подписки Claude у тебя ещё не было",
            "нужна карта: через 7 дней подписка станет платной, если её не отменить",
        ),
        codeLink = "https://claude.ai/referral/",
        codeShape = "[A-Za-z0-9_-]{8,12}",
    ),
    Service(
        "ChatGPT",
        listOf("chatgpt.com", "openai.com"),
        "chat ?gpt|openai(?!-compatible)|codex",
        userPages = listOf(
            "chatgpt.com/share", "chatgpt.com/s", "chatgpt.com/g", "chatgpt.com/b", "chatgpt.site", "community.openai.com",
        ),
    ),
    Service(
        "Gemini",
        listOf(
            "gemini.google.com", "gemini.google", "one.google.com", "aistudio.google.com", "ai.google.dev", "blog.google",
        ),
        "gemini|google ai(?! overview| mode| search)",
        userPages = listOf("gemini.google.com/share", "share.gemini.google", "aistudio.google.com/apps"),
        conditions = listOf("Gemini в подписке Google доступен с 18 лет"),
    ),
    Service(
        "Grok",
        listOf("x.ai", "grok.com", "grok.bot"),
        "(?:super)?grok",
        userPages = listOf("grok.com/share", "apps.grok.bot"),
        codeLink = "https://grok.com/refer/bot?code=",
        codeShape = "[A-Z0-9]{12}",
    ),
    Service(
        "Perplexity",
        listOf("perplexity.ai"),
        "perplexity",
        userPages = listOf("perplexity.ai/search"),
        conditions = listOf("с 2027 года Perplexity доступен с 18 лет"),
    ),
    // Cursor, Windsurf и Lovable - обычные слова, поэтому важна большая буква или уточнение.
    Service(
        "Cursor",
        listOf("cursor.com", "cursor.sh"),
        "cursor",
        exact = "Cursor|CURSOR|(?i:cursor (?:pro|ai|ide|credits))",
        conditions = listOf("Cursor доступен с 18 лет"),
    ),
    Service("Windsurf", listOf("windsurf.com", "codeium.com"), "windsurf", exact = "Windsurf|WINDSURF|(?i:windsurf (?:pro|ai))"),
    Service("Lovable", listOf("lovable.dev"), "lovable", exact = "Lovable|LOVABLE", userPages = listOf("lovable.app")),
    Service("Replit", listOf("replit.com"), "replit", userPages = listOf("replit.com/@", "replit.app", "replit.dev")),
    Service("Adaption", listOf("adaptionlabs.ai"), "adaption labs", conditions = listOf("Adaption доступен с 18 лет")),
    Service("OpenRouter", listOf("openrouter.ai"), "open ?router", conditions = listOf("OpenRouter доступен с 18 лет")),
    Service("GitHub Copilot", listOf(
        "github.com/features/copilot", "github.com/education", "education.github.com", "blog.github.com/changelog",
    ), "copilot"),
)

/** Любое название сервиса, а во втором списке ещё и адрес: по ним видно, о чём фраза рядом. */
val NAMES = SERVICES.joinToString("|") { it.words }
val NAMES_AND_SITES = "$NAMES|" + SERVICES.flatMap { it.sites }.joinToString("|") { it.replace(".", "\\.") }

/** Сервисы, у которых официален весь сайт. */
val OFFICIAL_HOSTS = SERVICES.flatMap { it.sites }.filter { '/' !in it }

/** Чья это официальная страница. Поддельный claude-free.example названия не получит. */
fun officialService(host: String, path: String): String? = serviceBy(host, path) { it.sites }

/** На чьём сайте лежит страница, которую сделал пользователь: claude.ai/share. */
fun userPageService(host: String, path: String): String? = serviceBy(host, path) { it.userPages }

private fun serviceBy(host: String, path: String, addresses: (Service) -> List<String>): String? =
    SERVICES.firstOrNull { service -> addresses(service).any { covers(it, host, path) } }?.name

private fun covers(site: String, host: String, path: String): Boolean {
    val domain = site.substringBefore('/')
    if (host != domain && !host.endsWith(".$domain")) return false
    val section = site.substringAfter('/', "")
    if (section.isEmpty()) return true
    // "@" - начало имени пользователя, после него граница раздела не нужна.
    return path == "/$section" || path.startsWith(if (section.endsWith("@")) "/$section" else "/$section/")
}
