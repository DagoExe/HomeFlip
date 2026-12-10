package com.homefilp.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.util.Log
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Giorno o notte per l'icona del meteo: notte quando il sole è sotto l'orizzonte (altezza sotto
 * −0,833°, la stessa soglia di alba e tramonto). La condizione meteo vera di Samsung Meteo non è
 * leggibile, ma così almeno sole e luna cambiano quando cambiano sul blocco vero.
 *
 * Posizione: l'ultima nota al sistema (permesso di posizione approssimativa, concesso via adb; niente
 * GPS). Senza, la longitudine viene dal fuso orario e la latitudine è 45°.
 */
internal object DayNight {
    private const val TAG = "HomeFilp/Lock"
    private const val HORIZON_DEG = -0.833
    private const val FALLBACK_LATITUDE = 45.0
    /** Ogni quanto rileggere la posizione nota. */
    private const val LOCATION_TTL_MS = 30 * 60 * 1000L

    private var cached: Pair<Double, Double>? = null
    private var cachedAt = 0L

    fun isNight(context: Context, millis: Long = System.currentTimeMillis()): Boolean {
        val (lat, lon) = position(context, millis)
        return sunElevation(lat, lon, millis) < HORIZON_DEG
    }

    @Synchronized
    private fun position(context: Context, millis: Long): Pair<Double, Double> {
        cached?.let { if (millis - cachedAt < LOCATION_TTL_MS) return it }
        val known = lastKnownLocation(context)
        val pos = if (known != null) {
            known.latitude to known.longitude
        } else {
            // Longitudine del fuso (15° per ora), senza ora legale.
            FALLBACK_LATITUDE to TimeZone.getDefault().rawOffset / 3_600_000.0 * 15.0
        }
        Log.i(TAG, "Giorno/notte: posizione ${if (known != null) "nota" else "stimata dal fuso orario"}")
        cached = pos
        cachedAt = millis
        return pos
    }

    private fun lastKnownLocation(context: Context): Location? {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return try {
            lm.allProviders
                .mapNotNull { lm.getLastKnownLocation(it) }
                .maxByOrNull { it.elapsedRealtimeNanos }
        } catch (e: SecurityException) {
            Log.w(TAG, "Posizione non leggibile", e)
            null
        }
    }

    /** Altezza del sole in gradi (formule approssimate dell'Astronomical Almanac, errore < 0,1°). */
    internal fun sunElevation(latitude: Double, longitude: Double, millis: Long): Double {
        val n = millis / 86_400_000.0 + 2440587.5 - 2451545.0
        val l = Math.toRadians((280.460 + 0.9856474 * n).mod(360.0))
        val g = Math.toRadians((357.528 + 0.9856003 * n).mod(360.0))
        val lambda = l + Math.toRadians(1.915) * sin(g) + Math.toRadians(0.020) * sin(2 * g)
        val epsilon = Math.toRadians(23.439 - 0.0000004 * n)
        val declination = asin(sin(epsilon) * sin(lambda))
        val rightAscension = atan2(cos(epsilon) * sin(lambda), cos(lambda))
        val gmstDeg = (280.46061837 + 360.98564736629 * n).mod(360.0)
        val hourAngle = Math.toRadians(gmstDeg + longitude) - rightAscension
        val phi = Math.toRadians(latitude)
        return Math.toDegrees(asin(sin(phi) * sin(declination) + cos(phi) * cos(declination) * cos(hourAngle)))
    }
}
