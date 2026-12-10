package com.homefilp.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Le icone del meteo della riga della data, quelle vere di One UI. L'Always On Display prende i
 * nomi dalla sua tabella `weather_solid_icon_names_one_ui_7_8` (30 condizioni, `stat_notify_*`,
 * a un colore) e i disegni da Samsung Meteo, che li contiene; noi facciamo lo stesso.
 *
 * La condizione invece non è leggibile da un'app (il provider di Samsung Meteo risponde solo a un
 * elenco di app di Samsung, AppSearch non mostra i suoi documenti): la riconosce
 * [LockLayoutSampler] dallo scatto del blocco, e qui resta l'ultima letta ([current]).
 */
internal object WeatherIcons {
    private const val TAG = "HomeFilp/Weather"
    private const val AOD = "com.samsung.android.app.aodservice"
    private const val WEATHER = "com.sec.android.daemonapp"
    private const val TABLE = "weather_solid_icon_names_one_ui_7_8"
    private const val PREFS = "weather_icon"

    /**
     * Riquadro dell'icona in em della data, misurato sul blocco vero ("gio 10 dic", luna con nuvola,
     * data 49,3 px; sovrapposizione col disegno vero 94%): lato 0,908 em, a 0,274 em dalla fine del
     * testo (avanzamento dell'ultimo carattere), centro 0,337 em sopra la linea di base. La
     * temperatura parte 0,01 em prima del bordo destro del riquadro.
     */
    const val ICON_EM = 0.908f
    const val GAP_EM = 0.274f
    const val RISE_EM = 0.337f
    const val TEXT_GAP_EM = -0.01f

    /** Oltre questo tempo l'ultima icona letta non vale più: si torna a sole o luna. */
    private const val MAX_AGE_MS = 3 * 60 * 60 * 1000L

    /** Coppie giorno/notte: la stessa condizione dopo l'alba o il tramonto. */
    private val DAY_NIGHT = listOf(
        "stat_notify_sunny" to "stat_notify_clear",
        "stat_notify_partly_cloud" to "stat_notify_partly_cloud_night",
        "stat_notify_mostly_sunny" to "stat_notify_mostly_clear",
        "stat_notify_mostly_cloudy" to "stat_notify_mostly_cloudy_night",
    )

    class Reading(val name: String, val time: Long)

    private val _current = MutableStateFlow<Reading?>(null)
    private var loaded = false

    /** L'ultima icona letta dal blocco vero, con l'ora della lettura. */
    fun current(context: Context): StateFlow<Reading?> {
        synchronized(this) {
            if (!loaded) {
                loaded = true
                val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                _current.value = p.getString("name", null)?.let { Reading(it, p.getLong("time", 0L)) }
            }
        }
        return _current.asStateFlow()
    }

    fun remember(context: Context, name: String) {
        val reading = Reading(name, System.currentTimeMillis())
        current(context)
        _current.value = reading
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("name", name).putLong("time", reading.time).apply()
    }

    /** L'icona da mostrare: l'ultima letta, voltata tra giorno e notte se serve; altrimenti sole o luna. */
    fun choose(reading: Reading?, night: Boolean, now: Long = System.currentTimeMillis()): String {
        val name = reading?.takeIf { now - it.time in 0..MAX_AGE_MS }?.name
            ?: return if (night) "stat_notify_clear" else "stat_notify_sunny"
        for ((day, nightName) in DAY_NIGHT) {
            if (name == day && night) return nightName
            if (name == nightName && !night) return day
        }
        return name
    }

    @Volatile private var namesCache: List<String>? = null

    /** I nomi delle icone dalla tabella dell'Always On Display; vuota se non leggibile. */
    @SuppressLint("DiscouragedApi")
    fun names(context: Context): List<String> {
        namesCache?.let { return it }
        val names = try {
            val res = context.createPackageContext(AOD, 0).resources
            val id = res.getIdentifier(TABLE, "array", AOD)
            if (id == 0) emptyList() else res.getStringArray(id).toList()
        } catch (e: Exception) {
            Log.w(TAG, "Tabella delle icone del meteo non leggibile", e)
            emptyList()
        }
        namesCache = names
        return names
    }

