package com.homefilp.ui

import android.content.Context
import android.graphics.Typeface
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Un carattere che il blocco può usare per l'orologio. [key] è il nome nell'APK dell'Always On
 * Display ("assets/fonts/FrederickatheGreat-Regular.ttf") o un percorso di sistema.
 * [axes]: per ogni asse di variazione, minimo, predefinito e massimo.
 */
internal class ClockFont(val key: String, val typeface: Typeface, val axes: Map<String, FloatArray>) {
    val hasWeight get() = "wght" in axes
    /** L'asse dell'allungamento del carattere Stretch (`HEGT`, 1–1000). */
    val hasHeight get() = "HEGT" in axes

    val weightRange: ClosedFloatingPointRange<Float>?
        get() = axes["wght"]?.let { it[0]..it[2] }

    /** Variazioni da impostare sul Paint; null se il carattere non ha né peso né allungamento. */
    fun variation(weight: Float?, hegt: Float): String? {
        val parts = ArrayList<String>()
        if (hasWeight && weight != null) parts += "'wght' %.1f".format(Locale.ROOT, weight)
        if (hasHeight) parts += "'HEGT' %.1f".format(Locale.ROOT, hegt)
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    val name: String get() = key.substringAfterLast('/')
}

/**
 * Tutti i caratteri degli orologi di One UI: quelli nell'APK dell'Always On Display (assets e
 * risorse, anche con nomi offuscati) più One UI Sans di sistema. Vengono copiati una volta nella
 * cache dell'app, per poterli aprire come file, e ricopiati quando l'APK si aggiorna.
 */
internal object ClockFonts {
    private const val TAG = "HomeFilp/Lock"
    private const val AOD_PACKAGE = "com.samsung.android.app.aodservice"
    const val STRETCH_KEY = "assets/fonts/9_One_Stretch_Clock_H.ttf"
    /** Identico a [STRETCH_KEY] con `HEGT` 1: lo si salta, altrimenti i due pareggiano. */
    private const val STRETCH_PLAIN = "assets/fonts/9_One_Stretch_Clock.ttf"
    private const val SYSTEM_SANS = "/system/fonts/OneUISans-VF.ttf"

    @Volatile private var cached: List<ClockFont>? = null

    fun all(context: Context): List<ClockFont> = cached ?: synchronized(this) {
        cached ?: load(context.applicationContext).also { cached = it }
    }

    fun get(context: Context, key: String): ClockFont? =
        all(context).firstOrNull { it.key == key } ?: all(context).firstOrNull { it.key == STRETCH_KEY }

    private fun load(context: Context): List<ClockFont> {
        val fonts = ArrayList<ClockFont>()
        try {
            val info = context.packageManager.getPackageInfo(AOD_PACKAGE, 0)
            val dir = File(context.cacheDir, "clock_fonts/${info.lastUpdateTime}")
            if (!dir.exists()) {
                File(context.cacheDir, "clock_fonts").deleteRecursively()
                dir.mkdirs()
            }
            ZipFile(info.applicationInfo!!.sourceDir).use { zip ->
                for (entry in zip.entries()) {
                    val n = entry.name
                    if (!n.endsWith(".ttf", true) && !n.endsWith(".otf", true)) continue
                    if (n == STRETCH_PLAIN) continue
                    val file = File(dir, n.replace('/', '_'))
                    if (!file.exists()) zip.getInputStream(entry).use { input -> file.outputStream().use { input.copyTo(it) } }
                    open(n, file)?.let(fonts::add)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Caratteri dell'Always On Display non leggibili", e)
        }
        open(SYSTEM_SANS, File(SYSTEM_SANS))?.let(fonts::add)
        // Lo Stretch per primo: a parità di scarto vince il carattere predefinito di One UI.
        fonts.sortBy { if (it.key == STRETCH_KEY) 0 else 1 }
        Log.i(TAG, "Caratteri dell'orologio: ${fonts.size}")
        return fonts
    }

    private fun open(key: String, file: File): ClockFont? = try {
        val bytes = file.readBytes()
        ClockFont(key, Typeface.Builder(file).build(), axes(bytes))
    } catch (e: Exception) {
        Log.w(TAG, "Carattere $key non leggibile", e)
        null
    }

    /** Assi di variazione dalla tabella `fvar` del file (vuoto se il carattere non è variabile). */
    private fun axes(bytes: ByteArray): Map<String, FloatArray> {
        val b = ByteBuffer.wrap(bytes)
        if (bytes.size < 12) return emptyMap()
        val tables = b.getShort(4).toInt() and 0xFFFF
        for (i in 0 until tables) {
            val rec = 12 + 16 * i
            if (rec + 16 > bytes.size) break
            val tag = String(bytes, rec, 4, Charsets.US_ASCII)
            if (tag != "fvar") continue
            val fvar = b.getInt(rec + 8)
            val axesOffset = b.getShort(fvar + 4).toInt() and 0xFFFF
            val count = b.getShort(fvar + 8).toInt() and 0xFFFF
            val size = b.getShort(fvar + 10).toInt() and 0xFFFF
            val out = LinkedHashMap<String, FloatArray>()
            for (a in 0 until count) {
                val p = fvar + axesOffset + a * size
                val axisTag = String(bytes, p, 4, Charsets.US_ASCII)
                fun fixed(o: Int) = b.getInt(p + o) / 65536f
                out[axisTag] = floatArrayOf(fixed(4), fixed(8), fixed(12))
            }
            return out
        }
        return emptyMap()
    }
}
