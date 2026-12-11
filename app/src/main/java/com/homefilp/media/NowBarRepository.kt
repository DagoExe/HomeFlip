package com.homefilp.media

import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.widget.RemoteViews
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Un'attività in corso della Now Bar (timer, navigazione, consegna, risultato sportivo...).
 *
 * One UI riconosce queste notifiche dagli extra `android.ongoingActivityNoti.*` ("notifiche live"
 * di Samsung) o dal flag delle notifiche in evidenza di Android 16; System UI li legge come
 * ascoltatore di notifiche, esattamente come facciamo noi.
 */
data class OngoingCard(
    val key: String,
    val packageName: String,
    val postTime: Long,
    /** Quando l'abbiamo vista per la prima volta: gli aggiornamenti non la riportano davanti. */
    val addedAt: Long,
    /** Stile dichiarato dall'app (`android.ongoingActivityNoti.style`), -1 se manca. */
    val style: Int,
    val icon: Icon?,
    val iconBitmap: Bitmap?,
    /**
     * Colore del cerchio dietro l'icona piccola. Il sublauncher usa `NowBarItem.chipBackground`, che
     * System UI (`OngoingActivityData`, `OngoingActivityController.onEntryUpdated`) prende da
     * `chipBgColor` (0, trasparente, se manca; timer #4E9C9C) e, per le notifiche in evidenza di
     * Android 16, dal `color` della notifica o, se è 0, da `notification_default_color_light`.
     */
    val iconBackground: Int,
    /**
     * Al posto dell'icona nel cerchio, l'icona dell'app (Maps). Regola del sublauncher
     * (`SubLauncherNowBarOngoingCardView`, `m05.C0`): con "icone delle app nelle notifiche" attivo
     * (`Settings.System show_notification_app_icon`, predefinito 1), a meno che la notifica chieda
     * l'icona piccola (`android.showSmallIcon`, che System UI passa come `nowbar_key_only_small_icon`:
     * lo usa il timer dell'Orologio).
     */
    val appIcon: Boolean = false,
    /** Colore dell'alone attorno all'icona (`chipBgColor`), o null. */
    val glow: Int?,
    /**
     * Icona della Now Bar (`nowbarIcon`, per Maps la freccia della svolta, nera). Quando a sinistra
     * c'è l'icona dell'app, la card espansa vera la disegna a destra.
     */
    val sideIcon: Icon? = null,
    /** Colore della card (`bgColor`), o null per quello predefinito. */
    val background: Int?,
    val primary: CharSequence?,
    val secondary: CharSequence?,
    /** Cronometro: istante di riferimento e verso; null se la notifica non ne ha. */
    val chronometerBase: Long?,
    val chronometerCountDown: Boolean,
    val progress: Int,
    val progressMax: Int,
    val progressIndeterminate: Boolean,
    /** Layout già pronto fornito dall'app per la Now Bar della FlexWindow, se c'è. */
    val subScreenView: RemoteViews?,
    /** Layout per la Now Bar dello schermo interno: lo usiamo se manca quello della FlexWindow. */
    val nowBarView: RemoteViews?,
    /**
     * Cronometro come layout dell'app (`chronometerRemoteView`; il timer dell'Orologio lo usa per il
     * conto alla rovescia, con `when` che non porta il tempo). La card ne prende il `Chronometer`.
     */
    val chronometerView: RemoteViews?,
    /** Azioni da mostrare a destra (le ultime `actionPrimarySet` della notifica). */
    val actions: List<Notification.Action>,
    /** Tutte le azioni della notifica: nella card espansa, a tutta larghezza (timer: Annulla, Pausa). */
    val allActions: List<Notification.Action>,
    val intent: PendingIntent?,
    /**
     * Chiamata (`Notification.CallStyle`): `android.callType`, 1 in arrivo, 2 in corso, 3 filtro
     * chiamate; 0 se non è una chiamata. Il sublauncher usa la card della chiamata
     * (`SubLauncherNowBarCallCardView`) per 1 e 2, quella normale per gli altri.
     */
    val callType: Int = 0,
    /**
     * `nowbarCallChronometerWithText`: nella card della chiamata in corso il testo secondario resta
     * accanto al cronometro; senza, il cronometro lo sostituisce.
     */
    val callChronometerWithText: Boolean = false,
) {
    /** Si disegna con la card della chiamata (chiamata in arrivo o in corso). */
    val isCallCard: Boolean get() = callType == CALL_INCOMING || callType == CALL_ONGOING

    companion object {
        const val CALL_INCOMING = 1
        const val CALL_ONGOING = 2
    }
}

