package dev.ledglasses.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat
import dev.ledglasses.protocol.Commands
import dev.ledglasses.protocol.GlassesCrypto
import dev.ledglasses.protocol.Replies
import dev.ledglasses.protocol.Sprite
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Conexión BLE con las gafas.
 *
 * Decisiones para ahorrar batería:
 * - No escanea: conecta directamente a la dirección guardada. Si se pierde la conexión, abre la
 *   GATT con `autoConnect = true`, que deja al chip Bluetooth esperar a las gafas sin despertar al móvil.
 * - Prioridad de conexión LOW_POWER en reposo; BALANCED (o HIGH si se pide) solo durante animaciones.
 * - Una sola operación GATT en vuelo: cada escritura espera su callback antes de la siguiente.
 */
@SuppressLint("MissingPermission") // la UI no arranca la conexión sin BLUETOOTH_CONNECT
class BleGlassesLink(
    private val context: Context,
    private val crypto: GlassesCrypto?,
    private val tuning: () -> Tuning,
) : GlassesLink {

    data class Tuning(val chunkDelayMs: Long, val highPriorityWhenBusy: Boolean)

    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state.asStateFlow()

    @Volatile private var target: Target? = null
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var commandChar: BluetoothGattCharacteristic? = null
    @Volatile private var dataChar: BluetoothGattCharacteristic? = null
    @Volatile private var busy = false

    private val gattOp = Mutex()
    private val transfer = Mutex()
    @Volatile private var pending: CompletableDeferred<Int>? = null
    private val replies = Channel<ByteArray>(capacity = 32, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    private var reconnectJob: Job? = null
    private var receiverRegistered = false

    private data class Target(val address: String, val name: String)

    // ---- Conexión -------------------------------------------------------------------------

    fun connect(address: String, name: String) {
        target = Target(address, name)
        registerAdapterReceiver()
        open(autoConnect = false)
    }

    fun disconnect() {
        target = null
        reconnectJob?.cancel()
        unregisterAdapterReceiver()
        closeGatt()
        _state.value = LinkState.Idle
    }

    private fun open(autoConnect: Boolean) {
        val t = target ?: return
        closeGatt()
        val a = adapter
        if (a == null || !a.isEnabled) {
            _state.value = LinkState.Waiting
            return
        }
        _state.value = if (autoConnect) LinkState.Waiting else LinkState.Connecting
        val device = a.getRemoteDevice(t.address)
        gatt = device.connectGatt(context, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
        Log.i(TAG, "connectGatt(${t.address}, autoConnect=$autoConnect)")
    }

    private fun closeGatt() {
        pending?.complete(BluetoothGatt.GATT_FAILURE)
        commandChar = null
        dataChar = null
        gatt?.let {
            it.disconnect()
            it.close()
        }
        gatt = null
    }

    /** Tras una desconexión, esperar en segundo plano a que vuelvan las gafas. */
    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(1_000)
            open(autoConnect = true)
        }
    }

    private val adapterReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_ON -> if (target != null) scheduleReconnect()
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    closeGatt()
                    if (target != null) _state.value = LinkState.Waiting
                }
            }
        }
    }

    private fun registerAdapterReceiver() {
        if (receiverRegistered) return
        ContextCompat.registerReceiver(
            context, adapterReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun unregisterAdapterReceiver() {
        if (!receiverRegistered) return
        context.unregisterReceiver(adapterReceiver)
        receiverRegistered = false
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g != gatt) return
            Log.i(TAG, "estado=$newState status=$status")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                _state.value = LinkState.Connecting
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                closeGatt()
                if (target != null) {
                    _state.value = LinkState.Waiting
                    scheduleReconnect()
                } else {
                    _state.value = LinkState.Idle
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g != gatt) return
            val service = g.getService(SERVICE)
            val cmd = service?.getCharacteristic(CHAR_COMMAND)
            val data = service?.getCharacteristic(CHAR_DATA)
            val notify = service?.getCharacteristic(CHAR_NOTIFY)
            if (cmd == null || data == null || notify == null) {
                Log.w(TAG, "No es un dispositivo compatible (faltan características)")
                g.disconnect()
                return
            }
            commandChar = cmd
            dataChar = data
            scope.launch {
                enableNotifications(g, notify)
                applyPriority()
                _state.value = LinkState.Connected(target?.name ?: "Gafas")
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val k = crypto ?: return
            if (value.size != Commands.BLOCK) return
            val plain = k.decrypt(value)
            Log.d(TAG, "respuesta: ${Replies.text(plain)}")
            replies.trySend(plain)
        }
    }

    private suspend fun enableNotifications(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(c, true)
        val cccd = c.getDescriptor(CCCD) ?: return
        gattOp.withLock {
            val done = CompletableDeferred<Int>().also { pending = it }
            if (g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS) {
                withTimeoutOrNull(OP_TIMEOUT_MS) { done.await() }
            }
            pending = null
        }
    }

    // ---- Envío ----------------------------------------------------------------------------

    private suspend fun write(c: BluetoothGattCharacteristic?, plain: ByteArray): Boolean {
        val k = crypto ?: return false
        val ch = c ?: return false
        return gattOp.withLock {
            val g = gatt ?: return@withLock false
            val type = if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            }
            val done = CompletableDeferred<Int>().also { pending = it }
            val ok = g.writeCharacteristic(ch, k.encrypt(plain), type) == BluetoothStatusCodes.SUCCESS &&
                withTimeoutOrNull(OP_TIMEOUT_MS) { done.await() } == BluetoothGatt.GATT_SUCCESS
            pending = null
            ok
        }
    }

    override suspend fun send(command: ByteArray): Boolean = write(commandChar, command)

    /** Transferencia DATS → DATSOK → trozos → DATCP → DATCPOK. */
    override suspend fun sendSprite(sprite: Sprite): Boolean = transfer.withLock {
        if (state.value !is LinkState.Connected) return@withLock false
        val payload = sprite.encode()
        while (replies.tryReceive().isSuccess) Unit // descartar respuestas viejas

        if (!write(commandChar, Commands.dataStart(Commands.DATA_TYPE_IMAGE, payload.size))) return@withLock false
        if (awaitReply { Replies.isDataStartOk(it) } == null) {
            Log.w(TAG, "Sin DATSOK; se envían los datos igualmente")
        }
        val pause = tuning().chunkDelayMs
        for (chunk in Commands.dataChunks(payload)) {
            if (!write(dataChar, chunk)) return@withLock false
            if (pause > 0) delay(pause)
        }
        if (!write(commandChar, Commands.dataEnd())) return@withLock false
        awaitReply { Replies.isDataEndOk(it) } != null
    }

    private suspend fun awaitReply(match: (ByteArray) -> Boolean): ByteArray? =
        withTimeoutOrNull(REPLY_TIMEOUT_MS) {
            var found: ByteArray? = null
            while (found == null) {
                val r = replies.receive()
                if (match(r)) found = r else if (Replies.isError(r)) return@withTimeoutOrNull null
            }
            found
        }

    override fun setBusy(busy: Boolean) {
        if (this.busy == busy) return
        this.busy = busy
        applyPriority()
    }

    private fun applyPriority() {
        val priority = when {
            !busy -> BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER
            tuning().highPriorityWhenBusy -> BluetoothGatt.CONNECTION_PRIORITY_HIGH
            else -> BluetoothGatt.CONNECTION_PRIORITY_BALANCED
        }
        gatt?.requestConnectionPriority(priority)
    }

    companion object {
        private const val TAG = "BleGlassesLink"
        private const val OP_TIMEOUT_MS = 2_000L
        private const val REPLY_TIMEOUT_MS = 1_000L
        val SERVICE: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        val CHAR_COMMAND: UUID = UUID.fromString("d44bc439-abfd-45a2-b575-925416129600")
        val CHAR_DATA: UUID = UUID.fromString("d44bc439-abfd-45a2-b575-92541612960a")
        val CHAR_NOTIFY: UUID = UUID.fromString("d44bc439-abfd-45a2-b575-925416129601")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
