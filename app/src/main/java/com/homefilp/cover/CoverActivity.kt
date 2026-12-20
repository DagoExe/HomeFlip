package com.homefilp.cover

import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.homefilp.ui.CoverGeometry
import com.homefilp.ui.CoverScreen
import com.homefilp.ui.UnlockPadlockState
import com.homefilp.ui.readSystemSetting
import org.json.JSONObject

/**
 * La nostra schermata sulla FlexWindow, aperta dopo lo sblocco al posto del Now Brief.
 * Non si mostra sopra il blocco: compare solo a telefono sbloccato.
 */
class CoverActivity : ComponentActivity() {

    companion object {
        private const val TAG = "HomeFilp/Cover"
        private const val WEATHER_PACKAGE = "com.sec.android.daemonapp"
        private const val PADLOCK_TIMEOUT_MS = 1500L

        private var current: CoverActivity? = null

        /** Extra di debug: mostra la schermata anche sopra il blocco (solo build di debug). */
        const val EXTRA_DEBUG_OVER_LOCK = "com.homefilp.debug.OVER_LOCK"

        /** La schermata di debug è sopra il blocco: la lettura del blocco vero va sospesa. */
        @Volatile var debugOverLock = false
            private set

        /** C'è una schermata aperta, anche se nascosta dietro il blocco. */
        val exists: Boolean get() = current?.isFinishing == false

        /** La schermata è in primo piano sulla FlexWindow. */
        var isResumed: Boolean = false
            private set

        /**
         * La schermata esiste ma è stata nascosta a schermo acceso e sbloccato: sopra c'è la home di
         * One UI (elenco app, widget) o un'app. Nascosta dal blocco o dallo spegnimento resta in cima.
         * Il task non basta per saperlo: dietro il blocco Android lo dà sempre per non visibile.
         */
        private var coveredByOther = false

        /** La schermata è la prima della FlexWindow, anche se nascosta dietro il blocco. */
        val onTop: Boolean get() = exists && !coveredByOther

        fun closeIfOpen(reason: String) {
            current?.close(reason)
        }

        /** Il servizio ha visto lo sblocco: se la schermata è davanti, animazione di sblocco. */
        fun notifyUnlocked() {
            current?.maybeAnimateUnlock("servizio")
        }
    }

    /** Quante volte la schermata è andata in secondo piano: al ritorno l'elenco app è chiuso. */
    private var stopCount by mutableIntStateOf(0)

    /** Cresce a ogni sblocco che fa comparire la schermata: fa partire l'animazione di sblocco. */
    private var unlockCount by mutableIntStateOf(0)
    /**
     * Il lucchetto della barra di stato. Chiuso quando la schermata ricompare mentre il telefono è
     * bloccato o appena sbloccato, così si vede fin dal primo fotogramma (senza, mancava per
     * ~100 ms: il servizio vede lo sblocco dopo la comparsa); si apre con l'animazione.
     */
    private var padlock by mutableStateOf(UnlockPadlockState.Hidden)
    private val handler = Handler(Looper.getMainLooper())
    /** Se lo sblocco non arriva entro [PADLOCK_TIMEOUT_MS] dalla comparsa, il lucchetto chiuso sparisce. */
    private val padlockTimeout = object : Runnable {
        override fun run() {
            if (padlock != UnlockPadlockState.Closed) return
            if (keyguardLocked()) handler.postDelayed(this, PADLOCK_TIMEOUT_MS) else padlock = UnlockPadlockState.Hidden
        }
    }

    private fun keyguardLocked() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /** L'animazione è già partita per questa comparsa (si azzera quando la schermata si nasconde). */
    private var unlockAnimated = false

