package dev.ledglasses.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class FoundDevice(val address: String, val name: String?, val rssi: Int, val isGlasses: Boolean)

/**
 * Búsqueda puntual de gafas (solo para elegirlas la primera vez).
 *
 * Las gafas anuncian "manufacturer data" con el identificador de fabricante 0x5254 (bytes "TR").
 * Con un ScanFilter el filtrado lo hace el chip Bluetooth y el móvil solo se despierta con
 * dispositivos que encajan. La búsqueda se para sola a los [TIMEOUT_MS].
 */
@SuppressLint("MissingPermission")
class GlassesScanner(context: Context) {
    private val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
    private val handler = Handler(Looper.getMainLooper())

    private val _results = MutableStateFlow<List<FoundDevice>>(emptyList())
    val results: StateFlow<List<FoundDevice>> = _results.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord
            val isGlasses = record?.getManufacturerSpecificData(MANUFACTURER_ID) != null
            val name = record?.deviceName ?: result.device.name
            if (!isGlasses && name.isNullOrBlank()) return
            val found = FoundDevice(result.device.address, name, result.rssi, isGlasses)
            _results.update { list ->
                (list.filterNot { it.address == found.address } + found)
                    .sortedWith(compareByDescending<FoundDevice> { it.isGlasses }.thenByDescending { it.rssi })
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _scanning.value = false
        }
    }

    fun start(showAll: Boolean) {
        val s = scanner ?: return
        stop()
        _results.value = emptyList()
        val filters = if (showAll) emptyList() else listOf(
            ScanFilter.Builder().setManufacturerData(MANUFACTURER_ID, ByteArray(0)).build()
        )
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        s.startScan(filters, settings, callback)
        _scanning.value = true
        handler.postDelayed(::stop, TIMEOUT_MS)
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        if (_scanning.value) scanner?.stopScan(callback)
        _scanning.value = false
    }

    companion object {
        const val MANUFACTURER_ID = 0x5254
        const val TIMEOUT_MS = 15_000L
    }
}
