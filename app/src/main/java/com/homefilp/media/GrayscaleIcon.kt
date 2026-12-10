package com.homefilp.media

import android.annotation.SuppressLint
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.VectorDrawable
import kotlin.math.abs

/**
 * La regola con cui System UI decide se tingere l'icona di una notifica col colore della barra di
 * stato, o lasciarla con i suoi colori (letta il 10/12/2026 nel bytecode di One UI 9):
 *
 * - `StatusBarIconView.getIcon`: l'icona piccola caricata; se è un'icona adattiva col livello
 *   monocromatico, quel livello ([statusBarDrawable]);
 * - `StatusBarIconViewBinder.bindIconColors`: il colore della barra solo se
 *   `NotificationUtils.isGrayscale`, cioè `ContrastColorUtil.isGrayscaleIcon` ([isGrayscaleIcon]);
 *   il vecchio controllo sulle app per Android precedenti al 5 non conta più.
 *
 * Non dipende dall'app: un'app che pubblica un'icona a colori (una bitmap colorata, l'icona
 * adattiva senza livello monocromatico) la vede a colori.
 */
internal object GrayscaleIcon {
    private const val SPR_CLASS = "com.samsung.android.graphics.spr.SemPathRenderingDrawable"

    /** Il disegno che mostra System UI per l'icona caricata [loaded]. */
    fun statusBarDrawable(loaded: Drawable): Drawable =
        (loaded as? AdaptiveIconDrawable)?.monochrome ?: loaded

    /** `ContrastColorUtil.isGrayscaleIcon(Drawable)` del framework di Samsung. */
    fun isGrayscaleIcon(d: Drawable?): Boolean = when {
        d == null -> false
        // Disegni vettoriali di Samsung (.spr): conta la loro immagine.
        d.javaClass.name == SPR_CLASS -> render(d)?.let { isGrayscaleBitmap(it).also { _ -> it.recycle() } } ?: false
        d is LayerDrawable -> d.numberOfLayers > 0 && isGrayscaleIcon(d.getDrawable(0))
        d is InsetDrawable -> true
        d is BitmapDrawable -> d.bitmap?.let(::isGrayscaleBitmap) ?: false
        d is AnimationDrawable -> d.numberOfFrames > 0 && isGrayscaleIcon(d.getFrame(0))
        d is VectorDrawable -> true
        else -> false
    }

    /**
     * `ContrastColorUtil.isGrayscaleIcon(Bitmap)` + `ImageUtils.isGrayscale`: non più grande di
     * `notification_grayscale_icon_max_size` (256 dp); ridotta a 64×64 se più grande; ogni pixel
     * con alfa ≥ 50 ha R, G e B entro 20 livelli tra loro; e almeno un pixel non è opaco.
     */
    fun isGrayscaleBitmap(source: Bitmap): Boolean {
        if (source.width > maxSize || source.height > maxSize) return false
        val small = if (source.width > COMPACT || source.height > COMPACT) {
            Bitmap.createBitmap(COMPACT, COMPACT, Bitmap.Config.ARGB_8888).also { out ->
                val canvas = Canvas(out)
                canvas.drawColor(0, PorterDuff.Mode.SRC)
                val m = Matrix().apply { setScale(COMPACT.toFloat() / source.width, COMPACT.toFloat() / source.height) }
                canvas.drawBitmap(software(source), m, Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
            }
        } else software(source)
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        if (small !== source) small.recycle()
        var allOpaque = true
        for (c in px) {
            val a = c ushr 24
            if (a >= ALPHA_TOLERANCE) {
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (abs(r - g) >= TOLERANCE || abs(r - b) >= TOLERANCE || abs(g - b) >= TOLERANCE) return false
            }
            if (a != 0xFF) allOpaque = false
        }
        return !allOpaque
    }

    private const val COMPACT = 64
    private const val TOLERANCE = 20
    private const val ALPHA_TOLERANCE = 50

    @get:SuppressLint("DiscouragedApi")
    private val maxSize: Int by lazy {
        val res = Resources.getSystem()
        val id = res.getIdentifier("notification_grayscale_icon_max_size", "dimen", "android")
        if (id != 0) res.getDimensionPixelSize(id) else (256 * res.displayMetrics.density).toInt()
    }

    /** Le bitmap hardware non si leggono pixel per pixel. */
    private fun software(b: Bitmap): Bitmap =
        if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

    private fun render(d: Drawable): Bitmap? {
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: COMPACT
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: COMPACT
        return try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { out ->
                val old = d.copyBounds()
                d.setBounds(0, 0, w, h)
                d.draw(Canvas(out))
                d.bounds = old
            }
        } catch (_: Exception) {
            null
        }
    }
}
