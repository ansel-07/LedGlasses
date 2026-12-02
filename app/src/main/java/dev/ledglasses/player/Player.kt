package dev.ledglasses.player

import dev.ledglasses.ble.GlassesLink
import dev.ledglasses.ble.LinkState
import dev.ledglasses.data.Library
import dev.ledglasses.data.PlaylistEntry
import dev.ledglasses.protocol.Commands
import dev.ledglasses.protocol.Presets
import dev.ledglasses.protocol.Sprite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Lo que se está mostrando en las gafas. */
data class NowShowing(
    val title: String = "Nada",
    val subtitle: String = "",
    /** Fotograma actual (null para animaciones de fábrica, que no conocemos). */
    val frame: Sprite? = null,
    /** Posición en la lista de ciclado, o -1 si se lanzó desde fuera de la lista. */
    val position: Int = -1,
    val total: Int = 0,
    val autoCycle: Boolean = false,
    val cycleSeconds: Int = 30,
    val sendFailed: Boolean = false,
)

/**
 * Decide qué se envía a las gafas: un sprite, una animación (fotograma a fotograma desde el
 * móvil, porque el firmware no guarda animaciones propias) o contenido de fábrica.
 */
class Player(
    private val scope: CoroutineScope,
    private val library: Library,
    private val link: () -> GlassesLink,
    private val wake: WakeControl,
) {
    private val _now = MutableStateFlow(NowShowing())
    val now: StateFlow<NowShowing> = _now.asStateFlow()

    private var showJob: Job? = null
    private var cycleJob: Job? = null
    private var animating = false

    /** Última acción, para repetirla al reconectar. */
    private var current: (suspend () -> Unit)? = null

    init {
        scope.launch {
            library.state.map { it.settings.autoCycle to it.settings.cycleSeconds }
                .distinctUntilChanged()
                .collect { (auto, seconds) ->
                    _now.update { it.copy(autoCycle = auto, cycleSeconds = seconds) }
                    restartCycleTimer()
                }
        }
        scope.launch {
            library.state.map { it.playlist.size }.distinctUntilChanged().collect { n ->
                _now.update { it.copy(total = n) }
            }
        }
    }

    // ---- Lista de ciclado ----------------------------------------------------------------

    fun play(index: Int, fromTimer: Boolean = false) {
        val list = library.current.playlist
        if (list.isEmpty()) return
        val i = Math.floorMod(index, list.size)
        show(list[i], position = i)
        if (!fromTimer) restartCycleTimer()
    }

    fun next(fromTimer: Boolean = false) = play(now.value.position + 1, fromTimer)

    fun previous() = play(if (now.value.position < 0) -1 else now.value.position - 1)

    fun setAutoCycle(on: Boolean) = library.updateSettings { it.copy(autoCycle = on) }

    fun toggleAutoCycle() = setAutoCycle(!library.current.settings.autoCycle)

    /** Al (re)conectar: volver a enviar lo que había, o empezar la lista. */
    fun resend() {
        val action = current
        if (action == null) {
            if (library.current.playlist.isNotEmpty()) play(0)
        } else {
            launchShow(action)
        }
    }

    // ---- Mostrar cosas sueltas -----------------------------------------------------------

    fun show(entry: PlaylistEntry, position: Int = -1) {
        val lib = library.current
        val label = describe(entry)
        _now.update { it.copy(title = label.first, subtitle = label.second, position = position, sendFailed = false) }
        val action: suspend () -> Unit = when (entry) {
            is PlaylistEntry.UserSprite -> {
                val s = lib.sprite(entry.id)?.sprite ?: Sprite()
                suspend { showSprite(s) }
            }
            is PlaylistEntry.UserAnimation -> {
                val anim = lib.animation(entry.id)
                val frames = anim?.let(lib::framesOf).orEmpty()
                suspend { runAnimation(frames, anim?.loop ?: true) }
            }
            is PlaylistEntry.FactoryImage -> {
                val s = Presets.factoryImages.getOrNull(entry.index)
                suspend {
                    _now.update { it.copy(frame = s) }
                    report(link().send(Commands.factoryImage(entry.index)))
                }
            }
            is PlaylistEntry.FactoryAnimation -> suspend {
                _now.update { it.copy(frame = null) }
                val cmd = if (entry.index < 0) Commands.factoryAnimationLoop() else Commands.factoryAnimation(entry.index)
                report(link().send(cmd))
            }
        }
        launchShow(action)
    }

    /** Vista previa desde el editor de sprites. */
    fun preview(sprite: Sprite, title: String) {
        _now.update { it.copy(title = title, subtitle = "Editor", position = -1, sendFailed = false) }
        launchShow { showSprite(sprite) }
    }

    /** Vista previa desde el editor de animaciones (aún sin guardar). */
    fun previewAnimation(title: String, frames: List<Pair<Sprite, Int>>, loop: Boolean = true) {
        _now.update { it.copy(title = title, subtitle = "Editor", position = -1, sendFailed = false) }
        launchShow { runAnimation(frames, loop) }
    }

    fun describe(entry: PlaylistEntry): Pair<String, String> {
        val lib = library.current
        return when (entry) {
            is PlaylistEntry.UserSprite -> (lib.sprite(entry.id)?.name ?: "(borrado)") to "Sprite"
            is PlaylistEntry.UserAnimation -> (lib.animation(entry.id)?.name ?: "(borrada)") to "Animación"
            is PlaylistEntry.FactoryImage -> "Imagen ${entry.index + 1}" to "De fábrica"
            is PlaylistEntry.FactoryAnimation ->
                (if (entry.index < 0) "Todas en bucle" else "Animación ${entry.index + 1}") to "De fábrica"
        }
    }

    // ---- Internos --------------------------------------------------------------------------

    private fun launchShow(action: suspend () -> Unit) {
        current = action
        val previous = showJob
        showJob = scope.launch {
            previous?.cancelAndJoin() // que termine (y limpie) antes de empezar lo nuevo
            action()
        }
    }

    private suspend fun showSprite(sprite: Sprite) {
        _now.update { it.copy(frame = sprite) }
        report(link().sendSprite(sprite))
    }

    /** Con loop = false se reproduce una vez y se queda en el último fotograma (p. ej. el modo killer). */
    private suspend fun runAnimation(frames: List<Pair<Sprite, Int>>, loop: Boolean = true) {
        if (frames.isEmpty()) return
        if (frames.size == 1) return showSprite(frames[0].first)
        val l = link()
        animating = true
        l.setBusy(true)
        try {
            do {
                for ((i, pair) in frames.withIndex()) {
                    val (sprite, ms) = pair
                    val start = System.currentTimeMillis()
                    if (l.state.value is LinkState.Connected) wake.keepAwake(ms + 10_000L)
                    _now.update { it.copy(frame = sprite) }
                    report(l.sendSprite(sprite))
                    if (!loop && i == frames.lastIndex) break // se queda fija
                    val elapsed = System.currentTimeMillis() - start
                    delay((ms - elapsed).coerceAtLeast(0))
                }
            } while (loop && currentCoroutineContext().isActive)
        } finally {
            animating = false
            l.setBusy(false)
            releaseIfIdle()
        }
    }

    private fun report(ok: Boolean) {
        val connected = link().state.value is LinkState.Connected
        _now.update { it.copy(sendFailed = connected && !ok) }
    }

    private fun restartCycleTimer() {
        cycleJob?.cancel()
        val settings = library.current.settings
        if (!settings.autoCycle) {
            releaseIfIdle()
            return
        }
        cycleJob = scope.launch {
            while (isActive) {
                val ms = settings.cycleSeconds * 1000L
                if (link().state.value is LinkState.Connected) wake.keepAwake(ms + 15_000L)
                delay(ms)
                next(fromTimer = true)
            }
        }
    }

    private fun releaseIfIdle() {
        if (!animating && !library.current.settings.autoCycle) wake.release()
    }
}
