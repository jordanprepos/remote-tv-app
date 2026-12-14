package app.remotetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The design's "Type on TV" QWERTY keyboard.
 * [live]: every key goes to the TV as it's pressed (search results update while typing) and
 * the action key presses Search/Enter. Otherwise the whole text is sent when you tap Send.
 */
@Composable
fun ColumnScope.KeyboardPanel(
    live: Boolean,
    onDone: () -> Unit,
    onChar: (String) -> Unit,
    onDelete: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var shift by rememberSaveable { mutableStateOf(false) }
    var nums by rememberSaveable { mutableStateOf(false) }

    PanelHeader("Type on TV", "Done", onDone)

    Row(
        Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.Bg)
            .border(1.5.dp, Palette.Accent, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph(Glyphs.Search, Palette.TextMuted, 18.dp)
        if (text.isEmpty()) {
            Text(if (live) "Type to search on TV…" else "Search or type…", style = Body.copy(fontSize = 16.sp, color = Palette.Placeholder))
        } else {
            Text(text, style = Body.copy(fontSize = 16.sp), maxLines = 1, softWrap = false)
        }
        Box(Modifier.width(2.dp).height(22.dp).background(Palette.Accent))
    }

    fun type(c: String) {
        text += c
        shift = false
        if (live) onChar(c)
    }

    fun delete() {
        if (text.isEmpty()) return
        text = text.dropLast(1)
        if (live) onDelete()
    }

    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val row1 = if (nums) "1234567890" else "qwertyuiop"
        val row2 = if (nums) "-/:;()\$&@" else "asdfghjkl"
        val row3 = if (nums) ".,?!'\"#" else "zxcvbnm"
        KeyRow(row1, shift && !nums, ::type)
        KeyRow(row2, shift && !nums, ::type)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Pressable({ shift = !shift }, Modifier.size(44.dp), RoundedCornerShape(8.dp),
                if (shift) Palette.Text else Palette.KeyDark, "Shift") {
                Glyph(Glyphs.Shift, if (shift) Palette.Bg else Palette.Text, 20.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row3.forEach { c -> CharKey(c, shift && !nums, ::type) }
            }
            Pressable(::delete, Modifier.size(44.dp), RoundedCornerShape(8.dp), Palette.KeyDark, "Delete") {
                Glyph(Glyphs.Delete, Palette.Text)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pressable({ nums = !nums; shift = false }, Modifier.width(64.dp).height(44.dp), RoundedCornerShape(8.dp), Palette.KeyDark) {
                Text(if (nums) "ABC" else "123", style = Label.copy(fontSize = 15.sp))
            }
            Pressable({ type(" ") }, Modifier.weight(1f).height(44.dp), RoundedCornerShape(8.dp), Palette.Key) {
                Text("space", style = Body.copy(fontSize = 15.sp, color = Palette.TextMuted))
            }
            Pressable({ if (text.isNotBlank()) { onSubmit(text); text = "" } }, Modifier.width(84.dp).height(44.dp),
                RoundedCornerShape(8.dp), Palette.Accent) {
                Text(if (live) "Search" else "Send", style = Body.copy(fontSize = 15.sp, fontWeight = FontWeight.W600, color = Palette.OnAccent))
            }
        }
    }
}

@Composable
private fun KeyRow(chars: String, upper: Boolean, onType: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        chars.forEach { CharKey(it, upper, onType) }
    }
}

@Composable
private fun CharKey(c: Char, upper: Boolean, onType: (String) -> Unit) {
    val label = if (upper) c.uppercase() else c.toString()
    Pressable({ onType(label) }, Modifier.width(31.dp).height(44.dp), RoundedCornerShape(8.dp), Palette.Key, description = label) {
        Text(label, style = Body.copy(fontSize = 18.sp))
    }
}

/** Number pad for channel digits (opened from the "123" button). */
@Composable
fun ColumnScope.NumberPanel(onDigit: (Int) -> Unit, onDone: () -> Unit) {
    PanelHeader("Numbers", "Done", onDone)
    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { Digit(it, onDigit) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f))
            Digit(0, onDigit)
            Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun RowScope.Digit(n: Int, onDigit: (Int) -> Unit) {
    Pressable({ onDigit(n) }, Modifier.weight(1f).height(56.dp), RoundedCornerShape(16.dp), Palette.Key) {
        Text(n.toString(), style = Title.copy(fontSize = 22.sp))
    }
}
