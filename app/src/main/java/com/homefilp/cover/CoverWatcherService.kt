package com.homefilp.cover

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.Executors
import com.homefilp.AppSettings
import com.homefilp.debug.BlurProbe

/**
 * Osserva lo schermo esterno e, appena il telefono chiuso viene sbloccato, apre
 * [CoverActivity] sulla FlexWindow, sopra la home di sistema (dove sta il Now Brief).
 *
 * È un servizio di accessibilità perché così Android gli permette di aprire
 * un'Activity anche quando l'app non è in primo piano, e lo tiene sempre attivo.
 * Non disegna niente sopra la schermata di blocco.
 */
class CoverWatcherService : AccessibilityService() {

    companion object {
        private const val TAG = "HomeFilp/Cover"
        private const val ACTION_DUMP = "com.homefilp.debug.DUMP"
        private const val ACTION_SHOW = "com.homefilp.debug.SHOW"
        private const val ACTION_PROBE = "com.homefilp.debug.PROBE"
        private const val ACTION_SHOT = "com.homefilp.debug.SHOT"
        private const val ACTION_ONGOING = "com.homefilp.debug.ONGOING"
        private const val ACTION_WEATHER = "com.homefilp.debug.WEATHER"
        private const val ACTION_ENABLED = "com.homefilp.debug.ENABLED"
        private const val UNLOCK_POLL_MS = 250L
        private const val UNLOCK_RECENT_MS = 1500L
        /** Riaggiornamenti dopo un cambio di sfondo, mentre One UI ricalcola i suoi colori. */
        private val WALLPAPER_RECHECK_MS = longArrayOf(1000L, 2500L, 5000L)
        /**
         * Attesa dopo l'ultimo cambio dell'elenco degli sfondi o dello sfondo prima di controllare se ne
         * è stato eliminato uno: lo sfondo nuovo deve essere già leggibile.
         */
        private const val FAVORITES_SETTLE_MS = 3000L
        /** Dopo una chiusura dell'utente, per quanto la home della FlexWindow non va sostituita. */
        private const val IGNORE_HOME_AFTER_CLOSE_MS = 2000L
        /** Tempo massimo tra l'inizio del gesto Home e la comparsa della home (misurato: 0,75–1 s). */
        private const val HOME_GESTURE_WINDOW_MS = 2500L
        /** Dopo il gesto Home sulla striscia: quando aprire la schermata e quando ricontrollare. */
        private const val STRIP_LAUNCH_DELAY_MS = 350L
        private const val STRIP_RETRY_DELAY_MS = 1000L
        private const val LAUNCHER_PACKAGE = "com.sec.android.app.launcher"
        private const val SYSTEMUI_PACKAGE = "com.android.systemui"
        private const val WALLET_PACKAGE = "com.samsung.android.spay"
        private const val ENSURE_VISIBLE_MS = 600L

        /** Il servizio attivo, se l'utente lo ha abilitato. Serve a MainActivity per la prova. */
        var instance: CoverWatcherService? = null
            private set
    }

    private lateinit var displayManager: DisplayManager
    private lateinit var keyguardManager: KeyguardManager
    private var coverDisplayId = Display.INVALID_DISPLAY
    private var lastCoverState = Display.STATE_UNKNOWN

    /** Interruttore generale ([AppSettings]): spento, la FlexWindow resta quella di One UI. */
    private var enabled = true
    /** Gli eventi chiesti nell'XML del servizio, da rimettere quando l'app torna attiva. */
    private var configuredEventTypes = 0

