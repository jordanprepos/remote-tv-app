package app.remotetv.control

import app.remotetv.data.RemoteKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/**
 * Roku External Control Protocol: plain HTTP on port 8060, no pairing.
 * https://developer.roku.com/docs/developer-program/dev-tools/external-control-api.md
 */
class RokuController(private val host: String, private val port: Int = 8060) : TvController {
    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state
    private val base get() = "http://$host:$port"

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        _state.value = try {
            withContext(Dispatchers.IO) {
                Net.http.newCall(Request.Builder().url("$base/query/device-info").build()).execute().use {
                    if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                }
            }
            LinkState.Connected
        } catch (e: IOException) {
            LinkState.Failed("Can't reach the Roku at $host")
        }
    }

    override suspend fun send(key: RemoteKey) = keypress(keyName(key))

    override suspend fun sendText(text: String) {
        for (ch in text) keypress("Lit_" + URLEncoder.encode(ch.toString(), "UTF-8"))
    }

    override val liveTyping get() = true
    override suspend fun deleteChar() = keypress("Backspace")
    override suspend fun submitText() = keypress("Enter")

    private suspend fun keypress(name: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$base/keypress/$name").post(ByteArray(0).toRequestBody()).build()
        Net.http.newCall(req).execute().use {
            if (!it.isSuccessful) throw IOException("Roku answered HTTP ${it.code}")
        }
    }

    override fun close() {
        _state.value = LinkState.Idle
    }

    companion object {
        fun keyName(key: RemoteKey): String = when (key) {
            RemoteKey.POWER -> "Power"
            RemoteKey.UP -> "Up"
            RemoteKey.DOWN -> "Down"
            RemoteKey.LEFT -> "Left"
            RemoteKey.RIGHT -> "Right"
            RemoteKey.OK -> "Select"
            RemoteKey.BACK -> "Back"
            RemoteKey.HOME -> "Home"
            RemoteKey.MENU -> "Info"
            RemoteKey.VOL_UP -> "VolumeUp"
            RemoteKey.VOL_DOWN -> "VolumeDown"
            RemoteKey.MUTE -> "VolumeMute"
            RemoteKey.CH_UP -> "ChannelUp"
            RemoteKey.CH_DOWN -> "ChannelDown"
            RemoteKey.INPUT -> "InputTuner"
            RemoteKey.PLAY, RemoteKey.PAUSE -> "Play"
            RemoteKey.REWIND -> "Rev"
            RemoteKey.FAST_FORWARD -> "Fwd"
            else -> "Lit_" + key.label // digits
        }
    }
}
