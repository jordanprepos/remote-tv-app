package app.remotetv

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.remotetv.control.CredentialSink
import app.remotetv.control.LgController
import app.remotetv.control.LinkState
import app.remotetv.control.RokuController
import app.remotetv.control.SamsungController
import app.remotetv.control.TvController
import app.remotetv.control.UnsupportedKeyException
import app.remotetv.control.androidtv.AndroidTvController
import app.remotetv.control.androidtv.AndroidTvPairing
import app.remotetv.control.androidtv.NotPairedException
import app.remotetv.control.androidtv.PairingSecret
import app.remotetv.control.androidtv.WrongCodeException
import app.remotetv.data.Brand
import app.remotetv.data.DeviceStore
import app.remotetv.data.Link
import app.remotetv.data.RemoteKey
import app.remotetv.data.TvDevice
import app.remotetv.discovery.Discovery
import app.remotetv.discovery.FoundTv
import app.remotetv.ir.IrController
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { DEVICES, REMOTE }

sealed interface Sheet {
    /** Add a TV by IP address or set up infrared. */
    data class AddTv(val infrared: Boolean = false, val brand: Brand = Brand.ANDROID_TV, val error: String? = null) : Sheet
    /** Android TV PIN pairing. [ready] = the TV is showing its code. */
    data class EnterPin(val device: TvDevice, val ready: Boolean = false, val busy: Boolean = true, val error: String? = null) : Sheet
}

