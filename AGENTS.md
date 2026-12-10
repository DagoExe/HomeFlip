# HomeFilp

App Android che **emula la schermata di blocco** del Galaxy Z Flip, per riavere lo stile di una **One UI precedente** su un telefono che oggi ha One UI 9.0.

## Stato

- Esiste lo scheletro (Kotlin + Compose, `com.homefilp`): dopo lo sblocco a telefono chiuso si apre `CoverActivity` sulla FlexWindow, con orologio e Now Bar della musica (verificato dall'utente il 7/12/2026).
- Build: `$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat assembleDebug`, poi `adb install -r app\build\outputs\apk\debug\app-debug.apk`.

## Telefono di sviluppo

Tutti i dettagli del telefono (firmware, versione di Android e One UI, schermi interno ed esterno, app di sistema, ADB) sono in [sfw_telefono.md](sfw_telefono.md):

@sfw_telefono.md

In breve: Galaxy Z Flip7 **SM-F766B**, Android **17** (API 37), One UI **9.0**, Exynos 2500. Schermo interno 1080×2520 a 480 dpi, schermo esterno (FlexWindow) 948×1048 a 380 dpi.

## Vincoli noti

- **Niente root.** Il bootloader è bloccato e Knox è intatto: l'app deve usare solo API pubbliche e permessi concessi dall'utente o via ADB.
- Il telefono è collegato via USB con il Debug USB attivo e questo PC già autorizzato: puoi installare e provare l'app con `adb`.
- Se il firmware cambia, aggiorna `sfw_telefono.md` con i comandi che trovi in fondo a quel file.

## Decisioni prese con l'utente (7 dicembre 2026)

- **Schermo:** solo quello **esterno** (FlexWindow, display 1).
- **Stile da imitare:** la FlexWindow di **One UI 8**, com'era sul Flip7 al lancio, con la **Now Bar**.
- **Dove:** **non** sopra la schermata di blocco. La schermata di blocco resta quella di One UI 9; la nostra compare **dopo lo sblocco** e **sostituisce il Now Brief**.
- **Contenuto:** orologio e Now Bar, poi una **home** con app e widget.
- **Funzioni della prima versione:** musica, timer e sveglia, indicazioni di Google Maps, notifiche e attività in corso.
- **Meccanismo:** `CoverWatcherService` (servizio di accessibilità, che non disegna nulla) osserva il display 1. Quando lo schermo esterno si accende **bloccato** a telefono chiuso, apre subito `CoverActivity` sul display 1 con `ActivityOptions.setLaunchDisplayId`: resta nascosta dietro il blocco (non è `showWhenLocked`) e allo sblocco compare al posto di `com.android.systemui/.subscreen.SubHomeActivity`, la home della FlexWindow dove sta il Now Brief, **senza lampo** (verificato il 7/12/2026). Aprirla solo dopo lo sblocco lasciava vedere il Now Brief per mezzo secondo.
- **Riserva:** lo sblocco si rileva controllando `KeyguardManager.isKeyguardLocked` ogni 250 ms mentre il display 1 è acceso e bloccato, e a ogni evento di accessibilità; `USER_PRESENT` sbloccando dalla FlexWindow **non arriva**. 600 ms dopo lo sblocco, se la schermata non è in primo piano, la si apre, a meno che l'utente non l'abbia chiusa con swipe o Indietro. Se si accende lo schermo interno (telefono aperto), `CoverActivity` viene chiusa. L'accessibilità serve perché Android permetta l'avvio da background (`BAL_ALLOW_TOKEN` nei log). Senza root non si può diventare la home del display 1.
- Sul telefono ci sono **Good Lock** e **MultiStar**, ma per aprire `CoverActivity` sulla FlexWindow non è servito aggiungere l'app in MultiStar.

## Replica della schermata di blocco (`ui/LockReplica.kt`)

- La nostra schermata deve essere **uguale alla schermata di blocco vera** della FlexWindow (richiesta dell'utente, 7/12/2026). Le misure sono in pixel dello schermo esterno, prese da uno screenshot del blocco vero.
- **Sfondo:** tema `Theme.HomeFilp.Cover` con `windowShowWallpaper`: la finestra è trasparente e mostra lo sfondo di sistema del display 1.
- **Orologio:** carattere `fonts/9_One_Stretch_Clock.ttf` caricato a runtime dagli asset di `com.samsung.android.app.aodservice` (`createPackageContext`, serve `<queries>`), peso 500. La versione `_H` ha anche l'asse `HEGT`, ma il blocco usa l'altezza minima. Gli altri caratteri degli orologi di One UI sono nello stesso APK.
- **Data:** `/system/fonts/OneUISans-VF.ttf`, peso 650, in minuscolo.
- **Colori letti dal blocco vero** (richiesta dell'utente, 8/12/2026: devono seguire da soli sia lo sfondo sia il colore dell'orologio scelto, adattivo o fisso):
  - **Dove One UI salva il colore:** `Settings.System lock_adaptive_color_sub` (1 adattivo, 0 colore scelto) è leggibile. Il colore scelto invece sta nei dati privati del servizio AOD (`sub_launcher_frame_palette_index`, `sub_launcher_frame_custom_color`), dietro provider con permessi di firma. L'unico provider GTS per la FlexWindow (`gtssubscreenprovider`) è disattivato.
  - **Soluzione:** a ogni accensione bloccata della FlexWindow, `cover/LockScreenSampler` fotografa il blocco con lo screenshot del servizio di accessibilità (`canTakeScreenshot="true"` nel suo XML: nessun consenso in più; lo scatto è identico a `screencap`). `ui/LockColorSampler` ne ricava i colori:
    - **orologio e data:** pixel che si discostano dallo sfondo pulito (`CoverWallpaper.loadFull`), erosi due volte per togliere i bordi, con un fit lineare del colore lungo x per la sfumatura;
    - **meteo e puzzle:** pixel più lontani dal colore mediano del riquadro.
  - **Quando lo scatto vale:**
    - solo a schermo acceso, chiuso e bloccato: da sbloccato vedrebbe la nostra replica e imparerebbe i propri colori;
    - il blocco compare in dissolvenza: a ~0,7 s l'orologio è ancora scuro (scarto del fit ~10). Si parte a 700 ms e si salva solo quando due letture a 400 ms di distanza coincidono.
    - Con uno sblocco molto rapido (sotto ~1,1 s) la lettura salta e restano i colori precedenti.
  - `ui/LockColorStore` salva l'ultima lettura (SharedPreferences) con la modalità e il seed e la zona dello sfondo. `resolve` sceglie:
    1. la lettura, se la modalità è la stessa e, in adattivo, lo sfondo è lo stesso;
    2. altrimenti, in adattivo, il calcolo di `AdaptiveColor` con gli scostamenti di `LockColors.fromBase`;
    3. altrimenti `LockColors.Measured`.
    La schermata aperta si aggiorna appena arriva una lettura e ricontrolla a ogni `onResume`.
  - **Verificato l'8/12:**
    - bianco fisso: orologio, data e meteo `#FAFAFF`, puzzle `#8A8F98`, replica uguale al blocco;
    - adattivo: orologio `9AB5CC→6D9FC5`, data `899DC3→6593BA`, meteo `A1CBDF`, puzzle `667C8B`.
    - Non ancora provato con un cambio dello sfondo della FlexWindow: l'utente ha cambiato quello dello schermo interno.
- **Colori** di orologio, data, meteo e puzzle (`ui/LockColors.kt`, 8/12/2026): seguono lo sfondo come il "colore adattivo" di One UI (`Settings.System lock_adaptive_color_sub=1`). Ora servono solo come riserva quando manca una lettura del blocco (vedi sopra).
  - One UI calcola un colore base: nei log di System UI compare `setColorThemeAdaptiveColorInternal : colorThemeColor = #ffa1cbdf` (tag `*ClockView_SUB_LAUNCHER_2`). Il valore non è leggibile da un'app: lo tiene il sublauncher, dietro provider protetti, e leggere i log richiede un consenso a ogni lettura.
  - `ui/AdaptiveColor.kt` lo ricalcola con l'algoritmo vero, letto l'8/12/2026 nel bytecode dell'APK AOD (`dexdump -d` dell'SDK; jadx 1.5.7 si blocca dopo il caricamento su questo APK). Il sublauncher (`aod.nh1.x`) passa a `AdaptiveTextColorCalculator.calcTextColor` (`aod.rv2.i`) due colori:
    - `full`: il primo seed di `WallpaperManager.semGetWallpaperColors(17)`;
    - `area`: `HSVToColor` della regione `LOCKSCREEN_BODY_TOP` (= 32; rettangolo 331,223–617,718 sullo sfondo attuale).
  - Il calcolo:
    - tinta del seed spostata con la tabella `aod.bj`;
    - saturazione +0,32;
    - L\* obiettivo `min(99, 0,342105·L*zona + 73)`. Sopra L\*zona 76 diventa `max(30, (L*zona−76)·1,04167 + 30)` e il testo diventa scuro;
    - poi la luminosità HSL che raggiunge quella L\*.
    - Riprodotto in Python sui 4 casi del log (anche uno sfondo chiaro): identico.
  - **API nascosta:** `semGetWallpaperColors` è nella lista "blocked" delle API nascoste (`hiddenapi: ... api=blocked ... denied` nel log). L'utente ha autorizzato un'eccezione via adb (8/12/2026), limitata a quelle API (il prefisso senza `;` comprende `SemWallpaperColors$Item`):
    `adb shell settings put global hidden_api_blacklist_exemptions "Landroid/app/WallpaperManager\;-\>semGetWallpaperColors,Landroid/app/SemWallpaperColors"`.
    Senza eccezione `AdaptiveColor.load` restituisce null e si usano i colori misurati fissi (`LockColors.Measured`). Con l'eccezione, verificato l'8/12: l'app calcola `#A1CBE0`, uguale al `colorThemeColor` del sistema.
    - Le alternative pubbliche non bastano: `getWallpaperColors(17)` restituisce null; `WallpaperColors.fromBitmap` dà `#96B0DF` invece del seed `#5F6E88`; la media dei pixel della zona si avvicina ma non coincide.
  - Gli altri colori sono scostamenti fissi da quella base (tinta, saturazione e luminosità relative), misurati sul blocco vero. Con un colore base scuro (sfondi chiari) diventano scuri anche loro: non verificato sul blocco vero.
  - I colori si ricalcolano a ogni nuova `CoverActivity`. Il calcolo del sistema, per confronto: `adb logcat -d | grep -E "calcTextColor|colorThemeColor"`.
- **Meteo:** temperatura da `Settings.System` `clock_weather_temperature`; la condizione meteo non è disponibile, quindi l'icona è luna o sole in base all'ora.
- **Scorciatoia in basso a destra:** `Settings.System` `lock_application_shortcut` (JSON, `rightShortcut`), oggi la Fotocamera; si apre sul display 1.
- **Barra di stato:** sul display 1 non esiste una finestra `StatusBar` (solo `SubScreenQuickPanel`, `SubScreenLockWindow`, `SubHomeActivity`): Samsung la disegna dentro le sue finestre, quindi un'app non può mostrarla e va ridisegnata. La ridisegna `StatusBarReplica`:
  - a sinistra le icone delle notifiche, una per app nell'ordine della tendina, prese da `MediaListenerService` → `StatusIconRepository` (serve `QUERY_ALL_PACKAGES` per caricare le icone delle altre app);
  - a destra la batteria a pillola semitrasparente, letta da `ACTION_BATTERY_CHANGED`.
  - Il lucchetto al centro non c'è, perché la nostra schermata compare da sbloccato.
- **Sfocatura dei widget:** la sfocatura di sistema tra finestre è spenta sul telefono (`mBlurEnabled=false`). `CoverWallpaper` legge lo sfondo della FlexWindow con `WallpaperManager.getDrawable(17)` (948×1048), lo sfoca da sé (gaussiana ~45 px) e lo scurisce per canale (×0,72/0,74/0,79). Ogni widget ne disegna la parte che ha sotto. Leggere lo sfondo richiede l'accesso a tutti i file: `adb shell appops set --uid com.homefilp MANAGE_EXTERNAL_STORAGE allow`. Senza questo permesso i widget tornano a uno sfondo scuro pieno. Esiste anche la sfocatura privata di Samsung (`android.view.SemBlurInfo`, `View.semSetBlurInfo`, raggiungibili via reflection, vedi `debug/BlurProbe.kt`), ma non è stata usata.
- **Gesti e animazioni** (`ui/LockEffects.kt`, `CoverScreen`), misurati l'8/12/2026 registrando il blocco vero con `screenrecord --display-id` mentre si simulano i tocchi con `input -d 1`:
  - **Scorrimento in qualsiasi direzione:** i contenuti, compresa la barra di stato, si ingrandiscono verso il centro (+8,5%) e svaniscono. Sono spariti a 205 px di distanza. Sopra 330 px, o con uno scorrimento veloce, la schermata si chiude; sotto la soglia tornano al loro posto. Lo sfondo **non** si muove.
  - **Scorrimento dal bordo alto (y < 120):** apre il pannello con `GLOBAL_ACTION_NOTIFICATIONS`, che apre `SubScreenQuickPanel` sulla FlexWindow.
  - **Doppio tocco:** `GLOBAL_ACTION_LOCK_SCREEN`. Il blocco vero passa all'Always On Display, il nostro spegne lo schermo.
  - **Tocco su un widget:** cerchio bianco al 20% che copre il riquadro in ~90 ms. Il meteo apre `com.sec.android.daemonapp`.
  - **Widget puzzle (non disponibile):** sfondo al 35% in 300 ms e riquadro "Aprite lo smartphone per continuare." con un Flip che si apre in 400 ms.
  - **Fotocamera:**
    - si apre **trascinandola** oltre 290 px;
    - il tocco mostra solo il cerchio di invito (fino a 340 px in ~420 ms);
    - trascinando, un secondo cerchio segue il dito.
  - **Pressione lunga su orologio e widget:** sul blocco vero apre la modifica della schermata di blocco di System UI dopo lo sblocco. Un'app non può aprirla, quindi non è replicata.
  - **Batteria in carica:** fulmine, e la pillola si allarga a sinistra (x 828–907).
  - Per simulare tocchi controllare prima che il telefono sia chiuso (`dumpsys device_state`, `mCommittedState` = `CLOSED`): a telefono aperto `input -d 1` finisce sullo schermo interno.
- **Verifica:** confrontare sempre con uno screenshot preso controllando che `mCurrentFocus` sul display 1 sia `CoverActivity` prima e dopo lo scatto: se il telefono si riblocca, lo screenshot mostra il blocco vero.

## La nostra schermata come home della FlexWindow (8/12/2026)

- L'utente ha **spento il Now Brief**: la home della FlexWindow (`SubHomeActivity`) ora mostra le pagine dei widget.
- **Richiesta:** il gesto Home, dai widget o da un'app sulla FlexWindow, deve riportare alla nostra schermata.
- **Uscita da un'app con Home:** arriva `TYPE_WINDOW_STATE_CHANGED` di `SubHomeActivity` e il servizio riapre la nostra schermata (`onCoverHomeShown`). Fanno eccezione i 2 s dopo che l'utente l'ha chiusa con uno scorrimento: in quel caso vuole vedere i widget.
- **Gesto Home sui widget** (scorrere in su dalla barretta): la home è già in primo piano e non genera eventi di finestra. Lo riconosce `HomeGestureStrip`: una finestra `TYPE_ACCESSIBILITY_OVERLAY` invisibile di 428×70 px in basso a sinistra (sotto la barretta, a sinistra delle fotocamere), mostrata **solo** mentre in primo piano c'è `SubHomeActivity` a telefono chiuso e sbloccato. Il dito che parte dalla striscia e sale di 40 px, oppure un `CANCEL` dopo un `DOWN` (il sistema si è preso il gesto), apre la nostra schermata dopo 350 ms e ricontrolla a 1 s: aprendola subito, la home di sistema le tornava sopra a fine gesto. Le finestre della nostra app diverse da `CoverActivity` (la striscia stessa) vanno ignorate negli eventi, altrimenti la striscia si nasconde da sola. Android manda anche `CANCEL` senza tocco quando la striscia viene coperta: conta solo dopo un `DOWN`.
- Dopo un'app, il gesto Home mostra per un attimo `com.sec.android.app.launcher/com.android.quickstep.RecentsActivity` sul display 1, poi la home o la barretta di Wallet: `RecentsActivity` seguita entro 2,5 s da una di queste → si riapre la nostra schermata.
- **Conflitto con Wallet:** sulla home della FlexWindow, scorrere in su apre anche Samsung Wallet (`SimplePayActivity`). Con Wallet attivo lo scorrimento simulato da adb apre sempre Wallet; l'utente ha **disattivato l'accesso rapido di Wallet** sulla FlexWindow (8/12/2026), e da allora il gesto sulla striscia funziona anche simulato (`input -d 1 swipe 220 1040 220 650 250` con `SubHomeActivity` in primo piano).

## Elenco app (8/12/2026)

- **Richiesta:** dalla nostra schermata, scorrendo in su si apre l'elenco app, come dai widget della FlexWindow. Gli altri scorrimenti chiudono ancora la schermata.
- **Si usa l'elenco vero** (scelta dell'utente: niente copia da tenere aggiornata). È una pagina del sublauncher di One UI, che gira dentro System UI in `SubHomeActivity`; il codice sta nell'APK di `com.samsung.android.app.aodservice` (`com.samsung.android.app.sublauncher.apptray`).
- **Come si apre:** il sublauncher ascolta il broadcast `android.intent.action.ALL_APPS` con `pkg=com.android.systemui`. È quello che manda il launcher per il tasto "tutte le app" (`input -d 1 keyevent 284`). Non richiede permessi; arrivando, porta davanti `SubHomeActivity` con l'elenco già aperto (`requestAllAppsAction ... launchActivity=true` nel log `SubLauncher:AppTrayController`). Lo manda `CoverWatcherService.openSystemAppTray()`.
- **Gesto:** scorrendo in su i nostri contenuti salgono (fino a 72 px) e svaniscono, inseguendo il dito con una molla senza rimbalzo (rigidità 120). Sono spariti dopo 260 px, come i widget veri. Al rilascio, oltre il 35% o con uno scorrimento veloce, parte il broadcast e l'elenco vero compare in dissolvenza in ~200 ms. Se dopo 1,5 s la nostra schermata è ancora lì, i contenuti tornano.
- **Da evitare:** la comparsa di `SubHomeActivity` va ignorata per 2 s (`onUserClosedCoverScreen`), altrimenti il servizio la prende per un gesto Home e riapre la nostra schermata.
- **Dall'elenco vero:** il gesto Home torna alla nostra schermata (striscia), Indietro chiude l'elenco sui widget (comportamento di One UI).
- Verificato l'8/12/2026: scorrimento in su → elenco vero aperto e stabile; gesto Home dall'elenco → nostra schermata. Riattivare l'accessibilità mentre l'elenco si apre lo richiude: non è un difetto del meccanismo.
- Le liste delle app sono in `Settings.Secure cover_app_tray_list` (sistema) e `multistar_app_tray_list` (Labs), per riferimento.

