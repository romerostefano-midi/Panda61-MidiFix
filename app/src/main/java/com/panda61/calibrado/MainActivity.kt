package com.panda61.calibrado

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.midi.*
import android.os.*
import android.view.Gravity
import android.widget.*
import kotlin.math.roundToInt

class PandaMidiDeviceService : MidiDeviceService() {
    companion object {
        var instance: PandaMidiDeviceService? = null
        var virtualOutputReceiver: MidiReceiver? = null
        fun sendToVirtualOutput(msg: ByteArray, offset: Int, count: Int, ts: Long) {
            try {
                val r = virtualOutputReceiver ?: instance?.outputPortReceivers?.firstOrNull()
                if (r != null) {
                    virtualOutputReceiver = r
                    r.send(msg, offset, count, ts)
                }
            } catch (_: Exception) {}
        }
    }
    override fun onCreate() {
        super.onCreate()
        instance = this
        virtualOutputReceiver = outputPortReceivers.firstOrNull()
    }
    override fun onGetInputPortReceivers(): Array<MidiReceiver> = emptyArray()
    override fun onDeviceStatusChanged(status: MidiDeviceStatus) {
        super.onDeviceStatusChanged(status)
        virtualOutputReceiver = outputPortReceivers.firstOrNull()
    }
    override fun onDestroy() {
        instance = null; virtualOutputReceiver = null; super.onDestroy()
    }
}

class MainActivity : Activity() {
    private var midiManager: MidiManager? = null
    private var openInputDevice: MidiDevice? = null
    private var openOutputPort: MidiOutputPort? = null
    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var maxVelLabel: TextView
    private var blackKeyMaxVelocity = 112
    private var isCalibrationActive = true
    private val blackKeysSet = setOf(37,39,42,44,46,49,51,54,56,58,61,63,66,68,70,73,75,78,80,82,85,87,90,92,94)
    private val logLines = ArrayDeque<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("panda_prefs", Context.MODE_PRIVATE)
        blackKeyMaxVelocity = prefs.getInt("max_vel", 112)
        isCalibrationActive = prefs.getBoolean("cal_active", true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(45, 60, 45, 45); setBackgroundColor(Color.parseColor("#121212"))
        }
        val title = TextView(this).apply {
            text = "Panda 61 Calibrado v1.1"; textSize = 22f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        }
        statusText = TextView(this).apply {
            text = "Buscando teclado WORLDE..."; textSize = 14f; setTextColor(Color.parseColor("#00E676")); setPadding(0, 12, 0, 24)
        }
        val switchCal = Switch(this).apply {
            text = "Calibracion Teclas Negras Activa"; isChecked = isCalibrationActive; setTextColor(Color.WHITE); textSize = 16f
            setOnCheckedChangeListener { _, c -> isCalibrationActive = c; prefs.edit().putBoolean("cal_active", c).apply() }
        }
        val pct0 = ((blackKeyMaxVelocity / 127.0) * 100).roundToInt()
        maxVelLabel = TextView(this).apply {
            text = "Velocidad Maxima Teclas Negras: $blackKeyMaxVelocity ($pct0%)"; setTextColor(Color.parseColor("#B0BEC5")); setPadding(0, 24, 0, 8)
        }
        val seekBar = SeekBar(this).apply {
            max = 127; progress = blackKeyMaxVelocity
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    blackKeyMaxVelocity = p.coerceAtLeast(1)
                    val pct = ((blackKeyMaxVelocity / 127.0) * 100).roundToInt()
                    maxVelLabel.text = "Velocidad Maxima Teclas Negras: $blackKeyMaxVelocity ($pct%)"
                    prefs.edit().putInt("max_vel", blackKeyMaxVelocity).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val btnScan = Button(this).apply { text = "Reconectar Teclado USB"; setOnClickListener { scanAndConnect() } }
        val hint = TextView(this).apply {
            text = "En Audio Evolution Mobile selecciona entrada: 'Panda Calibrado'"; textSize = 12f; setTextColor(Color.parseColor("#FFD54F")); setPadding(0, 16, 0, 16)
        }
        logText = TextView(this).apply {
            text = "Monitor MIDI listo...\n"; textSize = 13f; typeface = Typeface.MONOSPACE; setTextColor(Color.parseColor("#06FF06")); setBackgroundColor(Color.BLACK); setPadding(20, 20, 20, 20); gravity = Gravity.TOP
        }
        root.addView(title); root.addView(statusText); root.addView(switchCal); root.addView(maxVelLabel); root.addView(seekBar); root.addView(btnScan); root.addView(hint)
        root.addView(ScrollView(this).apply { addView(logText) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        midiManager = getSystemService(Context.MIDI_SERVICE) as? MidiManager
        registerCallbacks(); scanAndConnect()
    }

    private fun getDevices(): List<MidiDeviceInfo> {
        val m = midiManager ?: return emptyList()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) m.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
        else @Suppress("DEPRECATION") m.devices.toList()
    }

    private fun registerCallbacks() {
        val m = midiManager ?: return
        val cb = object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(d: MidiDeviceInfo) { scanAndConnect() }
            override fun onDeviceRemoved(d: MidiDeviceInfo) { runOnUiThread { statusText.text = "Teclado desconectado."; statusText.setTextColor(Color.parseColor("#FF5252")) } }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) m.registerDeviceCallback(MidiManager.TRANSPORT_MIDI_BYTE_STREAM, mainExecutor, cb)
        else @Suppress("DEPRECATION") m.registerDeviceCallback(cb, Handler(Looper.getMainLooper()))
    }

