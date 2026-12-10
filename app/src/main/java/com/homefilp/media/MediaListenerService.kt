package com.homefilp.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Dà a [MediaRepository] il diritto di leggere le sessioni multimediali e tiene aggiornate
 * le icone delle notifiche della nostra barra di stato ([StatusIconRepository]) e le attività
 * in corso della Now Bar ([NowBarRepository]).
 */
class MediaListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        MediaRepository.start(this)
        refresh()
    }

    override fun onListenerDisconnected() {
        MediaRepository.stop()
        StatusIconRepository.clear()
        NowBarRepository.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) = refresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) = refresh()

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) = refresh()

    private fun refresh() {
        try {
            MediaRepository.updateNotifications(activeNotifications.orEmpty())
        } catch (e: SecurityException) {
            // Accesso alle notifiche revocato: lo gestisce MediaRepository.
        }
        StatusIconRepository.refresh(this)
        NowBarRepository.refresh(this)
    }
}