## Scoperte sul telefono

- A telefono **aperto** `DisplayManager.getDisplays()` restituisce solo il display 0. Il display 1 ricompare quando si chiude, e spesso arriva solo `onDisplayChanged(1)`, non `onDisplayAdded`: il servizio cerca lo schermo esterno a ogni evento finché non lo trova.
- Il blocco della FlexWindow è la finestra `SubScreenLockWindow` di System UI. Un overlay di accessibilità ci starebbe sopra (provato e scartato: l'utente non lo vuole).
- Screenshot dello schermo esterno: `adb shell screencap -d <id-fisico> -p /sdcard/Download/x.png` (`<id-fisico>` da `dumpsys SurfaceFlinger --display-id`; quello del telefono di sviluppo è in `sfw_telefono.local.md`).
- Comandi di debug (solo build debug): `adb shell am broadcast -a com.homefilp.debug.DUMP|SHOW|SHOT -p com.homefilp` (`SHOT` rilegge subito i colori del blocco, se è visibile), log con tag `HomeFilp/Cover` e `HomeFilp/Media`.
- Attivare l'accessibilità da adb: `adb shell "settings put secure enabled_accessibility_services <elenco>:com.homefilp/com.homefilp.cover.CoverWatcherService"`, conservando i servizi già presenti (c'è "Collegamento a Windows"). Anche `am force-stop com.homefilp` lo toglie dall'elenco: dopo va rimesso. Se si rinomina il servizio, subito dopo `adb install` il sistema riscrive l'impostazione e cancella l'inserimento: va ripetuto qualche secondo dopo.
- Il cavo USB si stacca spesso: si lavora con il **debug wireless** (già associato, si ricollega da solo via mDNS). Non usare `adb connect` a mano: il telefono compare due volte e `adb` rifiuta i comandi ("more than one device").

## Toolchain sul PC

- Android Studio in `C:\Program Files\Android\Android Studio`; SDK in `%LOCALAPPDATA%\Android\Sdk` con platform 34, 35, 36 e build-tools fino a 36.1.0 (la platform 37 non è installata).
- Java di sistema: Oracle JDK 25. Per Gradle conviene il JBR incluso in Android Studio.
- `ANDROID_HOME` non è impostata.
- **Stack:** Kotlin con Jetpack Compose, compileSdk/targetSdk/minSdk 36, AGP 8.13.0, Kotlin 2.2.10, Gradle 8.14.3.

## Convenzioni

- Rispondi in italiano.
