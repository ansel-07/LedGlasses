package dev.ledglasses.player

import android.content.Context
import android.os.PowerManager

/**
 * Wakelock parcial (CPU despierta, pantalla apagada) solo mientras hace falta temporizar:
 * fotogramas de una animación o el ciclado automático. Siempre con tiempo de expiración,
 * así que si algo se cuelga no se queda la CPU despierta para siempre.
 */
class WakeControl(context: Context) {
    private val lock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LedGlasses:player")
        .apply { setReferenceCounted(false) }

    fun keepAwake(ms: Long) = lock.acquire(ms)

    fun release() {
        if (lock.isHeld) lock.release()
    }
}
