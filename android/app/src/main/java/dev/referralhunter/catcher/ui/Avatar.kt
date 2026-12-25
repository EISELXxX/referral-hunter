package dev.referralhunter.catcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Author
import dev.referralhunter.catcher.Capture
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.R
import dev.referralhunter.catcher.isFromBlog

/** Аватарки из уведомлений и иконки приложений, установленных в телефоне. */
class Pictures(
    val authors: Map<Author, ImageBitmap> = emptyMap(),
    val apps: Map<String, ImageBitmap> = emptyMap(),
)

/** Аватарка со значком приложения. Пока её нет, стоит сама иконка приложения, как в шторке. */
@Composable
fun Avatar(entry: Entry, pictures: Pictures, size: Dp, behind: Color, modifier: Modifier = Modifier) {
    val photo = pictures.authors[entry.author]
    val appName = entry.capture.appName
    Box(modifier.size(size).clearAndSetSemantics { contentDescription = appName }) {
        if (photo == null) {
            AppIcon(entry.capture, pictures, size)
        } else {
            Image(photo, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 5.dp, y = 4.dp)
                    .background(behind, RoundedCornerShape(percent = 36))
                    .padding(2.dp),
            ) { AppIcon(entry.capture, pictures, size * 0.42f) }
        }
    }
}

@Composable
private fun AppIcon(capture: Capture, pictures: Pictures, size: Dp) {
    val icon = pictures.apps[capture.packageName]
    if (icon != null) {
        Image(icon, null, Modifier.size(size))
        return
    }
    // Приложение удалили или это блог: остаётся первая буква.
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(size).background(colors.primary, RoundedCornerShape(percent = 32)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            (if (capture.isFromBlog) capture.title else capture.appName).take(1),
            style = MaterialTheme.typography.titleMedium,
            fontSize = with(LocalDensity.current) { (size * 0.52f).toSp() },
            color = colors.onPrimary,
        )
    }
}

/** Иконка приложения: звено цепи и точка нового уведомления. */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    val sky = Brush.verticalGradient(listOf(colorResource(R.color.icon_top), colorResource(R.color.icon_bottom)))
    Box(modifier.size(size).clip(RoundedCornerShape(percent = 30)), contentAlignment = Alignment.Center) {
        // Вокруг рисунка есть поля, которые лаунчер обрезает. Здесь обрезаем их так же.
        Image(painterResource(R.drawable.ic_foreground), null, Modifier.requiredSize(size * 1.5f).background(sky))
    }
}
