package dev.referralhunter.catcher

import java.security.MessageDigest
import org.json.JSONObject

/** Приложения, уведомления которых мы сохраняем. Остальные игнорируются. */
val WATCHED_APPS = mapOf(
    "com.instagram.barcelona" to "Threads",
    "com.twitter.android" to "X",
)

/** Одно пойманное уведомление или запись блога. Не зависит от Android, поэтому легко тестируется. */
data class Capture(
    val packageName: String,
    val key: String,
    val tag: String?,
    val postedAt: Long,
    val isGroupSummary: Boolean,
    /** Все текстовые поля уведомления: имя поля -> значение. */
    val fields: Map<String, String>,
) {
    val appName: String get() = if (isFromBlog) "Блог" else WATCHED_APPS[packageName] ?: packageName

    val title: String get() = fields["android.title"].orEmpty()

    /** Самый длинный вариант текста: развёрнутый обычно полнее короткого. */
    val body: String
        get() = BODY_FIELDS.mapNotNull { fields[it] }.maxByOrNull { it.length }.orEmpty()

    val looksTruncated: Boolean
        get() = !isFromBlog && body.trimEnd().let { it.endsWith("…") || it.endsWith("...") || isCutByX(it) }

    /** Служебная сводка группы без текста: показывать в ней нечего. */
    val isBlank: Boolean get() = title.isBlank() && body.isBlank()

    /** X обрывает длинный пост по слову перед 280-м символом и не ставит многоточие. */
    private fun isCutByX(text: String): Boolean =
        appName == "X" && text.length in X_CUT_RANGE && text.last().let { it.isLetterOrDigit() || it == ',' }

    /**
     * Отпечаток для защиты от повторов. Время входит в него намеренно:
     * два разных поста могут дать одинаковый текст, и терять второй нельзя.
     */
    val fingerprint: String
        get() {
            val source = JSONObject()
                .put("package", packageName)
                .put("key", key)
                .put("postedAt", postedAt)
                .toString() + fields.toSortedMap().map { (k, v) -> "${k.length}:$k${v.length}:$v" }
            val hash = MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
            return hash.joinToString("") { "%02x".format(it) }
        }

    fun toJson(): JSONObject = JSONObject()
        .put("app", appName)
        .put("package", packageName)
        .put("key", key)
        .put("tag", tag ?: JSONObject.NULL)
        .put("postedAt", postedAt)
        .put("isGroupSummary", isGroupSummary)
        .put("title", title)
        .put("body", body)
        .put("looksTruncated", looksTruncated)
        .put("fields", fieldsToJson(fields))

    companion object {
        private val X_CUT_RANGE = 262..280
        const val MESSAGES_FIELD = "android.messages"
        private val BODY_FIELDS =
            listOf("android.bigText", "android.text", "android.textLines", MESSAGES_FIELD)

        fun fieldsToJson(fields: Map<String, String>): JSONObject =
            JSONObject().apply { fields.forEach { (name, value) -> put(name, value) } }

        fun fieldsFromJson(json: String): Map<String, String> {
            val source = JSONObject(json)
            return source.keys().asSequence().associateWith { source.getString(it) }
        }
    }
}
