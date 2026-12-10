package com.homefilp.debug

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import java.io.File

/**
 * Prova: disegna le icone del meteo delle tabelle dell'Always On Display in `files/weather_<tabella>.png`.
 * `adb shell am broadcast -a com.homefilp.debug.WEATHER -p com.homefilp`
 */
object WeatherProbe {
    private const val TAG = "HomeFilp/Weather"
    private const val AOD = "com.samsung.android.app.aodservice"
    private const val WEATHER = "com.sec.android.daemonapp"
    private val TABLES = listOf(
        "weather_mono_icon_names_one_ui_7_8", "weather_solid_icon_names_one_ui_7_8",
        "weather_icon_names_one_ui_8", "weather_whitebg_icon_names_one_ui_8",
    )

    @SuppressLint("DiscouragedApi")
    fun run(context: Context) {
        val aod = context.createPackageContext(AOD, 0)
        val res = aod.resources
        val wx = context.createPackageContext(WEATHER, 0)
        for (table in TABLES) {
            val arrayId = res.getIdentifier(table, "array", AOD)
            val names = if (arrayId != 0) res.getStringArray(arrayId) else emptyArray()
            val size = 96
            val bitmap = Bitmap.createBitmap(size * 10, size * 3, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(40, 60, 90))
            names.forEachIndexed { i, name ->
                val id = wx.resources.getIdentifier(name, "drawable", WEATHER)
                val d = if (id != 0) wx.getDrawable(id) else null
                if (i == 3) Log.i(TAG, "$table[$i] $name: ${d?.javaClass?.simpleName} ${d?.intrinsicWidth}x${d?.intrinsicHeight}")
                d ?: return@forEachIndexed
                d.setBounds((i % 10) * size + 8, (i / 10) * size + 8, (i % 10) * size + size - 8, (i / 10) * size + size - 8)
                d.draw(canvas)
            }
            File(context.filesDir, "weather_$table.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // Icone piene una per una, 420 px, solo alfa.
        val solid = res.getStringArray(res.getIdentifier("weather_solid_icon_names_one_ui_7_8", "array", AOD))
        val dir = File(context.filesDir, "wx").apply { mkdirs() }
        for (name in solid) {
            val d = wx.getDrawable(wx.resources.getIdentifier(name, "drawable", WEATHER)) ?: continue
            val b = Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 420, 420)
            d.draw(Canvas(b))
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        Log.i(TAG, "Fine")
    }
}
