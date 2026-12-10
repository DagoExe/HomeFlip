package com.homefilp.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicInteger
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Sfondo dello schermo esterno sfocato come lo sfondo dei widget del blocco vero.
 *
 * La sfocatura di sistema tra finestre è spenta su questo telefono (`mBlurEnabled=false`):
 * Samsung la fa dentro System UI. Noi leggiamo lo sfondo come immagine e lo sfochiamo da soli.
 * Il risultato copre tutto lo schermo, rimpicciolito di [SCALE] volte: ogni widget ne disegna
 * la parte che ha sotto, scurita o schiarita con il tono misurato sul blocco ([LockLayout.Tone]).
 */
object CoverWallpaper {
    private const val TAG = "HomeFilp/Lock"

    /** `which` di Samsung per lo sfondo della FlexWindow (FLAG_SYSTEM | 16). */
    private const val WHICH_COVER = 17

    /** Fattore di riduzione: la sfocatura è così ampia che i dettagli persi non si vedono. */
    const val SCALE = 4

    /** Misurato confrontando il blocco vero con lo sfondo: sfocatura gaussiana di circa 45 px. */
    private const val SIGMA_PX = 45f

    /** Serve l'accesso a tutti i file (concesso da adb); null se lo sfondo non è leggibile. */
    fun loadBlurred(context: Context): ImageBitmap? = blurSmall(context)?.asImageBitmap()

    /** Lo sfondo della FlexWindow a grandezza naturale, ridimensionato a [width]×[height]. */
    fun loadFull(context: Context, width: Int, height: Int): Bitmap? = render(context, width, height)

    /** Lato dell'impronta: [fingerprint] è una griglia di colori medi di questo lato. */
    private const val PRINT_SIDE = 8

    /**
     * Impronta dello sfondo per riconoscerlo: i colori medi di una griglia 8×8 (RGB). Si legge
     * subito dopo un cambio di sfondo e non dipende dai colori che calcola One UI. Null se lo
     * sfondo non è leggibile.
     */
    fun fingerprint(context: Context): IntArray? {
        val bitmap = loadSmall(context) ?: return null
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        bitmap.recycle()
        return IntArray(PRINT_SIDE * PRINT_SIDE) { cell ->
            val x0 = cell % PRINT_SIDE * w / PRINT_SIDE
            val x1 = (cell % PRINT_SIDE + 1) * w / PRINT_SIDE
            val y0 = cell / PRINT_SIDE * h / PRINT_SIDE
            val y1 = (cell / PRINT_SIDE + 1) * h / PRINT_SIDE
            val sum = LongArray(3)
            for (y in y0 until y1) for (x in x0 until x1) {
                val c = px[y * w + x]
                sum[0] += (c shr 16) and 0xFF; sum[1] += (c shr 8) and 0xFF; sum[2] += c and 0xFF
            }
            val n = ((x1 - x0) * (y1 - y0)).coerceAtLeast(1)
            ((sum[0] / n).toInt() shl 16) or ((sum[1] / n).toInt() shl 8) or (sum[2] / n).toInt()
        }
    }

    /** Lo sfondo della FlexWindow rimpicciolito di [SCALE] volte. */
    private fun loadSmall(context: Context): Bitmap? = render(context, null, null)

    /** Rimpicciolimento dello sfondo molto sfocato dei testi "a vetro" ([blurGlass]). */
    const val GLASS_SCALE = 8
    /** Sfocatura che riproduce meglio i testi a vetro di One UI 9 (misurata l'8/12/2026). */
    private const val GLASS_SIGMA_PX = 100f

    /**
     * Lo sfondo molto sfocato, rimpicciolito di [GLASS_SCALE] volte: con alcuni stili One UI riempie
     * orologio e data con lo sfondo sfocato e ricolorato (effetto vetro, `ClockBlurManager`).
     */
    fun blurGlass(context: Context): Bitmap? = blurred(context, GLASS_SCALE, GLASS_SIGMA_PX)

    /**
     * Lo sfondo decodificato, riusato finché non cambia la generazione ([invalidate]): una lettura del
     * blocco lo chiedeva 3 volte per tentativo, una ricomparsa della schermata 3–4 volte. Si disegna
     * sempre con il drawable, come prima (disegnare la sua bitmap con un Paint simile non dà gli stessi
     * pixel rimpicciolendo), una richiesta alla volta perché `setBounds` lo modifica. Si libera
     * [RELEASE_AFTER_MS] dopo l'ultimo uso, per non tenere sempre in memoria ~4 MB.
     */
    private val sourceLock = Any()
    private val generation = AtomicInteger()
    private var source: Drawable? = null
    private var sourceGeneration = -1
    private const val RELEASE_AFTER_MS = 10_000L
    private val releaseHandler = Handler(Looper.getMainLooper())
    private val release = Runnable {
        synchronized(sourceLock) {
            source = null
            sourceGeneration = -1
            blurCache.clear()
            blurGeneration = -1
        }
    }

