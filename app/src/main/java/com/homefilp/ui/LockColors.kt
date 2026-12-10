package com.homefilp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import android.graphics.Color as AndroidColor

/**
 * Colori di orologio, data e widget del blocco, ricavati dallo sfondo della FlexWindow come fa
 * One UI con il "colore adattivo" (`lock_adaptive_color_sub=1`).
 *
 * One UI calcola un colore base (nei log di System UI: `setColorThemeAdaptiveColorInternal :
 * colorThemeColor = #ffa1cbdf`) e da quello tinge orologio, data e icone. Il valore non è
 * leggibile da un'app, quindi lo ricalcoliamo con lo stesso algoritmo ([AdaptiveColor]). Gli altri
 * colori sono scostamenti fissi da quella base, misurati sul blocco vero: con lo sfondo dell'8/12/2026
 * danno esattamente i colori misurati.
 */
internal class LockColors(
    /** Sfumatura orizzontale da sinistra a destra. */
    val clock: List<Color>,
    val date: List<Color>,
    val weather: Color,
    val puzzle: Color,
    /**
     * Orologio "a vetro": riempito con lo sfondo molto sfocato ([CoverWallpaper.blurGlass])
     * ricolorato con questa matrice (3 righe R, G, B di 4 valori: coefficienti di R, G, B e
     * offset in 0–255). Null: colori pieni di [clock].
     */
    val clockGlass: FloatArray? = null,
    /** Come [clockGlass], per la data. */
    val dateGlass: FloatArray? = null,
) {
    /**
     * Testo per salvarli: i colori in esadecimale, separati da virgole; poi, se ci sono, le matrici
     * del vetro dopo un ";" ("-" se manca).
     */
    fun encode(): String = (clock + date + weather + puzzle)
        .joinToString(",") { "%08X".format(it.toArgb()) } +
        if (clockGlass == null && dateGlass == null) "" else ";" + glassText(clockGlass) + ";" + glassText(dateGlass)

    override fun toString(): String = encode()

    companion object {
        fun decode(text: String): LockColors? {
            val parts = text.split(";")
            val c = parts[0].split(",").mapNotNull { it.toLongOrNull(16)?.let { v -> Color(v.toInt()) } }
            if (c.size != 6) return null
            return LockColors(
                clock = c.subList(0, 2), date = c.subList(2, 4), weather = c[4], puzzle = c[5],
                clockGlass = parts.getOrNull(1)?.let(::parseGlass),
                dateGlass = parts.getOrNull(2)?.let(::parseGlass),
            )
        }

        private fun glassText(m: FloatArray?): String =
            m?.joinToString(" ") { java.lang.String.format(java.util.Locale.ROOT, "%.4f", it) } ?: "-"

        private fun parseGlass(text: String): FloatArray? =
            text.split(" ").mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 12 }?.toFloatArray()

        /** Colore base di One UI con lo sfondo su cui sono state prese le misure. */
        private val ReferenceBase = Color(0xFFA1CBDF)

        /** Colori misurati sul blocco vero con quello sfondo. */
        val Measured = LockColors(
            clock = listOf(Color(0xFF9AB4C4), Color(0xFF75A3C6)),
            date = listOf(Color(0xFF8D9CB7), Color(0xFF7095B4)),
            weather = Color(0xFFA1CBE0),
            puzzle = Color(0xFF667C8C),
        )

        /** Applica a [base] gli stessi scostamenti (tinta, saturazione, luminosità) misurati. */
        fun fromBase(base: Color): LockColors = LockColors(
            clock = Measured.clock.map { shift(it, base) },
            date = Measured.date.map { shift(it, base) },
            weather = shift(Measured.weather, base),
            puzzle = shift(Measured.puzzle, base),
        )

        private fun shift(measured: Color, base: Color): Color {
            val ref = hsv(ReferenceBase)
            val target = hsv(measured)
            val b = hsv(base)
            val out = floatArrayOf(
                ((b[0] + target[0] - ref[0]) % 360f + 360f) % 360f,
                (b[1] * target[1] / ref[1]).coerceIn(0f, 1f),
                (b[2] * target[2] / ref[2]).coerceIn(0f, 1f),
            )
            return Color(AndroidColor.HSVToColor(out))
        }

        private fun hsv(color: Color) = FloatArray(3).also { AndroidColor.colorToHSV(color.toArgb(), it) }
    }
}
