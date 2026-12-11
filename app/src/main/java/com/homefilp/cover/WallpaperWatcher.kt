package com.homefilp.cover

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.provider.Settings
import android.util.Log
import com.homefilp.ui.LockColorStore

/**
 * Si accorge subito di un cambio di sfondo, da qualunque segnale arrivi per primo:
 * - i colori dello sfondo cambiati (`WallpaperManager.OnColorsChangedListener`);
 * - il broadcast `ACTION_WALLPAPER_CHANGED`;
 * - le impostazioni di sistema con "wallpaper" nel nome (Samsung ne aggiorna alcune) e
 *   `lock_adaptive_color_sub` (colore adattivo o scelto).
 *
 * I segnali arrivano a raffica (più schermi, più impostazioni): [onChanged] viene chiamato una
 * volta sola, [DEBOUNCE_MS] dopo l'ultimo.
 *
 * A parte, [onFavoritesChanged] quando cambia l'elenco degli sfondi della FlexWindow
 * ([LockColorStore.FAVORITES_SETTING]: aggiunta, eliminazione o spostamento).
 */
class WallpaperWatcher(
    private val context: Context,
    private val handler: Handler,
    private val onFavoritesChanged: () -> Unit,
    private val onChanged: (source: String) -> Unit,
) {
    private companion object {
        const val TAG = "HomeFilp/Lock"
        const val DEBOUNCE_MS = 300L
    }

    private val wallpaperManager = WallpaperManager.getInstance(context)
    private var lastSource = ""
    private val fire = Runnable { onChanged(lastSource) }

    private fun signal(source: String) {
        Log.i(TAG, "Sfondo: segnale $source")
        lastSource = source
        handler.removeCallbacks(fire)
        handler.postDelayed(fire, DEBOUNCE_MS)
    }

    private val colorsListener = WallpaperManager.OnColorsChangedListener { _: WallpaperColors?, which: Int ->
        signal("colori cambiati (which=$which)")
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = signal("broadcast ${intent.action}")
    }

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            val key = uri?.lastPathSegment ?: return
            if (key == LockColorStore.FAVORITES_SETTING) {
                Log.i(TAG, "Sfondo: elenco degli sfondi cambiato")
                onFavoritesChanged()
                return
            }
            // Anche il passaggio tra colore adattivo e colore scelto cambia la replica.
            val relevant = key.contains("wallpaper", ignoreCase = true) || key == LockColorStore.ADAPTIVE_SETTING
            // Impostazioni che cambiano da sole a ogni disegno: non indicano un nuovo sfondo.
            if (!relevant || key == "wallpaper_finish_drawing") return
            signal("impostazione $key")
        }
    }

    private var running = false

    fun start() {
        if (running) return
        running = true
        wallpaperManager.addOnColorsChangedListener(colorsListener, handler)
        @Suppress("DEPRECATION")
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_WALLPAPER_CHANGED), Context.RECEIVER_EXPORTED)
        for (uri in listOf(Settings.System.CONTENT_URI, Settings.Secure.CONTENT_URI, Settings.Global.CONTENT_URI)) {
            context.contentResolver.registerContentObserver(uri, true, observer)
        }
    }

    fun stop() {
        handler.removeCallbacks(fire)
        if (!running) return
        running = false
        wallpaperManager.removeOnColorsChangedListener(colorsListener)
        try {
            context.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        }
        context.contentResolver.unregisterContentObserver(observer)
    }
}
