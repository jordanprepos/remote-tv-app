package app.remotetv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.remotetv.R

/** Colors from the "TV Remote" design canvas. */
object Palette {
    val Bg = Color(0xFF111214)
    val Surface = Color(0xFF1C1D21)
    val Raised = Color(0xFF2A2B31)
    val Key = Color(0xFF2E2F36)
    val KeyDark = Color(0xFF24252B)
    val Sheet = Color(0xFF18191D)
    val Outline = Color(0xFF3A3B42)
    val Text = Color(0xFFF2F2F4)
    val TextMuted = Color(0xFFA3A4AC)
    val Placeholder = Color(0xFF8C8D95)
    val Accent = Color(0xFFFFB547)
    val OnAccent = Color(0xFF1A1206)
    val Connected = Color(0xFF5BD69A)
    val Offline = Color(0xFF6B6C74)
    val PowerOnBg = Color(0xFF3A1D1B)
    val PowerOnFg = Color(0xFFFF8A7A)
    val PowerOffBg = Color(0xFFFF6B5B)
    val PowerOffFg = Color(0xFF1A0B09)
    val Scrim = Color(0x9E050507)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Inter = FontFamily(variable(R.font.inter, 400), variable(R.font.inter, 500), variable(R.font.inter, 600))
val SpaceGrotesk = FontFamily(variable(R.font.space_grotesk, 500), variable(R.font.space_grotesk, 600))

@Composable
fun RemoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            onPrimary = Palette.OnAccent,
            background = Palette.Bg,
            surface = Palette.Surface,
            onSurface = Palette.Text,
            onBackground = Palette.Text,
        ),
        content = content,
    )
}
