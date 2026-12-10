package com.homefilp.debug

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import java.io.File

/**
 * Prova (solo debug) le due strade per sfocare i widget come fa Samsung:
 * 1. la sfocatura privata di Samsung (`SemBlurInfo` / `View.semSetBlurInfo`);
 * 2. leggere lo sfondo come immagine (`which` 17/18 = schermo esterno home/blocco).
 * Le immagini trovate finiscono in files/wallpaper-probe/.
 */
object BlurProbe {
    private const val TAG = "HomeFilp/Probe"

    fun run(context: Context) {
        probeSemBlur()
        probeWallpaper(context)
    }

    private fun probeSemBlur() {
        try {
            val info = Class.forName("android.view.SemBlurInfo")
            Log.i(TAG, "SemBlurInfo trovata: ${info.name}")
            info.declaredClasses.forEach { Log.i(TAG, "  classe interna: ${it.name}") }
            info.declaredFields.filter { it.name.startsWith("BLUR_") }
                .forEach { Log.i(TAG, "  costante: ${it.name}") }
            val builder = info.declaredClasses.firstOrNull { it.simpleName == "Builder" }
            builder?.declaredMethods?.forEach { Log.i(TAG, "  Builder.${it.name}(${it.parameterTypes.joinToString { p -> p.simpleName }})") }
            builder?.declaredConstructors?.forEach { Log.i(TAG, "  Builder(${it.parameterTypes.joinToString { p -> p.simpleName }})") }
        } catch (e: Throwable) {
            Log.i(TAG, "SemBlurInfo non disponibile: $e")
        }
        try {
            val m = android.view.View::class.java.methods.filter { it.name.contains("Blur", ignoreCase = true) }
            m.forEach { Log.i(TAG, "View.${it.name}(${it.parameterTypes.joinToString { p -> p.simpleName }})") }
            if (m.isEmpty()) Log.i(TAG, "Nessun metodo di sfocatura visibile su View")
        } catch (e: Throwable) {
            Log.i(TAG, "Metodi di View non leggibili: $e")
        }
    }

    private fun probeWallpaper(context: Context) {
        val wm = WallpaperManager.getInstance(context)
        val dir = File(context.filesDir, "wallpaper-probe").apply { mkdirs() }
        Log.i(TAG, "Sfondo animato: ${wm.wallpaperInfo?.component}")
        for (which in listOf(1, 2, 17, 18)) {
            try {
                val d = wm.getDrawable(which)
                if (d == null) {
                    Log.i(TAG, "getDrawable($which) = null")
                    continue
                }
                val w = d.intrinsicWidth.coerceAtLeast(1)
                val h = d.intrinsicHeight.coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, w, h)
                d.draw(Canvas(bmp))
                File(dir, "which_$which.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Log.i(TAG, "getDrawable($which) = ${w}x$h, salvato")
            } catch (e: Throwable) {
                Log.i(TAG, "getDrawable($which) fallito: $e")
            }
        }
    }
}
