package dev.ledglasses.protocol

/**
 * Imagen de 24 × 9 LEDs. Cada píxel vale 0 (apagado) a 3 (máximo brillo):
 * las gafas son monocromas con tres niveles de intensidad.
 *
 * Inmutable: las operaciones devuelven un sprite nuevo.
 */
class Sprite private constructor(private val px: ByteArray) {

    constructor() : this(ByteArray(SIZE))

    operator fun get(x: Int, y: Int): Int = px[y * WIDTH + x].toInt()

    fun with(x: Int, y: Int, level: Int): Sprite {
        if (x !in 0 until WIDTH || y !in 0 until HEIGHT) return this
        val value = level.coerceIn(0, MAX_LEVEL)
        if (this[x, y] == value) return this
        return Sprite(px.copyOf().also { it[y * WIDTH + x] = value.toByte() })
    }

    val isEmpty: Boolean get() = px.all { it.toInt() == 0 }

    /** Desplaza con vuelta (lo que sale por un lado entra por el otro). */
    fun shifted(dx: Int, dy: Int): Sprite = map { x, y ->
        this[Math.floorMod(x - dx, WIDTH), Math.floorMod(y - dy, HEIGHT)]
    }

    fun mirrored(): Sprite = map { x, y -> this[WIDTH - 1 - x, y] }

    fun flipped(): Sprite = map { x, y -> this[x, HEIGHT - 1 - y] }

    /** 0↔3, 1↔2. */
    fun inverted(): Sprite = map { x, y -> MAX_LEVEL - this[x, y] }

    private inline fun map(f: (Int, Int) -> Int): Sprite =
        Sprite(ByteArray(SIZE) { i -> f(i % WIDTH, i / WIDTH).toByte() })

    /**
     * Formato de la transferencia DATS tipo 2 (72 bytes). Por cada columna, 3 bytes:
     * `[fila 0 (byte entero)] [filas 1–4, 2 bits cada una, MSB primero] [filas 5–8]`.
     * Ver `DiyAgreement.getDiyBytes0924()` en la app oficial.
     */
    fun encode(): ByteArray {
        val out = ByteArray(ENCODED_SIZE)
        for (c in 0 until WIDTH) {
            var high = 0
            var low = 0
            for (k in 0 until 4) {
                high = high or (this[c, 1 + k] shl (6 - 2 * k))
                low = low or (this[c, 5 + k] shl (6 - 2 * k))
            }
            out[c * 3] = this[c, 0].toByte()
            out[c * 3 + 1] = high.toByte()
            out[c * 3 + 2] = low.toByte()
        }
        return out
    }

    fun toDigits(): String = px.joinToString("") { it.toString() }

    override fun equals(other: Any?) = other is Sprite && px.contentEquals(other.px)
    override fun hashCode() = px.contentHashCode()
    override fun toString() = (0 until HEIGHT).joinToString("\n") { y ->
        (0 until WIDTH).joinToString("") { x -> " .o@"[this[x, y]].toString() }
    }

    companion object {
        const val WIDTH = 24
        const val HEIGHT = 9
        const val SIZE = WIDTH * HEIGHT
        const val MAX_LEVEL = 3
        const val ENCODED_SIZE = WIDTH * 3

        fun decode(bytes: ByteArray): Sprite {
            require(bytes.size == ENCODED_SIZE)
            val px = ByteArray(SIZE)
            for (c in 0 until WIDTH) {
                val b0 = bytes[c * 3].toInt() and 0xFF
                val b1 = bytes[c * 3 + 1].toInt() and 0xFF
                val b2 = bytes[c * 3 + 2].toInt() and 0xFF
                px[c] = (b0 and 3).toByte()
                for (k in 0 until 4) {
                    px[(1 + k) * WIDTH + c] = ((b1 shr (6 - 2 * k)) and 3).toByte()
                    px[(5 + k) * WIDTH + c] = ((b2 shr (6 - 2 * k)) and 3).toByte()
                }
            }
            return Sprite(px)
        }

        fun fromDigits(digits: String): Sprite {
            require(digits.length == SIZE) { "Se esperaban $SIZE dígitos" }
            return Sprite(ByteArray(SIZE) { (digits[it] - '0').coerceIn(0, MAX_LEVEL).toByte() })
        }
    }
}
