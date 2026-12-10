package com.homefilp.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/**
 * Legge i colori di orologio, data, meteo e puzzle da uno screenshot della schermata di blocco
 * vera della FlexWindow. Così la replica prende qualunque colore abbia scelto l'utente
 * (adattivo, colore fisso, personalizzato) senza leggere le impostazioni private di One UI.
 *
 * - Orologio e data: i pixel del testo sono quelli che si discostano dallo sfondo pulito (letto
 *   con [CoverWallpaper.loadFull]); si tengono solo quelli interni ai caratteri (bordi esclusi)
 *   e si ricava la sfumatura orizzontale con un fit lineare del colore lungo x. Con alcuni stili
 *   di One UI 9 il testo è "a vetro": il suo colore segue lo sfondo molto sfocato che ha sotto, e
 *   si ricava una matrice di colore ([fitGlass]).
 * - Meteo e puzzle: i widget hanno sotto lo sfondo sfocato, quindi si prendono i pixel più
 *   lontani dal colore medio del riquadro (l'icona).
 *
 * Coordinate in pixel dello schermo esterno (948×1048), come in [LockReplica]; i riquadri fissi
 * sono quelli del blocco con lo sfondo scuro (meteo e puzzle si spostano con i widget). Restituisce null
 * se lo screenshot non sembra la schermata di blocco ferma (animazione, sfondo oscurato, orologio
 * in un'altra posizione).
 */
internal object LockColorSampler {
    private const val TAG = "HomeFilp/Lock"
    private const val TEXT_DIFF = 60
    /** Scarto medio massimo dello sfondo intorno all'orologio: oltre, lo schermo è oscurato o in transizione. */
    private const val MAX_BACKGROUND_DIFF = 10.0
    private const val MAX_FIT_ERROR = 8.0
    /** Il vetro si considera solo se la sfumatura sbaglia più di così, e se fa meglio di almeno [GLASS_MARGIN]. */
    private const val GLASS_MIN_GRADIENT_ERROR = 2.5
    private const val GLASS_MARGIN = 1.0
    /** Spinta verso una matrice nulla (colore pieno) se lo sfondo sfocato sotto è quasi uniforme. */
    private const val GLASS_PRIOR_VARIANCE = 4.0

    private val CLOCK_BOX = intArrayOf(55, 186, 520, 372)
    private val DATE_BOX = intArrayOf(55, 100, 560, 160)
    private val WEATHER_BOX = intArrayOf(95, 415, 175, 525)
    private val PUZZLE_BOX = intArrayOf(280, 445, 332, 508)

    private fun IntArray.moved(dy: Int) = intArrayOf(this[0], this[1] + dy, this[2], this[3] + dy)

    /**
     * [layout] è l'impaginazione misurata sullo stesso screenshot ([LockLayoutSampler]): dice dove
     * sono orologio, data e widget. Senza, si usano le posizioni del blocco con lo sfondo scuro.
     */
    fun analyze(shot: Bitmap, wallpaper: Bitmap, layout: LockLayoutSampler.Result?, glass: GlassSampler? = null): LockColors? {
        if (shot.width != wallpaper.width || shot.height != wallpaper.height) {
            Log.w(TAG, "Campionamento: misure diverse ${shot.width}x${shot.height} / ${wallpaper.width}x${wallpaper.height}")
            return null
        }
        val widgetY = Math.round(layout?.layout?.widgetY ?: LockLayout.Default.widgetY)
        val shift = widgetY - Math.round(LockLayout.Default.widgetY)
        val clock = gradient(shot, wallpaper, layout?.clockBox ?: CLOCK_BOX, minPixels = 3000, checkBackground = true, glass)
            ?: return null
        val date = gradient(shot, wallpaper, layout?.dateBox ?: DATE_BOX, minPixels = 300, checkBackground = false, glass)
            ?: return null
        val background = layout?.widgetBackground
        val weather = glyphColor(shot, WEATHER_BOX.moved(shift), 0.12f, background)
        val puzzle = glyphColor(shot, PUZZLE_BOX.moved(shift), 0.35f, background)
        return LockColors(
            clock = clock.colors, date = date.colors, weather = weather, puzzle = puzzle,
            clockGlass = clock.glass, dateGlass = date.glass,
        )
    }

    private class Region(val x0: Int, val y0: Int, val w: Int, val h: Int, val shot: IntArray, val wall: IntArray)

    private fun region(shot: Bitmap, wallpaper: Bitmap, box: IntArray): Region {
        val x0 = box[0]; val y0 = box[1]
        val w = box[2] - x0; val h = box[3] - y0
        val s = IntArray(w * h).also { shot.getPixels(it, 0, w, x0, y0, w, h) }
        val p = IntArray(w * h).also { wallpaper.getPixels(it, 0, w, x0, y0, w, h) }
        return Region(x0, y0, w, h, s, p)
    }

    private fun diff(a: Int, b: Int): Int =
        abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
            abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
            abs((a and 0xFF) - (b and 0xFF))

