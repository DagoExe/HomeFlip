package com.homefilp.ui

import android.app.WallpaperManager
import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Il "colore adattivo" di One UI per l'orologio della FlexWindow, rifatto come lo calcola il
 * sublauncher (`com.samsung.android.app.aodservice`, letto dal bytecode l'8/12/2026):
 *
 * - `SemWallpaperColors` dello sfondo della FlexWindow (`semGetWallpaperColors(17)`): il primo
 *   seed dà tinta e saturazione, la regione `LOCKSCREEN_BODY_TOP` (dove sta l'orologio) dà la
 *   luminosità dello sfondo sotto l'orologio;
 * - `AdaptiveTextColorCalculator.calcTextColor(seed, zona)`: tinta spostata con la tabella [HUES],
 *   saturazione +0,32, luminosità CIE L* obiettivo ricavata da quella della zona (sopra 76 il
 *   testo diventa scuro), poi la luminosità HSL che la raggiunge, cercata per dimezzamenti.
 *
 * Verificato contro i log di System UI su quattro casi (anche uno sfondo chiaro): stesso colore.
 */
object AdaptiveColor {
    private const val TAG = "HomeFilp/Lock"

    /** `which` di Samsung per lo sfondo della FlexWindow (FLAG_SYSTEM | 16). */
    private const val WHICH_COVER = 17

    /** Valore di `SemWallpaperColors.LOCKSCREEN_BODY_TOP`, se il campo non si legge. */
    private const val BODY_TOP_FALLBACK = 32L

    /** Luminosità L* della zona oltre la quale il testo diventa scuro ("base: 76"). */
    private const val BASE_L = 76.0
    private const val SAT_OFFSET = 0.32f

    /**
     * Tabella delle tinte di `aod.bj`: una tinta nel gruppo `from..to` viene portata nella stessa
     * posizione del gruppo indicato da `next`.
     */
    private class Hue(val from: Float, to: Float, val next: String) {
        val length = (to + 360f - from) % 360f
    }

    private val HUES = linkedMapOf(
        "RED" to Hue(352f, 22f, "ORANGE_BROWN"),
        "ORANGE_BROWN" to Hue(22f, 34f, "RED"),
        "ORANGE" to Hue(34f, 44f, "ORANGE_YELLOW"),
        "ORANGE_YELLOW" to Hue(44f, 52f, "ORANGE"),
        "YELLOW" to Hue(52f, 61f, "ORANGE_YELLOW"),
        "YELLOW_GREEN" to Hue(61f, 79f, "GREEN"),
        "GREEN" to Hue(79f, 134f, "YELLOW_GREEN"),
        "GREEN_CYAN" to Hue(134f, 168f, "GREEN"),
        "CYAN" to Hue(168f, 184f, "CYAN_BLUE"),
        "CYAN_BLUE" to Hue(184f, 194f, "CYAN"),
        "SKYBLUE" to Hue(194f, 201f, "DODGERBLUE"),
        "DODGERBLUE" to Hue(201f, 222f, "SKYBLUE"),
        "BLUE" to Hue(222f, 264f, "BLUE"),
        "BLUE_MAGENTA" to Hue(264f, 289f, "MAGENTA"),
        "MAGENTA" to Hue(289f, 314f, "BLUE_MAGENTA"),
        "MAGENTA_PINK" to Hue(314f, 329f, "PINK_RED"),
        "PINK" to Hue(329f, 345f, "MAGENTA"),
        "PINK_RED" to Hue(345f, 352f, "MAGENTA_PINK"),
    )

    /** Colore dell'orologio come lo calcola One UI per lo sfondo attuale; null se non leggibile. */
    fun load(context: Context): Color? = readWallpaperColors(context)?.let(::fromWallpaperColors)

    /**
     * Seed e colore della zona dell'orologio dello sfondo attuale (null se non leggibili):
     * identificano lo sfondo, e da loro dipende il colore adattivo.
     */
    fun wallpaperColors(context: Context): Pair<Int, Int>? = readWallpaperColors(context)

    fun fromWallpaperColors(colors: Pair<Int, Int>): Color {
        val (seed, area) = colors
        val color = calcTextColor(seed, area)
        Log.i(TAG, "Colore adattivo: seed #%06X, zona #%06X -> #%06X"
            .format(seed and 0xFFFFFF, area and 0xFFFFFF, color and 0xFFFFFF))
        return Color(color)
    }

    /** Primo seed e colore della regione dell'orologio, via reflection su `SemWallpaperColors`. */
    private fun readWallpaperColors(context: Context): Pair<Int, Int>? = try {
        val wm = WallpaperManager.getInstance(context)
        val colors = wm.javaClass.getMethod("semGetWallpaperColors", Int::class.javaPrimitiveType)
            .invoke(wm, WHICH_COVER) ?: error("nessun SemWallpaperColors")
        val cls = colors.javaClass
        val seeds = cls.getMethod("getSeedColors").invoke(colors) as? IntArray
        val region = runCatching { cls.getField("LOCKSCREEN_BODY_TOP").getLong(null) }
            .getOrDefault(BODY_TOP_FALLBACK)
        val item = cls.getMethod("get", Long::class.javaPrimitiveType).invoke(colors, region)
        val hsv = item?.javaClass?.getMethod("getHSV")?.invoke(item) as? FloatArray
        if (seeds == null || seeds.isEmpty() || hsv == null) {
            Log.w(TAG, "Colori dello sfondo incompleti: seed=${seeds?.size}, hsv=${hsv != null}")
            null
        } else {
            seeds[0] to android.graphics.Color.HSVToColor(hsv)
        }
    } catch (e: Throwable) {
        Log.w(TAG, "SemWallpaperColors non leggibile", e)
        null
    }

    /** `AdaptiveTextColorCalculator.calcTextColor(full, area)`. */
    internal fun calcTextColor(full: Int, area: Int): Int {
        val fullHsl = FloatArray(3).also { ColorUtils.colorToHSL(full, it) }
        val gray = fullHsl[1] <= 0.01f
        val hue = if (gray) 120f else fullHsl[0]
        val sat = if (gray) 0.05f else fullHsl[1]
        val satOffset = if (gray) 0f else SAT_OFFSET

        val areaL = lstar(area)
        val targetL = if (areaL > BASE_L) {
            max(30.0, (areaL - BASE_L) * 1.04167 + 30.0)
        } else {
            min(99.0, 0.342105 * areaL + 73.0)
        }

        val h = (mapHue(hue) + 360f) % 360f
        val s = (sat + satOffset).coerceIn(0f, 1f)
        val l = when (targetL) {
            0.0 -> 0.0
            100.0 -> 1.0
            else -> findLightness(h.toDouble(), s.toDouble(), targetL)
        }
        return ColorUtils.HSLToColor(floatArrayOf(h, s, l.toFloat()))
    }

    /** `aod.bj.a`: sposta la tinta nella stessa posizione del gruppo successivo. */
    private fun mapHue(hue: Float): Float {
        val wrapped = hue % 360f
        val group = HUES.values.firstOrNull { (wrapped - it.from + 360f) % 360f < it.length }
            ?: return hue
        val fraction = ((hue - group.from + 360f) % 360f) / group.length
        val next = HUES.getValue(group.next)
        return (fraction * next.length + next.from) % 360f
    }

    /**
     * Luminosità HSL che dà L* appena sotto [targetL]: parte da 1, scende di mezzo passo finché
     * è troppo chiara, poi dimezza il passo (come il ciclo del calcolatore di Samsung).
     */
    private fun findLightness(h: Double, s: Double, targetL: Double): Double {
        var l = 1.0
        var prev = 1.0
        var step = 0.5
        repeat(200) {
            val lightness = lstarOfHsl(h, s, l)
            when {
                lightness > targetL -> { prev = l; l -= step }
                targetL - lightness > 0.001 -> { step = (prev - l) / 2; l = prev - step }
                else -> return l
            }
        }
        return l
    }

    private fun lstarOfHsl(h: Double, s: Double, l: Double): Double {
        val c = (1 - abs(2 * l - 1)) * s
        val x = c * (1 - abs((h / 60) % 2 - 1))
        val m = l - c / 2
        val (r, g, b) = when ((h / 60).toInt()) {
            0 -> Triple(c, x, 0.0)
            1 -> Triple(x, c, 0.0)
            2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c)
            4 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        return lstar(r + m, g + m, b + m)
    }

    private fun lstar(color: Int): Double = lstar(
        ((color shr 16) and 0xFF) / 255.0,
        ((color shr 8) and 0xFF) / 255.0,
        (color and 0xFF) / 255.0,
    )

    /** Luminosità CIE L* di un colore sRGB (componenti 0..1). */
    private fun lstar(r: Double, g: Double, b: Double): Double {
        val y = 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
        val f = if (y > 0.008856) cbrt(y) else 7.787 * y + 16.0 / 116.0
        return max(0.0, 116 * f - 16)
    }

    private fun linear(v: Double): Double =
        if (v < 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
}
