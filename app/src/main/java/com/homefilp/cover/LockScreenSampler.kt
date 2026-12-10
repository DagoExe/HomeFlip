package com.homefilp.cover

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import com.homefilp.ui.CoverWallpaper
import com.homefilp.ui.LockColorSampler
import com.homefilp.ui.LockColorStore
import com.homefilp.ui.LockColors
import com.homefilp.ui.LockLayout
import com.homefilp.ui.LockLayoutSampler
import com.homefilp.ui.LockTypefaces
import kotlin.math.abs
import java.time.LocalDateTime
import java.util.concurrent.Executors

/**
 * Quando la FlexWindow si accende bloccata, fotografa la schermata di blocco vera (screenshot
 * del servizio di accessibilità, `canTakeScreenshot`) e ne legge l'impaginazione con
 * [LockLayoutSampler] e i colori con [LockColorSampler]. Così la nostra schermata mostra sempre
 * quello che mostra One UI.
 *
 * Lo screenshot resta in memoria e viene scartato subito dopo l'analisi.
 */
class LockScreenSampler(
    private val service: AccessibilityService,
    private val handler: Handler,
    private val displayId: () -> Int,
    /** Vero se sullo schermo esterno si vede la schermata di blocco (acceso, chiuso, bloccato). */
    private val lockVisible: () -> Boolean,
) {
    private companion object {
        const val TAG = "HomeFilp/Lock"
        /** Attesa dopo l'accensione: il blocco compare in dissolvenza dall'Always On Display. */
        const val FIRST_DELAY_MS = 700L
        const val RETRY_DELAY_MS = 400L
        const val MAX_ATTEMPTS = 8
        /** Scarto massimo (somma sui canali) tra due letture perché il blocco sia considerato fermo. */
        const val STABLE_DIFF = 6
        /** Scarti massimi dell'impaginazione tra due letture (pixel, peso, HEGT). */
        const val STABLE_PX = 2f
        const val STABLE_WEIGHT = 15f
        const val STABLE_HEGT = 4f
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var attempt = 0
    private var generation = 0
    /** Lettura precedente: si salva solo quando due letture consecutive coincidono. */
    private var previous: Reading? = null

    private class Reading(val colors: LockColors, val layout: LockLayout?)

    private val takeShot = Runnable {
        // Con la schermata di debug sopra il blocco lo scatto vedrebbe la nostra replica.
        if (CoverActivity.debugOverLock) {
            Log.i(TAG, "Lettura del blocco saltata: schermata di debug sopra il blocco")
        } else {
            shoot()
        }
    }

    /** Da chiamare quando lo schermo esterno si accende bloccato. */
    fun start(delayMs: Long = FIRST_DELAY_MS) {
        cancel()
        // Lo sfondo si rilegge a ogni accensione; i tentativi della stessa accensione lo riusano.
        CoverWallpaper.invalidate()
        attempt = 0
        previous = null
        cpuSinceStart = 0
        handler.postDelayed(takeShot, delayMs)
    }

    fun cancel() {
        generation++
        handler.removeCallbacks(takeShot)
    }

    fun release() {
        cancel()
        worker.shutdownNow()
    }

    private fun retry(reason: String) {
        if (++attempt >= MAX_ATTEMPTS) {
            Log.i(TAG, "Colori del blocco non letti: $reason (tentativi esauriti)")
            return
        }
        handler.postDelayed(takeShot, RETRY_DELAY_MS)
    }

    private fun shoot() {
        if (!lockVisible()) return
        val id = displayId()
        val gen = generation
        service.takeScreenshot(id, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val shot = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                    ?.copy(Bitmap.Config.ARGB_8888, false)
                result.hardwareBuffer.close()
                // Ora e data che il blocco stava mostrando: servono per misurare i caratteri.
                val now = LocalDateTime.now()
                // Se nel frattempo è stato sbloccato, lo screenshot potrebbe mostrare la nostra schermata.
                if (shot == null || gen != generation || !lockVisible()) return
                worker.execute { analyze(shot, gen, now) }
            }

            override fun onFailure(errorCode: Int) {
                if (gen == generation) retry("screenshot non riuscito ($errorCode)")
            }
        })
    }

    private fun stable(a: Reading, b: Reading): Boolean {
        val ca = a.colors.clock + a.colors.date + a.colors.weather + a.colors.puzzle
        val cb = b.colors.clock + b.colors.date + b.colors.weather + b.colors.puzzle
        val sameColors = ca.zip(cb).all { (x, y) ->
            abs(x.red - y.red) * 255 + abs(x.green - y.green) * 255 + abs(x.blue - y.blue) * 255 <= STABLE_DIFF
        }
        return sameColors && sameLayout(a.layout, b.layout)
    }

    /** L'orologio si allunga con un'animazione di ~0,7 s dopo la comparsa del blocco. */
    private fun sameLayout(a: LockLayout?, b: LockLayout?): Boolean {
        if (a == null || b == null) return a == null && b == null
        return abs(a.clockSize - b.clockSize) <= STABLE_PX &&
            abs(a.clockWeight - b.clockWeight) <= STABLE_WEIGHT &&
            abs(a.clockBaseline - b.clockBaseline) <= STABLE_PX &&
            abs(a.widgetY - b.widgetY) <= STABLE_PX &&
            abs(a.dateSize - b.dateSize) <= STABLE_PX &&
            a.widgets == b.widgets && a.dateShort == b.dateShort && a.dateWeather == b.dateWeather &&
            a.centered == b.centered && a.statusDark == b.statusDark &&
            a.clockFont == b.clockFont && (a.secondLine == null) == (b.secondLine == null) &&
            a.clockHegt.size == b.clockHegt.size &&
            a.clockHegt.zip(b.clockHegt).all { (x, y) -> abs(x - y) <= STABLE_HEGT }
    }

    /**
     * La lettura coincide (con le tolleranze di [stable]) con una già salvata: il blocco è fermo e
     * mostra quello che conosciamo, quindi non serve una seconda lettura di conferma. Una lettura presa
     * durante la dissolvenza o l'allungamento dell'orologio non coincide e segue la strada normale.
     */
    private fun matchesSaved(reading: Reading): Boolean =
        LockColorStore.samples(service).value.any { it.layout != null && stable(Reading(it.colors, it.layout), reading) }

    private fun saveDebug(bitmap: Bitmap, name: String) {
        try {
            java.io.File(service.getExternalFilesDir(null), name).outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Debug: $name non salvato", e)
        }
    }

    /** Tempo di CPU delle letture dall'ultima accensione (ms), per le misure di prestazioni. */
    @Volatile private var cpuSinceStart = 0L

    private fun analyze(shot: Bitmap, gen: Int, now: LocalDateTime) {
        val cpu0 = SystemClock.currentThreadTimeMillis()
        val t0 = SystemClock.elapsedRealtimeNanos()
        val wallpaper = CoverWallpaper.loadFull(service, shot.width, shot.height)
        val blurred = if (wallpaper != null) CoverWallpaper.blurSmall(service) else null
        val t1 = SystemClock.elapsedRealtimeNanos()
        val measured = wallpaper?.let {
            LockLayoutSampler.analyze(
                service,
                shot, it, blurred,
                time = LockLayout.timeText(service, now),
                now = now,
                faces = LockTypefaces.get(service),
                fonts = com.homefilp.ui.ClockFonts.all(service),
            )
        }
        val t2 = SystemClock.elapsedRealtimeNanos()
        val glass = if (wallpaper != null) CoverWallpaper.blurGlass(service) else null
        val colors = wallpaper?.let {
            LockColorSampler.analyze(
                shot, it, measured,
                glass?.let { g -> LockColorSampler.GlassSampler(g, CoverWallpaper.GLASS_SCALE) },
            )
        }
        glass?.recycle()
        val t3 = SystemClock.elapsedRealtimeNanos()
        // Solo nelle build di debug: salva lo scatto della lettura salvata o di quella scartata, per
        // capire cosa è successo. Non a ogni tentativo: i due PNG costavano ~0,95 s per tentativo.
        val debug = (service.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val debugShot = if (debug && wallpaper != null) shot to wallpaper else null
        fun saveDebugShot(name: String) {
            debugShot ?: return
            worker.execute {
                saveDebug(debugShot.first, name)
                saveDebug(debugShot.second, "lock_wallpaper.png")
                debugShot.first.recycle()
                debugShot.second.recycle()
            }
        }
        fun dropDebugShot() {
            debugShot?.first?.recycle()
            debugShot?.second?.recycle()
        }
        if (debugShot == null) {
            shot.recycle()
            wallpaper?.recycle()
        }
        blurred?.recycle()
        val t4 = SystemClock.elapsedRealtimeNanos()
        val cpu = SystemClock.currentThreadTimeMillis() - cpu0
        cpuSinceStart += cpu
        fun ms(a: Long, b: Long) = (b - a) / 1_000_000
        Log.i(
            TAG,
            "Misura: tentativo ${attempt + 1}, ${ms(t0, t4)} ms (CPU $cpu ms, dall'accensione $cpuSinceStart ms): " +
                "sfondo ${ms(t0, t1)}, impaginazione ${ms(t1, t2)}, colori ${ms(t2, t3)}, debug ${ms(t3, t4)}",
        )
        val reading = colors?.let { Reading(it, measured?.layout) }
        handler.post {
            if (gen != generation) {
                dropDebugShot()
                return@post
            }
            when {
                wallpaper == null -> Log.w(TAG, "Colori del blocco non letti: sfondo non leggibile")
                reading == null -> {
                    saveDebugShot("lock_rejected.png")
                    retry("screenshot non adatto")
                }
                previous?.let { stable(it, reading) } == true || matchesSaved(reading) -> {
                    Log.i(TAG, "Misura: lettura salvata al tentativo ${attempt + 1}, CPU totale $cpuSinceStart ms")
                    worker.execute { LockColorStore.save(service, reading.colors, reading.layout) }
                    saveDebugShot("lock_ok.png")
                }
                else -> {
                    dropDebugShot()
                    // Il blocco compare con una dissolvenza e l'orologio si allunga: aspettiamo che
                    // colori e misure smettano di cambiare.
                    previous = reading
                    retry("blocco non ancora fermo")
                }
            }
        }
    }
}
