package app.remotetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import app.remotetv.UiState
import app.remotetv.control.LinkState
import app.remotetv.data.Link
import app.remotetv.data.RemoteKey
import kotlin.math.abs

@Composable
fun RemoteScreen(
    state: UiState,
    onKey: (RemoteKey) -> Unit,
    onChar: (String) -> Unit,
    onDeleteChar: () -> Unit,
    onSubmitText: (String) -> Unit,
    onDevices: () -> Unit,
    onReconnect: () -> Unit,
) {
    var touchpad by rememberSaveable { mutableStateOf(false) }
    var keyboard by rememberSaveable { mutableStateOf(false) }
    var numbers by rememberSaveable { mutableStateOf(false) }
    val device = state.current
    val canType = device?.link == Link.WIFI

    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Header(state, keyboardOpen = keyboard, onDevices = onDevices, onReconnect = onReconnect,
                onKeyboard = { keyboard = true }, canType = canType, onPower = { onKey(RemoteKey.POWER) })

            ModeTabs(touchpad) { touchpad = it }

            if (touchpad) Touchpad(onKey) else DPad(onKey)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LabeledKey("Back", Glyphs.Back) { onKey(RemoteKey.BACK) }
                LabeledKey("Home", Glyphs.Home) { onKey(RemoteKey.HOME) }
                LabeledKey("Menu", Glyphs.Menu) { onKey(RemoteKey.MENU) }
            }

            Row(Modifier.height(176.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Rocker("VOL", Glyphs.Plus, "Volume up", Glyphs.Minus, "Volume down",
                    { onKey(RemoteKey.VOL_UP) }, { onKey(RemoteKey.VOL_DOWN) })
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val muted = state.muted
                    Pressable({ onKey(RemoteKey.MUTE) }, Modifier.weight(1f).fillMaxWidth(),
                        color = if (muted) Palette.Accent else Palette.Surface) {
                        IconLabel(if (muted) Glyphs.Muted else Glyphs.Speaker, if (muted) "Muted" else "Mute",
                            if (muted) Palette.OnAccent else Palette.Text)
                    }
                    Pressable({ onKey(RemoteKey.INPUT) }, Modifier.weight(1f).fillMaxWidth()) {
                        IconLabel(Glyphs.Input, "Input", Palette.Text)
                    }
                    // QWERTY keyboard for searching titles on the TV, beside the number pad.
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pressable({ keyboard = true }, Modifier.weight(1f).fillMaxHeight(), enabled = canType,
                            description = if (canType) "Keyboard" else "Keyboard (needs Wi‑Fi)") {
                            IconLabel(Glyphs.Keyboard, "ABC", if (canType) Palette.Text else Palette.Offline, iconSize = 18.dp, gap = 6.dp)
                        }
                        Pressable({ numbers = true }, Modifier.weight(1f).fillMaxHeight(), description = "Number pad") {
                            IconLabel(Glyphs.Dots, "123", Palette.Text, iconSize = 18.dp, gap = 6.dp)
                        }
                    }
                }
                Rocker("CH", Glyphs.ArrowUp, "Channel up", Glyphs.ArrowDown, "Channel down",
                    { onKey(RemoteKey.CH_UP) }, { onKey(RemoteKey.CH_DOWN) })
            }

            Transport(state.playing, onKey)
        }

        BottomPanel(visible = keyboard, onDismiss = { keyboard = false }) {
            KeyboardPanel(
                live = state.liveTyping,
                onDone = { keyboard = false },
                onChar = onChar,
                onDelete = onDeleteChar,
                onSubmit = { onSubmitText(it); keyboard = false },
            )
        }
        BottomPanel(visible = numbers, onDismiss = { numbers = false }) {
            NumberPanel(onDigit = { onKey(RemoteKey.digit(it)) }, onDone = { numbers = false })
        }
    }
}

