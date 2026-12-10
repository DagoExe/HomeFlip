package com.homefilp

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import com.homefilp.cover.CoverWatcherService
import com.homefilp.media.MediaListenerService

/**
 * Interruttore generale dell'app, dalla schermata sullo schermo interno ([MainActivity]).
 *
 * Spento, la FlexWindow torna quella di One UI: il servizio di accessibilità resta abilitato (un'app
 * non può riabilitarlo da sola) ma non apre più la nostra schermata, non legge il blocco e non ascolta
 * più gli eventi; l'ascoltatore delle notifiche si scollega. I permessi restano concessi.
 */
object AppSettings {
    private const val PREFS = "settings"
    private const val KEY_ENABLED = "enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled).apply()
        CoverWatcherService.instance?.applyEnabled()
        if (enabled) {
            // Funziona solo se l'accesso alle notifiche è concesso; altrimenti non fa nulla.
            NotificationListenerService.requestRebind(ComponentName(context, MediaListenerService::class.java))
        } else {
            MediaListenerService.instance?.requestUnbind()
        }
    }
}
