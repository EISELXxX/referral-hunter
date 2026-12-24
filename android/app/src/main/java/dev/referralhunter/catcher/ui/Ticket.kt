package dev.referralhunter.catcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Link

private val StubWidth = 104.dp

/** Прямоугольник с двумя вырезами на линии отрыва. */
private class TicketShape(private val stub: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val corner = with(density) { 8.dp.toPx() }
        val notch = with(density) { 7.dp.toPx() }
        val x = size.width - with(density) { stub.toPx() }
        val body = Path().apply {
            addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner)))
        }
        val holes = Path().apply {
            addOval(Rect(Offset(x, 0f), notch))
            addOval(Rect(Offset(x, size.height), notch))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, body, holes))
    }
}

/**
 * Найденная ссылка. Домен крупнее пути: по нему видно, куда она ведёт.
 * Жёлтый талон можно открыть сразу. Обрезанный - серый и ведёт к самому посту.
 */
@Composable
fun Ticket(link: Link, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val paper = if (link.complete) TicketYellow else colors.surfaceVariant
    val ink = if (link.complete) TicketInk else colors.onSurface
    // При крупном шрифте корешок растёт вместе с надписью.
    val stub = StubWidth * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(TicketShape(stub))
            .background(paper)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .drawBehind {
                val x = size.width - stub.toPx()
                drawLine(
                    color = ink.copy(alpha = 0.45f),
                    start = Offset(x, 11.dp.toPx()),
                    end = Offset(x, size.height - 11.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
            Text(
                link.host,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = ink,
            )
            val detail = if (link.complete) link.path else "Ссылка пришла не целиком"
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = ink.copy(alpha = 0.8f),
                    maxLines = if (link.complete) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.width(stub).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Text(
                if (link.complete) "Открыть" else "К посту",
                style = MaterialTheme.typography.labelLarge,
                color = ink,
                maxLines = 1,
            )
        }
    }
}
