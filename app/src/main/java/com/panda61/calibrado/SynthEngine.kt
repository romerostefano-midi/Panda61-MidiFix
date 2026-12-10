package com.panda61.calibrado

import android.content.Context
import android.media.midi.*
import android.os.*
import kotlin.math.roundToInt

class SynthEngine(private val ctx: Context, private val onStatus: (String) -> Unit) {
    private var openDev: MidiDevice? = null
    private var openPort: MidiOutputPort? = null
    var maxBlackVel = 112
    var calActive = true
    private val blackKeys = setOf(37,39,42,44,46,49,51,54,56,58,61,63,66,68,70,73,75,78,80,82,85,87,90,92,94)

    companion object {
        init { System.loadLibrary("native-synth") }
    }

    external fun initFluid(): Boolean
    external fun loadSf2(path: String): Int
    external fun noteOn(ch: Int, key: Int, vel: Int)
    external fun noteOff(ch: Int, key: Int)
    external fun cc(ch: Int, ctrl: Int, valCc: Int)
    external fun progChange(ch: Int, prog: Int)
    external fun closeFluid()

    fun startAudio(): String? {
        return try {
            if (initFluid()) null else "No se pudo iniciar OpenSLES/FluidSynth"
        } catch (e: Throwable) { e.message }
    }

    fun scanUsb() {
        val m = ctx.getSystemService(Context.MIDI_SERVICE) as? MidiManager ?: return
        @Suppress("DEPRECATION")
        val devs = m.devices.toList()
        val target = devs.firstOrNull { it.outputPortCount > 0 && (it.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "").contains("WORLDE", true) }
            ?: devs.firstOrNull { it.outputPortCount > 0 }
        if (target == null) { onStatus("Conecta el Panda 61 por OTG y pulsa Reconectar."); return }
        val name = target.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "Teclado MIDI"
        m.openDevice(target, { dev ->
            if (dev != null) {
                openPort?.close(); openDev?.close(); openDev = dev
                val port = dev.openOutputPort(0); openPort = port
                port?.connect(object : MidiReceiver() {
                    override fun onSend(msg: ByteArray, off: Int, cnt: Int, ts: Long) {
                        val b = msg.copyOfRange(off, off + cnt)
                        if (b.size >= 3) {
                            val cmd = (b[0].toInt() and 0xFF) and 0xF0
                            val d1 = b[1].toInt() and 0x7F; val d2 = b[2].toInt() and 0x7F
                            if (cmd == 0x90 && d2 > 0) {
                                val v = if (calActive && blackKeys.contains(d1)) (1 + ((d2 - 1) * (maxBlackVel - 1)) / 126.0).roundToInt().coerceIn(1, 127) else d2
                                noteOn(0, d1, v)
                            } else if (cmd == 0x80 || (cmd == 0x90 && d2 == 0)) noteOff(0, d1)
                            else if (cmd == 0xB0) cc(0, d1, d2)
                        } else if (b.size >= 2 && ((b[0].toInt() and 0xFF) and 0xF0) == 0xC0) progChange(0, b[1].toInt() and 0x7F)
                    }
                })
                onStatus("Conectado: $name")
            }
        }, Handler(Looper.getMainLooper()))
    }

    fun release() { openPort?.close(); openDev?.close(); closeFluid() }
}
