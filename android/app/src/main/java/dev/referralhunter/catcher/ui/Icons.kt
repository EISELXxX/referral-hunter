package dev.referralhunter.catcher.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Свой набор иконок: одна толщина линии на всё приложение. */
object Icons {
    val Search = line("M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0 -13M15.4 15.4L20 20")
    val Settings = line("M4 7h8.800M18.200 7h1.800M4 17h1.800M11.200 17h8.800M15.500 4.300a2.700 2.700 0 1 0 0 5.400a2.700 2.700 0 1 0 0 -5.400M8.500 14.300a2.700 2.700 0 1 0 0 5.400a2.700 2.700 0 1 0 0 -5.400")
    val Back = line("M19.500 12H5M11 6l-6 6l6 6")
    val Close = line("M6 6l12 12M18 6L6 18")
    val Open = line("M7 17L17 7M8.500 7H17v8.500")
    val Next = line("M9.500 6l6 6l-6 6")
    val Link = line("M10.500 13.500a4 4 0 0 0 5.700 0l2.600 -2.600a4 4 0 0 0 -5.700 -5.700l-1.200 1.200M13.500 10.500a4 4 0 0 0 -5.700 0l-2.600 2.600a4 4 0 0 0 5.700 5.700l1.200 -1.200")
    val Copy = line("M9 9h10.500v11h-10.500zM15 9v-5h-10.500v11h4.500")
    val Delete = line("M5 7h14M10 7v-2.500h4v2.500M7 7l.8 12.500h8.400l.8 -12.500")
    val Heart = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            addPathNodes("M12 20.500S3.500 15.500 3.500 9.300C3.500 6.300 5.800 4.500 8 4.500c1.700 0 3.200 1 4 2.400c.8 -1.400 2.300 -2.400 4 -2.400c2.200 0 4.500 1.800 4.500 4.800c0 6.200 -8.500 11.200 -8.500 11.200z"),
            fill = SolidColor(Color.Black),
        )
        .build()

    private fun line(path: String): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}
