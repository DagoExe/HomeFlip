package com.homefilp.ui

import android.content.Context
import android.graphics.Typeface
import android.text.format.DateFormat
import android.util.Log
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Impaginazione della schermata di blocco della FlexWindow, misurata sul blocco vero
 * ([LockLayoutSampler]). One UI la cambia con lo sfondo: con uno sfondo chiaro, per esempio,
 * l'orologio diventa più piccolo e più spesso, le prime cifre si allungano verso il basso (asse
 * `HEGT` del carattere Stretch, una per cifra), i widget scendono e diventano chiari.
 *
 * Misure in pixel dello schermo esterno (948×1048). La linea di base è la y su cui poggiano le
 * cifre non allungate; [clockX] e [dateX] sono l'origine del primo carattere (prima del margine
 * sinistro del glifo).
 */
internal class LockLayout(
    val clockSize: Float,
    /** Asse `wght` del carattere dell'orologio. */
    val clockWeight: Float,
    val clockX: Float,
    val clockBaseline: Float,
    /** Asse `HEGT` per ogni carattere dell'ora, da sinistra ("1", "6", ":", "4", "5"). */
    val clockHegt: List<Float>,
    val dateSize: Float,
    val dateX: Float,
    val dateBaseline: Float,
    /** Bordo alto dei due widget (x 66 e 236, 140×140). */
    val widgetY: Float,
    /** Sfondo dei widget: lo sfondo sfocato trasformato così. */
    val widgetTone: Tone,
    /** Sfondo del cerchio della fotocamera; null: colore pieno. */
    val shortcutTone: Tone?,
    /** I due widget sotto l'orologio; con alcuni stili del blocco non ci sono. */
    val widgets: Boolean = true,
    /** Data con il mese abbreviato ("mar 8 dic") invece che intero. */
    val dateShort: Boolean = false,
    /** Meteo (icona e temperatura) in fondo alla riga della data, quando mancano i widget. */
    val dateWeather: Boolean = false,
    /** Icona del meteo riconosciuta nello scatto ([WeatherIcons]); null se non letta. */
    val weatherIcon: String? = null,
    /** Orologio e data centrati sullo schermo invece che allineati a [clockX] e [dateX]. */
    val centered: Boolean = false,
    /** Barra di stato scura (icone e batteria grigio scuro), sugli sfondi chiari. */
    val statusDark: Boolean = false,
    /** Carattere dell'orologio ([ClockFonts]); [clockWeight] vale solo se ha l'asse del peso. */
    val clockFont: String = ClockFonts.STRETCH_KEY,
    /**
     * Seconda riga dell'orologio, con gli stili che mettono le ore sopra i minuti; null: una riga
     * sola. La prima riga è in ([clockX], [clockBaseline]).
     */
    val secondLine: Line? = null,
) {
    fun hegt(index: Int): Float = clockHegt.getOrElse(index) { 1f }

    class Line(val x: Float, val baseline: Float)

    /** Le righe dell'orologio: "16:45", oppure "16" e "45" su due righe. */
    fun clockTexts(time: String): List<String> =
        if (secondLine == null) listOf(time) else listOf(time.substringBefore(':'), time.substringAfter(':'))

    val clockLines: List<Line> get() = listOfNotNull(Line(clockX, clockBaseline), secondLine)

    /**
     * Colore = colore dello sfondo sfocato × [gain] + [offset], per canale (R, G, B; offset in 0–255).
     * Con un guadagno sotto 1 e offset bassi lo sfondo si scurisce, con offset alti si schiarisce.
     */
    class Tone(val gain: FloatArray, val offset: FloatArray) {
        val filter: ColorFilter by lazy {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        gain[0], 0f, 0f, 0f, offset[0],
                        0f, gain[1], 0f, 0f, offset[1],
                        0f, 0f, gain[2], 0f, offset[2],
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }

        fun toJson(): JSONObject = JSONObject()
            .put("gain", JSONArray(gain.map { it.toDouble() }))
            .put("offset", JSONArray(offset.map { it.toDouble() }))

        override fun toString(): String =
            "×(%.2f %.2f %.2f) +(%.0f %.0f %.0f)".format(gain[0], gain[1], gain[2], offset[0], offset[1], offset[2])

        companion object {
            fun fromJson(o: JSONObject): Tone = Tone(o.getJSONArray("gain").floats(), o.getJSONArray("offset").floats())
        }
    }

    fun encode(): String = JSONObject()
        .put("clockSize", clockSize.toDouble())
        .put("clockWeight", clockWeight.toDouble())
        .put("clockX", clockX.toDouble())
        .put("clockBaseline", clockBaseline.toDouble())
        .put("clockHegt", JSONArray(clockHegt.map { it.toDouble() }))
        .put("dateSize", dateSize.toDouble())
        .put("dateX", dateX.toDouble())
        .put("dateBaseline", dateBaseline.toDouble())
        .put("widgetY", widgetY.toDouble())
        .put("widgetTone", widgetTone.toJson())
        .apply { shortcutTone?.let { put("shortcutTone", it.toJson()) } }
        .put("widgets", widgets)
        .put("dateShort", dateShort)
        .put("dateWeather", dateWeather)
        .apply { weatherIcon?.let { put("weatherIcon", it) } }
        .put("centered", centered)
        .put("statusDark", statusDark)
        .put("clockFont", clockFont)
        .apply { secondLine?.let { put("line2X", it.x.toDouble()); put("line2Baseline", it.baseline.toDouble()) } }
        .toString()

    override fun toString(): String =
        ("orologio %s %.1f px peso %.0f in (%.1f, %.1f)%s HEGT %s; data %.1f px in (%.1f, %.1f)%s%s; %s; fotocamera %s; " +
            "barra di stato %s%s").format(
            clockFont.substringAfterLast('/'), clockSize, clockWeight, clockX, clockBaseline,
            secondLine?.let { " e (%.1f, %.1f)".format(it.x, it.baseline) } ?: "",
            clockHegt.joinToString("/") { "%.0f".format(it) },
            dateSize, dateX, dateBaseline, if (dateShort) " breve" else "",
            if (dateWeather) " con meteo" + (weatherIcon?.let { " ($it)" } ?: "") else "",
            if (widgets) "widget y %.1f %s".format(widgetY, widgetTone) else "senza widget",
            shortcutTone ?: "colore pieno", if (statusDark) "scura" else "chiara", if (centered) "; centrati" else "",
        )

    companion object {
        private const val TAG = "HomeFilp/Lock"

        /**
         * Il blocco con lo sfondo scuro, misurato l'8/12/2026: orologio senza allungamenti, widget
         * scuri. Il peso 458 è anche quello dei log di System UI (`fixFontType ... 'wght' 458`).
         */
        val Default = LockLayout(
            clockSize = 221.6f,
            clockWeight = 458f,
            clockX = 61f,
            clockBaseline = 365.8f,
            clockHegt = emptyList(),
            dateSize = 49.6f,
            dateX = 61.6f,
            dateBaseline = 148.2f,
            widgetY = 407f,
            widgetTone = Tone(floatArrayOf(0.68f, 0.69f, 0.72f), floatArrayOf(8f, 9f, 9f)),
            shortcutTone = null,
        )

        fun decode(text: String): LockLayout? = try {
            val o = JSONObject(text)
            LockLayout(
                clockSize = o.getDouble("clockSize").toFloat(),
                clockWeight = o.getDouble("clockWeight").toFloat(),
                clockX = o.getDouble("clockX").toFloat(),
                clockBaseline = o.getDouble("clockBaseline").toFloat(),
                clockHegt = o.getJSONArray("clockHegt").floats().toList(),
                dateSize = o.getDouble("dateSize").toFloat(),
                dateX = o.getDouble("dateX").toFloat(),
                dateBaseline = o.getDouble("dateBaseline").toFloat(),
                widgetY = o.getDouble("widgetY").toFloat(),
                widgetTone = Tone.fromJson(o.getJSONObject("widgetTone")),
                shortcutTone = o.optJSONObject("shortcutTone")?.let(Tone::fromJson),
                widgets = o.optBoolean("widgets", true),
                dateShort = o.optBoolean("dateShort", false),
                dateWeather = o.optBoolean("dateWeather", false),
                weatherIcon = o.optString("weatherIcon").ifEmpty { null },
                centered = o.optBoolean("centered", false),
                statusDark = o.optBoolean("statusDark", false),
                clockFont = o.optString("clockFont", ClockFonts.STRETCH_KEY),
                secondLine = if (o.has("line2X")) {
                    Line(o.getDouble("line2X").toFloat(), o.getDouble("line2Baseline").toFloat())
                } else null,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Impaginazione salvata non leggibile", e)
            null
        }

        /** L'ora come la mostra il blocco ("16:45", o "4:45" col formato a 12 ore). */
        fun timeText(context: Context, now: LocalDateTime): String {
            val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
            return now.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        }

        /** La data come la mostra il blocco: "mar 8 dicembre", o "mar 8 dic" se [short], in minuscolo. */
        fun dateText(now: LocalDateTime, short: Boolean = false): String {
            val locale = Locale.getDefault()
            val pattern = if (short) "EEE d MMM" else "EEE d MMMM"
            return now.format(DateTimeFormatter.ofPattern(pattern, locale)).lowercase(locale)
        }

        /** Centro orizzontale dello schermo esterno, per orologio e data centrati. */
        const val CENTER_X = 474f

        /**
         * Meteo nella riga della data, in em della data, per la luna disegnata a mano quando le icone
         * vere ([WeatherIcons]) non sono leggibili: l'icona comincia 0,43 em dopo la fine del testo,
         * è larga 0,55 em ed è centrata 0,36 em sopra la linea di base; la temperatura parte 0,18 em
         * dopo l'icona.
         */
        const val WEATHER_GAP_EM = 0.43f
        const val WEATHER_ICON_EM = 0.55f
        const val WEATHER_ICON_RISE_EM = 0.36f
        const val WEATHER_TEXT_GAP_EM = 0.18f
    }
}

private fun JSONArray.floats(): FloatArray = FloatArray(length()) { getDouble(it).toFloat() }

/**
 * Caratteri del blocco vero senza variazioni impostate: chi li usa imposta `wght` (e `HEGT`
 * per l'orologio) sul `Paint`. Presi dal telefono, non copiati nell'app.
 */
internal class LockTypefaces private constructor(
    val clock: Typeface?,
    /** Già al peso [DATE_WEIGHT]: non impostare variazioni sul Paint. */
    val date: Typeface?,
) {
    companion object {
        private const val TAG = "HomeFilp/Lock"
        private const val AOD_PACKAGE = "com.samsung.android.app.aodservice"
        /** La versione "_H" ha anche l'asse dell'altezza (`HEGT`); con HEGT 1 è identica all'altra. */
        private const val CLOCK_ASSET = "fonts/9_One_Stretch_Clock_H.ttf"
        const val DATE_FILE = "/system/fonts/OneUISans-VF.ttf"
        const val DATE_WEIGHT = 650

        @Volatile private var cached: LockTypefaces? = null

        fun get(context: Context): LockTypefaces = cached ?: synchronized(this) {
            cached ?: load(context).also { cached = it }
        }

        private fun load(context: Context): LockTypefaces {
            val clock = try {
                val aod = context.createPackageContext(AOD_PACKAGE, 0)
                Typeface.Builder(aod.assets, CLOCK_ASSET).build()
            } catch (e: Exception) {
                Log.w(TAG, "Carattere dell'orologio non disponibile", e)
                null
            }
            // Il peso è già nel carattere: le variazioni impostate sul Paint su questo file non
            // hanno effetto (la data restava al peso predefinito, 400).
            val date = try {
                Typeface.Builder(File(DATE_FILE)).setFontVariationSettings(dateVariation()).build()
            } catch (e: Exception) {
                Log.w(TAG, "One UI Sans non disponibile", e)
                null
            }
            return LockTypefaces(clock, date)
        }

        fun clockVariation(weight: Float, hegt: Float) = "'wght' %.1f, 'HEGT' %.1f".format(Locale.ROOT, weight, hegt)
        fun dateVariation() = "'wght' $DATE_WEIGHT"
    }
}
