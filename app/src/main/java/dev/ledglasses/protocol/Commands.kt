package dev.ledglasses.protocol

/**
 * Constructor de comandos (en claro, antes de cifrar).
 *
 * Formato: `[n] [nombre ASCII + argumentos (n bytes)] [ceros hasta 16]`.
 * Ejemplo: LEDON → `05 4C 45 44 4F 4E 00 …`.
 */
object Commands {
    const val BLOCK = 16
    const val CHUNK = 15

    const val DATA_TYPE_TEXT = 1
    const val DATA_TYPE_IMAGE = 2

    fun command(name: String, vararg args: Int): ByteArray {
        val body = name.toByteArray(Charsets.US_ASCII) + ByteArray(args.size) { args[it].toByte() }
        require(body.size <= CHUNK) { "Comando demasiado largo: $name" }
        return ByteArray(BLOCK).also {
            it[0] = body.size.toByte()
            body.copyInto(it, 1)
        }
    }

    fun ledOn() = command("LEDON")
    fun ledOff() = command("LEDOFF")

    /** Brillo 1–100 (la app oficial usa una barra de 0–100 y convierte 0 en 1). */
    fun brightness(level: Int) = command("LIGHT", level.coerceIn(1, 100))

    /** Imagen de fábrica, índice 0-based (0–10). */
    fun factoryImage(index: Int) = command("IMAG", index)

    /** Animación de fábrica, índice 0-based (0–9). El firmware las numera desde 20. */
    fun factoryAnimation(index: Int) = command("ANIM", 20 + index)

    /** Ciclar todas las animaciones de fábrica. */
    fun factoryAnimationLoop() = command("LOOA")

    /** Inicio de transferencia: tipo (1 texto, 2 imagen) y longitud en big-endian. */
    fun dataStart(type: Int, length: Int) = command("DATS", type, (length shr 8) and 0xFF, length and 0xFF)

    /** Fin de transferencia; las gafas responden DATCPOK. */
    fun dataEnd() = command("DATCP")

    /** Trocea los datos en paquetes `[nº bytes ≤ 15][datos]`. */
    fun dataChunks(payload: ByteArray): List<ByteArray> =
        (payload.indices step CHUNK).map { start ->
            val end = minOf(start + CHUNK, payload.size)
            ByteArray(BLOCK).also {
                it[0] = (end - start).toByte()
                payload.copyInto(it, 1, start, end)
            }
        }
}

/** Respuestas de las gafas por la característica notify (ya descifradas). */
object Replies {
    fun text(plain: ByteArray): String =
        String(plain, 1, plain.size - 1, Charsets.US_ASCII).trimEnd('\u0000')

    fun isDataStartOk(plain: ByteArray) = text(plain).startsWith("DATSOK")
    fun isDataEndOk(plain: ByteArray) = text(plain).startsWith("DATCPOK")
    fun isError(plain: ByteArray) = text(plain).startsWith("ERROR")
}
