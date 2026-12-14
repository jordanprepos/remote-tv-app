package app.remotetv.control

import app.remotetv.data.RemoteKey
import kotlinx.coroutines.flow.StateFlow

sealed interface LinkState {
    data object Idle : LinkState
    data object Connecting : LinkState
    /** The TV is showing an Allow / Accept prompt that the user must confirm. */
    data class WaitingForTv(val message: String) : LinkState
    data object Connected : LinkState
    data class Failed(val message: String) : LinkState
}

/** Thrown when a TV has no equivalent for a remote button. */
class UnsupportedKeyException(key: RemoteKey) : Exception("${key.label} isn't available on this TV")

/** One live connection to one TV, over Wi-Fi or infrared. */
interface TvController {
    val state: StateFlow<LinkState>

    /** Open the connection (and pair, if the TV asks). Returns once connected or failed. */
    suspend fun connect()

    suspend fun send(key: RemoteKey)

    /** Types text into whatever field is focused on the TV. */
    suspend fun sendText(text: String)

    /**
     * True when characters can go to the TV one at a time as they're typed, so a search
     * on the TV updates live. False means the keyboard sends the whole text on Send.
     */
    val liveTyping: Boolean get() = false

    /** Deletes the character before the cursor in the TV's focused text field. */
    suspend fun deleteChar(): Unit = throw java.io.IOException("Delete isn't available on this TV")

    /** Presses Enter / Search in the TV's focused text field. */
    suspend fun submitText() {}

    fun close()
}

/** Pairing credentials a controller learned and that should be saved with the device. */
fun interface CredentialSink {
    fun save(credential: String)
}
