package com.homefilp.media

import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.notification.NotificationListenerService
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Icona di una notifica nella barra di stato, già disegnata. Se [tinted] prende il colore della barra,
 * altrimenti resta con i suoi colori (regola di System UI in [GrayscaleIcon]).
 */
data class StatusIcon(val packageName: String, val bitmap: Bitmap, val tinted: Boolean = true)

/**
 * Icone delle notifiche da mostrare nella nostra barra di stato, come le mostra One UI:
 * una per app, nell'ordine della tendina. Le aggiorna [MediaListenerService].
 */
object StatusIconRepository {
    private const val TAG = "HomeFilp/Status"

    /** Lato dell'icona in pixel dello schermo esterno (misurato sul blocco vero). */
    const val ICON_PX = 37

    /**
     * Come System UI (`max_notif_icons_on_lockscreen` e `config_simple_status_bar_max_notification_num`
     * = 3): oltre, al posto delle altre icone, un puntino ([overflow]).
     */
    private const val MAX_ICONS = 3

    private val _icons = MutableStateFlow<List<StatusIcon>>(emptyList())
    val icons: StateFlow<List<StatusIcon>> = _icons.asStateFlow()

    /** Vero se ci sono altre app oltre a [icons]: la barra mostra il puntino. */
    private val _overflow = MutableStateFlow(false)
    val overflow: StateFlow<Boolean> = _overflow.asStateFlow()

    fun refresh(service: NotificationListenerService) {
        val notifications = try {
            service.activeNotifications.orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifiche non leggibili", e)
            return
        }
        val ranking = service.currentRanking
        val order = ranking?.orderedKeys?.withIndex()?.associate { it.value to it.index }.orEmpty()
        val seen = HashSet<String>()
        val result = notifications
            .asSequence()
            // Le nostre notifiche no, tranne quelle di prova (solo build di debug).
            .filter {
                it.packageName != service.packageName || (debuggable(service) &&
                    (it.tag == com.homefilp.debug.NowBarProbe.STATUS_TAG || it.notification.channelId == com.homefilp.debug.NowBarProbe.CHANNEL))
            }
            // Le attività in corso stanno nella Now Bar: sul blocco vero non hanno l'icona (timer).
            // (quelle che One UI nasconde dalla Now Bar, per esempio di app senza "Notifiche live", hanno l'icona).
            .filter { !NowBarRepository.isNowBarItem(it, ranking) }
            .filter { sbn ->
                // Le notifiche silenziose (importanza bassa o minima) non compaiono nella barra di
                // stato: sul blocco vero mancano Spotify e il segnaposto della Now Bar di System UI.
                val r = NotificationListenerService.Ranking()
                ranking?.getRanking(sbn.key, r) != true || r.importance > NotificationManager.IMPORTANCE_LOW
            }
            .sortedBy { order[it.key] ?: Int.MAX_VALUE }
            .filter { seen.add(it.packageName) }
            .mapNotNull { sbn ->
                val loaded = try {
                    sbn.notification.smallIcon?.loadDrawable(service)
                } catch (e: Exception) {
                    Log.w(TAG, "Icona di ${sbn.packageName} non caricabile", e)
                    null
                } ?: return@mapNotNull null
                val drawable = GrayscaleIcon.statusBarDrawable(loaded)
                val tinted = GrayscaleIcon.isGrayscaleIcon(drawable)
                val bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
                drawable.setBounds(0, 0, ICON_PX, ICON_PX)
                drawable.draw(Canvas(bitmap))
                StatusIcon(sbn.packageName, bitmap, tinted)
            }
            .take(MAX_ICONS + 1)
            .toList()
        _icons.value = result.take(MAX_ICONS)
        _overflow.value = result.size > MAX_ICONS
        Log.i(TAG, "Icone nella barra di stato: ${result.take(MAX_ICONS).joinToString { it.packageName + if (it.tinted) "" else " (a colori)" }}" +
            if (result.size > MAX_ICONS) " e il puntino" else "")
    }

    private fun debuggable(service: NotificationListenerService) =
        service.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun clear() {
        _icons.value = emptyList()
        _overflow.value = false
    }
}
