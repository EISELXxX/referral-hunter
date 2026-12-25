package dev.referralhunter.catcher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

const val NO_BROWSER = "Не найдено приложение, чтобы открыть ссылку"
const val COPIED = "Скопировано"

/** false, если открыть нечем. */
fun Context.openInBrowser(url: String): Boolean =
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isSuccess

/** Возвращает true, если Android сам покажет, что текст скопирован: так делают версии с 13. */
fun Context.copyText(text: String): Boolean {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}