@Composable
private fun Header(
    state: UiState,
    keyboardOpen: Boolean,
    canType: Boolean,
    onDevices: () -> Unit,
    onReconnect: () -> Unit,
    onKeyboard: () -> Unit,
    onPower: () -> Unit,
) {
    val (statusText, dot) = statusLine(state)
    Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Choose a TV", onClick = onDevices),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Glyph(Glyphs.ChevronLeft, Palette.Text, 20.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    state.current?.name ?: "No TV selected",
                    style = Title.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusDot(dot)
                    Text(statusText, style = Body.copy(fontSize = 13.sp, lineHeight = 16.sp, color = Palette.TextMuted),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (state.link is LinkState.Failed) {
            Pressable(onReconnect, Modifier.height(36.dp), RoundedCornerShape(12.dp), Palette.Raised) {
                Text("Retry", style = Label.copy(fontSize = 13.sp), modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
        Pressable(
            onKeyboard, Modifier.size(48.dp), CircleShape,
            color = if (keyboardOpen) Palette.Accent else Palette.Surface,
            description = if (canType) "Show keyboard" else "Keyboard (needs Wi‑Fi)",
            enabled = canType,
        ) {
            Glyph(Glyphs.Keyboard, if (keyboardOpen) Palette.OnAccent else if (canType) Palette.Text else Palette.Offline)
        }
        Pressable(
            onPower, Modifier.size(48.dp), CircleShape,
            color = if (state.powerOn) Palette.PowerOnBg else Palette.PowerOffBg,
            description = "Power",
        ) {
            Glyph(Glyphs.Power, if (state.powerOn) Palette.PowerOnFg else Palette.PowerOffFg)
        }
    }
}

private fun statusLine(state: UiState): Pair<String, Color> {
    val viaIr = state.current?.link == Link.INFRARED
    return when (val link = state.link) {
        LinkState.Idle -> "Not connected" to Palette.Offline
        LinkState.Connecting -> "Connecting…" to Palette.Accent
        is LinkState.WaitingForTv -> link.message to Palette.Accent
        is LinkState.Failed -> link.message to Palette.PowerOffBg
        LinkState.Connected -> (state.lastAction ?: if (viaIr) "Infrared · point at the TV" else "Connected · Wi‑Fi") to
            if (state.powerOn) Palette.Connected else Palette.Offline
    }
}

@Composable
private fun ModeTabs(touchpad: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.Surface)
            .padding(4.dp)
            .semantics { contentDescription = "Control mode" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Tab("D-pad", !touchpad) { onChange(false) }
        Tab("Touchpad", touchpad) { onChange(true) }
    }
}

@Composable
private fun RowScope.Tab(text: String, selected: Boolean, onClick: () -> Unit) {
    Pressable(onClick, Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(10.dp),
        if (selected) Palette.Key else Color.Transparent) {
        Text(text, style = Body.copy(
            color = if (selected) Palette.Text else Palette.TextMuted,
            fontWeight = if (selected) FontWeight.W600 else FontWeight.W500,
        ))
    }
}

@Composable
private fun DPad(onKey: (RemoteKey) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(248.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(248.dp)
                .clip(CircleShape)
                .background(Palette.Surface)
                .border(1.dp, Palette.Raised, CircleShape)
        ) {
            val arrow = Modifier.size(64.dp)
            Pressable({ onKey(RemoteKey.UP) }, arrow.align(Alignment.TopCenter).offset(y = 8.dp), CircleShape, Color.Transparent, "Up") {
                Glyph(Glyphs.ArrowUp, Palette.Text, 26.dp)
            }
            Pressable({ onKey(RemoteKey.DOWN) }, arrow.align(Alignment.BottomCenter).offset(y = (-8).dp), CircleShape, Color.Transparent, "Down") {
                Glyph(Glyphs.ArrowDown, Palette.Text, 26.dp)
            }
            Pressable({ onKey(RemoteKey.LEFT) }, arrow.align(Alignment.CenterStart).offset(x = 8.dp), CircleShape, Color.Transparent, "Left") {
                Glyph(Glyphs.ArrowLeft, Palette.Text, 26.dp)
            }
            Pressable({ onKey(RemoteKey.RIGHT) }, arrow.align(Alignment.CenterEnd).offset(x = (-8).dp), CircleShape, Color.Transparent, "Right") {
                Glyph(Glyphs.ArrowRight, Palette.Text, 26.dp)
            }
            Pressable({ onKey(RemoteKey.OK) }, Modifier.size(104.dp).align(Alignment.Center), CircleShape, Palette.Accent) {
                Text("OK", style = Title.copy(fontSize = 20.sp, letterSpacing = 0.8.sp, color = Palette.OnAccent))
            }
        }
    }
}

/** Swipe to move (one step per ~56dp of travel), tap to select. */
@Composable
private fun Touchpad(onKey: (RemoteKey) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val step = with(LocalDensity.current) { 56.dp.toPx() }
    var acc by remember { mutableStateOf(Offset.Zero) }
    Column(
        Modifier
            .fillMaxWidth()
            .height(248.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Surface)
            .drawBehind {
                drawRoundRect(
                    color = Palette.Outline,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
                )
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onKey(RemoteKey.OK)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { acc = Offset.Zero }) { change, drag ->
                    change.consume()
                    acc += drag
                    val key = when {
                        abs(acc.x) >= step && abs(acc.x) > abs(acc.y) -> if (acc.x > 0) RemoteKey.RIGHT else RemoteKey.LEFT
                        abs(acc.y) >= step -> if (acc.y > 0) RemoteKey.DOWN else RemoteKey.UP
                        else -> null
                    }
                    if (key != null) {
                        acc = Offset.Zero
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onKey(key)
                    }
                }
            }
            .semantics { role = Role.Button; contentDescription = "Touchpad: swipe to move, tap to select" },
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glyph(Glyphs.Hand, Palette.TextMuted, 36.dp)
        Text("Swipe to move · Tap to select", style = Body.copy(color = Palette.TextMuted))
    }
}

