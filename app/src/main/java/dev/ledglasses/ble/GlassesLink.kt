package dev.ledglasses.ble

import dev.ledglasses.protocol.Sprite
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface LinkState {
    /** No hay gafas elegidas. */
    data object Idle : LinkState

    /** Gafas elegidas pero fuera de alcance / Bluetooth apagado: el sistema reconectará solo. */
    data object Waiting : LinkState

    data object Connecting : LinkState

    data class Connected(val name: String) : LinkState
}

/** Canal hacia unas gafas (reales por BLE o simuladas). Los comandos van en claro: cifra la implementación. */
interface GlassesLink {
    val state: StateFlow<LinkState>

    suspend fun send(command: ByteArray): Boolean

    suspend fun sendSprite(sprite: Sprite): Boolean

    /** true mientras se reproduce una animación: pide un intervalo de conexión más corto. */
    fun setBusy(busy: Boolean)
}

/** Gafas de mentira para probar la app sin hardware: tardan lo mismo que las reales, aprox. */
class SimulatedLink : GlassesLink {
    private val _state = MutableStateFlow<LinkState>(LinkState.Connected("Gafas simuladas"))
    override val state: StateFlow<LinkState> = _state.asStateFlow()

    override suspend fun send(command: ByteArray): Boolean {
        delay(30)
        return true
    }

    override suspend fun sendSprite(sprite: Sprite): Boolean {
        delay(250)
        return true
    }

    override fun setBusy(busy: Boolean) = Unit
}
