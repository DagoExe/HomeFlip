package com.homefilp.ui

import android.content.Context
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Colori e impaginazione letti dalla schermata di blocco vera ([LockColorSampler],
 * [LockLayoutSampler]), ricordati per ogni sfondo (fino a [MAX_SAMPLES]): tornando a uno sfondo già
 * visto la replica è subito giusta, senza aspettare il prossimo blocco. Salvati nelle preferenze e
 * osservabili dalla schermata già aperta.
 *
 * [resolve] sceglie:
 * - impaginazione: l'ultima letta con lo stesso sfondo, altrimenti [LockLayout.Default];
 * - colori, in modalità adattiva: gli ultimi letti con lo stesso sfondo, altrimenti il calcolo di
 *   One UI sullo sfondo attuale ([AdaptiveColor]);
 * - colori, con un colore scelto dall'utente: gli ultimi letti in quella modalità (lo sfondo non
 *   conta), altrimenti i colori misurati a mano ([LockColors.Measured]).
 *
 * Il blocco viene riletto a ogni accensione, quindi le scelte di riserva durano al massimo fino al
 * prossimo blocco.
 */
internal object LockColorStore {
    private const val TAG = "HomeFilp/Lock"
    private const val PREFS = "lock_colors"
    private const val KEY_SAMPLES = "samples"
    private const val MAX_SAMPLES = 12
    const val ADAPTIVE_SETTING = "lock_adaptive_color_sub"

    class Sample(
        val colors: LockColors,
        /** Impaginazione letta insieme ai colori; null se non è stato possibile misurarla. */
        val layout: LockLayout?,
        /** `lock_adaptive_color_sub` quando è stato letto. */
        val adaptive: Boolean,
        /** Seed e zona dello sfondo ([AdaptiveColor.wallpaperColors]) quando è stato letto. */
        val wallpaper: Pair<Int, Int>?,
        /** Impronta dello sfondo ([CoverWallpaper.fingerprint]); manca nelle letture più vecchie. */
        val print: IntArray?,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("colors", colors.encode())
            .put("adaptive", adaptive)
            .apply {
                layout?.let { put("layout", it.encode()) }
                wallpaper?.let { put("seed", it.first); put("area", it.second) }
                print?.let { p -> put("print", JSONArray(p.toList())) }
            }

        companion object {
            fun fromJson(o: JSONObject): Sample? {
                val colors = LockColors.decode(o.optString("colors")) ?: return null
                val layout = o.optString("layout").takeIf { it.isNotEmpty() }?.let(LockLayout::decode)
                val wallpaper = if (o.has("seed")) o.getInt("seed") to o.getInt("area") else null
                val print = o.optJSONArray("print")?.let { a -> IntArray(a.length()) { a.getInt(it) } }
                return Sample(colors, layout, o.optBoolean("adaptive", true), wallpaper, print)
            }
        }
    }

    /** Quello che la replica deve mostrare. */
    class Look(val colors: LockColors, val layout: LockLayout)

    /** Le letture, dalla più recente. */
    private val state = MutableStateFlow<List<Sample>>(emptyList())
    private var loaded = false

    /**
     * Cresce a ogni ricomparsa della schermata e a ogni cambio di sfondo o di modalità del colore:
     * [resolve] va ripetuto e lo sfondo sfocato riletto.
     */
    val refreshTick = MutableStateFlow(0)

    fun refresh() {
        CoverWallpaper.invalidate()
        refreshTick.value++
    }

    fun samples(context: Context): StateFlow<List<Sample>> {
        load(context)
        return state
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val list = ArrayList<Sample>()
        p.getString(KEY_SAMPLES, null)?.let { text ->
            try {
                val array = JSONArray(text)
                for (i in 0 until array.length()) Sample.fromJson(array.getJSONObject(i))?.let(list::add)
            } catch (e: Exception) {
                Log.w(TAG, "Letture salvate non leggibili", e)
            }
        }
        // Formato precedente: una sola lettura in chiavi separate.
        if (list.isEmpty()) {
            p.getString("colors", null)?.let(LockColors::decode)?.let { colors ->
                val wallpaper = if (p.contains("seed")) p.getInt("seed", 0) to p.getInt("area", 0) else null
                val layout = p.getString("layout", null)?.let(LockLayout::decode)
                list += Sample(colors, layout, p.getBoolean("adaptive", true), wallpaper, null)
            }
        }
        state.value = list
    }

