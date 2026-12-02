package dev.ledglasses.protocol

import dev.ledglasses.BuildConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ProtocolTest {

    /** Paquetes capturados por BLE a las gafas reales (fotograma "ojos abiertos"). */
    private val capturedEyesOpen = listOf(
        "d167d9e43af86332426cd11960ce2d33", // DATS tipo 2, 72 bytes → característica 9600
        "d7dd496baf21bbec7d190db19dfb1369", // trozos → característica 960a
        "0b9be778358606a9841eb5e77856a6ed",
        "a1b74a577b6e294ec338b09ba82711ed",
        "4fe234bd3572385c1d175f283d6b3893",
        "24c17c30c0986c1ad608b98e0bd00815",
        "8ac86ae07a1436224437d4d2c1cf4503", // DATCP → característica 9600
    )

    private fun cryptoOrSkip(): GlassesCrypto {
        val crypto = GlassesCrypto.fromHex(BuildConfig.GLASSES_AES_KEY)
        assumeTrue("Sin clave AES en secrets.properties: test omitido", crypto != null)
        return crypto!!
    }

    @Test
    fun commandFormat() {
        assertEquals("054c45444f4e" + "00".repeat(10), Commands.ledOn().toHex())
        assertEquals("064c4947485432" + "00".repeat(9), Commands.brightness(50).toHex())
        assertEquals("05414e494d16" + "00".repeat(10), Commands.factoryAnimation(2).toHex())
        assertEquals("0744415453020048" + "00".repeat(8), Commands.dataStart(2, 72).toHex())
    }

    @Test
    fun chunking() {
        val chunks = Commands.dataChunks(ByteArray(72) { it.toByte() })
        assertEquals(listOf(15, 15, 15, 15, 12), chunks.map { it[0].toInt() })
        assertEquals(15, chunks[1][1].toInt())
        assertTrue(chunks.all { it.size == 16 })
    }

    @Test
    fun spriteRoundTrip() {
        for (sprite in Presets.factoryImages + Presets.eyesOpen + Presets.eyesClosed) {
            assertEquals(sprite, Sprite.decode(sprite.encode()))
            assertEquals(sprite, Sprite.fromDigits(sprite.toDigits()))
        }
        assertEquals(11, Presets.factoryImages.size)
    }

    @Test
    fun spriteTransforms() {
        val s = Sprite().with(0, 0, 3)
        assertEquals(3, s.shifted(1, 0)[1, 0])
        assertEquals(3, s.shifted(-1, 0)[Sprite.WIDTH - 1, 0])
        assertEquals(3, s.mirrored()[Sprite.WIDTH - 1, 0])
        assertEquals(0, s.inverted()[0, 0])
        assertEquals(3, s.inverted()[5, 5])
    }

    @Test
    fun capturedPacketsDecryptToProtocol() {
        val crypto = cryptoOrSkip()
        val plain = capturedEyesOpen.map { crypto.decrypt(hexToBytes(it)) }
        assertArrayEquals(Commands.dataStart(Commands.DATA_TYPE_IMAGE, 72), plain.first())
        assertArrayEquals(Commands.dataEnd(), plain.last())
    }

    @Test
    fun encodingMatchesCapture() {
        val crypto = cryptoOrSkip()
        val packets = listOf(Commands.dataStart(Commands.DATA_TYPE_IMAGE, Sprite.ENCODED_SIZE)) +
            Commands.dataChunks(Presets.eyesOpen.encode()) +
            listOf(Commands.dataEnd())
        assertEquals(capturedEyesOpen, packets.map { crypto.encrypt(it).toHex() })
    }

    @Test
    fun replies() {
        val ok = Commands.command("DATSOK")
        assertTrue(Replies.isDataStartOk(ok))
        assertTrue(Replies.isDataEndOk(Commands.command("DATCPOK")))
        assertTrue(Replies.isError(Commands.command("ERROR")))
    }
}
