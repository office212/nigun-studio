package studio.nigun.midi

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelUuid
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import studio.nigun.StudioViewModel

/**
 * Hardware MIDI input (android.media.midi): USB keyboards are opened as soon as they are plugged
 * in; Bluetooth LE MIDI devices are found with a 10 s scan and opened on request. Every output
 * port of every device is parsed and played on the selected track through the view model.
 */
class MidiInput(private val app: Application, private val vm: StudioViewModel) {
    enum class Transport { USB, BLUETOOTH, VIRTUAL }
    enum class Status { CONNECTING, CONNECTED, FAILED }
    data class Device(val key: String, val name: String, val transport: Transport, val ports: Int, val status: Status)
    data class Found(val address: String, val name: String)

    val supported: Boolean = app.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)
    private val manager: MidiManager? = if (supported) app.getSystemService(Context.MIDI_SERVICE) as? MidiManager else null
    private val thread = HandlerThread("nigun-midi").apply { start() }
    private val handler = Handler(thread.looper)

    private val _devices = MutableStateFlow<List<Device>>(emptyList())
    val devices: StateFlow<List<Device>> = _devices
    /** Counts received note-ons, so the UI can show activity. */
    private val _notes = MutableStateFlow(0)
    val notesReceived: StateFlow<Int> = _notes

    private val open = ConcurrentHashMap<Int, Pair<MidiDevice, List<MidiOutputPort>>>()
    private val pendingBt = ConcurrentHashMap.newKeySet<String>()
    private val state = ConcurrentHashMap<String, Device>()

    private val sink = object : MidiSink {
        // While the band runs or the Play screen is open (and the arranger reads chords), the keyboard is
        // the arranger's: keys below the split are chords, above it the Play screen's instrument.
        private fun toArranger(): Boolean {
            val a = vm.arranger.ui.value
            return a.chordMode != studio.nigun.arranger.ChordMode.OFF && (a.running != 0 || vm.ui.value.screen == studio.nigun.Screen.PLAY)
        }
        private val viaArranger = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
        override fun noteOn(note: Int, velocity: Float) {
            if (toArranger()) { viaArranger += note; vm.arranger.keyDown(note, velocity) } else vm.noteOn(note, velocity)
            _notes.value++
        }
        override fun noteOff(note: Int) { if (viaArranger.remove(note)) vm.arranger.keyUp(note) else vm.noteOff(note) }
        private val live = studio.nigun.arranger.ArrangerApi.LIVE_SLOT
        override fun bend(semitones: Float) = if (toArranger()) vm.audio.bend(live, semitones) else vm.liveBend(semitones)
        override fun mod(v: Float) = if (toArranger()) vm.audio.mod(live, v) else vm.liveMod(v)
        override fun sustain(on: Boolean) = if (toArranger()) vm.audio.sustain(live, on) else vm.liveSustain(on)
        override fun expression(v: Float) = if (toArranger()) vm.audio.expression(live, v) else vm.liveExpression(v)
    }

    init {
        manager?.let { m ->
            @Suppress("DEPRECATION")
            m.registerDeviceCallback(object : MidiManager.DeviceCallback() {
                override fun onDeviceAdded(info: MidiDeviceInfo) = handler.post { openInfo(info) }.let { }
                override fun onDeviceRemoved(info: MidiDeviceInfo) = handler.post { closeInfo(info) }.let { }
            }, handler)
            handler.post {
                @Suppress("DEPRECATION")
                m.devices.forEach { openInfo(it) }
            }
        }
    }

    private fun transportOf(info: MidiDeviceInfo) = when (info.type) {
        MidiDeviceInfo.TYPE_USB -> Transport.USB
        MidiDeviceInfo.TYPE_BLUETOOTH -> Transport.BLUETOOTH
        else -> Transport.VIRTUAL
    }
    private fun nameOf(info: MidiDeviceInfo): String {
        val p = info.properties
        return p.getString(MidiDeviceInfo.PROPERTY_NAME) ?: p.getString(MidiDeviceInfo.PROPERTY_PRODUCT)
            ?: p.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER) ?: "MIDI ${info.id}"
    }
    private fun btAddress(info: MidiDeviceInfo): String? = runCatching {
        @Suppress("DEPRECATION")
        (info.properties.getParcelable(MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE) as? BluetoothDevice)?.address
    }.getOrNull()

    private fun publish() { _devices.value = state.values.sortedBy { it.name } }

    private fun openInfo(info: MidiDeviceInfo) {
        val m = manager ?: return
        if (info.outputPortCount == 0 || open.containsKey(info.id)) return
        if (info.type == MidiDeviceInfo.TYPE_BLUETOOTH && btAddress(info)?.let { it in pendingBt } == true) return   // being opened by connectBluetooth
        val key = "id:${info.id}"
        state[key] = Device(key, nameOf(info), transportOf(info), info.outputPortCount, Status.CONNECTING); publish()
        m.openDevice(info, { dev ->
            if (dev == null) { state[key] = state[key]!!.copy(status = Status.FAILED); publish(); return@openDevice }
            attach(dev, key)
        }, handler)
    }

    private fun attach(dev: MidiDevice, key: String) {
        val info = dev.info
        val ports = (0 until info.outputPortCount).mapNotNull { i ->
            dev.openOutputPort(i)?.also { port ->
                val parser = MidiParser(sink)
                port.connect(object : MidiReceiver() {
                    override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) = parser.feed(msg, offset, count)
                })
            }
        }
        open[info.id] = dev to ports
        state.remove(key)
        val k = "id:${info.id}"
        state[k] = Device(k, nameOf(info), transportOf(info), info.outputPortCount, if (ports.isEmpty()) Status.FAILED else Status.CONNECTED)
        publish()
    }

    private fun closeInfo(info: MidiDeviceInfo) {
        open.remove(info.id)?.let { (dev, ports) -> ports.forEach { runCatching { it.close() } }; runCatching { dev.close() } }
        state.remove("id:${info.id}"); publish()
        vm.liveSustain(false)
    }

    /** Disconnects a device the user no longer wants (mostly Bluetooth, which otherwise stays connected). */
    fun disconnect(key: String) = handler.post {
        val id = key.removePrefix("id:").toIntOrNull()
        val entry = id?.let { open.remove(it) }
        entry?.let { (dev, ports) -> ports.forEach { runCatching { it.close() } }; runCatching { dev.close() } }
        state.remove(key); publish()
    }

    // ------------------------------------------------------------------ Bluetooth LE MIDI
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning
    private val _found = MutableStateFlow<List<Found>>(emptyList())
    val found: StateFlow<List<Found>> = _found
    private val btFound = HashMap<String, BluetoothDevice>()
    private var scanCb: ScanCallback? = null

    val bluetoothAvailable: Boolean get() = supported && app.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
        (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null
    val bluetoothOn: Boolean get() = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true

    /** Runtime permissions the scan needs on this Android version. */
    fun scanPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)

    /** Starts a 10 s scan for the BLE-MIDI service. Returns false when Bluetooth is off or unavailable. */
    @SuppressLint("MissingPermission")
    fun startScan(): Boolean {
        val scanner = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
            ?: return false
        stopScan()
        btFound.clear(); _found.value = emptyList()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                handler.post {
                    if (btFound.put(d.address, d) == null) {
                        val name = runCatching { d.name }.getOrNull() ?: result.scanRecord?.deviceName ?: d.address
                        _found.value = _found.value + Found(d.address, name)
                    }
                }
            }
            override fun onScanFailed(errorCode: Int) { _scanning.value = false }
        }
        scanCb = cb
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(BLE_MIDI_SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        return try {
            scanner.startScan(listOf(filter), settings, cb)
            _scanning.value = true
            handler.postDelayed({ stopScan() }, 10_000)
            true
        } catch (e: SecurityException) { scanCb = null; false }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        val cb = scanCb ?: return
        scanCb = null
        runCatching { (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.bluetoothLeScanner?.stopScan(cb) }
        _scanning.value = false
    }

    /** Opens a scanned BLE-MIDI device; it then appears in [devices]. */
    fun connectBluetooth(address: String) {
        val m = manager ?: return
        stopScan()
        handler.post {
            val d = btFound[address] ?: return@post
            val key = "bt:$address"
            pendingBt += address
            state[key] = Device(key, _found.value.firstOrNull { it.address == address }?.name ?: address, Transport.BLUETOOTH, 0, Status.CONNECTING)
            publish()
            try {
                m.openBluetoothDevice(d, { dev ->
                    pendingBt -= address
                    if (dev == null) { state[key] = state[key]!!.copy(status = Status.FAILED); publish() }
                    else if (open.containsKey(dev.info.id)) { runCatching { dev.close() }; state.remove(key); publish() }
                    else attach(dev, key)
                }, handler)
            } catch (e: SecurityException) {
                pendingBt -= address
                state[key] = state[key]!!.copy(status = Status.FAILED); publish()
            }
        }
    }

    companion object {
        val BLE_MIDI_SERVICE: java.util.UUID = java.util.UUID.fromString("03B80E5A-EDE8-4B33-A751-6CE34EC4C700")
    }
}
