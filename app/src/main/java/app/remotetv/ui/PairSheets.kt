package app.remotetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.remotetv.Sheet
import app.remotetv.data.Brand

/** Add a TV that discovery didn't find: by IP over Wi‑Fi, or through the IR blaster. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.AddTvPanel(
    sheet: Sheet.AddTv,
    irAvailable: Boolean,
    onChange: (Sheet.AddTv) -> Unit,
    onAddWifi: (Brand, String) -> Unit,
    onAddInfrared: (Brand) -> Unit,
    onClose: () -> Unit,
) {
    var ip by rememberSaveable { mutableStateOf("") }
    PanelHeader("Add a TV", "Close", onClose)

    // Wi‑Fi / Infrared segmented control, same look as the remote's mode tabs.
    Row(
        Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(48.dp)
            .clip(RoundedCornerShape(14.dp)).background(Palette.Surface).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(false to "Wi‑Fi", true to "Infrared").forEach { (ir, label) ->
            val selected = sheet.infrared == ir
            Pressable(
                { onChange(Sheet.AddTv(infrared = ir, brand = Brand.entries.first { if (ir) it.infrared else it.wifi })) },
                Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(10.dp), if (selected) Palette.Key else Color.Transparent,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glyph(if (ir) Glyphs.Infrared else Glyphs.Wifi, if (selected) Palette.Text else Palette.TextMuted, 18.dp)
                    Text(label, style = Body.copy(color = if (selected) Palette.Text else Palette.TextMuted,
                        fontWeight = if (selected) FontWeight.W600 else FontWeight.W500))
                }
            }
        }
    }

    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Brand", style = Body.copy(fontSize = 13.sp, fontWeight = FontWeight.W600, color = Palette.TextMuted))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Brand.entries.filter { if (sheet.infrared) it.infrared else it.wifi }.forEach { b ->
                val selected = b == sheet.brand
                Pressable({ onChange(sheet.copy(brand = b, error = null)) },
                    Modifier.height(40.dp).then(if (selected) Modifier else Modifier.border(1.dp, Palette.Outline, RoundedCornerShape(12.dp))),
                    RoundedCornerShape(12.dp), if (selected) Palette.Accent else Color.Transparent) {
                    Text(b.title, style = Label.copy(color = if (selected) Palette.OnAccent else Palette.Text),
                        modifier = Modifier.padding(horizontal = 14.dp))
                }
            }
        }

        if (!sheet.infrared) {
            Text(
                when (sheet.brand) {
                    Brand.ANDROID_TV -> "The TV will show a 6‑character code to type in next."
                    Brand.SAMSUNG -> "Your TV will ask you to Allow this phone the first time."
                    Brand.LG -> "Your TV will ask you to accept this phone the first time."
                    else -> "Find the IP under the TV's Settings › Network."
                },
                style = Body.copy(color = Palette.TextMuted),
            )
            Field(ip, { ip = it.filter { c -> c.isDigit() || c == '.' } }, "IP address, e.g. 192.168.1.20",
                KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Go),
                onGo = { onAddWifi(sheet.brand, ip) })
            sheet.error?.let { Text(it, style = Body.copy(color = Palette.PowerOnFg)) }
            PrimaryButton("Connect", enabled = ip.isNotBlank()) { onAddWifi(sheet.brand, ip) }
        } else {
            Text(
                if (irAvailable) "Point the top of your phone at the TV. Infrared works without Wi‑Fi, but can't type text."
                else "This phone has no infrared blaster, so it can't send IR. Many Xiaomi, Redmi, POCO, Honor and Huawei phones have one.",
                style = Body.copy(color = Palette.TextMuted),
            )
            PrimaryButton("Use infrared", enabled = irAvailable) { onAddInfrared(sheet.brand) }
        }
    }
}

/** Android TV / Google TV code pairing. */
@Composable
fun ColumnScope.PinPanel(sheet: Sheet.EnterPin, onSubmit: (String) -> Unit, onRetry: () -> Unit, onClose: () -> Unit) {
    var code by remember(sheet.device.id) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    PanelHeader("Pair with code", "Cancel", onClose)
    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            when {
                sheet.ready -> "Type the code shown on ${sheet.device.name}."
                sheet.error != null -> sheet.error
                else -> "Asking ${sheet.device.name} for a code…"
            },
            style = Body.copy(fontSize = 15.sp, lineHeight = 22.sp, color = if (!sheet.ready && sheet.error != null) Palette.PowerOnFg else Palette.TextMuted),
        )
        if (sheet.ready) {
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            BasicTextField(
                value = code,
                onValueChange = { v -> code = v.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit(code) }),
                cursorBrush = SolidColor(Color.Transparent),
                modifier = Modifier.focusRequester(focus).semantics { contentDescription = "Pairing code" },
                decorationBox = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(6) { i ->
                            val ch = code.getOrNull(i)?.toString() ?: ""
                            val active = i == code.length
                            Box(
                                Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Bg)
                                    .border(if (active) 1.5.dp else 1.dp, if (active) Palette.Accent else Palette.Outline, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(ch, style = Title.copy(fontSize = 24.sp), textAlign = TextAlign.Center)
                            }
                        }
                    }
                },
            )
            if (sheet.error != null) Text(sheet.error, style = Body.copy(color = Palette.PowerOnFg))
            PrimaryButton(if (sheet.busy) "Pairing…" else "Pair", enabled = code.length == 6 && !sheet.busy) { onSubmit(code) }
        } else if (sheet.busy) {
            Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Palette.Accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
        } else {
            PrimaryButton("Try again") { onRetry() }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, placeholder: String, options: KeyboardOptions, onGo: () -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Body.copy(fontSize = 16.sp),
        cursorBrush = SolidColor(Palette.Accent),
        keyboardOptions = options,
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        modifier = Modifier.semantics { contentDescription = "IP address" },
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Bg)
                    .border(1.5.dp, Palette.Accent, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(placeholder, style = Body.copy(fontSize = 16.sp, color = Palette.Placeholder))
                inner()
            }
        },
    )
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Pressable(onClick, Modifier.fillMaxWidth().height(56.dp), RoundedCornerShape(18.dp),
        if (enabled) Palette.Accent else Palette.Raised, enabled = enabled) {
        Text(text, style = Body.copy(fontSize = 16.sp, fontWeight = FontWeight.W600, color = if (enabled) Palette.OnAccent else Palette.TextMuted))
    }
}