    /** Toglie i pixel che hanno un vicino (sopra, sotto, a destra, a sinistra) fuori dalla maschera. */
    private fun erode(mask: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(mask.size)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            out[i] = mask[i] && mask[i - 1] && mask[i + 1] && mask[i - w] && mask[i + w]
        }
        return out
    }

    /** Sfumatura orizzontale del testo: colore all'inizio e alla fine dei caratteri. */
    private fun gradient(
        shot: Bitmap,
        wallpaper: Bitmap,
        box: IntArray,
        minPixels: Int,
        checkBackground: Boolean,
        glass: GlassSampler?,
    ): Fill? {
        val r = region(shot, wallpaper, box)
        val text = BooleanArray(r.shot.size) { diff(r.shot[it], r.wall[it]) > TEXT_DIFF }
        if (checkBackground) {
            var sum = 0L; var n = 0
            for (i in text.indices) if (!text[i]) { sum += diff(r.shot[i], r.wall[i]); n++ }
            val mean = if (n == 0) Double.MAX_VALUE else sum.toDouble() / n / 3
            if (mean > MAX_BACKGROUND_DIFF) {
                Log.i(TAG, "Campionamento: sfondo diverso dall'immagine (scarto medio %.1f)".format(mean))
                return null
            }
        }
        val inner = erode(erode(text, r.w, r.h), r.w, r.h)
        var minX = Int.MAX_VALUE; var maxX = Int.MIN_VALUE; var count = 0
        for (i in inner.indices) if (inner[i]) {
            val x = i % r.w
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            count++
        }
        if (count < minPixels || maxX <= minX) {
            Log.i(TAG, "Campionamento: testo non trovato in ${box.toList()} ($count pixel)")
            return null
        }
        // Minimi quadrati per canale: colore = a·(1−t) + b·t, con t da 0 (primo carattere) a 1 (ultimo).
        var s00 = 0.0; var s01 = 0.0; var s11 = 0.0
        val y0 = DoubleArray(3); val y1 = DoubleArray(3)
        for (i in inner.indices) if (inner[i]) {
            val t = (i % r.w - minX).toDouble() / (maxX - minX)
            val u = 1 - t
            s00 += u * u; s01 += u * t; s11 += t * t
            val c = r.shot[i]
            for (k in 0..2) {
                val v = ((c shr (16 - 8 * k)) and 0xFF).toDouble()
                y0[k] += u * v; y1[k] += t * v
            }
        }
        val det = s00 * s11 - s01 * s01
        if (det == 0.0) return null
        val a = DoubleArray(3) { (s11 * y0[it] - s01 * y1[it]) / det }
        val b = DoubleArray(3) { (s00 * y1[it] - s01 * y0[it]) / det }
        var err = 0.0
        for (i in inner.indices) if (inner[i]) {
            val t = (i % r.w - minX).toDouble() / (maxX - minX)
            val c = r.shot[i]
            for (k in 0..2) {
                val v = ((c shr (16 - 8 * k)) and 0xFF).toDouble()
                err += abs(a[k] * (1 - t) + b[k] * t - v)
            }
        }
        err /= count * 3
        // Testo a vetro: il colore segue lo sfondo molto sfocato che ha sotto. Vince se spiega i
        // pixel chiaramente meglio della sfumatura.
        val glassFit = glass?.let { fitGlass(r, inner, it) }
        val useGlass = glassFit != null && err > GLASS_MIN_GRADIENT_ERROR && glassFit.second < err - GLASS_MARGIN
        if (useGlass) {
            Log.i(TAG, "Campionamento: testo a vetro in ${box.toList()} (scarto %.1f, con la sfumatura %.1f)".format(glassFit!!.second, err))
        } else if (err > MAX_FIT_ERROR) {
            Log.i(TAG, "Campionamento: sfumatura irregolare in ${box.toList()} (scarto %.1f)".format(err))
            return null
        }
        return Fill(listOf(rgb(a), rgb(b)), if (useGlass) glassFit!!.first else null)
    }

    /** Colori di un testo: sfumatura da sinistra a destra e, per i testi a vetro, la matrice. */
    private class Fill(val colors: List<Color>, val glass: FloatArray?)

    /** Lo sfondo molto sfocato ([CoverWallpaper.blurGlass]), letto in coordinate dello schermo. */
    class GlassSampler(bitmap: Bitmap, private val scale: Int) {
        private val bw = bitmap.width
        private val bh = bitmap.height
        private val px = IntArray(bw * bh).also { bitmap.getPixels(it, 0, bw, 0, 0, bw, bh) }

        fun channel(x: Int, y: Int, c: Int): Double {
            val fx = ((x + 0.5) / scale - 0.5).coerceIn(0.0, bw - 1.0)
            val fy = ((y + 0.5) / scale - 0.5).coerceIn(0.0, bh - 1.0)
            val x0 = fx.toInt(); val y0 = fy.toInt()
            val x1 = minOf(x0 + 1, bw - 1); val y1 = minOf(y0 + 1, bh - 1)
            val tx = fx - x0; val ty = fy - y0
            val shift = 16 - 8 * c
            fun v(xx: Int, yy: Int) = ((px[yy * bw + xx] shr shift) and 0xFF).toDouble()
            return (v(x0, y0) * (1 - tx) + v(x1, y0) * tx) * (1 - ty) + (v(x0, y1) * (1 - tx) + v(x1, y1) * tx) * ty
        }
    }

    /**
     * Fit `testo = M · sfocato + offset` (M 3×3, con una spinta verso 0 se lo sfondo sotto è quasi
     * uniforme): la matrice in 12 valori (righe R, G, B: tre coefficienti e l'offset) e lo scarto medio.
     */
    private fun fitGlass(r: Region, inner: BooleanArray, glass: GlassSampler): Pair<FloatArray, Double>? {
        val idx = inner.indices.filter { inner[it] }
        val n = idx.size
        if (n < 100) return null
        val bs = Array(n) { j -> val i = idx[j]; DoubleArray(3) { c -> glass.channel(r.x0 + i % r.w, r.y0 + i / r.w, c) } }
        val vs = Array(n) { j -> val c = r.shot[idx[j]]; DoubleArray(3) { k -> ((c shr (16 - 8 * k)) and 0xFF).toDouble() } }
        val mb = DoubleArray(3) { c -> bs.sumOf { it[c] } / n }
        val mv = DoubleArray(3) { c -> vs.sumOf { it[c] } / n }
        val cov = Array(3) { DoubleArray(3) }
        val cross = Array(3) { DoubleArray(3) }
        for (j in 0 until n) for (p in 0..2) {
            val dp = bs[j][p] - mb[p]
            for (q in 0..2) {
                cov[p][q] += dp * (bs[j][q] - mb[q])
                cross[p][q] += dp * (vs[j][q] - mv[q])
            }
        }
        for (p in 0..2) cov[p][p] += n * GLASS_PRIOR_VARIANCE
        val inv = invert3(cov) ?: return null
        val m = FloatArray(12)
        for (out in 0..2) {
            var off = mv[out]
            for (p in 0..2) {
                var coef = 0.0
                for (q in 0..2) coef += inv[p][q] * cross[q][out]
                m[out * 4 + p] = coef.toFloat()
                off -= coef * mb[p]
            }
            m[out * 4 + 3] = off.toFloat()
        }
        var err = 0.0
        for (j in 0 until n) for (out in 0..2) {
            var v = m[out * 4 + 3].toDouble()
            for (p in 0..2) v += m[out * 4 + p] * bs[j][p]
            err += abs(v - vs[j][out])
        }
        return m to err / (n * 3)
    }

    private fun invert3(a: Array<DoubleArray>): Array<DoubleArray>? {
        val det = a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) -
            a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0]) +
            a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0])
        if (abs(det) < 1e-9) return null
        fun c(r0: Int, c0: Int, r1: Int, c1: Int) = a[r0][c0] * a[r1][c1] - a[r0][c1] * a[r1][c0]
        return arrayOf(
            doubleArrayOf(c(1, 1, 2, 2) / det, -c(0, 1, 2, 2) / det, c(0, 1, 1, 2) / det),
            doubleArrayOf(-c(1, 0, 2, 2) / det, c(0, 0, 2, 2) / det, -c(0, 0, 1, 2) / det),
            doubleArrayOf(c(1, 0, 2, 1) / det, -c(0, 0, 2, 1) / det, c(0, 0, 1, 1) / det),
        )
    }

    /**
     * Colore dell'icona: mediana dei pixel più lontani dal fondo del widget. Il fondo è quello
     * previsto pixel per pixel ([background]: sfondo sfocato con il tono misurato), perché sotto un
     * widget lo sfondo può passare dal chiaro allo scuro; senza, il colore mediano del riquadro.
     */
    private fun glyphColor(shot: Bitmap, box: IntArray, fraction: Float, background: ((Int, Int) -> Int)?): Color {
        val w = box[2] - box[0]; val h = box[3] - box[1]
        val px = IntArray(w * h).also { shot.getPixels(it, 0, w, box[0], box[1], w, h) }
        val median = median(px.toList())
        val distance = IntArray(px.size) { i ->
            val bg = background?.invoke(box[0] + i % w, box[1] + i / w) ?: median
            diff(px[i], bg)
        }
        val take = (px.size * fraction).toInt().coerceAtLeast(1)
        val farthest = px.indices.sortedByDescending { distance[it] }.take(take).map { px[it] }
        return Color(median(farthest))
    }

    /** Mediana per canale. */
    private fun median(px: List<Int>): Int {
        fun ch(shift: Int) = px.map { (it shr shift) and 0xFF }.sorted()[px.size / 2]
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun rgb(c: DoubleArray): Color {
        fun v(x: Double) = x.toInt().coerceIn(0, 255)
        return Color(v(c[0] + 0.5), v(c[1] + 0.5), v(c[2] + 0.5))
    }
}