/** Le attività in corso da mostrare nella Now Bar, nell'ordine della tendina. Le aggiorna [MediaListenerService]. */
object NowBarRepository {
    private const val TAG = "HomeFilp/NowBar"
    private const val PREFIX = "android.ongoingActivityNoti."
    const val KEY_STYLE = PREFIX + "style"

    /** `Notification.FLAG_PROMOTED_ONGOING` (Android 16, notifiche "Live Update"). */
    private const val FLAG_PROMOTED_ONGOING = 0x00040000

    private val _cards = MutableStateFlow<List<OngoingCard>>(emptyList())
    val cards: StateFlow<List<OngoingCard>> = _cards.asStateFlow()

    /** Chiavi già scritte nel log, per non ripetere lo stesso dump a ogni aggiornamento. */
    private val logged = HashMap<String, Int>()

    /** Prima comparsa di ogni attività, per chiave. */
    private val firstSeen = HashMap<String, Long>()

    fun refresh(service: NotificationListenerService) {
        showAppIcons = android.provider.Settings.System.getInt(service.contentResolver, "show_notification_app_icon", 1) == 1
        val notifications = try {
            service.activeNotifications.orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifiche non leggibili", e)
            return
        }
        val ranking = try {
            service.currentRanking
        } catch (e: Exception) {
            null
        }
        val result = notifications
            // Il riepilogo di gruppo (il timer dell'Orologio ne pubblica uno quasi vuoto) non va nella Now Bar.
            .filter { isNowBarItem(it, ranking) && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .mapNotNull { sbn ->
                try {
                    parse(sbn)
                } catch (e: Exception) {
                    Log.w(TAG, "Attività di ${sbn.packageName} non leggibile", e)
                    null
                }
            }
            // Come la tendina: con due timer One UI mette davanti la notifica id 0 (che l'Orologio usa
            // per il più recente), anche se l'altra è comparsa dopo.
            .let { list ->
                val order = try {
                    service.currentRanking?.orderedKeys?.withIndex()?.associate { it.value to it.index }.orEmpty()
                } catch (e: Exception) {
                    emptyMap()
                }
                list.sortedWith(compareBy<OngoingCard> { order[it.key] ?: Int.MAX_VALUE }.thenByDescending { it.addedAt })
            }
        firstSeen.keys.retainAll(result.map { it.key }.toSet())
        _cards.value = result
    }

    fun clear() {
        firstSeen.clear()
        _cards.value = emptyList()
    }

    /**
     * Vero se One UI mostrerebbe questa notifica nella Now Bar (esclusa la musica, che ha la sua card).
     * Le regole di `OngoingActivityDataHelper.shouldHide` di System UI che un'app può controllare:
     * - l'app deve avere le "Notifiche live" attive (`NotificationEntry.isPromotedState`, cioè
     *   `Ranking.isOngoingActivityTurnedOn()`, metodo di Samsung letto per reflection: se manca, non si
     *   filtra). Samsung le consente solo alle app di un suo elenco; le altre restano nella barra di stato;
     * - stile (`android.ongoingActivityNoti.style`) non oltre 1.
     * Non replicate: profilo diverso (riceviamo solo quelle dell'utente attuale), app in primo piano
     * (in primo piano c'è la nostra schermata), e le condizioni interne di System UI (`mIsBindCutOff`,
     * elenco delle app in picture-in-picture). I riepiloghi di gruppo li toglie [refresh].
     */
    fun isNowBarItem(sbn: StatusBarNotification, ranking: NotificationListenerService.RankingMap?): Boolean {
        val n = sbn.notification
        // La card della musica la pubblica System UI come segnaposto vuoto: la disegniamo dalla sessione.
        if (sbn.packageName == "com.android.systemui" && n.channelId == "MediaOngoingActivity") return false
        if (n.extras.getString(Notification.EXTRA_TEMPLATE) == Notification.MediaStyle::class.java.name) return false
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false
        if (!n.extras.containsKey(KEY_STYLE) && (n.flags and FLAG_PROMOTED_ONGOING) == 0 && !isCall(n)) return false
        if (n.extras.getInt(KEY_STYLE, -1) > 1) return false
        // Le chiamate compaiono anche senza "Notifiche live": l'app Telefono non le ha
        // (`allowOngoingActivity` assente) e la card vera c'è (verificato l'11/12/2026).
        if (isCall(n)) return true
        return liveAllowed(sbn, ranking) != false
    }

    /**
     * Notifica di una chiamata. System UI (`OngoingActivityDataHelper.isOnlyShownNowbar`) mette nella
     * Now Bar ogni notifica `Notification.CallStyle`, di qualsiasi app, anche senza gli extra Samsung:
     * l'app Telefono (`com.samsung.android.incallui`) aggiunge solo `nowbarCallChronometerWithText`.
     */
    private fun isCall(n: Notification): Boolean =
        n.extras.getString(Notification.EXTRA_TEMPLATE) == Notification.CallStyle::class.java.name

    private val turnedOn: java.lang.reflect.Method? by lazy {
        try {
            NotificationListenerService.Ranking::class.java.getMethod("isOngoingActivityTurnedOn")
        } catch (e: Throwable) {
            Log.w(TAG, "Ranking.isOngoingActivityTurnedOn non disponibile: le attività in corso non si filtrano", e)
            null
        }
    }

    /** "Notifiche live" attive per l'app della notifica; null se non si sa. */
    private fun liveAllowed(sbn: StatusBarNotification, ranking: NotificationListenerService.RankingMap?): Boolean? {
        val method = turnedOn ?: return null
        val r = NotificationListenerService.Ranking()
        if (ranking?.getRanking(sbn.key, r) != true) return null
        return try {
            method.invoke(r) as? Boolean
        } catch (e: Throwable) {
            null
        }
    }

    @Volatile private var showAppIcons = true

    /** `@android:color/notification_default_color_light` (#1B6CF7 su One UI 9). */
    @Suppress("DiscouragedApi")
    private val defaultChipColor: Int by lazy {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier("notification_default_color_light", "color", "android")
        if (id != 0) res.getColor(id, null) else 0xFF1B6CF7.toInt()
    }

    private fun parse(sbn: StatusBarNotification): OngoingCard {
        val n = sbn.notification
        val e = n.extras
        logOnce(sbn)
        // `chipIcon` è per la pillola della barra di stato; la card usa l'icona piccola della notifica
        // (timer: clessidra 0x7f080377 nella card, 0x7f080378 nel chip, dal log di System UI).
        val icon = icon(e, "nowbarIcon") ?: n.smallIcon ?: icon(e, "chipIcon")
        val showChronometer = e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        // One UI mostra l'avanzamento solo dagli extra Samsung: Maps ha `ProgressStyle` standard e la
        // card vera non ha la barra. Quelli standard valgono solo per le notifiche in evidenza senza stile.
        val samsung = e.containsKey(KEY_STYLE)
        val progressMax = int(e, "progressMax") ?: if (samsung) 0 else e.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        // Chiamata: System UI passa `android.callType` e il `when` della notifica (`nowbar_key_when`);
        // la card della chiamata colora cerchio e alone con il `color` della notifica (`cardIconBg`).
        val callType = if (isCall(n)) e.getInt(EXTRA_CALL_TYPE, 0) else 0
        val callCard = callType == OngoingCard.CALL_INCOMING || callType == OngoingCard.CALL_ONGOING
        val onlyAppIcon = e.getBundle(PREFIX + "nowbarExtraData")?.getBoolean("nowbar_key_only_app_icon") == true
        return OngoingCard(
            key = sbn.key,
            packageName = sbn.packageName,
            postTime = sbn.postTime,
            addedAt = firstSeen.getOrPut(sbn.key) { System.currentTimeMillis() },
            style = e.getInt(KEY_STYLE, -1),
            icon = icon,
            iconBitmap = bitmap(e, "nowbarIcon") ?: bitmap(e, "chipIcon"),
            iconBackground = when {
                callCard -> n.color
                (n.flags and FLAG_PROMOTED_ONGOING) != 0 -> n.color.takeIf { it != 0 } ?: defaultChipColor
                else -> int(e, "chipBgColor") ?: 0
            },
            // La card della chiamata (`SubLauncherNowBarCallCardView.S`) mostra l'icona dell'app anche
            // se l'app lo chiede con `nowbar_key_only_app_icon`.
            appIcon = (showAppIcons && !e.getBoolean("android.showSmallIcon")) || (callCard && onlyAppIcon),
            glow = if (callCard) n.color.takeIf { it != 0 } else int(e, "chipBgColor"),
            sideIcon = icon(e, "nowbarIcon"),
            background = int(e, "bgColor"),
            primary = text(e, "nowbarPrimaryInfo") ?: text(e, "primaryInfo")
                ?: e.getCharSequence(Notification.EXTRA_TITLE),
            secondary = text(e, "nowbarSecondaryInfo") ?: text(e, "secondaryInfo")
                ?: e.getCharSequence(Notification.EXTRA_TEXT),
            // Il cronometro della chiamata parte dal `when` della notifica, solo per la chiamata in corso.
            chronometerBase = when {
                callCard -> n.`when`.takeIf { callType == OngoingCard.CALL_ONGOING && it > 0 }
                showChronometer -> n.`when`
                else -> null
            },
            chronometerCountDown = e.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN),
            progress = int(e, "progress") ?: e.getInt(Notification.EXTRA_PROGRESS, 0),
            progressMax = progressMax,
            progressIndeterminate = e.getBoolean(PREFIX + "progressIndeterminate") ||
                e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE),
            subScreenView = remoteViews(e, "subScreenNowbarRemoteView"),
            nowBarView = remoteViews(e, "nowbarRemoteView"),
            chronometerView = remoteViews(e, "chronometerRemoteView"),
            // Il timer ha [Annulla, Pausa] con `actionPrimarySet` 1 e la card vera mostra Pausa: le ultime.
            // La card chiusa della chiamata non ha tasti (`sub_launcher_nowbar_call_layout`).
            actions = if (callCard) emptyList() else n.actions.orEmpty().takeLast(int(e, "actionPrimarySet") ?: 0),
            allActions = n.actions.orEmpty().toList(),
            intent = pendingIntent(e, "nowbarPendingIntentOnSubScreen") ?: n.contentIntent,
            callType = callType,
            callChronometerWithText = e.getBoolean(PREFIX + "nowbarCallChronometerWithText"),
        )
    }

    /** `Notification.EXTRA_CALL_TYPE`, scritto da `CallStyle`. */
    private const val EXTRA_CALL_TYPE = "android.callType"

    private fun raw(e: Bundle, name: String): Any? =
        @Suppress("DEPRECATION") e.get(PREFIX + name)

    private fun text(e: Bundle, name: String): CharSequence? =
        (raw(e, name) as? CharSequence)?.takeIf { it.isNotBlank() }

    private fun int(e: Bundle, name: String): Int? = raw(e, name) as? Int

    private fun icon(e: Bundle, name: String): Icon? = raw(e, name) as? Icon

    private fun bitmap(e: Bundle, name: String): Bitmap? = raw(e, name) as? Bitmap

    private fun remoteViews(e: Bundle, name: String): RemoteViews? = raw(e, name) as? RemoteViews

    private fun pendingIntent(e: Bundle, name: String): PendingIntent? = raw(e, name) as? PendingIntent

    /** Scrive nel log tutti gli extra della Now Bar di una notifica, per studiare le app nuove. */
    private fun logOnce(sbn: StatusBarNotification) {
        val e = sbn.notification.extras
        // Delle chiamate solo tipo e stile: nome e numero di chi chiama non vanno nel log.
        val keys = e.keySet().filter {
            it.startsWith(PREFIX) || it == EXTRA_CALL_TYPE || it == "android.callChipBg" || it == Notification.EXTRA_TEMPLATE
        }.sorted()
        val summary = keys.joinToString { k ->
            val v = @Suppress("DEPRECATION") e.get(k)
            "${k.removePrefix(PREFIX)}=${describe(v)}"
        }
        val hash = summary.hashCode()
        if (logged[sbn.key] == hash) return
        logged[sbn.key] = hash
        Log.i(
            TAG,
            "Attività ${sbn.packageName} (${sbn.notification.channelId}, flags=0x" +
                Integer.toHexString(sbn.notification.flags) + "): $summary",
        )
    }

    private fun describe(v: Any?): String = when (v) {
        null -> "null"
        is CharSequence -> "\"$v\""
        is Int -> "$v (#${Integer.toHexString(v)})"
        is RemoteViews -> "RemoteViews(${v.`package`}, layout=0x${Integer.toHexString(v.layoutId)})"
        is Bitmap -> "Bitmap(${v.width}x${v.height})"
        else -> v.toString().take(120)
    }
}