    /** Salva colori e impaginazione appena letti dal blocco, al posto della lettura precedente con lo stesso sfondo. */
    @Synchronized
    fun save(context: Context, colors: LockColors, layout: LockLayout?) {
        load(context)
        // L'icona del meteo non dipende dallo sfondo: vale l'ultima letta, qualunque sia.
        layout?.weatherIcon?.let { WeatherIcons.remember(context, it) }
        val sample = Sample(
            colors, layout, isAdaptive(context), AdaptiveColor.wallpaperColors(context), CoverWallpaper.fingerprint(context),
        )
        val list = ArrayList<Sample>()
        list += sample
        state.value.filterTo(list) { old ->
            !(old.adaptive == sample.adaptive && sameWallpaper(old, sample.wallpaper, sample.print))
        }
        while (list.size > MAX_SAMPLES) list.removeAt(list.lastIndex)
        val array = JSONArray().also { a -> list.forEach { a.put(it.toJson()) } }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .clear()
            .putString(KEY_SAMPLES, array.toString())
            .apply()
        Log.i(TAG, "Colori letti dal blocco (adattivo=${sample.adaptive}): $colors")
        Log.i(TAG, "Impaginazione letta dal blocco: ${layout ?: "non misurata"} (${list.size} sfondi ricordati)")
        state.value = list
    }

    /**
     * La lettura [sample] è stata fatta con lo sfondo descritto da [wallpaper] e [print]?
     * Con le impronte si confrontano quelle; altrimenti i colori di One UI. Se non si sa nulla
     * (sfondo e API nascosta non leggibili) lo consideriamo uguale.
     */
    private fun sameWallpaper(sample: Sample, wallpaper: Pair<Int, Int>?, print: IntArray?): Boolean {
        if (sample.print != null && print != null) return samePrint(sample.print, print)
        return sample.wallpaper == null || wallpaper == null || similar(sample.wallpaper, wallpaper)
    }

    /** Impronte dello stesso sfondo: scarto medio per canale sotto 4 livelli. */
    private fun samePrint(a: IntArray, b: IntArray): Boolean {
        if (a.size != b.size) return false
        var sum = 0L
        for (i in a.indices) for (shift in intArrayOf(16, 8, 0)) {
            sum += kotlin.math.abs(((a[i] shr shift) and 0xFF) - ((b[i] shr shift) and 0xFF))
        }
        return sum.toDouble() / (a.size * 3) < 4.0
    }

    /**
     * Stesso sfondo: il seed coincide (±3 livelli per canale) e il colore della zona è vicino
     * (±10): One UI lo ricalcola e con lo stesso sfondo è variato fino a 4 livelli (Baltic:
     * `#5C5C62`–`#606065`).
     */
    private fun similar(a: Pair<Int, Int>, b: Pair<Int, Int>): Boolean {
        fun close(x: Int, y: Int, tolerance: Int) = (0..2).all { c ->
            kotlin.math.abs(((x shr (8 * c)) and 0xFF) - ((y shr (8 * c)) and 0xFF)) <= tolerance
        }
        return close(a.first, b.first, 3) && close(a.second, b.second, 10)
    }

    fun isAdaptive(context: Context): Boolean =
        Settings.System.getInt(context.contentResolver, ADAPTIVE_SETTING, 1) == 1

    /** Colori e impaginazione da usare adesso (vedi la descrizione della classe). Fa letture lente: non sul thread principale. */
    fun resolve(context: Context, samples: List<Sample>): Look {
        val adaptive = isAdaptive(context)
        val wallpaper = AdaptiveColor.wallpaperColors(context)
        val print = CoverWallpaper.fingerprint(context)
        val here = samples.filter { sameWallpaper(it, wallpaper, print) }
        val layout = here.firstNotNullOfOrNull { it.layout } ?: LockLayout.Default
        val colors = if (adaptive) {
            here.firstOrNull { it.adaptive }?.colors
                ?: wallpaper?.let { LockColors.fromBase(AdaptiveColor.fromWallpaperColors(it)) }
        } else {
            samples.firstOrNull { !it.adaptive }?.colors
        } ?: LockColors.Measured
        if (here.isEmpty()) Log.i(TAG, "Sfondo mai letto dal blocco: impaginazione predefinita e colori calcolati")
        return Look(colors, layout)
    }
}
