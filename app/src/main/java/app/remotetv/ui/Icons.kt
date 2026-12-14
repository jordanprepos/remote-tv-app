package app.remotetv.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The design's 24×24 icons, built from the same SVG path data.
 * Stroke icons use currentColor via Icon's tint.
 */
object Glyphs {
    private fun stroke(width: Float, vararg paths: String, round: Boolean = true) =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = if (round) StrokeCap.Round else StrokeCap.Butt,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun fill(vararg paths: String) =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            paths.forEach { d -> addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black)) }
        }.build()

    private const val CIRCLE = "a%1\$s,%1\$s 0 1,0 %2\$s,0a%1\$s,%1\$s 0 1,0 -%2\$s,0"
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},${cy}" + CIRCLE.format(r, 2 * r)
    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
        "M${x + r},${y}h${w - 2 * r}a$r,$r 0 0 1 $r,$r v${h - 2 * r}a$r,$r 0 0 1 -$r,$r h-${w - 2 * r}a$r,$r 0 0 1 -$r,-$r v-${h - 2 * r}a$r,$r 0 0 1 $r,-$r z"

    val ChevronLeft = stroke(2f, "M15 6l-6 6 6 6")
    val ChevronRight = stroke(2f, "M9 6l6 6-6 6")
    val ArrowUp = stroke(2.2f, "M6 15l6-6 6 6")
    val ArrowDown = stroke(2.2f, "M6 9l6 6 6-6")
    val ArrowLeft = stroke(2.2f, "M15 6l-6 6 6 6")
    val ArrowRight = stroke(2.2f, "M9 6l6 6-6 6")
    val Keyboard = stroke(1.9f, rect(2f, 5f, 20f, 14f, 2f), "M6 9h.01M10 9h.01M14 9h.01M18 9h.01M6 12h.01M10 12h.01M14 12h.01M18 12h.01M8 15.5h8")
    val Power = stroke(2.2f, "M12 3v9", "M6.4 6.4a8 8 0 1 0 11.2 0")
    val Hand = stroke(1.6f, "M9 11V5a1.5 1.5 0 0 1 3 0v5", "M12 10V9a1.5 1.5 0 0 1 3 0v2", "M15 11a1.5 1.5 0 0 1 3 0v3a6 6 0 0 1-6 6h-1a6 6 0 0 1-5-2.7L4 14.5a1.5 1.5 0 0 1 2.4-1.8L9 15")
    val Back = stroke(2f, "M9 14L4 9l5-5", "M4 9h11a5 5 0 0 1 0 10h-3")
    val Home = stroke(2f, "M3 11l9-8 9 8", "M5 10v10h14V10")
    val Menu = stroke(2f, "M4 7h16M4 12h16M4 17h16")
    val Plus = stroke(2.2f, "M12 5v14M5 12h14")
    val Minus = stroke(2.2f, "M5 12h14")
    val Muted = stroke(2f, "M11 5L6 9H3v6h3l5 4V5z", "M16 9l5 6M21 9l-5 6")
    val Speaker = stroke(2f, "M11 5L6 9H3v6h3l5 4V5z", "M15.5 8.5a5 5 0 0 1 0 7")
    val Input = stroke(2f, rect(3f, 4f, 18f, 13f, 2f), "M8 21h8M12 17v4")
    val Dots = fill(*listOf(6f, 12f, 18f).flatMap { y -> listOf(6f, 12f, 18f).map { x -> circle(x, y, 1.6f) } }.toTypedArray())
    val Rewind = stroke(2f, "M11 7l-7 5 7 5V7zM20 7l-7 5 7 5V7z", round = false)
    val Forward = stroke(2f, "M13 7l7 5-7 5V7zM4 7l7 5-7 5V7z", round = false)
    val Pause = stroke(2.4f, "M8 5v14M16 5v14")
    val Play = fill("M7 5l12 7-12 7V5z")
    val Search = stroke(2f, circle(11f, 11f, 7f), "M20 20l-4-4")
    val Shift = stroke(2f, "M12 4l8 8h-4.5v7h-7v-7H4z", round = false)
    val Delete = stroke(1.9f, "M21 5H9l-6 7 6 7h12z", "M12 9l6 6M18 9l-6 6")
    val Tv = stroke(1.8f, rect(2f, 4f, 20f, 13f, 2f), "M8 21h8M12 17v4")
    val TvSmall = stroke(1.8f, rect(2f, 4f, 20f, 13f, 2f), "M8 21h8")
    val Refresh = stroke(2.2f, "M21 12a9 9 0 1 1-2.6-6.4", "M21 4v5h-5")
    val Infrared = stroke(2f, "M12 20v-8", "M8.5 8.5a5 5 0 0 1 7 0", "M5.6 5.6a9 9 0 0 1 12.8 0", circle(12f, 12f, 0.6f))
    val Wifi = stroke(2f, "M5 12.5a10 10 0 0 1 14 0", "M8.5 16a5 5 0 0 1 7 0", "M2 9a15 15 0 0 1 20 0", "M12 19.5h.01")
    val Close = stroke(2f, "M6 6l12 12M18 6L6 18")
}

@Composable
fun Glyph(icon: ImageVector, tint: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(size))
}
