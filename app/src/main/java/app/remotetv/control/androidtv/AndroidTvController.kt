package app.remotetv.control.androidtv

import android.os.Build
import android.util.Log
import app.remotetv.control.LinkState
import app.remotetv.control.TvController
import app.remotetv.data.RemoteKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/** Thrown when the TV no longer trusts this phone and a new PIN pairing is needed. */
class NotPairedException : IOException("Pair again with the code on your TV")

/**
 * Android TV Remote v2 control channel on TLS port 6466 (after [AndroidTvPairing]).
 * Answers the TV's configure / set-active / ping messages and injects Android key codes.
 */
class AndroidTvController(private val host: String) : TvController {
    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: SSLSocket? = null
    private var reader: Job? = null
    private val writeLock = Any()

    // Text input. The TV's search box is filled through the protocol's IME batch-edit message, which
    // inserts its text at the cursor (it doesn't replace the field), tagged with counters the TV hands
    // out when a text field gets focus. Letter key presses are ignored by Google TV's keyboard.
    @Volatile private var imeCounter = 0
    @Volatile private var fieldCounter = 0
    @Volatile private var countersFromFocus = false
    /** What we believe the TV's focused text field contains. */
    @Volatile private var fieldText = ""

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        val ready = CompletableDeferred<Unit>()
        try {
            val s = withContext(Dispatchers.IO) {
                try {
                    AtvIdentity.openSocket(host, PORT)
                } catch (e: SSLException) {
                    throw NotPairedException() // TV rejects certificates it hasn't paired with
                }
            }
            s.soTimeout = 0
            socket = s
            reader = scope.launch { readLoop(s, ready) }
            withTimeout(8_000) { ready.await() }
            _state.value = LinkState.Connected
        } catch (e: NotPairedException) {
            closeSocket()
            _state.value = LinkState.Failed(e.message!!)
            throw e
        } catch (e: TimeoutCancellationException) {
            closeSocket()
            _state.value = LinkState.Failed("The Android TV didn't answer")
        } catch (e: IOException) {
            closeSocket()
            _state.value = LinkState.Failed("Can't reach the Android TV at $host")
        }
    }

    private fun readLoop(s: SSLSocket, ready: CompletableDeferred<Unit>) {
        try {
            while (true) {
                val msg = ProtoMessage.parse(readFrame(s.inputStream))
                when {
                    msg.has(F_CONFIGURE) -> write(ProtoWriter().message(F_CONFIGURE) {
                        int(1, FEATURES)
                        message(2) {
                            string(1, Build.MODEL ?: "Phone")
                            string(2, Build.MANUFACTURER ?: "Android")
                            int(3, 1)
                            string(4, "1")
                            string(5, "atvremote")
                            string(6, "1.0.0")
                        }
                    }.toByteArray())
                    msg.has(F_SET_ACTIVE) -> {
                        write(ProtoWriter().message(F_SET_ACTIVE) { int(1, FEATURES) }.toByteArray())
                        ready.complete(Unit)
                    }
                    msg.has(F_IME_KEY_INJECT) -> msg.message(F_IME_KEY_INJECT)?.let { inject ->
                        // A text field got focus: take its counters and current contents.
                        val app = inject.message(1)
                        val field = inject.message(2)
                        imeCounter = app?.long(1)?.toInt() ?: 0
                        fieldCounter = field?.long(1)?.toInt() ?: 0
                        countersFromFocus = imeCounter != 0 || fieldCounter != 0
                        field?.bytes(2)?.let { fieldText = String(it, Charsets.UTF_8) }
                        Log.d(TAG, "ime focus app=${app?.bytes(12)?.let { String(it) }} counters=$imeCounter/$fieldCounter text=\"$fieldText\"")
                    }
                    msg.has(F_IME_SHOW_REQUEST) -> msg.message(F_IME_SHOW_REQUEST)?.message(2)?.let { field ->
                        field.long(1)?.let { fieldCounter = it.toInt(); countersFromFocus = true }
                        fieldText = field.bytes(2)?.let { String(it, Charsets.UTF_8) } ?: ""
                        Log.d(TAG, "ime show counters=$imeCounter/$fieldCounter text=\"$fieldText\"")
                    }
                    msg.has(F_IME_BATCH_EDIT) -> msg.message(F_IME_BATCH_EDIT)?.let { edit ->
                        // The TV echoes the field after edits; keep our copy in step with it.
                        if (!countersFromFocus) {
                            imeCounter = edit.long(1)?.toInt() ?: imeCounter
                            fieldCounter = edit.long(2)?.toInt() ?: fieldCounter
                        }
                        edit.message(3)?.message(2)?.bytes(3)?.let { fieldText = String(it, Charsets.UTF_8) }
                        Log.d(TAG, "ime edit counters=$imeCounter/$fieldCounter text=\"$fieldText\"")
                    }
                    msg.has(F_PING_REQUEST) -> {
                        val v = msg.message(F_PING_REQUEST)?.long(1) ?: 0L
                        write(ProtoWriter().message(F_PING_RESPONSE) { int(1, v) }.toByteArray())
                    }
                }
            }
        } catch (e: Exception) {
            if (!ready.completeExceptionally(if (e is SSLException) NotPairedException() else IOException(e))) {
                if (socket === s) _state.value = LinkState.Failed("Lost connection to the TV")
            }
        }
    }

    private fun write(bytes: ByteArray) {
        val s = socket ?: throw IOException("Not connected")
        synchronized(writeLock) { writeFrame(s.outputStream, bytes) }
    }

    private suspend fun inject(keyCode: Int) = withContext(Dispatchers.IO) {
        write(ProtoWriter().message(F_KEY_INJECT) { int(1, keyCode); int(2, DIRECTION_SHORT) }.toByteArray())
    }

    override suspend fun send(key: RemoteKey) = inject(keyCode(key))

    /** Inserts [text] at the cursor in the TV's focused text field. */
    override suspend fun sendText(text: String) {
        if (text.isNotEmpty()) insert(text)
    }

    override val liveTyping get() = true

    override suspend fun deleteChar() {
        inject(KEYCODE_DEL)
        fieldText = fieldText.dropLast(1)
    }

    override suspend fun submitText() = inject(SUBMIT_KEY)

    private suspend fun insert(value: String): Unit = withContext(Dispatchers.IO) {
        fieldText += value
        val len = value.length
        write(ProtoWriter().message(F_IME_BATCH_EDIT) {
            int(1, imeCounter)
            int(2, fieldCounter)
            message(3) {
                int(1, 1)
                message(2) { int(1, len); int(2, len); string(3, value) }
            }
        }.toByteArray())
        Log.d(TAG, "ime insert counters=$imeCounter/$fieldCounter text=\"$value\" field=\"$fieldText\"")
    }

    private fun closeSocket() {
        reader?.cancel()
        runCatching { socket?.close() }
        socket = null
    }

    override fun close() {
        closeSocket()
        scope.cancel()
        _state.value = LinkState.Idle
    }

    companion object {
        const val PORT = 6466
        private const val F_CONFIGURE = 1
        private const val F_SET_ACTIVE = 2
        private const val F_PING_REQUEST = 8
        private const val F_PING_RESPONSE = 9
        private const val F_KEY_INJECT = 10
        private const val F_IME_KEY_INJECT = 20
        private const val F_IME_BATCH_EDIT = 21
        private const val F_IME_SHOW_REQUEST = 22
        private const val TAG = "AtvRemote"
        private const val DIRECTION_SHORT = 3
        private const val FEATURES = 622
        private const val KEYCODE_DEL = 67
        private const val KEYCODE_ENTER = 66
        private const val SUBMIT_KEY = KEYCODE_ENTER

        /** android.view.KeyEvent codes. */
        fun keyCode(key: RemoteKey): Int = when (key) {
            RemoteKey.POWER -> 26
            RemoteKey.UP -> 19
            RemoteKey.DOWN -> 20
            RemoteKey.LEFT -> 21
            RemoteKey.RIGHT -> 22
            RemoteKey.OK -> 23
            RemoteKey.BACK -> 4
            RemoteKey.HOME -> 3
            RemoteKey.MENU -> 82
            RemoteKey.VOL_UP -> 24
            RemoteKey.VOL_DOWN -> 25
            RemoteKey.MUTE -> 164
            RemoteKey.CH_UP -> 166
            RemoteKey.CH_DOWN -> 167
            RemoteKey.INPUT -> 178
            RemoteKey.PLAY -> 126
            RemoteKey.PAUSE -> 127
            RemoteKey.REWIND -> 89
            RemoteKey.FAST_FORWARD -> 90
            else -> 7 + (key.ordinal - RemoteKey.DIGIT_0.ordinal)
        }

        fun charKeyCode(c: Char): Int? = when (val ch = c.lowercaseChar()) {
            in 'a'..'z' -> 29 + (ch - 'a')
            in '0'..'9' -> 7 + (ch - '0')
            ' ' -> 62
            ',' -> 55
            '.' -> 56
            '-' -> 69
            '=' -> 70
            ';' -> 74
            '\'' -> 75
            '/' -> 76
            '@' -> 77
            '+' -> 81
            '#' -> 18
            '*' -> 17
            else -> null
        }
    }
}
