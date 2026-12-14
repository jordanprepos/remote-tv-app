package app.remotetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.remotetv.UiState
import app.remotetv.control.LinkState
import app.remotetv.data.Link
import app.remotetv.data.TvDevice
import app.remotetv.discovery.FoundTv

private data class DeviceRow(
    val key: String,
    val name: String,
    val detail: String,
    val detailColor: Color,
    val icon: ImageVector,
    val selected: Boolean,
    val onClick: () -> Unit,
)

@Composable
fun DevicesScreen(
    state: UiState,
    onFound: (FoundTv) -> Unit,
    onSaved: (TvDevice) -> Unit,
    onScan: () -> Unit,
    onPairWithCode: () -> Unit,
    onInfrared: () -> Unit,
) {
    val rows = buildRows(state, onFound, onSaved)
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .safeDrawingPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 40.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Palette.Surface), contentAlignment = Alignment.Center) {
                Glyph(Glyphs.Tv, Palette.Accent, 28.dp)
            }
            Text("Choose a TV", style = Title.copy(fontSize = 32.sp, lineHeight = 38.sp),
                modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            Text(
                "Keep your phone and TV on the same Wi‑Fi network. TVs nearby show up here.",
                style = Body.copy(fontSize = 15.sp, lineHeight = 22.sp, color = Palette.TextMuted),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("ON THIS NETWORK", style = Body.copy(fontSize = 13.sp, fontWeight = FontWeight.W600, letterSpacing = 1.04.sp, color = Palette.TextMuted),
                    modifier = Modifier.semantics { heading() })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusDot(Palette.Accent)
                    Text(scanText(state), style = Body.copy(fontSize = 13.sp, color = Palette.TextMuted))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (rows.isEmpty()) {
                    Text(
                        if (state.scanning) "Looking for TVs…"
                        else "No TVs found. Check the TV is on and on the same Wi‑Fi, or add it with its IP address below.",
                        style = Body.copy(color = Palette.TextMuted),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                rows.forEach { DeviceCard(it) }
            }
        }

      }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Pressable(onScan, Modifier.fillMaxWidth().height(56.dp), RoundedCornerShape(18.dp), Palette.Accent, enabled = !state.scanning) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glyph(Glyphs.Refresh, Palette.OnAccent, 20.dp)
                    Text(if (state.scanning) "Scanning…" else "Scan again",
                        style = Body.copy(fontSize = 16.sp, fontWeight = FontWeight.W600, color = Palette.OnAccent))
                }
            }
            OutlineButton("Pair with a code from the TV", onPairWithCode)
            OutlineButton(if (state.irAvailable) "Use infrared instead" else "Infrared (no IR blaster on this phone)", onInfrared, Glyphs.Infrared)
        }
    }
}

@Composable
private fun OutlineButton(text: String, onClick: () -> Unit, icon: ImageVector? = null) {
    Pressable(
        onClick,
        Modifier.fillMaxWidth().height(52.dp).border(1.dp, Palette.Outline, RoundedCornerShape(18.dp)),
        RoundedCornerShape(18.dp), Color.Transparent,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            icon?.let { Glyph(it, Palette.Text, 18.dp) }
            Text(text, style = Label.copy(fontSize = 15.sp))
        }
    }
}

@Composable
private fun DeviceCard(row: DeviceRow) {
    Pressable(
        row.onClick,
        Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .then(if (row.selected) Modifier.border(1.5.dp, Palette.Accent, RoundedCornerShape(20.dp)) else Modifier),
        RoundedCornerShape(20.dp), Palette.Surface, contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Raised), contentAlignment = Alignment.Center) {
                Glyph(row.icon, Palette.Text)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(row.name, style = Body.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.W600),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(row.detail, style = Body.copy(fontSize = 13.sp, lineHeight = 16.sp, color = row.detailColor),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Glyph(Glyphs.ChevronRight, Palette.Text, 20.dp)
        }
    }
}

private fun scanText(state: UiState): String {
    val n = state.found.size
    return when {
        state.scanning -> if (n == 0) "Scanning…" else "$n found…"
        !state.scannedOnce -> ""
        else -> "$n found · just now"
    }
}

/** Saved TVs first (current one highlighted), then newly discovered ones. */
private fun buildRows(state: UiState, onFound: (FoundTv) -> Unit, onSaved: (TvDevice) -> Unit): List<DeviceRow> {
    val foundIds = state.found.associateBy { TvDevice.wifiId(it.brand, it.host) }
    val saved = state.saved.map { d ->
        val isCurrent = state.current?.id == d.id
        val (detail, color) = when {
            isCurrent && state.link == LinkState.Connected -> "Connected" to Palette.Connected
            isCurrent && state.link is LinkState.Failed -> (state.link as LinkState.Failed).message to Palette.TextMuted
            d.link == Link.INFRARED -> "Infrared · ${d.brand.title}" to Palette.TextMuted
            foundIds.containsKey(d.id) -> "Available · ${d.brand.title}" to Palette.TextMuted
            else -> "${d.brand.title} · ${d.host}" to Palette.TextMuted
        }
        DeviceRow(d.id, d.name, detail, color, if (d.link == Link.INFRARED) Glyphs.Infrared else Glyphs.TvSmall, isCurrent) { onSaved(d) }
    }
    val savedIds = state.saved.map { it.id }.toSet()
    val fresh = state.found.filter { TvDevice.wifiId(it.brand, it.host) !in savedIds }.map { tv ->
        DeviceRow(TvDevice.wifiId(tv.brand, tv.host), tv.name, "Available · ${tv.brand.title}", Palette.TextMuted, Glyphs.TvSmall, false) { onFound(tv) }
    }
    return saved + fresh
}
