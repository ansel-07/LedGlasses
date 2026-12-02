package dev.ledglasses

import android.app.Application
import dev.ledglasses.ble.BleGlassesLink
import dev.ledglasses.ble.GlassesLink
import dev.ledglasses.ble.GlassesScanner
import dev.ledglasses.ble.LinkState
import dev.ledglasses.ble.SimulatedLink
import dev.ledglasses.data.Library
import dev.ledglasses.player.Player
import dev.ledglasses.player.WakeControl
import dev.ledglasses.protocol.Commands
import dev.ledglasses.protocol.GlassesCrypto
import dev.ledglasses.service.GlassesService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Objetos de la app (uno por proceso). La UI y el servicio comparten esta misma instancia. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppGraph(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val library = Library(app.filesDir, scope)
    private val crypto = GlassesCrypto.fromHex(BuildConfig.GLASSES_AES_KEY)
    val hasKey: Boolean get() = crypto != null
    val scanner = GlassesScanner(app)

    private val ble = BleGlassesLink(app, crypto) {
        val s = library.current.settings
        BleGlassesLink.Tuning(s.chunkDelayMs.toLong(), s.smoothAnimations)
    }
    private val simulated = SimulatedLink()
    val link: GlassesLink get() = if (library.current.settings.simulated) simulated else ble

    val linkState: StateFlow<LinkState> = library.state
        .map { it.settings.simulated }
        .distinctUntilChanged()
        .flatMapLatest { sim -> if (sim) simulated.state else ble.state }
        .stateIn(scope, SharingStarted.Eagerly, LinkState.Idle)

    val player = Player(scope, library, { link }, WakeControl(app))

    init {
        scope.launch {
            linkState.map { it is LinkState.Connected }.distinctUntilChanged().collect { connected ->
                if (connected) {
                    link.send(Commands.brightness(library.current.settings.brightness))
                    player.resend()
                }
            }
        }
    }

    private val needsService: Boolean
        get() = library.current.settings.let { it.simulated || it.deviceAddress != null }

    /** Con permisos concedidos: reconectar con las gafas guardadas y levantar el servicio. */
    fun resume() {
        val s = library.current.settings
        val address = s.deviceAddress
        if (address != null && ble.state.value == LinkState.Idle) ble.connect(address, s.deviceName ?: address)
        if (needsService) GlassesService.start(app)
    }

    fun selectDevice(address: String, name: String) {
        library.updateSettings { it.copy(deviceAddress = address, deviceName = name) }
        ble.connect(address, name)
        GlassesService.start(app)
    }

    fun forgetDevice() {
        ble.disconnect()
        library.updateSettings { it.copy(deviceAddress = null, deviceName = null) }
        if (!needsService) GlassesService.stop(app)
    }

    fun setSimulated(on: Boolean) {
        library.updateSettings { it.copy(simulated = on) }
        if (needsService) GlassesService.start(app) else GlassesService.stop(app)
    }

    fun setBrightness(level: Int) {
        library.updateSettings { it.copy(brightness = level) }
        scope.launch { link.send(Commands.brightness(level)) }
    }

    fun setPower(on: Boolean) {
        scope.launch { link.send(if (on) Commands.ledOn() else Commands.ledOff()) }
    }
}