data class UiState(
    val screen: Screen = Screen.DEVICES,
    val saved: List<TvDevice> = emptyList(),
    val found: List<FoundTv> = emptyList(),
    val scanning: Boolean = false,
    val scannedOnce: Boolean = false,
    val current: TvDevice? = null,
    val link: LinkState = LinkState.Idle,
    val lastAction: String? = null,
    val powerOn: Boolean = true,
    val muted: Boolean = false,
    val playing: Boolean = true,
    val sheet: Sheet? = null,
    val irAvailable: Boolean = false,
    /** Keyboard sends each key straight to the TV (vs. the whole text on Send). */
    val liveTyping: Boolean = false,
)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = DeviceStore(app)
    private val discovery = Discovery(app)
    private val lgPairing: String by lazy {
        app.resources.openRawResource(R.raw.lg_pairing).bufferedReader().use { it.readText() }
    }

    private val _ui = MutableStateFlow(UiState(saved = store.load(), irAvailable = IrController.isAvailable(app)))
    val ui: StateFlow<UiState> = _ui

    private var controller: TvController? = null
    private var linkWatcher: Job? = null
    private var scanJob: Job? = null
    private var relocateJob: Job? = null
    private var pairing: AndroidTvPairing? = null

    /** Key presses run one after another so fast taps arrive in order. */
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        viewModelScope.launch { for (c in commands) c() }
        val last = store.lastDeviceId?.let { id -> _ui.value.saved.firstOrNull { it.id == id } }
        if (last != null) open(last) else scan()
    }

    // ---- Devices -------------------------------------------------------------------------

    fun scan() {
        if (scanJob?.isActive == true) return
        _ui.update { it.copy(scanning = true, found = emptyList()) }
        scanJob = viewModelScope.launch {
            try {
                discovery.scan().collect { tv -> _ui.update { it.copy(found = it.found + tv) } }
            } finally {
                _ui.update { it.copy(scanning = false, scannedOnce = true) }
            }
        }
    }

    fun showDevices() {
        _ui.update { it.copy(screen = Screen.DEVICES) }
        if (!_ui.value.scannedOnce) scan()
    }

    fun choose(tv: FoundTv) {
        val id = TvDevice.wifiId(tv.brand, tv.host)
        val existing = _ui.value.saved.firstOrNull { it.id == id }
        val moved = if (existing == null) savedTvNamed(tv) else null
        open(when {
            existing != null -> existing.copy(name = tv.name)
            moved != null -> relocate(moved, tv.host) // same TV at a new address: keep its pairing
            else -> TvDevice(id, tv.name, tv.brand, Link.WIFI, tv.host)
        })
    }

    fun choose(device: TvDevice) = open(device)

    fun forget(device: TvDevice) {
        if (_ui.value.current?.id == device.id) disconnect()
        persist(_ui.value.saved.filterNot { it.id == device.id })
        _ui.update { it.copy(current = if (it.current?.id == device.id) null else it.current) }
    }

    fun openAddSheet(infrared: Boolean = false) {
        _ui.update { it.copy(sheet = Sheet.AddTv(infrared = infrared, brand = if (infrared) Brand.SAMSUNG else Brand.ANDROID_TV)) }
    }

    fun updateAddSheet(sheet: Sheet.AddTv) = _ui.update { it.copy(sheet = sheet) }

    fun addByIp(brand: Brand, ip: String) {
        val host = ip.trim()
        if (!IP_PATTERN.matches(host)) {
            _ui.update { it.copy(sheet = Sheet.AddTv(false, brand, error = "Enter the TV's IP address, like 192.168.1.20")) }
            return
        }
        dismissSheet()
        choose(FoundTv(Discovery.defaultName(brand), brand, host))
    }

    fun addInfrared(brand: Brand) {
        dismissSheet()
        val id = TvDevice.irId(brand)
        open(_ui.value.saved.firstOrNull { it.id == id } ?: TvDevice(id, Discovery.defaultName(brand), brand, Link.INFRARED))
    }

    fun dismissSheet() {
        pairing?.close()
        pairing = null
        // Cancelling code pairing leaves the TV unpaired: show Retry instead of a stale prompt.
        _ui.update { it.copy(sheet = null, link = if (it.sheet is Sheet.EnterPin) LinkState.Failed("Not paired") else it.link) }
    }

    // ---- Connection ----------------------------------------------------------------------

    private fun open(device: TvDevice, findIfMoved: Boolean = true) {
        disconnect()
        upsert(device)
        store.lastDeviceId = device.id
        _ui.update { it.copy(current = device, screen = Screen.REMOTE, lastAction = null, link = LinkState.Connecting, sheet = null) }
        if (device.needsPinPairing) startPinPairing(device) else connect(device, findIfMoved)
    }

    private fun connect(device: TvDevice, findIfMoved: Boolean = true) {
        val c = createController(device)
        controller = c
        _ui.update { it.copy(liveTyping = c.liveTyping) }
        linkWatcher = viewModelScope.launch { c.state.collect { s -> if (controller === c) _ui.update { it.copy(link = s) } } }
        viewModelScope.launch {
            try {
                c.connect()
                if (findIfMoved && controller === c && c.state.value is LinkState.Failed) findMovedTv(device, c)
            } catch (e: NotPairedException) {
                // The TV forgot us (reset, or pairing removed): pair again.
                val unpaired = device.copy(credential = null)
                upsert(unpaired)
                _ui.update { it.copy(current = unpaired) }
                startPinPairing(unpaired)
            }
        }
    }

    fun reconnect() {
        _ui.value.current?.let { open(it) }
    }

    /**
     * The TV didn't answer at its saved address. Routers hand out new addresses, so look for the
     * same TV (same brand and name) on the network and, if exactly one turns up somewhere else,
     * move the saved TV there and connect again.
     */
    private fun findMovedTv(device: TvDevice, failed: TvController) {
        if (device.link != Link.WIFI || savedNamed(device.brand, device.name).size != 1) return
        val failure = failed.state.value
        relocateJob = viewModelScope.launch {
            linkWatcher?.cancel() // show Connecting while we look, not the failure
            _ui.update { it.copy(link = LinkState.Connecting) }
            val found = mutableListOf<FoundTv>()
            discovery.scan(MOVED_SCAN_MS).collect { tv ->
                if (tv.brand == device.brand && tv.name == device.name) found += tv
            }
            if (controller !== failed) return@launch // the user moved on meanwhile
            val hosts = found.map { it.host }.distinct()
            val newHost = hosts.singleOrNull()?.takeIf { it != device.host }
            if (newHost == null || _ui.value.saved.any { it.id == TvDevice.wifiId(device.brand, newHost) }) {
                _ui.update { it.copy(link = failure) }
                return@launch
            }
            open(relocate(device, newHost), findIfMoved = false)
        }
    }

    /** The one saved Wi-Fi TV with [tv]'s brand and name, if exactly one. */
    private fun savedTvNamed(tv: FoundTv): TvDevice? = savedNamed(tv.brand, tv.name).singleOrNull()

    private fun savedNamed(brand: Brand, name: String) =
        _ui.value.saved.filter { it.link == Link.WIFI && it.brand == brand && it.name == name }

    /** Moves a saved TV to [host] in place, keeping its name, position and pairing. */
    private fun relocate(device: TvDevice, host: String): TvDevice {
        val moved = device.copy(id = TvDevice.wifiId(device.brand, host), host = host)
        persist(_ui.value.saved.map { if (it.id == device.id) moved else it })
        if (store.lastDeviceId == device.id) store.lastDeviceId = moved.id
        return moved
    }

    private fun disconnect() {
        relocateJob?.cancel()
        linkWatcher?.cancel()
        controller?.close()
        controller = null
        _ui.update { it.copy(link = LinkState.Idle) }
    }

    private fun createController(device: TvDevice): TvController {
        val saveCredential = CredentialSink { cred ->
            val updated = device.copy(credential = cred)
            upsert(updated)
            _ui.update { if (it.current?.id == device.id) it.copy(current = updated) else it }
        }
        return when (device.link) {
            Link.INFRARED -> IrController(getApplication(), device.brand)
            Link.WIFI -> when (device.brand) {
                Brand.ROKU -> RokuController(device.host)
                Brand.SAMSUNG -> SamsungController(device.host, device.credential, saveCredential)
                Brand.LG -> LgController(device.host, device.credential, lgPairing, saveCredential)
                Brand.ANDROID_TV -> AndroidTvController(device.host)
                Brand.SONY, Brand.TCL, Brand.TCL_ROKU -> IrController(getApplication(), device.brand)
            }
        }
    }

    // ---- Android TV PIN pairing ----------------------------------------------------------

    private fun startPinPairing(device: TvDevice) {
        pairing?.close()
        val p = AndroidTvPairing(device.host, clientName = "TV Remote")
        pairing = p
        _ui.update { it.copy(sheet = Sheet.EnterPin(device), link = LinkState.WaitingForTv("Enter the code shown on your TV")) }
        viewModelScope.launch {
            try {
                p.start()
                _ui.update { it.copy(sheet = Sheet.EnterPin(device, ready = true, busy = false)) }
            } catch (e: Exception) {
                if (pairing !== p) return@launch
                _ui.update {
                    it.copy(
                        sheet = Sheet.EnterPin(device, ready = false, busy = false, error = "Couldn't start pairing with ${device.host}. Check the TV is on and on the same Wi‑Fi."),
                        link = LinkState.Failed("Not paired"),
                    )
                }
            }
        }
    }

    fun retryPinPairing() {
        (_ui.value.sheet as? Sheet.EnterPin)?.let { startPinPairing(it.device) }
    }

    fun submitPin(code: String) {
        val sheet = _ui.value.sheet as? Sheet.EnterPin ?: return
        val p = pairing ?: return
        if (!PairingSecret.isWellFormed(code)) {
            _ui.update { it.copy(sheet = sheet.copy(error = "The code has 6 characters (0–9, A–F)")) }
            return
        }
        _ui.update { it.copy(sheet = sheet.copy(busy = true, error = null)) }
        viewModelScope.launch {
            try {
                p.finish(code)
                pairing = null
                val paired = sheet.device.copy(credential = "paired")
                upsert(paired)
                _ui.update { it.copy(sheet = null, current = paired, link = LinkState.Connecting) }
                connect(paired)
            } catch (e: WrongCodeException) {
                _ui.update { it.copy(sheet = sheet.copy(busy = false, error = e.message)) }
            } catch (e: Exception) {
                _ui.update { it.copy(sheet = sheet.copy(ready = false, busy = false, error = "Pairing was interrupted. Try again.")) }
            }
        }
    }

    // ---- Buttons -------------------------------------------------------------------------

    fun press(key: RemoteKey) {
        val s = _ui.value
        when (key) {
            RemoteKey.POWER -> _ui.update { it.copy(powerOn = !it.powerOn) }
            RemoteKey.MUTE -> _ui.update { it.copy(muted = !it.muted) }
            RemoteKey.VOL_UP -> _ui.update { it.copy(muted = false) }
            RemoteKey.PLAY, RemoteKey.PAUSE -> _ui.update { it.copy(playing = key == RemoteKey.PLAY) }
            else -> {}
        }
        val label = when (key) {
            RemoteKey.MUTE -> if (s.muted) "Sound on" else "Muted"
            RemoteKey.PLAY -> "Playing"
            RemoteKey.PAUSE -> "Paused"
            else -> "Sent: ${key.label}"
        }
        dispatch(label) { it.send(key) }
    }

    fun typeText(text: String) {
        if (text.isBlank()) return
        dispatch("Sent “${text.trim()}”") { it.sendText(text) }
    }

    // Live keyboard: each key goes to the TV as it's pressed.
    fun typeChar(c: String) = dispatch("Typing on TV") { it.sendText(c) }

    fun deleteChar() = dispatch("Typing on TV") { it.deleteChar() }

    /** Live mode: press Enter on the TV. Batch mode: send the whole text. */
    fun submitText(text: String) {
        if (_ui.value.liveTyping) dispatch("Searched “${text.trim()}”") { it.submitText() } else typeText(text)
    }

    private fun dispatch(success: String, action: suspend (TvController) -> Unit) {
        commands.trySend {
            val c = controller
            when {
                c == null -> _ui.update { it.copy(lastAction = "Choose a TV first") }
                _ui.value.link != LinkState.Connected -> _ui.update { it.copy(lastAction = "Not connected yet") }
                else -> try {
                    action(c)
                    _ui.update { it.copy(lastAction = success) }
                } catch (e: UnsupportedKeyException) {
                    _ui.update { it.copy(lastAction = e.message) }
                } catch (e: Exception) {
                    _ui.update { it.copy(lastAction = e.message ?: "Couldn't reach the TV") }
                }
            }
        }
    }

    // ---- Persistence ---------------------------------------------------------------------

    private fun upsert(device: TvDevice) {
        val list = _ui.value.saved
        val i = list.indexOfFirst { it.id == device.id }
        persist(if (i >= 0) list.toMutableList().also { it[i] = device } else list + device)
    }

    private fun persist(list: List<TvDevice>) {
        store.save(list)
        _ui.update { it.copy(saved = list) }
    }

    override fun onCleared() {
        disconnect()
        pairing?.close()
    }

    private companion object {
        const val MOVED_SCAN_MS = 3_000L
        val IP_PATTERN = Regex("""^((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)$""")
    }
}
