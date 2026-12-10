package com.homefilp.media

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Brano in riproduzione, come lo mostra la Now Bar. */
data class NowPlaying(
    val title: String,
    val artist: String,
    val appName: String,
    val art: Bitmap?,
    val isPlaying: Boolean,
    val canSkipPrevious: Boolean = true,
    val canSkipNext: Boolean = true,
    /**
     * Quando è comparsa la sessione di quest'app (`currentTimeMillis`). Ordina la card rispetto alle
     * attività in corso: One UI mette davanti la card aggiunta per ultima (`onNowBarItemUpdated added`).
     */
    val addedAt: Long = 0L,
    val packageName: String = "",
    /** Durata del brano (`METADATA_KEY_DURATION`), 0 se non nota. */
    val durationMs: Long = 0L,
    /** Posizione all'istante [positionAt] (`elapsedRealtime`), che avanza a [speed]. */
    val positionMs: Long = 0L,
    val positionAt: Long = 0L,
    val speed: Float = 0f,
    /** Azioni dell'app (Spotify: casuale e "aggiungi"), nella card espansa ai lati dei tasti. */
    val customActions: List<PlaybackState.CustomAction> = emptyList(),
    /** Icona piccola della notifica multimediale, davanti al titolo nella card espansa. */
    val appIcon: Icon? = null,
    /** Apre l'app: l'intent della notifica multimediale, altrimenti quello della sessione. */
    val contentIntent: PendingIntent? = null,
    /**
     * Quando è andata in pausa (`elapsedRealtime`), 0 se suona. One UI toglie la card della musica
     * dalla Now Bar ~60 s dopo la pausa (Spotify in pausa alle 17:04:14, card tolta alle 17:05:13).
     */
    val pausedAt: Long = 0L,
) {
    /** Vero finché la card va mostrata: in riproduzione, o in pausa da meno di [PAUSED_VISIBLE_MS]. */
    fun visibleAt(now: Long = SystemClock.elapsedRealtime()): Boolean =
        isPlaying || pausedAt == 0L || now - pausedAt < PAUSED_VISIBLE_MS

    companion object {
        const val PAUSED_VISIBLE_MS = 60_000L
    }

    /** Posizione attuale, calcolata come fa `PlaybackState`. */
    fun positionNow(): Long {
        if (positionAt == 0L) return positionMs
        val p = positionMs + ((SystemClock.elapsedRealtime() - positionAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

/**
 * Tiene traccia della sessione multimediale attiva (Spotify, YouTube Music, ...).
 * Funziona solo se [MediaListenerService] ha l'accesso alle notifiche.
 */
object MediaRepository {
    private const val TAG = "HomeFilp/Media"

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private var listenerComponent: ComponentName? = null
    private var active: MediaController? = null

    /** Tutte le sessioni, seguite per accorgersi di quella che passa in riproduzione. */
    private val watched = HashMap<MediaSession.Token, MediaController>()

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list.orEmpty()) }

    /** Solo per la sessione scelta. */
    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
    }

    /**
     * Per tutte le sessioni: quando una passa in riproduzione va scelta lei. L'elenco delle sessioni
     * cambia solo quando ne nasce o ne muore una: Spotify appena aperto non suona ancora, e senza
     * seguirla restava scelta un'altra sessione (per esempio una vecchia di Prime Video, senza brano).
     */
    private val watchCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onSessionDestroyed() = refresh()
    }

    fun start(context: Context) {
        if (sessionManager != null) return
        appContext = context.applicationContext
        val component = ComponentName(context, MediaListenerService::class.java)
        val manager = context.getSystemService(MediaSessionManager::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            sessionManager = manager
            listenerComponent = component
            pick(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.w(TAG, "Accesso alle notifiche non concesso", e)
        }
    }

    fun stop() {
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        sessionManager = null
        watch(emptyList())
        setActive(null)
        _nowPlaying.value = null
    }

    fun playPause() {
        val controller = active ?: return
        if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
            controller.transportControls.pause()
        } else {
            controller.transportControls.play()
        }
    }

    fun seekTo(ms: Long) = active?.transportControls?.seekTo(ms)

    fun customAction(action: PlaybackState.CustomAction) =
        active?.transportControls?.sendCustomAction(action, null)

    /** Icona e intent delle notifiche multimediali, per pacchetto (le aggiorna [MediaListenerService]). */
    private var notificationInfo: Map<String, Pair<Icon?, PendingIntent?>> = emptyMap()

    fun updateNotifications(notifications: Array<out StatusBarNotification>) {
        val info = notifications
            .filter { it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }
            .associate { it.packageName to (it.notification.smallIcon to it.notification.contentIntent) }
        if (info.keys != notificationInfo.keys || info.any { (k, v) -> notificationInfo[k]?.second != v.second }) {
            notificationInfo = info
            publish()
        }
    }

    fun next() = active?.transportControls?.skipToNext()

    fun previous() = active?.transportControls?.skipToPrevious()

    private fun refresh() {
        val manager = sessionManager ?: return
        val component = listenerComponent ?: return
        try {
            pick(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.w(TAG, "Accesso alle notifiche revocato", e)
            stop()
        }
    }

    /** Preferisce la sessione che sta suonando; altrimenti la più recente con un brano. */
    private fun pick(sessions: List<MediaController>) {
        watch(sessions)
        val best = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.metadata != null }
            ?: sessions.firstOrNull()
        if (best?.sessionToken != active?.sessionToken) setActive(best)
        publish()
    }

    private fun watch(sessions: List<MediaController>) {
        val tokens = sessions.map { it.sessionToken }.toSet()
        watched.entries.removeAll { (token, controller) ->
            (token !in tokens).also { if (it) controller.unregisterCallback(watchCallback) }
        }
        for (controller in sessions) {
            if (controller.sessionToken !in watched) {
                controller.registerCallback(watchCallback, handler)
                watched[controller.sessionToken] = controller
            }
        }
    }

    private fun setActive(controller: MediaController?) {
        active?.unregisterCallback(controllerCallback)
        active = controller
        controller?.registerCallback(controllerCallback, handler)
    }

    private fun publish() {
        val controller = active
        val metadata = controller?.metadata
        if (controller == null || metadata == null) {
            _nowPlaying.value = null
            return
        }
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        // Come System UI: prima l'immagine del brano (ART; Spotify vi mette la miniatura 16:9 del
        // video), poi la copertina dell'album.
        val art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val state = controller.playbackState
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val info = notificationInfo[controller.packageName]
        val previous = _nowPlaying.value
        val appName = appLabel(controller.packageName)
        _nowPlaying.value = NowPlaying(
            addedAt = if (previous == null || previous.appName != appName) System.currentTimeMillis() else previous.addedAt,
            title = title,
            artist = artist,
            appName = appName,
            art = art,
            isPlaying = isPlaying,
            // Senza stato di riproduzione non sappiamo: lasciamo i tasti attivi.
            canSkipPrevious = controller.playbackState?.let { it.actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L } ?: true,
            canSkipNext = controller.playbackState?.let { it.actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L } ?: true,
            packageName = controller.packageName,
            durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0),
            positionMs = state?.position ?: 0L,
            positionAt = state?.lastPositionUpdateTime ?: 0L,
            speed = if (isPlaying) state?.playbackSpeed ?: 1f else 0f,
            customActions = state?.customActions.orEmpty(),
            appIcon = info?.first,
            contentIntent = info?.second ?: controller.sessionActivity,
            pausedAt = when {
                isPlaying -> 0L
                previous != null && !previous.isPlaying && previous.pausedAt != 0L -> previous.pausedAt
                // Già in pausa quando l'abbiamo vista: l'ultimo aggiornamento della posizione è la pausa.
                previous == null && (state?.lastPositionUpdateTime ?: 0L) > 0L -> state!!.lastPositionUpdateTime
                else -> SystemClock.elapsedRealtime()
            },
        )
    }

    private fun appLabel(packageName: String): String {
        val pm = appContext?.packageManager ?: return packageName
        return try {
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (e: Exception) {
            packageName
        }
    }
}