    /**
     * Fa partire l'animazione di sblocco, una volta per comparsa, se la schermata è davanti e il
     * telefono è appena stato sbloccato. La chiamano onResume, il fuoco della finestra e il
     * servizio: il primo che vede lo sblocco vince (in onResume il blocco può risultare ancora attivo).
     */
    fun maybeAnimateUnlock(source: String) {
        if (unlockAnimated || !isResumed) return
        if (CoverWatcherService.instance?.unlockedJustNow() != true) return
        unlockAnimated = true
        unlockCount++
        padlock = UnlockPadlockState.Opening
        Log.i(TAG, "Comparsa dopo lo sblocco: animazione (da $source)")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) maybeAnimateUnlock("fuoco della finestra")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        applyDebugOverLock(intent)
        enableEdgeToEdge()
        val geometry = coverGeometry()
        Log.i(TAG, "CoverActivity creata sul display ${display.displayId}, $geometry")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = closeByUser("gesto Indietro")
        })
        // Il blocco vero non ha la barra di navigazione: la nascondiamo (riappare con uno swipe dal bordo).
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            // Il blocco vero mostra la barra di stato (icone, batteria): la chiediamo esplicitamente.
            show(WindowInsetsCompat.Type.statusBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            CoverScreen(
                geometry = geometry,
                onDismiss = { closeByUser("scorrimento") },
                onCameraLaunch = ::openCamera,
                onWeatherClick = ::openWeather,
                onDoubleTap = { CoverWatcherService.instance?.lockScreen() },
                onPullDown = { CoverWatcherService.instance?.openQuickPanel() },
                onOpenAppTray = { CoverWatcherService.instance?.openSystemAppTray() },
                onOpenRecents = { CoverWatcherService.instance?.openRecents() },
                onOpenIntent = ::openNowBarIntent,
                resetKey = stopCount,
                unlockKey = unlockCount,
                padlock = padlock,
                onPadlockDone = { padlock = UnlockPadlockState.Hidden },
            )
        }
    }

    /** Apre l'app della scorciatoia destra del blocco (di solito la Fotocamera) sulla FlexWindow. */
    private fun openCamera() {
        val component = readSystemSetting(this, "lock_application_shortcut")?.let { json ->
            try {
                JSONObject(json).optJSONObject("rightShortcut")?.optString("component")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { ComponentName.unflattenFromString(it) }
            } catch (e: Exception) {
                Log.w(TAG, "Scorciatoia del blocco non leggibile: $json", e)
                null
            }
        }
        val intent = if (component != null) {
            Intent(Intent.ACTION_MAIN).setComponent(component)
        } else {
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId)
        Log.i(TAG, "Apro la scorciatoia: ${component ?: "fotocamera predefinita"}")
        try {
            startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            Log.e(TAG, "Impossibile aprire la fotocamera", e)
        }
    }

    /** Widget meteo: apre Samsung Meteo sulla FlexWindow. */
    private fun openWeather() {
        val intent = packageManager.getLaunchIntentForPackage(WEATHER_PACKAGE)
            ?: Intent(Intent.ACTION_MAIN).setClassName(WEATHER_PACKAGE, "$WEATHER_PACKAGE.app.MainActivity")
        launchOnCover(intent, "meteo")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyDebugOverLock(intent)
    }

    private fun applyDebugOverLock(intent: Intent?) {
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        val over = debuggable && intent?.getBooleanExtra(EXTRA_DEBUG_OVER_LOCK, false) == true
        setShowWhenLocked(over)
        debugOverLock = over
        if (over) Log.i(TAG, "Debug: schermata sopra il blocco")
    }

    /** Tocco su un'attività in corso della Now Bar: apre la sua app sulla FlexWindow. */
    private fun openNowBarIntent(intent: PendingIntent) {
        val options = ActivityOptions.makeBasic()
            .setLaunchDisplayId(display.displayId)
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
        Log.i(TAG, "Apro l'attività in corso di ${intent.creatorPackage}")
        try {
            intent.send(this, 0, null, null, null, null, options.toBundle())
        } catch (e: Exception) {
            Log.e(TAG, "Impossibile aprire l'attività in corso", e)
        }
    }

    /** Apre un'app su questo stesso schermo (la FlexWindow). */
    private fun launchOnCover(intent: Intent, what: String) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId)
        Log.i(TAG, "Apro $what")
        try {
            startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            Log.e(TAG, "Impossibile aprire $what", e)
        }
    }

    override fun onStart() {
        super.onStart()
        coveredByOther = false
        if (keyguardLocked() || CoverWatcherService.instance?.unlockedJustNow() == true) {
            padlock = UnlockPadlockState.Closed
        } else {
            padlock = UnlockPadlockState.Hidden
        }
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        handler.removeCallbacks(padlockTimeout)
        handler.postDelayed(padlockTimeout, PADLOCK_TIMEOUT_MS)
        Log.i(TAG, "CoverActivity in primo piano sul display ${display.displayId}")
        maybeAnimateUnlock("onResume")
        // Sfondo o colore dell'orologio possono essere cambiati mentre eravamo nascosti.
        com.homefilp.ui.LockColorStore.refresh()
        // Se il telefono viene aperto e One UI sposta la schermata su quello interno,
        // la chiudiamo: è pensata solo per la FlexWindow.
        if (display.displayId == Display.DEFAULT_DISPLAY) close("spostata sullo schermo interno")
    }

    override fun onPause() {
        super.onPause()
        isResumed = false
        // Se ci nascondiamo perché lo schermo si spegne (blocco), mostriamo già il lucchetto chiuso:
        // Android rimostra l'ultima immagine della finestra per un fotogramma quando ricompare.
        val screenOff = display.state != Display.STATE_ON || getSystemService(android.os.PowerManager::class.java)?.isInteractive == false
        if (screenOff || keyguardLocked()) padlock = UnlockPadlockState.Closed
        Log.i(TAG, "CoverActivity in pausa (finishing=$isFinishing, schermo ${display.state}, lucchetto $padlock)")
    }

    override fun onStop() {
        super.onStop()
        stopCount++
        unlockAnimated = false
        if (padlock == UnlockPadlockState.Opening) padlock = UnlockPadlockState.Hidden
        handler.removeCallbacks(padlockTimeout)
        val interactive = getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
        coveredByOther = !isFinishing && interactive && display.state == Display.STATE_ON && !keyguardLocked()
        Log.i(TAG, "CoverActivity nascosta (finishing=$isFinishing, coperta=$coveredByOther)")
    }

    override fun onDestroy() {
        Log.i(TAG, "CoverActivity distrutta (finishing=$isFinishing)")
        if (current === this) {
            current = null
            isResumed = false
            coveredByOther = false
            debugOverLock = false
        }
        super.onDestroy()
    }

    private fun closeByUser(reason: String) {
        CoverWatcherService.instance?.onUserClosedCoverScreen()
        close(reason)
    }

    private fun close(reason: String) {
        if (isFinishing) return
        Log.i(TAG, "Chiudo CoverActivity: $reason")
        finish()
    }

    private fun coverGeometry(): CoverGeometry {
        val bounds = windowManager.maximumWindowMetrics.bounds
        val cutout = display.cutout?.boundingRects?.maxByOrNull { it.width() * it.height() }
        return CoverGeometry(
            widthPx = bounds.width(),
            heightPx = bounds.height(),
            cutout = cutout?.let { Rect(it) },
        )
    }
}
