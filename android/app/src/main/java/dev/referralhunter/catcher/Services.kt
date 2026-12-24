package dev.referralhunter.catcher

/** "домен" или "домен/раздел". [userPages] лежат на том же сайте, но создают их сами пользователи. */
class Service(val name: String, val sites: List<String>, val userPages: List<String> = emptyList())

/** Тот же список, что у бота в services.py: совпадение проверяет ServicesTest. */
val SERVICES = listOf(
    Service(
        "Claude",
        listOf("claude.ai", "claude.com", "anthropic.com"),
        listOf("claude.ai/public", "claude.ai/share", "claude.site"),
    ),
    Service(
        "ChatGPT",
        listOf("chatgpt.com", "openai.com"),
        listOf("chatgpt.com/share", "chatgpt.com/g", "chatgpt.site"),
    ),
    Service(
        "Gemini",
        listOf("gemini.google.com", "gemini.google", "one.google.com", "aistudio.google.com", "ai.google.dev"),
        listOf("gemini.google.com/share"),
    ),
    Service("Grok", listOf("x.ai", "grok.com"), listOf("grok.com/share")),
    Service("Perplexity", listOf("perplexity.ai"), listOf("perplexity.ai/search")),
    Service("Cursor", listOf("cursor.com", "cursor.sh")),
    Service("Windsurf", listOf("windsurf.com", "codeium.com")),
    Service("Lovable", listOf("lovable.dev"), listOf("lovable.app")),
    Service("Replit", listOf("replit.com"), listOf("replit.com/@", "replit.app", "replit.dev")),
    Service("Adaption", listOf("adaptionlabs.ai")),
    Service("OpenRouter", listOf("openrouter.ai")),
    Service(
        "GitHub Copilot",
        listOf("github.com/features/copilot", "github.com/education", "education.github.com"),
    ),
)

/** Короткий адрес скрывает, куда ведёт. Список тоже общий с ботом, он лежит в safety.py. */
val SHORTENERS = setOf(
    "bit.ly", "t.co", "tinyurl.com", "goo.gl", "is.gd", "cutt.ly", "rb.gy", "ow.ly", "clck.ru", "t.ly", "shorturl.at",
)

/** Страница на сайте сервиса, которую сделал не он сам: claude.ai/share. */
fun isUserPage(host: String, path: String): Boolean =
    SERVICES.any { service -> service.userPages.any { covers(it, host, path) } }

/** Название сервиса, если адрес официальный. Поддельный claude-free.example названия не получит. */
fun serviceName(host: String, path: String): String? {
    if (isUserPage(host, path)) return null
    return SERVICES.firstOrNull { service -> service.sites.any { covers(it, host, path) } }?.name
}

private fun covers(site: String, host: String, path: String): Boolean {
    val domain = site.substringBefore('/')
    if (host != domain && !host.endsWith(".$domain")) return false
    val section = site.substringAfter('/', "")
    if (section.isEmpty()) return true
    val page = path.substringBefore('?')
    // "@" - начало имени пользователя, после него граница раздела не нужна.
    return page == "/$section" || page.startsWith(if (section.endsWith("@")) "/$section" else "/$section/")
}
