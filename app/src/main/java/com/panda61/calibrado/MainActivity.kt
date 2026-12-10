package com.panda61.calibrado

import android.app.*
import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.widget.*
import java.io.File
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var engine: SynthEngine
    private lateinit var statusText: TextView
    private lateinit var sfLabel: TextView
    private lateinit var maxVelLabel: TextView
    private val slotButtons = mutableListOf<Button>()
    private var activeSlot = 0
    private val slotPrograms = IntArray(8) { it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("panda_prefs", Context.MODE_PRIVATE)
        for (i in 0 until 8) slotPrograms[i] = prefs.getInt("slot_prog_$i", i)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(36, 40, 36, 36); setBackgroundColor(Color.parseColor("#121212"))
        }
        val title = TextView(this).apply {
            text = "Panda 61 Synth v2.0"; textSize = 20f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        }
        statusText = TextView(this).apply {
            text = "Buscando teclado WORLDE..."; textSize = 13f; setTextColor(Color.parseColor("#00E676")); setPadding(0, 8, 0, 12)
        }
        val btnLoadSf = Button(this).apply {
            text = "CARGAR SOUNDFONT (.SF2)"; setBackgroundColor(Color.parseColor("#1976D2")); setTextColor(Color.WHITE)
            setOnClickListener {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }, 777)
            }
        }
        sfLabel = TextView(this).apply {
            text = "Sin SoundFont cargado"; textSize = 12f; setTextColor(Color.parseColor("#FFD54F")); setPadding(0, 8, 0, 14)
        }
        val gridTitle = TextView(this).apply {
            text = "8 SONIDOS (Toque = Activar | Mantener = # Programa):"; textSize = 12f; setTextColor(Color.WHITE); setPadding(0, 4, 0, 8)
        }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 8) {
            val btn = Button(this).apply {
                text = "S${i + 1}\nP:${slotPrograms[i]}"; textSize = 13f; setTextColor(Color.WHITE)
                setOnClickListener { selectSlot(i) }
                setOnLongClickListener { editSlotProgram(i, prefs); true }
            }
            val lp = LinearLayout.LayoutParams(0, 135, 1f).apply { setMargins(6, 6, 6, 6) }
            slotButtons.add(btn)
            if (i < 4) row1.addView(btn, lp) else row2.addView(btn, lp)
        }

        engine = SynthEngine(this) { msg -> runOnUiThread { statusText.text = msg } }.apply {
            maxBlackVel = prefs.getInt("max_vel", 112)
            calActive = prefs.getBoolean("cal_active", true)
        }

        val switchCal = Switch(this).apply {
            text = "Calibracion Teclas Negras Activa"; isChecked = engine.calActive; setTextColor(Color.WHITE); textSize = 15f; setPadding(0, 16, 0, 4)
            setOnCheckedChangeListener { _, c -> engine.calActive = c; prefs.edit().putBoolean("cal_active", c).apply() }
        }
        maxVelLabel = TextView(this).apply {
            text = "Fuerza Teclas Negras: ${engine.maxBlackVel} (${((engine.maxBlackVel / 127.0) * 100).roundToInt()}%)"; setTextColor(Color.parseColor("#B0BEC5")); setPadding(0, 8, 0, 4)
        }
        val seekBar = SeekBar(this).apply {
            max = 127; progress = engine.maxBlackVel
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    engine.maxBlackVel = p.coerceAtLeast(1)
                    maxVelLabel.text = "Fuerza Teclas Negras: ${engine.maxBlackVel} (${((engine.maxBlackVel / 127.0) * 100).roundToInt()}%)"
                    prefs.edit().putInt("max_vel", engine.maxBlackVel).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val btnScan = Button(this).apply { text = "Reconectar Teclado USB"; setOnClickListener { engine.scanUsb() } }

        root.addView(title); root.addView(statusText); root.addView(btnLoadSf); root.addView(sfLabel)
        root.addView(gridTitle); root.addView(row1); root.addView(row2)
        root.addView(switchCal); root.addView(maxVelLabel); root.addView(seekBar); root.addView(btnScan)
        setContentView(root)

        val err = engine.startAudio()
        if (err != null) sfLabel.text = "Error audio: $err"
        val savedSf = File(filesDir, "current.sf2")
        if (savedSf.exists()) loadSf(savedSf.absolutePath, prefs.getString("sf_name", "SoundFont") ?: "SoundFont")
        updateSlotColors()
        engine.scanUsb()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 777 && res == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            sfLabel.text = "Cargando SoundFont..."
            Thread {
                try {
                    val dest = File(filesDir, "current.sf2")
                    contentResolver.openInputStream(uri)?.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "SoundFont.sf2"
                    getSharedPreferences("panda_prefs", Context.MODE_PRIVATE).edit().putString("sf_name", name).apply()
                    runOnUiThread { loadSf(dest.absolutePath, name) }
                } catch (e: Exception) { runOnUiThread { sfLabel.text = "Error SF2: ${e.message}" } }
            }.start()
        }
    }

    private fun loadSf(path: String, name: String) {
        if ((engine.synth?.loadSoundFont(path) ?: -1) >= 0) {
            sfLabel.text = "SF2 Activo: $name"; sfLabel.setTextColor(Color.parseColor("#00E676")); selectSlot(activeSlot)
        } else { sfLabel.text = "Archivo .sf2 no valido"; sfLabel.setTextColor(Color.parseColor("#FF5252")) }
    }

    private fun selectSlot(i: Int) { activeSlot = i; engine.synth?.programChange(0, slotPrograms[i]); updateSlotColors() }

    private fun editSlotProgram(i: Int, prefs: SharedPreferences) {
        val inp = EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(slotPrograms[i].toString()) }
        AlertDialog.Builder(this).setTitle("Sonido ${i + 1}: Programa (0-127)").setView(inp)
            .setPositiveButton("Guardar") { _, _ ->
                val n = (inp.text.toString().toIntOrNull() ?: 0).coerceIn(0, 127)
                slotPrograms[i] = n; prefs.edit().putInt("slot_prog_$i", n).apply()
                slotButtons[i].text = "S${i + 1}\nP:$n"; selectSlot(i)
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun updateSlotColors() {
        for (i in 0 until 8) slotButtons[i].setBackgroundColor(if (i == activeSlot) Color.parseColor("#00C853") else Color.parseColor("#37474F"))
    }

    override fun onDestroy() { engine.release(); super.onDestroy() }
}
