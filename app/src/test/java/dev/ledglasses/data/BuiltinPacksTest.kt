package dev.ledglasses.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinPacksTest {
    @Test
    fun cosplayPackIsConsistent() {
        val pack = BuiltinPacks.cosplayEyes
        val ids = pack.sprites.map { it.id }
        assertEquals("ids de sprites únicos", ids.size, ids.toSet().size)
        for (a in pack.animations) {
            assertTrue("${a.name} sin fotogramas", a.frames.isNotEmpty())
            for (f in a.frames) assertTrue("${a.name} → sprite inexistente ${f.spriteId}", f.spriteId in ids)
        }
        assertEquals(listOf("Ojos normales", "Contento", "Sorpresa", "Modo killer"), pack.animations.map { it.name })
        assertFalse("el modo killer se queda fijo", pack.animations.first { it.name == "Modo killer" }.loop)
    }
}