    /** Lo sfondo può essere cambiato: la prossima lettura lo decodifica di nuovo. */
    fun invalidate() {
        generation.incrementAndGet()
    }

    private fun render(context: Context, width: Int?, height: Int?, scale: Int = SCALE): Bitmap? {
        val bitmap = synchronized(sourceLock) {
            val gen = generation.get()
            val drawable = source?.takeIf { sourceGeneration == gen } ?: try {
                WallpaperManager.getInstance(context).getDrawable(WHICH_COVER)
            } catch (e: Throwable) {
                Log.w(TAG, "Sfondo dello schermo esterno non leggibile", e)
                null
            }?.also {
                source = it
                sourceGeneration = gen
            } ?: return null
            val w = width ?: (drawable.intrinsicWidth / scale).coerceAtLeast(1)
            val h = height ?: (drawable.intrinsicHeight / scale).coerceAtLeast(1)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                drawable.setBounds(0, 0, w, h)
                drawable.draw(Canvas(it))
            }
        }
        releaseHandler.removeCallbacks(release)
        releaseHandler.postDelayed(release, RELEASE_AFTER_MS)
        return bitmap
    }

    /** Lo sfondo sfocato, rimpicciolito di [SCALE] volte; null se non è leggibile. */
    fun blurSmall(context: Context): Bitmap? = blurred(context, SCALE, SIGMA_PX)

    /** Sfondi sfocati della generazione [blurGeneration], per rimpicciolimento. */
    private val blurCache = HashMap<Int, Bitmap>()
    private var blurGeneration = -1

    /**
     * Lo sfondo rimpicciolito di [scale] volte e sfocato di [sigmaPx]: calcolato una volta per
     * generazione ([invalidate]) e restituito come copia, che chi la riceve può riciclare.
     */
    private fun blurred(context: Context, scale: Int, sigmaPx: Float): Bitmap? {
        val gen = generation.get()
        synchronized(sourceLock) {
            if (blurGeneration == gen) blurCache[scale]?.let { return it.copy(Bitmap.Config.ARGB_8888, true) }
        }
        val result = render(context, null, null, scale)?.let { blur(it, sigmaPx / scale) } ?: return null
        synchronized(sourceLock) {
            if (blurGeneration != gen) {
                blurCache.clear()
                blurGeneration = gen
            }
            blurCache[scale] = result.copy(Bitmap.Config.ARGB_8888, false)
        }
        return result
    }

    /** Sfoca [bitmap] sul posto con una quasi gaussiana di deviazione [sigma] pixel. */
    private fun blur(bitmap: Bitmap, sigma: Float): Bitmap {
        val w = bitmap.width
        val h = bitmap.height

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        // Tre passate di sfocatura a scatola equivalgono quasi a una gaussiana:
        // sigma² = 3 · (larghezza² − 1) / 12.
        val radius = ((Math.sqrt(4.0 * sigma * sigma + 1) - 1) / 2).toInt().coerceAtLeast(1)
        val channels = Array(3) { c -> FloatArray(w * h) { i -> ((pixels[i] shr (16 - 8 * c)) and 0xFF).toFloat() } }
        val tmp = FloatArray(w * h)
        for (ch in channels) repeat(3) {
            boxBlur(ch, tmp, w, h, radius, horizontal = true)
            boxBlur(tmp, ch, w, h, radius, horizontal = false)
        }
        for (i in pixels.indices) {
            var argb = 0xFF shl 24
            for (c in 0..2) {
                val v = (channels[c][i] + 0.5f).toInt().coerceIn(0, 255)
                argb = argb or (v shl (16 - 8 * c))
            }
            pixels[i] = argb
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        Log.i(TAG, "Sfondo sfocato pronto: ${w}x$h, raggio $radius")
        return bitmap
    }

    /** Media mobile su una riga o una colonna, con i bordi ripetuti. */
    private fun boxBlur(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val norm = 1f / (2 * r + 1)
        for (line in 0 until lines) {
            val start = if (horizontal) line * w else line
            fun at(k: Int) = src[start + k.coerceIn(0, len - 1) * step]
            var sum = 0f
            for (k in -r..r) sum += at(k)
            for (k in 0 until len) {
                dst[start + k * step] = sum * norm
                sum += at(k + r + 1) - at(k - r)
            }
        }
    }
}
