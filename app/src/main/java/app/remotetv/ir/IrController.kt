package app.remotetv.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import app.remotetv.control.LinkState
import app.remotetv.control.TvController
import app.remotetv.control.UnsupportedKeyException
import app.remotetv.data.Brand
import app.remotetv.data.RemoteKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/** Sends codes through the phone's IR blaster. One-way: there is no pairing or feedback. */
class IrController(context: Context, private val brand: Brand) : TvController {
    private val ir = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    private val codes = IrCodes.forBrand(brand)
    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state

    override suspend fun connect() {
        _state.value = when {
            ir == null || !ir.hasIrEmitter() -> LinkState.Failed("This phone has no infrared blaster")
            codes.isEmpty() -> LinkState.Failed("No infrared codes for ${brand.title}")
            else -> LinkState.Connected
        }
    }

    override suspend fun send(key: RemoteKey) {
        val mgr = ir?.takeIf { it.hasIrEmitter() } ?: throw IOException("This phone has no infrared blaster")
        val code = codes[key] ?: throw UnsupportedKeyException(key)
        val signal = IrEncoder.encode(code)
        val freq = supportedFrequency(mgr, signal.frequencyHz)
        // transmit() blocks for the length of the signal.
        withContext(Dispatchers.IO) { mgr.transmit(freq, signal.pattern) }
    }

    override suspend fun sendText(text: String) = throw IOException("Typing needs a Wi-Fi connection")

    override fun close() {
        _state.value = LinkState.Idle
    }

    private fun supportedFrequency(mgr: ConsumerIrManager, wanted: Int): Int {
        val ranges = mgr.carrierFrequencies ?: return wanted
        if (ranges.isEmpty() || ranges.any { wanted in it.minFrequency..it.maxFrequency }) return wanted
        return ranges.minBy { minOf(kotlin.math.abs(it.minFrequency - wanted), kotlin.math.abs(it.maxFrequency - wanted)) }
            .let { wanted.coerceIn(it.minFrequency, it.maxFrequency) }
    }

    companion object {
        fun isAvailable(context: Context): Boolean =
            (context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager)?.hasIrEmitter() == true
    }
}
