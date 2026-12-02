package dev.ledglasses.protocol

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado de las gafas: cada paquete BLE es un único bloque de 16 bytes cifrado con
 * AES-128 (equivale a ECB sin relleno). Es lo que hace `libAES.so` en la app oficial.
 */
class GlassesCrypto(key: ByteArray) {
    init {
        require(key.size == 16) { "La clave AES debe tener 16 bytes" }
    }

    private val spec = SecretKeySpec(key, "AES")
    private val encryptor = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, spec) }
    private val decryptor = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.DECRYPT_MODE, spec) }

    @Synchronized
    fun encrypt(block: ByteArray): ByteArray {
        require(block.size == Commands.BLOCK)
        return encryptor.doFinal(block)
    }

    @Synchronized
    fun decrypt(block: ByteArray): ByteArray {
        require(block.size == Commands.BLOCK)
        return decryptor.doFinal(block)
    }

    companion object {
        /** Devuelve null si la clave falta o no tiene 32 caracteres hex. */
        fun fromHex(hex: String): GlassesCrypto? =
            hex.trim().takeIf { it.length == 32 && it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }
                ?.let { GlassesCrypto(hexToBytes(it)) }
    }
}

fun hexToBytes(hex: String): ByteArray =
    ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
