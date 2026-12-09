package com.panda61.calibrado

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.midi.*
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class PandaMidiDeviceService : MidiDeviceService() {
    companion object {
        var virtualOutputReceiver: MidiReceiver? = null
    }

    override fun onGetInputPortReceivers(): Array<MidiReceiver> = emptyArray()

    override fun onDeviceStatusChanged(status: MidiDeviceStatus) {
        super.onDeviceStatusChanged(status)
        virtualOutputReceiver = getOutputPortReceivers().firstOrNull()
    }
}

class MainActivity : AppCompatActivity() {

    private lateinit var midiManager: MidiManager
    private var openInputDevice: MidiDevice? = null
    private var openOutputPort: MidiOutputPort? = null

    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var maxVelLabel: TextView
    private lateinit var maxVelSeekBar: SeekBar

    // Valor exacto de tu archivo .ini (112)
    private var blackKeyMaxVelocity = 112
    private var isCalibrationActive = true

    // Las 25 teclas negras exactas de tu .ini (notas 37 a 94)
    private val blackKeysSet = setOf(
        37, 39, 42, 44, 46,
        49, 51, 54, 56, 58,
        61, 63, 66, 68, 70,
        73, 75, 78, 80, 82,
        85, 87, 90, 92, 94
    )

    private val logLines = ArrayDeque<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val title = TextView(this).apply {
            text = "🎹 Panda 61 Calibrado"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        statusText = TextView(this).apply {
            text = "Buscando teclado WORLDE..."
            textSize = 14f
            setTextColor(Color.parseColor("#00E676"))
            setPadding(0, 12, 0, 24)
        }

        val switchCal = Switch(this).apply {
            text = "Calibración Teclas Negras Activa"
            isChecked = true
            setTextColor(Color.WHITE)
            textSize = 16f
            setOnCheckedChangeListener { _, isChecked ->
                isCalibrationActive = isChecked
            }
        }

        maxVelLabel = TextView(this).apply {
            text = "Velocidad Máxima Teclas Negras: 112 (88% - Igual a tu .ini)"
            setTextColor(Color.parseColor("#B0BEC5"))
            setPadding(0, 24, 0, 8)
        }

        maxVelSeekBar = SeekBar(this).apply {
            max = 127
            progress = 112
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    blackKeyMaxVelocity = progress.coerceAtLeast(1)
                    val pct = ((blackKeyMaxVelocity / 127.0) * 100).roundToInt()
                    maxVelLabel.text = "Velocidad Máxima Teclas Negras: $blackKeyMaxVelocity ($pct%)"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val btnScan = Button(this).apply {
            text = "Reconectar Teclado USB"
            setOnClickListener { scanAndConnectWorlde() }
        }

        val hint = TextView(this).apply {
            text = "En Audio Evolution Mobile selecciona entrada: 'Panda Calibrado'"
            textSize = 12f
            setTextColor(Color.parseColor("#FFD54F"))
            setPadding(0, 16, 0, 16)
        }

        logText = TextView(this).apply {
            text = "Monitor MIDI listo...\n"
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#06FF06"))
            setBackgroundColor(Color.BLACK)
            setPadding(20, 20, 20, 20)
            gravity = Gravity.TOP
        }

        val scrollView = ScrollView(this).apply {
            addView(logText)
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(switchCal)
        root.addView(maxVelLabel)
        root.addView(maxVelSeekBar)
        root.addView(btnScan)
        root.addView(hint)
        root.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        setContentView(root)

        midiManager = getSystemService(Context.MIDI_SERVICE) as MidiManager
        registerDeviceCallback()
        scanAndConnectWorlde()
    }

    private fun registerDeviceCallback() {
        midiManager.registerDeviceCallback(object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(device: MidiDeviceInfo) {
                scanAndConnectWorlde()
            }
            override fun onDeviceRemoved(device: MidiDeviceInfo) {
                runOnUiThread {
                    statusText.text = "Teclado desconectado. Conecta tu Panda 61 por OTG."
                    statusText.setTextColor(Color.parseColor("#FF5252"))
                }
            }
        }, Handler(Looper.getMainLooper()))
    }

    private fun scanAndConnectWorlde() {
        val devices = midiManager.devices
        val target = devices.firstOrNull { info ->
            val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: ""
            val product = info.properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT) ?: ""
            info.outputPortCount > 0 &&
                    !name.contains("Panda Calibrado", ignoreCase = true) &&
                    (name.contains("WORLDE", ignoreCase = true) ||
                     product.contains("WORLDE", ignoreCase = true) ||
                     product.contains("Panda", ignoreCase = true))
        } ?: devices.firstOrNull { info ->
            val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: ""
            info.outputPortCount > 0 && !name.contains("Panda Calibrado", ignoreCase = true)
        }

        if (target == null) {
            statusText.text = "Ningún teclado USB detectado. Conecta el OTG y pulsa Reconectar."
            statusText.setTextColor(Color.parseColor("#FFAB40"))
            return
        }

        val devName = target.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "Teclado MIDI"
        midiManager.openDevice(target, { device ->
            if (device != null) {
                openOutputPort?.close()
                openInputDevice?.close()
                openInputDevice = device
                val port = device.openOutputPort(0)
                openOutputPort = port
                port?.connect(CalibratedMidiReceiver())
                runOnUiThread {
                    statusText.text = "Conectado: $devName -> Panda Calibrado"
                    statusText.setTextColor(Color.parseColor("#00E676"))
                }
            }
        }, Handler(Looper.getMainLooper()))
    }

    inner class CalibratedMidiReceiver : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            val outBuffer = msg.copyOfRange(offset, offset + count)

            if (outBuffer.size >= 3) {
                val status = outBuffer[0].toInt() and 0xFF
                val command = status and 0xF0
                val note = outBuffer[1].toInt() and 0x7F
                val velocity = outBuffer[2].toInt() and 0x7F

                // Note On con velocity > 0
                if (command == 0x90 && velocity > 0) {
                    val isBlack = blackKeysSet.contains(note)
                    var finalVel = velocity

                    if (isCalibrationActive && isBlack) {
                        // Fórmula exacta de tu MIDI-OX Map: 1..127 -> 1..blackKeyMaxVelocity
                        finalVel = (1 + ((velocity - 1) * (blackKeyMaxVelocity - 1)) / 126.0)
                            .roundToInt()
                            .coerceIn(1, 127)
                        outBuffer[2] = finalVel.toByte()
                    }

                    val tag = if (isBlack) "[NEGRA]" else "[BLANCA]"
                    addLog("$tag Nota:$note | Ent:$velocity -> Sal:$finalVel")
                }
            }

            // Reenviar hacia Audio Evolution Mobile (Puerto Virtual)
            PandaMidiDeviceService.virtualOutputReceiver?.send(outBuffer, 0, outBuffer.size, timestamp)
        }
    }

    private fun addLog(line: String) {
        runOnUiThread {
            if (logLines.size >= 18) logLines.removeFirst()
            logLines.addLast(line)
            logText.text = logLines.joinToString("\n")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        openOutputPort?.close()
        openInputDevice?.close()
    }
}