    /**
     * Applica l'interruttore generale. Spento: chiude la nostra schermata, ferma lettura del blocco,
     * controllo dello sblocco, striscia del gesto Home e osservatore dello sfondo, e chiede al sistema
     * di non mandare più eventi. Acceso: riparte come all'avvio del servizio.
     */
    fun applyEnabled() {
        val wanted = AppSettings.isEnabled(this)
        if (wanted == enabled) return
        enabled = wanted
        Log.i(TAG, if (wanted) "HomeFlip attivato" else "HomeFlip disattivato")
        serviceInfo = serviceInfo?.apply { eventTypes = if (wanted) configuredEventTypes else 0 }
        if (wanted) {
            wallpaperWatcher.start()
            com.homefilp.ui.LockColorStore.refresh()
            handler.post(forgetRemovedWallpapers)
            wasLocked = keyguardManager.isKeyguardLocked
            lastCoverState = Display.STATE_UNKNOWN
            onCoverStateChanged()
        } else {
            homeStripHide()
            wallpaperWatcher.stop()
            lockSampler.cancel()
            handler.removeCallbacksAndMessages(null)
            homeGestureAt = 0L
            CoverActivity.closeIfOpen("app disattivata")
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        // Da aperto, One UI toglie lo schermo esterno dall'elenco dei display;
        // quando si chiude, spesso arriva solo onDisplayChanged(1).
        override fun onDisplayAdded(displayId: Int) {
            if (coverDisplayId == Display.INVALID_DISPLAY) findCoverDisplay()
            if (displayId == coverDisplayId) onCoverStateChanged()
        }

        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == coverDisplayId) {
                coverDisplayId = Display.INVALID_DISPLAY
                lastCoverState = Display.STATE_UNKNOWN
            }
        }