@Composable
private fun RowScope.LabeledKey(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Pressable(onClick, Modifier.weight(1f).height(56.dp)) {
        IconLabel(icon, text, Palette.Text, iconSize = 20.dp)
    }
}

@Composable
private fun IconLabel(
    icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp, gap: androidx.compose.ui.unit.Dp = 8.dp,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        Glyph(icon, color, iconSize)
        Text(text, style = Label.copy(color = color))
    }
}

@Composable
private fun Rocker(
    label: String,
    upIcon: androidx.compose.ui.graphics.vector.ImageVector, upDesc: String,
    downIcon: androidx.compose.ui.graphics.vector.ImageVector, downDesc: String,
    onUp: () -> Unit, onDown: () -> Unit,
) {
    Column(
        Modifier
            .width(76.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(38.dp))
            .background(Palette.Surface)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Pressable(onUp, Modifier.width(64.dp).height(56.dp), RoundedCornerShape(32.dp), Color.Transparent, upDesc) {
            Glyph(upIcon, Palette.Text)
        }
        Text(label, style = Body.copy(fontSize = 12.sp, fontWeight = FontWeight.W600, letterSpacing = 0.96.sp, color = Palette.TextMuted))
        Pressable(onDown, Modifier.width(64.dp).height(56.dp), RoundedCornerShape(32.dp), Color.Transparent, downDesc) {
            Glyph(downIcon, Palette.Text)
        }
    }
}

@Composable
private fun Transport(playing: Boolean, onKey: (RemoteKey) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Surface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Pressable({ onKey(RemoteKey.REWIND) }, Modifier.weight(1f).fillMaxHeight(), color = Color.Transparent, description = "Rewind") {
            Glyph(Glyphs.Rewind, Palette.Text)
        }
        Pressable(
            { onKey(if (playing) RemoteKey.PAUSE else RemoteKey.PLAY) },
            Modifier.weight(1f).fillMaxHeight(), color = Palette.Raised,
            description = if (playing) "Pause" else "Play",
        ) {
            Glyph(if (playing) Glyphs.Pause else Glyphs.Play, Palette.Text)
        }
        Pressable({ onKey(RemoteKey.FAST_FORWARD) }, Modifier.weight(1f).fillMaxHeight(), color = Color.Transparent, description = "Fast forward") {
            Glyph(Glyphs.Forward, Palette.Text)
        }
    }
}
