package dev.ledglasses.data

import android.util.AtomicFile
import android.util.Log
import dev.ledglasses.protocol.Presets
import dev.ledglasses.protocol.Sprite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** Biblioteca del usuario en `files/library.json`. Se guarda sola (con un pequeño retardo) al cambiar. */
@OptIn(FlowPreview::class)
class Library(dir: File, scope: CoroutineScope) {
    private val file = AtomicFile(File(dir, "library.json"))
    private val loaded = load()
    private val _state = MutableStateFlow(addMissingPacks(loaded))
    val state: StateFlow<LibraryState> = _state.asStateFlow()
    val current: LibraryState get() = _state.value

    init {
        val io = CoroutineScope(scope.coroutineContext + Dispatchers.IO)
        _state.drop(1).debounce(400).onEach(::save).launchIn(io)
        // Si se acaba de añadir un pack integrado, guardarlo ya (drop(1) se salta el estado inicial).
        if (_state.value != loaded) io.launch { save(_state.value) }
    }

    /** Añade cada pack integrado una sola vez: sus sprites y animaciones, y estas al principio de la lista. */
    private fun addMissingPacks(s: LibraryState): LibraryState =
        BuiltinPacks.all.fold(s) { st, pack ->
            if (pack.id in st.importedPacks) return@fold st
            val spriteIds = st.sprites.map { it.id }.toSet()
            val animIds = st.animations.map { it.id }.toSet()
            val newAnims = pack.animations.filter { it.id !in animIds }
            st.copy(
                sprites = st.sprites + pack.sprites.filter { it.id !in spriteIds },
                animations = st.animations + newAnims,
                playlist = newAnims.map { PlaylistEntry.UserAnimation(it.id) } + st.playlist,
                importedPacks = st.importedPacks + pack.id,
            )
        }

    fun update(transform: (LibraryState) -> LibraryState) = _state.update(transform)

    fun updateSettings(transform: (Settings) -> Settings) = update { it.copy(settings = transform(it.settings)) }

    fun saveSprite(item: SpriteItem) = update { s ->
        val exists = s.sprites.any { it.id == item.id }
        s.copy(sprites = if (exists) s.sprites.map { if (it.id == item.id) item else it } else s.sprites + item)
    }

    /** Borra el sprite y lo quita de animaciones y de la lista de ciclado. */
    fun deleteSprite(id: String) = update { s ->
        s.copy(
            sprites = s.sprites.filterNot { it.id == id },
            animations = s.animations.map { a -> a.copy(frames = a.frames.filterNot { it.spriteId == id }) },
            playlist = s.playlist.filterNot { it == PlaylistEntry.UserSprite(id) },
        )
    }

    fun saveAnimation(item: Animation) = update { s ->
        val exists = s.animations.any { it.id == item.id }
        s.copy(animations = if (exists) s.animations.map { if (it.id == item.id) item else it } else s.animations + item)
    }

    fun deleteAnimation(id: String) = update { s ->
        s.copy(
            animations = s.animations.filterNot { it.id == id },
            playlist = s.playlist.filterNot { it == PlaylistEntry.UserAnimation(id) },
        )
    }

    fun usagesOfSprite(id: String): Int = current.animations.count { a -> a.frames.any { it.spriteId == id } }

    private fun load(): LibraryState = try {
        if (file.baseFile.exists()) LibraryJson.decode(String(file.readFully())) else seed()
    } catch (e: Exception) {
        Log.e(TAG, "library.json ilegible; se empieza de cero", e)
        seed()
    }

    private fun save(s: LibraryState) {
        val out = file.startWrite()
        try {
            out.write(LibraryJson.encode(s).toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            Log.e(TAG, "No se pudo guardar", e)
        }
    }

    /** Contenido inicial: los ojos capturados, un parpadeo y las imágenes de fábrica como sprites editables. */
    private fun seed(): LibraryState {
        val open = SpriteItem(newId(), "Ojos abiertos", Presets.eyesOpen)
        val closed = SpriteItem(newId(), "Ojos cerrados", Presets.eyesClosed)
        val lookLeft = SpriteItem(newId(), "Mirada izquierda", Presets.eyesOpen.shifted(-2, 0))
        val lookRight = SpriteItem(newId(), "Mirada derecha", Presets.eyesOpen.shifted(2, 0))
        val factory = Presets.factoryImages.mapIndexed { i, sp -> SpriteItem(newId(), "Fábrica ${i + 1}", sp) }
        val blink = Animation(newId(), "Parpadeo", listOf(Frame(open.id, 2500), Frame(closed.id, 150)))
        val look = Animation(newId(), "Mirar a los lados", listOf(
            Frame(open.id, 800), Frame(lookLeft.id, 1000), Frame(open.id, 400),
            Frame(lookRight.id, 1000), Frame(open.id, 800), Frame(closed.id, 150),
        ))
        return LibraryState(
            sprites = listOf(open, closed, lookLeft, lookRight) + factory,
            animations = listOf(blink, look),
            playlist = listOf(
                PlaylistEntry.UserAnimation(blink.id),
                PlaylistEntry.UserAnimation(look.id),
                PlaylistEntry.FactoryImage(0),
                PlaylistEntry.FactoryAnimation(-1),
            ),
        )
    }

    companion object {
        private const val TAG = "Library"
        val EMPTY_SPRITE = Sprite()
    }
}