        override fun onDisplayChanged(displayId: Int) {
            if (coverDisplayId == Display.INVALID_DISPLAY) findCoverDisplay()
            if (displayId == coverDisplayId) onCoverStateChanged()
            if (displayId == Display.DEFAULT_DISPLAY) onInnerStateChanged()
        }
    }

    /**
     * Sbloccando dallo schermo esterno One UI 9 non manda sempre USER_PRESENT:
     * lo teniamo come segnale in più, ma lo sblocco lo rileviamo da soli.
     * SCREEN_OFF serve a vedere subito il blocco (vedi [prepareBehindLock]).
     */
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> checkUnlock("USER_PRESENT")
                Intent.ACTION_SCREEN_OFF -> checkUnlock("schermo spento")
            }
        }
    }

    /**
     * L'ultimo schermo usato è la FlexWindow: diventa vero quando si accende a telefono chiuso,
     * falso quando si accende quello interno. Allo spegnimento entrambi sono spenti, quindi
     * [isClosed] non basta per sapere da quale schermo si è bloccato il telefono.
     */
    private var coverInUse = false

    /**
     * Il telefono si è appena bloccato a telefono chiuso: se sopra la nostra schermata c'è la home di
     * One UI (elenco app, widget) o un'app, la riportiamo davanti subito, dietro il blocco. Altrimenti,
     * con uno sblocco rapido (tasto laterale e poi impronta) lo schermo esterno non fa in tempo a
     * spegnersi, [onCoverStateChanged] non scatta e allo sblocco si vedevano i widget finché non
     * interveniva la riserva (issue #2).
     */
    private fun prepareBehindLock(reason: String) {
        if (!enabled || !coverInUse || coverScreenOnTop()) return
        launchCoverScreen(reason)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wasLocked = true
    /** Quando è stato rilevato l'ultimo sblocco (uptime). */
    private var lastUnlockAt = 0L

    /**
     * La schermata sta comparendo per uno sblocco (e non, per esempio, al ritorno da un'app)?
     * Vero se il blocco c'era fino a un istante fa: il controllo periodico può non essersene
     * ancora accorto, oppure se ne è accorto da meno di [UNLOCK_RECENT_MS].
     */
    fun unlockedJustNow(): Boolean {
        if (!::keyguardManager.isInitialized || keyguardManager.isKeyguardLocked) return false
        return wasLocked || android.os.SystemClock.uptimeMillis() - lastUnlockAt < UNLOCK_RECENT_MS
    }

    /** Legge i colori dalla schermata di blocco vera a ogni accensione bloccata. */
    private val lockSampler by lazy {
        LockScreenSampler(this, handler, displayId = { coverDisplayId }) {
            coverState() == Display.STATE_ON && isClosed() && keyguardManager.isKeyguardLocked
        }
    }

    /** Mentre lo schermo esterno è acceso e bloccato, controlla spesso se è stato sbloccato. */
    private val unlockPoll = object : Runnable {
        override fun run() {
            checkUnlock("controllo periodico")
            if (coverState() == Display.STATE_ON && keyguardManager.isKeyguardLocked) {
                handler.postDelayed(this, UNLOCK_POLL_MS)
            }
        }
    }

    /**
     * Riserva: se dopo lo sblocco la schermata preparata dietro il blocco non è in
     * primo piano (o non c'era), la portiamo davanti.
     */
    private val ensureVisibleAfterUnlock = Runnable {
        if (!isClosed() || keyguardManager.isKeyguardLocked) return@Runnable
        if (CoverActivity.isResumed) {
            Log.i(TAG, "Dopo lo sblocco la schermata è già in primo piano")
        } else {
            launchCoverScreen("riserva dopo lo sblocco")
        }
    }

    /** Al passaggio da bloccato a sbloccato, a telefono chiuso, controlla che la schermata ci sia. */
    private fun checkUnlock(source: String) {
        if (!::keyguardManager.isInitialized) return
        val locked = keyguardManager.isKeyguardLocked
        if (wasLocked && !locked) {
            lastUnlockAt = android.os.SystemClock.uptimeMillis()
            handler.post { CoverActivity.notifyUnlocked() }
            Log.i(TAG, "Sbloccato (rilevato da: $source), chiuso=${isClosed()}, pronta=${CoverActivity.exists}, in cima=${coverScreenOnTop()}")
            if (isClosed()) {
                handler.removeCallbacks(ensureVisibleAfterUnlock)
                if (coverScreenOnTop()) {
                    // Era già pronta dietro il blocco: diamo tempo all'animazione di sblocco.
                    handler.postDelayed(ensureVisibleAfterUnlock, ENSURE_VISIBLE_MS)
                } else {
                    handler.post(ensureVisibleAfterUnlock)
                }
            }
        }
        if (wasLocked != locked) updateHomeStrip()
        if (!wasLocked && locked) {
            Log.i(TAG, "Bloccato (rilevato da: $source), FlexWindow in uso=$coverInUse, in cima=${coverScreenOnTop()}")
            prepareBehindLock(if (CoverActivity.exists) "di nuovo davanti, al blocco" else "pronta dietro il blocco, al blocco")
        }
        wasLocked = locked
    }

    /**
     * L'utente ha chiuso la schermata: la riserva non deve riaprirla, e la home della
     * FlexWindow che compare subito dopo (i widget) deve restare.
     */
    fun onUserClosedCoverScreen() {
        handler.removeCallbacks(ensureVisibleAfterUnlock)
        ignoreCoverHomeUntil = SystemClock.uptimeMillis() + IGNORE_HOME_AFTER_CLOSE_MS
    }

    /** Fino a quando ignorare la comparsa della home della FlexWindow (vedi [onCoverHomeShown]). */
    private var ignoreCoverHomeUntil = 0L

    /** Quando è iniziato l'ultimo gesto Home sulla FlexWindow (0 = nessuno in corso). */
    private var homeGestureAt = 0L

    /**
     * Una finestra è passata in primo piano sulla FlexWindow.
     *
     * Il gesto Home (scorrere in su dalla barretta) fa comparire per un attimo
     * `RecentsActivity` del launcher. Se la FlexWindow era già sulla sua home (i widget),
     * la home non genera un nuovo evento: compare solo, dopo ~1 s, la barretta di Samsung
     * Wallet che sta sulla home. Quindi: gesto Home seguito entro poco dalla home o dalla
     * barretta di Wallet → riapriamo la nostra schermata. Se invece si apre un'app (anche
     * Wallet a schermo intero), il gesto non era per la home.
     */
    private fun onCoverWindowChanged(pkg: String?, cls: String?) {
        // La striscia del gesto Home è una nostra finestra: non cambia ciò che sta sotto.
        if (pkg == packageName && cls != CoverActivity::class.java.name) return
        val now = SystemClock.uptimeMillis()
        when {
            pkg == LAUNCHER_PACKAGE && cls?.endsWith(".RecentsActivity") == true -> homeGestureAt = now
            isCoverHomeWindow(pkg, cls) -> {
                if (homeGestureAt != 0L && now - homeGestureAt < HOME_GESTURE_WINDOW_MS) {
                    homeGestureAt = 0L
                    if (isClosed() && !keyguardManager.isKeyguardLocked && !CoverActivity.isResumed) {
                        launchCoverScreen("gesto Home")
                    }
                } else if (pkg == SYSTEMUI_PACKAGE) {
                    onCoverHomeShown()
                }
            }
            else -> homeGestureAt = 0L
        }
        // La striscia del gesto Home serve solo mentre in primo piano c'è la home di sistema.
        coverHomeInFront = isCoverHomeWindow(pkg, cls) ||
            (coverHomeInFront && pkg == LAUNCHER_PACKAGE && cls?.endsWith(".RecentsActivity") == true)
        updateHomeStrip()
    }

    /** In primo piano sulla FlexWindow c'è la home di sistema (i widget). */
    private var coverHomeInFront = false

    private val homeStrip = HomeGestureStrip(this) {
        homeStripHide()
        Log.i(TAG, "Gesto Home sulla striscia")
        // Il gesto Home di sistema finisce riportando davanti la sua home: se apriamo subito,
        // la nostra schermata le finisce sotto. Apriamo a gesto concluso e ricontrolliamo.
        handler.removeCallbacks(stripLaunch)
        handler.removeCallbacks(stripRetry)
        handler.postDelayed(stripLaunch, STRIP_LAUNCH_DELAY_MS)
        handler.postDelayed(stripRetry, STRIP_RETRY_DELAY_MS)
    }

    private val stripLaunch = Runnable {
        if (isClosed() && !keyguardManager.isKeyguardLocked && !CoverActivity.isResumed) {
            launchCoverScreen("gesto Home sui widget")
        }
    }

    private val stripRetry = Runnable {
        if (isClosed() && !keyguardManager.isKeyguardLocked && !CoverActivity.isResumed) {
            launchCoverScreen("gesto Home sui widget, di nuovo")
        }
    }

    private fun homeStripHide() {
        coverHomeInFront = false
        homeStrip.hide()
    }

    /** Mostra la striscia solo sulla home di sistema, a telefono chiuso e sbloccato. */
    private fun updateHomeStrip() {
        val display = if (coverDisplayId != Display.INVALID_DISPLAY) displayManager.getDisplay(coverDisplayId) else null
        val wanted = enabled && coverHomeInFront && display != null && coverState() == Display.STATE_ON &&
            isClosed() && !keyguardManager.isKeyguardLocked
        if (wanted && !homeStrip.isShown) homeStrip.show(display!!)
        if (!wanted && homeStrip.isShown) homeStrip.hide()
    }

    /** La home della FlexWindow, o la barretta di Samsung Wallet che compare insieme a lei. */
    private fun isCoverHomeWindow(pkg: String?, cls: String?): Boolean =
        (pkg == SYSTEMUI_PACKAGE && cls?.endsWith(".SubHomeActivity") == true) ||
            (pkg == WALLET_PACKAGE && cls == "android.widget.FrameLayout")

    /**
     * La home della FlexWindow (`SubHomeActivity`, oggi i widget perché il Now Brief è spento)
     * è tornata in primo piano: succede col gesto Home da un'app o dai widget. Per l'utente la
     * home è la nostra schermata, quindi la riapriamo. Non lo facciamo subito dopo che l'ha
     * chiusa lui con uno scorrimento: in quel caso vuole proprio vedere i widget.
     */
    private fun onCoverHomeShown() {
        if (!isClosed() || keyguardManager.isKeyguardLocked) return
        if (CoverActivity.isResumed) return
        if (SystemClock.uptimeMillis() < ignoreCoverHomeUntil) {
            Log.i(TAG, "Home della FlexWindow dopo la chiusura della nostra schermata: la lascio")
            return
        }
        launchCoverScreen("gesto Home")
    }

    /** Doppio tocco: come sul blocco vero, spegne lo schermo (e blocca il telefono). */
    fun lockScreen() {
        Log.i(TAG, "Doppio tocco: spengo lo schermo")
        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    /** Scorrimento dal bordo in alto: apre il pannello delle notifiche. */
    fun openQuickPanel() {
        Log.i(TAG, "Scorrimento dall'alto: apro il pannello")
        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    }

    /**
     * Scorrimento in su: apre l'elenco app vero della FlexWindow. Il sublauncher di One UI
     * (dentro System UI) ascolta `ACTION_ALL_APPS`, lo stesso broadcast che manda il launcher per
     * il tasto "tutte le app": porta davanti `SubHomeActivity` con l'elenco già aperto.
     * Quella comparsa della home non va presa per un gesto Home, quindi per 2 s la ignoriamo.
     */
    fun openSystemAppTray() {
        Log.i(TAG, "Scorrimento in su: apro l'elenco app di One UI")
        onUserClosedCoverScreen()
        sendBroadcast(Intent(Intent.ACTION_ALL_APPS).setPackage(SYSTEMUI_PACKAGE))
    }

    /**
     * Scorrimento in su con una pausa prima di rilasciare: apre le app recenti, come il gesto
     * di sistema "scorri dal basso e tieni premuto", ma da qualsiasi punto della nostra schermata.
     */
    fun openRecents() {
        // Il sistema le aprirebbe anche sopra il blocco (provato con `debug.SHOW --ez locked true`).
        if (keyguardManager.isKeyguardLocked) {
            Log.i(TAG, "Scorrimento in su con pausa: telefono bloccato, niente app recenti")
            return
        }
        Log.i(TAG, "Scorrimento in su con pausa: apro le app recenti")
        handler.removeCallbacks(ensureVisibleAfterUnlock)
        val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
        if (!ok) Log.w(TAG, "GLOBAL_ACTION_RECENTS rifiutata")
    }

    /** Telefono aperto: la schermata è solo per la FlexWindow, la chiudiamo. */
    private fun onInnerStateChanged() {
        updateHomeStrip()
        val inner = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.state
        if (inner == Display.STATE_ON) coverInUse = false
        if (inner == Display.STATE_ON && CoverActivity.exists) {
            Log.i(TAG, "Telefono aperto: chiudo la schermata esterna")
            CoverActivity.closeIfOpen("telefono aperto")
        }
    }

    /**
     * Comandi di diagnostica da adb (solo build di debug), per esempio:
     * `adb shell am broadcast -a com.homefilp.debug.SHOW -p com.homefilp` (con `--ez locked true` la
 * schermata compare anche sopra il blocco, per confrontarla senza sbloccare; si toglie chiudendola)
     */
    private val debugReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Log.i(TAG, "Comando di debug: ${intent.action}")
            when (intent.action) {
                ACTION_DUMP -> dumpState()
                ACTION_SHOW -> launchCoverScreen("debug", overLock = intent.getBooleanExtra("locked", false))
                ACTION_PROBE -> BlurProbe.run(this@CoverWatcherService)
                ACTION_SHOT -> lockSampler.start(delayMs = 0)
                ACTION_ONGOING -> com.homefilp.debug.NowBarProbe.run(this@CoverWatcherService, intent.getStringExtra("kind"))
                ACTION_WEATHER -> com.homefilp.debug.WeatherProbe.run(this@CoverWatcherService)
                // Come l'interruttore di MainActivity: `--ez on false` spegne, `--ez on true` riaccende.
                ACTION_ENABLED -> AppSettings.setEnabled(this@CoverWatcherService, intent.getBooleanExtra("on", true))
            }
        }
    }

    /**
     * Al cambio di sfondo: la replica si aggiorna subito e, se il blocco è visibile, lo rilegge.
     * One UI ricalcola i colori dello sfondo (il seed con cui riconosciamo lo sfondo) qualche istante
     * dopo il segnale: per questo la replica si riaggiorna anche dopo [WALLPAPER_RECHECK_MS].
     */
    private val wallpaperWatcher by lazy {
        WallpaperWatcher(this, handler, onFavoritesChanged = {
            handler.removeCallbacks(forgetRemovedWallpapers)
            handler.postDelayed(forgetRemovedWallpapers, FAVORITES_SETTLE_MS)
        }) { source ->
            Log.i(TAG, "Sfondo o colore cambiato ($source): aggiorno la schermata")
            // Anche dopo un cambio di sfondo: va ricordata l'impronta di quello nuovo.
            handler.removeCallbacks(forgetRemovedWallpapers)
            handler.postDelayed(forgetRemovedWallpapers, FAVORITES_SETTLE_MS)
            com.homefilp.ui.LockColorStore.refresh()
            handler.removeCallbacks(wallpaperRecheck)
            recheckIndex = 0
            handler.postDelayed(wallpaperRecheck, WALLPAPER_RECHECK_MS[0])
            if (coverState() == Display.STATE_ON && isClosed() && keyguardManager.isKeyguardLocked) {
                lockSampler.start()
            }
        }
    }
    private var recheckIndex = 0

    /** Legge lo sfondo: gira su un thread a parte. */
    private val storeWorker = Executors.newSingleThreadExecutor()

    /**
     * Dimentica gli sfondi eliminati dall'elenco della FlexWindow ([com.homefilp.ui.LockColorStore.forgetRemovedWallpapers]).
     * Anche all'avvio del servizio: l'elenco può essere cambiato con l'app spenta.
     */
    private val forgetRemovedWallpapers = Runnable {
        storeWorker.execute { com.homefilp.ui.LockColorStore.forgetRemovedWallpapers(this) }
    }
    private val wallpaperRecheck: Runnable = object : Runnable {
        override fun run() {
            com.homefilp.ui.LockColorStore.refresh()
            if (++recheckIndex < WALLPAPER_RECHECK_MS.size) {
                handler.postDelayed(this, WALLPAPER_RECHECK_MS[recheckIndex] - WALLPAPER_RECHECK_MS[recheckIndex - 1])
            }
        }
    }

    override fun onServiceConnected() {
        instance = this
        displayManager = getSystemService(DisplayManager::class.java)
        keyguardManager = getSystemService(KeyguardManager::class.java)
        configuredEventTypes = serviceInfo?.eventTypes ?: 0
        displayManager.registerDisplayListener(displayListener, Handler(mainLooper))
        val unlockFilter = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        registerReceiver(unlockReceiver, unlockFilter, RECEIVER_NOT_EXPORTED)
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            val filter = IntentFilter().apply {
                addAction(ACTION_DUMP)
                addAction(ACTION_SHOW)
                addAction(ACTION_PROBE)
                addAction(ACTION_SHOT)
                addAction(ACTION_ONGOING)
                addAction(ACTION_WEATHER)
                addAction(ACTION_ENABLED)
            }
            registerReceiver(debugReceiver, filter, RECEIVER_EXPORTED)
        }
        findCoverDisplay()
        wasLocked = keyguardManager.isKeyguardLocked
        enabled = AppSettings.isEnabled(this)
        if (enabled) {
            wallpaperWatcher.start()
            handler.post(forgetRemovedWallpapers)
            onCoverStateChanged()
        } else {
            Log.i(TAG, "HomeFlip disattivato: il servizio resta in attesa")
            serviceInfo = serviceInfo?.apply { eventTypes = 0 }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !enabled) return
        if (event.displayId == coverDisplayId) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                Log.d(TAG, "Finestra sul display esterno: ${event.packageName} / ${event.className}")
                onCoverWindowChanged(event.packageName?.toString(), event.className?.toString())
            }
        }
        checkUnlock("evento di accessibilità")
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        homeStrip.hide()
        wallpaperWatcher.stop()
        lockSampler.release()
        handler.removeCallbacksAndMessages(null)
        storeWorker.shutdown()
        if (::displayManager.isInitialized) displayManager.unregisterDisplayListener(displayListener)
        for (receiver in listOf(unlockReceiver, debugReceiver)) {
            try {
                unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
                // Non registrato (il debug manca nelle build di release).
            }
        }
        instance = null
        super.onDestroy()
    }

    /** Apre la nostra schermata sulla FlexWindow. Funziona solo a telefono chiuso. */
    fun launchCoverScreen(reason: String, overLock: Boolean = false) {
        if (!enabled) {
            Log.i(TAG, "HomeFlip disattivato: non apro la schermata ($reason)")
            return
        }
        if (coverDisplayId == Display.INVALID_DISPLAY) findCoverDisplay()
        if (coverDisplayId == Display.INVALID_DISPLAY) {
            Log.w(TAG, "Schermo esterno non disponibile ($reason)")
            return
        }
        Log.i(TAG, "Apro la schermata sul display $coverDisplayId ($reason)")
        val intent = Intent(this, CoverActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra(CoverActivity.EXTRA_DEBUG_OVER_LOCK, overLock)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(coverDisplayId)
        try {
            startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            Log.e(TAG, "Impossibile aprire la schermata sullo schermo esterno", e)
        }
    }

    /** La nostra schermata è la prima della FlexWindow, anche se nascosta dietro il blocco. */
    private fun coverScreenOnTop(): Boolean = CoverActivity.onTop

    private fun coverState(): Int =
        displayManager.getDisplay(coverDisplayId)?.state ?: Display.STATE_UNKNOWN

    /** Chiuso = schermo esterno acceso e schermo interno spento. */
    private fun isClosed(): Boolean {
        val inner = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.state
        return coverState() == Display.STATE_ON && inner != Display.STATE_ON
    }

    private fun onCoverStateChanged() {
        if (!enabled) return
        updateHomeStrip()
        val state = coverState()
        if (isClosed()) coverInUse = true
        if (state == lastCoverState) return
        val locked = keyguardManager.isKeyguardLocked
        Log.i(TAG, "Schermo esterno: stato $state, bloccato=$locked, nostra schermata in cima=${coverScreenOnTop()}")
        lastCoverState = state
        handler.removeCallbacks(unlockPoll)
        if (state != Display.STATE_ON) {
            wasLocked = locked
            lockSampler.cancel()
            return
        }
        if (locked) {
            wasLocked = true
            if (isClosed()) lockSampler.start()
            // Prepariamo la schermata dietro il blocco: allo sblocco Samsung toglie il
            // blocco e sotto c'è già la nostra, senza passare dal Now Brief. Può esistere ma stare
            // sotto la home di One UI o un'app (lo schermo si è spento dall'elenco app, dai widget o
            // da un'app aperta da noi): allora la riportiamo davanti, altrimenti allo sblocco si
            // vedevano i widget finché non interveniva la riserva (issue #2).
            if (isClosed() && !coverScreenOnTop()) {
                launchCoverScreen(if (CoverActivity.exists) "di nuovo davanti, dietro il blocco" else "pronta dietro il blocco")
            }
            handler.postDelayed(unlockPoll, UNLOCK_POLL_MS)
        } else if (isClosed()) {
            // Acceso con il telefono già sbloccato (per esempio entro il tempo di
            // blocco automatico): apriamo subito.
            wasLocked = false
            launchCoverScreen("acceso già sbloccato")
        }
    }

    private fun findCoverDisplay() {
        // One UI potrebbe non elencare lo schermo esterno: lo chiediamo anche per numero.
        val displays = displayManager.displays.toMutableList()
        for (id in 1..4) {
            val extra = displayManager.getDisplay(id) ?: continue
            if (displays.none { it.displayId == id }) displays += extra
        }
        val cover = displays.firstOrNull {
            it.displayId != Display.DEFAULT_DISPLAY && (it.flags and Display.FLAG_PRESENTATION) != 0
        } ?: displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        coverDisplayId = cover?.displayId ?: Display.INVALID_DISPLAY
        Log.i(TAG, "Schermo esterno: display $coverDisplayId")
    }

    private fun dumpState() {
        for (id in 0..4) {
            val d = displayManager.getDisplay(id) ?: continue
            Log.i(TAG, "Display ${d.displayId} '${d.name}' flags=${d.flags} state=${d.state}")
        }
        Log.i(
            TAG,
            "coverDisplayId=$coverDisplayId chiuso=${isClosed()} bloccato=${keyguardManager.isKeyguardLocked}",
        )
    }
}