    @Volatile private var weatherContext: Context? = null

    /** Un disegno nuovo (da non condividere tra thread) dell'icona [name], o null. */
    @SuppressLint("DiscouragedApi")
    fun drawable(context: Context, name: String): Drawable? = try {
        val wx = weatherContext ?: context.createPackageContext(WEATHER, 0).also { weatherContext = it }
        val id = wx.resources.getIdentifier(name, "drawable", WEATHER)
        if (id == 0) null else wx.getDrawable(id)
    } catch (e: Exception) {
        Log.w(TAG, "Icona $name non leggibile", e)
        null
    }

    private val masks = LruCache<String, Bitmap>(8)

    /**
     * Maschera alfa (`ALPHA_8`) dell'icona per un riquadro di lato [side] px, a doppia risoluzione:
     * disegnata con un `Paint` prende il suo colore, la sua sfumatura o il vetro.
     */
    fun mask(context: Context, name: String, side: Float): Bitmap? {
        val px = ceil(side * 2).toInt().coerceAtLeast(1)
        val key = "$name|$px"
        masks.get(key)?.let { return it }
        val d = drawable(context, name) ?: return null
        val argb = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, px, px)
        d.draw(Canvas(argb))
        val alpha = argb.extractAlpha()
        argb.recycle()
        masks.put(key, alpha)
        return alpha
    }

    /** Disegni usati da [recognize], che gira su un solo thread alla volta. */
    private val recognizeDrawables = HashMap<String, Drawable?>()

    /**
     * Quale icona c'è nel riquadro ([left], [top], lato [side]) dello scatto: ognuna viene disegnata
     * lì e confrontata con i pixel di testo ([ink]) come intersezione su unione. Prima l'ultima letta:
     * se coincide almeno per [GOOD_MATCH] non si provano le altre. Null se nessuna supera [MIN_MATCH].
     */
    @Synchronized
    fun recognize(context: Context, left: Float, top: Float, side: Float, ink: (Int, Int) -> Boolean): Pair<String, Float>? {
        val x0 = left.toInt() - 1
        val y0 = top.toInt() - 1
        val n = ceil(side).toInt() + 3
        if (x0 < 0 || y0 < 0) return null
        val target = BooleanArray(n * n) { i -> ink(x0 + i % n, y0 + i / n) }
        if (target.count { it } < 10) return null
        val bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val alpha = IntArray(n * n)
        var best: Pair<String, Float>? = null
        val last = current(context).value?.name
        val order = listOfNotNull(last) + names(context).filter { it != last }
        for (name in order) {
            val d = recognizeDrawables.getOrPut(name) { drawable(context, name) } ?: continue
            bitmap.eraseColor(0)
            canvas.save()
            canvas.translate(left - x0, top - y0)
            canvas.scale(side / UNIT, side / UNIT)
            d.setBounds(0, 0, UNIT.roundToInt(), UNIT.roundToInt())
            d.draw(canvas)
            canvas.restore()
            bitmap.getPixels(alpha, 0, n, 0, 0, n, n)
            var inter = 0
            var union = 0
            for (i in alpha.indices) {
                val a = (alpha[i] ushr 24) > 127
                if (a && target[i]) inter++
                if (a || target[i]) union++
            }
            val score = if (union == 0) 0f else inter.toFloat() / union
            if (best == null || score > best.second) best = name to score
            if (name == last && score >= GOOD_MATCH) break
        }
        bitmap.recycle()
        return best?.takeIf { it.second >= MIN_MATCH }
    }

    private const val UNIT = 420f
    private const val MIN_MATCH = 0.6f
    private const val GOOD_MATCH = 0.8f
}
