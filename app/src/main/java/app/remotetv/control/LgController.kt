package app.remotetv.control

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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * LG webOS "second screen" SSAP WebSocket API.
 *
 * Pairing: send `register` with the manifest from res/raw/lg_pairing.json (from the MIT-licensed
 * lgtv2 project); the TV shows a prompt, and on accept answers `registered` with a client-key that
 * we save. Arrow/OK/Back/Home and most buttons go over the separate pointer-input socket.
 * wss://host:3001 is tried first (2018+ firmware), then ws://host:3000.
 */
class LgController(
    private val host: String,
    private var clientKey: String?,
    private val pairingJson: String,
    private val onClientKey: CredentialSink,
) : TvController {
    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state

    private var main: WebSocket? = null
    private var pointer: WebSocket? = null
    private val ids = AtomicInteger()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        for (url in listOf("wss://$host:3001", "ws://$host:3000")) {
            val error = register(url) ?: run {
                runCatching { openPointerSocket() }
                _state.value = LinkState.Connected
                return
            }
            if (error is Rejected) {
                _state.value = LinkState.Failed("The TV declined the connection")
                return
            }
        }
        _state.value = LinkState.Failed("Can't reach the LG TV at $host")
    }

    private class Rejected : Exception()

    /** Returns null once registered, or the failure. */
    private suspend fun register(url: String): Throwable? {
        val registered = CompletableDeferred<Throwable?>()
        val ws = Net.lanTls.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val payload = JSONObject(pairingJson)
                clientKey?.let { payload.put("client-key", it) }
                webSocket.send(JSONObject().put("type", "register").put("id", "register_0").put("payload", payload).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
                val id = msg.optString("id")
                val payload = msg.optJSONObject("payload") ?: JSONObject()
                when (msg.optString("type")) {
                    "response" -> {
                        if (id == "register_0" && payload.optString("pairingType") == "PROMPT") {
                            _state.value = LinkState.WaitingForTv("Accept the connection on your TV")
                        }
                        pending.remove(id)?.complete(payload)
                    }
                    "registered" -> {
                        payload.optString("client-key").takeIf { it.isNotEmpty() }?.let {
                            clientKey = it
                            onClientKey.save(it)
                        }
                        registered.complete(null)
                    }
                    "error" -> {
                        if (id == "register_0") registered.complete(Rejected())
                        pending.remove(id)?.completeExceptionally(IOException(msg.optString("error", "TV error")))
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!registered.complete(t)) _state.value = LinkState.Failed("Lost connection to the TV")
                pending.values.forEach { it.completeExceptionally(t) }
                pending.clear()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!registered.complete(IOException(reason))) _state.value = LinkState.Idle
            }
        })
        val result = try {
            withTimeout(if (clientKey == null) 60_000 else 8_000) { registered.await() }
        } catch (e: TimeoutCancellationException) {
            IOException("timeout")
        }
        if (result == null) main = ws else ws.cancel()
        return result
    }

    private suspend fun request(uri: String, payload: JSONObject = JSONObject()): JSONObject {
        val ws = main ?: throw IOException("Not connected")
        val id = "req_${ids.incrementAndGet()}"
        val reply = CompletableDeferred<JSONObject>()
        pending[id] = reply
        ws.send(JSONObject().put("type", "request").put("id", id).put("uri", uri).put("payload", payload).toString())
        return try {
            withTimeout(6_000) { reply.await() }
        } finally {
            pending.remove(id)
        }
    }

    private suspend fun openPointerSocket() {
        val path = request("ssap://com.webos.service.networkinput/getPointerInputSocket").getString("socketPath")
        val opened = CompletableDeferred<Unit>()
        val ws = Net.lanTls.newWebSocket(Request.Builder().url(path).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { opened.complete(Unit) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.completeExceptionally(t)
                pointer = null
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { pointer = null }
        })
        withTimeout(5_000) { opened.await() }
        pointer = ws
    }

    private suspend fun button(name: String) {
        if (pointer == null) openPointerSocket()
        val ws = pointer ?: throw IOException("Not connected")
        if (!ws.send("type:button\nname:$name\n\n")) throw IOException("Not connected")
    }

    override suspend fun send(key: RemoteKey) {
        when (key) {
            // Wi-Fi can turn an LG off; turning it back on needs Wake-on-LAN or the TV's own remote.
            RemoteKey.POWER -> request("ssap://system/turnOff")
            RemoteKey.INPUT -> request("ssap://system.launcher/launch", JSONObject().put("id", "com.webos.app.inputpicker"))
            else -> button(buttonName(key))
        }
    }

    override suspend fun sendText(text: String) {
        request("ssap://com.webos.service.ime/insertText", JSONObject().put("text", text).put("replace", 0))
    }

    override val liveTyping get() = true

    override suspend fun deleteChar() {
        request("ssap://com.webos.service.ime/deleteCharacters", JSONObject().put("count", 1))
    }

    override suspend fun submitText() {
        request("ssap://com.webos.service.ime/sendEnterKey")
    }

    override fun close() {
        pointer?.close(1000, null)
        main?.close(1000, null)
        pointer = null
        main = null
        _state.value = LinkState.Idle
    }

    companion object {
        fun buttonName(key: RemoteKey): String = when (key) {
            RemoteKey.UP -> "UP"
            RemoteKey.DOWN -> "DOWN"
            RemoteKey.LEFT -> "LEFT"
            RemoteKey.RIGHT -> "RIGHT"
            RemoteKey.OK -> "ENTER"
            RemoteKey.BACK -> "BACK"
            RemoteKey.HOME -> "HOME"
            RemoteKey.MENU -> "MENU"
            RemoteKey.VOL_UP -> "VOLUMEUP"
            RemoteKey.VOL_DOWN -> "VOLUMEDOWN"
            RemoteKey.MUTE -> "MUTE"
            RemoteKey.CH_UP -> "CHANNELUP"
            RemoteKey.CH_DOWN -> "CHANNELDOWN"
            RemoteKey.PLAY -> "PLAY"
            RemoteKey.PAUSE -> "PAUSE"
            RemoteKey.REWIND -> "REWIND"
            RemoteKey.FAST_FORWARD -> "FASTFORWARD"
            RemoteKey.POWER, RemoteKey.INPUT -> throw UnsupportedKeyException(key)
            else -> key.label // digits "0" … "9"
        }
    }
}