    private fun scanAndConnect() {
        val m = midiManager ?: return
        val devs = getDevices()
        val target = devs.firstOrNull { i ->
            val n = i.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: ""
            i.outputPortCount > 0 && !n.contains("Panda Calibrado", true) && n.contains("WORLDE", true)
        } ?: devs.firstOrNull { i ->
            val n = i.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: ""
            i.outputPortCount > 0 && !n.contains("Panda Calibrado", true)
        }
        if (target == null) {
            statusText.text = "Ningun teclado USB detectado. Conecta OTG y pulsa Reconectar."; statusText.setTextColor(Color.parseColor("#FFAB40")); return
        }
        val devName = target.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "Teclado MIDI"
        m.openDevice(target, { dev ->
            if (dev != null) {
                openOutputPort?.close(); openInputDevice?.close(); openInputDevice = dev
                val port = dev.openOutputPort(0); openOutputPort = port; port?.connect(CalibratedReceiver())
                runOnUiThread { statusText.text = "Conectado: $devName -> Panda Calibrado"; statusText.setTextColor(Color.parseColor("#00E676")) }
            }
        }, Handler(Looper.getMainLooper()))
    }

    inner class CalibratedReceiver : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, ts: Long) {
            val buf = msg.copyOfRange(offset, offset + count)
            if (buf.size >= 3) {
                val cmd = (buf[0].toInt() and 0xFF) and 0xF0
                val note = buf[1].toInt() and 0x7F
                val vel = buf[2].toInt() and 0x7F
                if (cmd == 0x90 && vel > 0) {
                    val isBlack = blackKeysSet.contains(note)
                    var finalVel = vel
                    if (isCalibrationActive && isBlack) {
                        finalVel = (1 + ((vel - 1) * (blackKeyMaxVelocity - 1)) / 126.0).roundToInt().coerceIn(1, 127)
                        buf[2] = finalVel.toByte()
                    }
                    addLog("${if (isBlack) "[NEGRA]" else "[BLANCA]"} Nota:$note | Ent:$vel -> Sal:$finalVel")
                }
            }
            PandaMidiDeviceService.sendToVirtualOutput(buf, 0, buf.size, ts)
        }
    }

    private fun addLog(line: String) {
        runOnUiThread { if (logLines.size >= 18) logLines.removeFirst(); logLines.addLast(line); logText.text = logLines.joinToString("\n") }
    }
    override fun onDestroy() { super.onDestroy(); openOutputPort?.close(); openInputDevice?.close() }
}
