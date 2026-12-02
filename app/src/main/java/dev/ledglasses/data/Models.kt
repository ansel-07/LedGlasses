package dev.ledglasses.data

import dev.ledglasses.protocol.Sprite
import java.util.UUID

data class SpriteItem(val id: String, val name: String, val sprite: Sprite)

/** Fotograma de una animación: referencia a un sprite de la biblioteca y cuánto dura. */
data class Frame(val spriteId: String, val durationMs: Int)

/** loop = false → se reproduce una vez y se queda en el último fotograma. */
data class Animation(val id: String, val name: String, val frames: List<Frame>, val loop: Boolean = true)

/** Elemento de la lista de ciclado. */
sealed interface PlaylistEntry {
    data class UserSprite(val id: String) : PlaylistEntry
    data class UserAnimation(val id: String) : PlaylistEntry
    data class FactoryImage(val index: Int) : PlaylistEntry
    /** index = -1 → todas las animaciones de fábrica en bucle. */
    data class FactoryAnimation(val index: Int) : PlaylistEntry
}

data class Settings(
    val simulated: Boolean = false,
    val deviceAddress: String? = null,
    val deviceName: String? = null,
    val brightness: Int = 60,
    val autoCycle: Boolean = false,
    val cycleSeconds: Int = 30,
    val chunkDelayMs: Int = 30,
    val smoothAnimations: Boolean = false,
)

data class LibraryState(
    val sprites: List<SpriteItem> = emptyList(),
    val animations: List<Animation> = emptyList(),
    val playlist: List<PlaylistEntry> = emptyList(),
    val settings: Settings = Settings(),
    /** Packs integrados ya añadidos (para no volver a añadirlos si el usuario los borra). */
    val importedPacks: Set<String> = emptySet(),
) {
    fun sprite(id: String): SpriteItem? = sprites.firstOrNull { it.id == id }
    fun animation(id: String): Animation? = animations.firstOrNull { it.id == id }

    /** Fotogramas válidos (ignora los que apuntan a sprites borrados). */
    fun framesOf(animation: Animation): List<Pair<Sprite, Int>> =
        animation.frames.mapNotNull { f -> sprite(f.spriteId)?.let { it.sprite to f.durationMs } }
}

fun newId(): String = UUID.randomUUID().toString()
