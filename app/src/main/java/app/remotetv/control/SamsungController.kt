package app.remotetv.control

import android.util.Base64
import app.remotetv.data.RemoteKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.IOException

/**
 * Samsung Smart TV (Tizen, 2016+) remote-control WebSocket.
 *
 * First connection: the TV shows "Allow this device?"; once allowed it returns a token
 * in `ms.channel.connect`, which we save so later connections skip the prompt.
 * Secure port 8002 is tried first, then plain 8001 for older firmware.
 */
class SamsungController(
    private val host: String,
    private var token: String?,
    private val onToken: CredentialSink,
    private val appName: String = "TV Remote",
) : TvController {
    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state
    private var socket: WebSocket? = null

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        for ((scheme, port) in listOf("wss" to 8002, "ws" to 8001)) {
            when (val result = open(scheme, port)) {
                null -> return
                else -> if (result is Unauthorized) {
                    _state.value = LinkState.Failed("Access was denied on the TV. Allow it under Settings › General › External Device Manager.")
                    return
                }
            }
        }
        _state.value = LinkState.Failed("Can't reach the Samsung TV at $host")
    }

    private object Unauthorized

    /** Returns null on success, or the reason this port failed. */
    private suspend fun open(scheme: String, port: Int): Any? {
        val name = Base64.encodeToString(appName.toByteArray(), Base64.NO_WRAP)
        val url = buildString {
            append("$scheme://$host:$port/api/v2/channels/samsung.remote.control?name=$name")
            token?.let { append("&token=$it") }
        }
        val result = CompletableDeferred<Any?>()
        val ws = Net.lanTls.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (token == null) _state.value = LinkState.WaitingForTv("Choose Allow on your TV")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (msg.optString("event")) {
                    "ms.channel.connect" -> {
                        msg.optJSONObject("data")?.optString("token")?.takeIf { it.isNotEmpty() }?.let {
                            token = it
                            onToken.save(it)
                        }
                        _state.value = LinkState.Connected
                        result.complete(null)
                    }
                    "ms.channel.unauthorized" -> result.complete(Unauthorized)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!result.complete(t)) _state.value = LinkState.Failed("Lost connection to the TV")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!result.complete(IOException(reason))) _state.value = LinkState.Idle
            }
        })
        val outcome = try {
            // The TV waits for the user to press Allow, so give them time.
            withTimeout(if (token == null) 45_000 else 8_000) { result.await() }
        } catch (e: TimeoutCancellationException) {
            IOException("timeout")
        }
        if (outcome == null) socket = ws else ws.cancel()
        return outcome
    }

    override suspend fun send(key: RemoteKey) {
        sendJson(
            JSONObject().put("method", "ms.remote.control").put(
                "params", JSONObject()
                    .put("Cmd", "Click")
                    .put("DataOfCmd", keyName(key))
                    .put("Option", "false")
                    .put("TypeOfRemote", "SendRemoteKey")
            )
        )
    }

    /** Only works while a text field is focused on the TV (search, browser, etc.). */
    override suspend fun sendText(text: String) {
        val b64 = Base64.encodeToString(text.toByteArray(), Base64.NO_WRAP)
        sendJson(
            JSONObject().put("method", "ms.remote.control").put(
                "params", JSONObject()
                    .put("Cmd", b64)
                    .put("DataOfCmd", "base64")
                    .put("TypeOfRemote", "SendInputString")
            )
        )
    }

    private fun sendJson(json: JSONObject) {
        val ws = socket ?: throw IOException("Not connected")
        if (!ws.send(json.toString())) throw IOException("Not connected")
    }

    override fun close() {
        socket?.close(1000, null)
        socket = null
        _state.value = LinkState.Idle
    }

    companion object {
        fun keyName(key: RemoteKey): String = when (key) {
            RemoteKey.POWER -> "KEY_POWER"
            RemoteKey.UP -> "KEY_UP"
            RemoteKey.DOWN -> "KEY_DOWN"
            RemoteKey.LEFT -> "KEY_LEFT"
            RemoteKey.RIGHT -> "KEY_RIGHT"
            RemoteKey.OK -> "KEY_ENTER"
            RemoteKey.BACK -> "KEY_RETURN"
            RemoteKey.HOME -> "KEY_HOME"
            RemoteKey.MENU -> "KEY_MENU"
            RemoteKey.VOL_UP -> "KEY_VOLUP"
            RemoteKey.VOL_DOWN -> "KEY_VOLDOWN"
            RemoteKey.MUTE -> "KEY_MUTE"
            RemoteKey.CH_UP -> "KEY_CHUP"
            RemoteKey.CH_DOWN -> "KEY_CHDOWN"
            RemoteKey.INPUT -> "KEY_SOURCE"
            RemoteKey.PLAY -> "KEY_PLAY"
            RemoteKey.PAUSE -> "KEY_PAUSE"
            RemoteKey.REWIND -> "KEY_REWIND"
            RemoteKey.FAST_FORWARD -> "KEY_FF"
            else -> "KEY_" + key.label // KEY_0 … KEY_9
        }
    }
}
