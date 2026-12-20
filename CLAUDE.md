# HomeFilp

App Android che **emula la schermata di blocco** del Galaxy Z Flip, per riavere lo stile di una **One UI precedente** su un telefono che oggi ha One UI 9.0.

## Stato

- Esiste lo scheletro (Kotlin + Compose, `com.homefilp`): dopo lo sblocco a telefono chiuso si apre `CoverActivity` sulla FlexWindow, con orologio e Now Bar della musica (verificato dall'utente il 7/12/2026).
- **Icona** (10/12/2026): adattiva e vettoriale, in `res/drawable/ic_launcher_background|foreground|monochrome.xml` e `res/mipmap-anydpi/`. Il Flip chiuso visto dalla FlexWindow: orologio "10", data, Now Bar e le due fotocamere in basso a destra, su sfumatura azzurro → lilla. Il livello `monochrome` serve per le icone a tema.
- Build: `$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat assembleDebug`, poi `adb install -r app\build\outputs\apk\debug\app-debug.apk`.
- Build di release firmata: copiare `keystore.properties.example` in `keystore.properties` (non pubblicato) e compilare `assembleRelease`; senza, l'APK di release esce non firmato. Release su GitHub: vedi `docs/build-e-release.md` e "Versioni e release" più sotto.
- **Sul telefono c'è la release firmata** (dal 20/12/2026 la 0.3.3, `assembleRelease` locale firmata con la stessa chiave della release di GitHub): debug e benchmark hanno un'altra firma e `adb install -r` fallisce con `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (controllare l'esito: con `| tail -1` l'errore non si vede). Per provare senza perdere permessi e impostazioni si installa sopra `assembleRelease` firmata con `keystore.properties`, che però non ha i comandi di debug; disinstallare per tornare alla debug cancella permessi, accessibilità e letture salvate.
- Build per le misure di prestazioni: `assembleBenchmark` (come la release, non debuggable, firmata con la chiave di debug: si installa sopra la debug e conserva permessi e impostazioni; `profileable` per la shell). Non ha i comandi di debug (`DUMP`, `SHOW`, `SHOT`).

## Telefono di sviluppo

Tutti i dettagli del telefono (firmware, versione di Android e One UI, schermi interno ed esterno, app di sistema, ADB) sono in [sfw_telefono.md](sfw_telefono.md):

@sfw_telefono.md

I dati che identificano il telefono (seriale ADB, nome, id fisico del display) stanno in `sfw_telefono.local.md`, che non viene pubblicato (`.gitignore`):

@sfw_telefono.local.md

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
- **Schermata coperta al blocco** (20/12/2026, issue #2 "lag energia": con il Risparmio energetico, dopo lo sblocco a volte comparivano i widget di One UI e la nostra schermata arrivava dopo).
  - **Causa** (riprodotta sulla 0.3.1): dall'elenco app, dai widget o da un'app aperta da noi, `CoverActivity` resta aperta **sotto** `SubHomeActivity` o l'app. Allo spegnimento il servizio la preparava dietro il blocco solo se **non esisteva**, quindi allo sblocco si vedeva la home di One UI finché la riserva non la riapriva, 600 ms dopo aver visto lo sblocco: ~1 s di widget (log: `SubHomeActivity` ripresa allo sblocco, poi "riserva dopo lo sblocco"). Tasto laterale e impronta subito dopo: lo schermo esterno non arriva a spegnersi e non c'è nessun cambio di stato del display. Il risparmio energetico non è la causa, e non è stato dimostrato che peggiori il ritardo.
  - **Correzione:** `CoverActivity.onTop` = esiste e non è stata nascosta a schermo acceso e sbloccato (`coveredByOther`, deciso in `onStop` con `PowerManager.isInteractive`, stato del display e `isKeyguardLocked`). Il servizio la riapre (task davanti, senza nuova istanza) se non è in cima: all'accensione bloccata, al passaggio da sbloccato a bloccato (`checkUnlock`, anche con `ACTION_SCREEN_OFF`) se l'ultimo schermo usato è la FlexWindow (`coverInUse`), e allo sblocco subito invece che dopo 600 ms.
  - `TaskInfo.isVisible()` dei propri task (`ActivityManager.appTasks`) **non serve**: a schermo spento o dietro il blocco vale sempre falso, anche col task in cima (provato: la schermata veniva riaperta a ogni blocco).
  - Il controllo per 10 minuti a schermo spento (ogni 30 s con `dumpsys activity activities`) non ha mostrato One UI che porti davanti la sua home da sola: la nostra resta in cima.
  - **Verificato il 20/12** (release firmata, risparmio attivo): elenco app → tasto laterale → impronta, due volte: la nostra schermata già davanti dietro il blocco e ripresa allo sblocco, senza i widget; dalla nostra schermata nessuna riapertura inutile; dai widget dopo averla chiusa, ricreata dietro il blocco.
- **Riserva:** lo sblocco si rileva controllando `KeyguardManager.isKeyguardLocked` ogni 250 ms mentre il display 1 è acceso e bloccato, e a ogni evento di accessibilità; `USER_PRESENT` sbloccando dalla FlexWindow **non arriva**. 600 ms dopo lo sblocco, se la schermata non è in primo piano, la si apre, a meno che l'utente non l'abbia chiusa con swipe o Indietro. Se si accende lo schermo interno (telefono aperto), `CoverActivity` viene chiusa. L'accessibilità serve perché Android permetta l'avvio da background (`BAL_ALLOW_TOKEN` nei log). Senza root non si può diventare la home del display 1.
- Sul telefono ci sono **Good Lock** e **MultiStar**, ma per aprire `CoverActivity` sulla FlexWindow non è servito aggiungere l'app in MultiStar.

## Replica della schermata di blocco (`ui/LockReplica.kt`)

- La nostra schermata deve essere **uguale alla schermata di blocco vera** della FlexWindow (richiesta dell'utente, 7/12/2026). Le misure sono in pixel dello schermo esterno, prese da uno screenshot del blocco vero.
- **Sfondo:** tema `Theme.HomeFilp.Cover` con `windowShowWallpaper`: la finestra è trasparente e mostra lo sfondo di sistema del display 1.
- **Orologio:** carattere `fonts/9_One_Stretch_Clock_H.ttf` caricato a runtime dagli asset di `com.samsung.android.app.aodservice` (`createPackageContext`, serve `<queries>`; `ui/LockTypefaces`). Ha gli assi `wght` e `HEGT`; con `HEGT` 1 è identico a `9_One_Stretch_Clock.ttf`. Gli altri caratteri degli orologi di One UI sono nello stesso APK. Dimensione, peso, posizione e `HEGT` di ogni cifra vengono dall'impaginazione misurata (vedi sotto): la replica disegna l'ora un carattere alla volta con un `Paint` (`LockText` in `LockReplica.kt`).
- **Data:** `/system/fonts/OneUISans-VF.ttf`, peso 650, in minuscolo; dimensione e posizione dall'impaginazione misurata.
  - Il peso è già nel `Typeface` (`Typeface.Builder.setFontVariationSettings`). Impostato sul `Paint` andava perso dal secondo disegno: rimettendo il carattere di base e la stessa stringa di variazioni, il `Paint` non la riapplica e resta il peso 400. Corretto l'8/12; ora `LockText` azzera le variazioni a ogni disegno.
- **Stili del blocco** (8/12/2026, richiesta dell'utente: "ho messo un nuovo sfondo dove non ho i widget"). Con alcuni sfondi o stili il blocco vero cambia aspetto, e `LockLayoutSampler` lo riconosce dallo scatto:
  - **senza widget:** nessuna fascia di testo sotto l'orologio (`LockLayout.widgets`); la replica non disegna i due riquadri;
  - **data breve con meteo:** "mar 8 dic ☾ 6°" invece di "mar 8 dicembre" (`dateShort`, `dateWeather`). La dimensione ricavata dall'altezza della riga dice dove finirebbe ogni forma della data; vale quella che finisce lì, seguita da niente o da uno spazio di almeno 0,3 em (tra le lettere ~0,1 em). Il meteo nella riga ha misure fisse in em (`WeatherIcons.ICON_EM` ecc.). L'icona è quella vera, riconosciuta nello scatto (vedi "Meteo");
  - **centrati:** orologio e data con il centro entro 8 px da quello dello schermo (`centered`); la replica centra a x 474, meteo compreso;
  - **barra di stato scura** (`statusDark`): la pillola della batteria è più scura dello sfondo. Icone e pillola `#2E2D33`, la parte scarica dello stesso colore al 50%, cifre `#E9E9EC`.
  - Verificato l'8/12 su uno sfondo chiaro (cuore di vetro su fondo lilla): orologio 152–155 px, peso ~710–740 (System UI: 700), data 34,6 px, replica uguale al blocco tranne l'icona del meteo.
- **Qualsiasi carattere dell'orologio** (8/12/2026, richiesta dell'utente: la schermata deve aggiornarsi "indipendentemente dal font e dal colore"). Nella modifica del blocco si sceglie il carattere dell'orologio. I caratteri stanno nell'APK dell'Always On Display, 33 in tutto: `assets/fonts/*`, `assets/Clock2021_Fixed.ttf`, `res/*.ttf` con nomi offuscati. Per esempio lo stile disegnato a mano è `FrederickatheGreat-Regular.ttf`. Nei log di System UI compare solo un numero (`KeyguardClockProvider: ClockFontData(fontType=903 ...)`), non leggibile da un'app.
  - `ui/ClockFonts` li copia tutti nella cache dell'app (ricopiati se l'APK si aggiorna), più One UI Sans di sistema, e legge gli assi di ognuno dalla tabella `fvar`.
  - `LockLayoutSampler` prova ogni carattere e, se è variabile, il suo peso. Confronta i bordi sinistro e destro dei caratteri e la cima e il fondo delle cifre con lo scatto, e tiene lo scarto minore. Sullo stile disegnato a mano: Frederick 0,41 px, poi Stretch 4,2. Prova prima il carattere dell'ultima lettura: se lo scarto è sotto 1,5 px non cerca tra gli altri. Sopra 2,5 px la lettura fallisce.
  - **Orologio su due righe** (ore sopra i minuti, senza i due punti): due fasce alte vicine (`LockLayout.secondLine`). La data può stare sopra o sotto l'orologio: si usa la fascia bassa più vicina.
  - I pezzi di un carattere disegnato a tratti si uniscono finché le colonne sono tante quanti i caratteri.
  - Verificato l'8/12 (sfondo con acqua e rocce, colore fisso): orologio Frederick 264 px su due righe centrate, data sotto, replica uguale al blocco. Gli stili con lo Stretch non sono stati riprovati dopo questa modifica.
  - **Scelta del carattere sulla riga intera** (8/12, dopo un errore con l'orologio a strisce `Clock-Stripe.ttf`, le cui cifre sono pezzi staccati che la divisione in colonne non separa bene). Ogni riga viene disegnata col carattere candidato, allargata alla larghezza misurata e allineata in alto. Poi si confrontano i pixel di testo con lo scatto: intersezione su unione, a celle di 4×4 px, solo sul 60% alto (sotto, lo Stretch si allunga). Sulle strisce: Clock-Stripe 88%, poi 52%. Il confronto per caratteri (bordi) dà le misure precise e l'`HEGT` quando i caratteri si separano; se fallisce, le misure vengono dalla riga intera.
  - La ricerca del testo copre tutta la larghezza (gli orologi grandi arrivano a x≈870), escluso il cerchio della fotocamera (x ≥ 760 e y ≥ 690).
- **Testo "a vetro"** (One UI 9, `ClockBlurManager` nei log di System UI). Con alcuni stili orologio e data sono riempiti con lo sfondo molto sfocato e ricolorato: il colore cambia con quello che c'è sotto, per esempio lilla davanti a un volto rosso e azzurro ai lati.
  - Modello: `testo = M · sfondo sfocato + offset`, con `M` matrice 3×3 e sfocatura gaussiana di ~100 px (`CoverWallpaper.blurGlass`, a 1/8 di risoluzione). Sullo scatto: data scarto 1,2–1,9, orologio 2,5–3,1; con la sfumatura lineare 7–8.
  - `LockColorSampler` usa il vetro se la sfumatura sbaglia più di 2,5 livelli e il vetro fa meglio di almeno 1. Le matrici stanno in `LockColors.clockGlass`/`dateGlass`, salvate dopo un ";" nel testo dei colori.
  - La replica le disegna con un `BitmapShader` dello sfondo sfocato e un `ColorMatrixColorFilter`.
  - Uno scatto preso durante la dissolvenza del blocco sembra un testo semitrasparente (schermo = 0,37 × sfondo + colore): non lo è, e la lettura viene scartata perché le due letture consecutive non coincidono.
  - Verificato l'8/12 (sfondo con volto e luci rosse e blu, orologio a strisce): replica uguale al blocco.
- **Colori letti dal blocco vero** (richiesta dell'utente, 8/12/2026: devono seguire da soli sia lo sfondo sia il colore dell'orologio scelto, adattivo o fisso):
  - **Dove One UI salva il colore:** `Settings.System lock_adaptive_color_sub` (1 adattivo, 0 colore scelto) è leggibile. Il colore scelto invece sta nei dati privati del servizio AOD (`sub_launcher_frame_palette_index`, `sub_launcher_frame_custom_color`), dietro provider con permessi di firma. L'unico provider GTS per la FlexWindow (`gtssubscreenprovider`) è disattivato.
  - **Soluzione:** a ogni accensione bloccata della FlexWindow, `cover/LockScreenSampler` fotografa il blocco con lo screenshot del servizio di accessibilità (`canTakeScreenshot="true"` nel suo XML: nessun consenso in più; lo scatto è identico a `screencap`). `ui/LockColorSampler` ne ricava i colori:
    - **orologio e data:** pixel che si discostano dallo sfondo pulito (`CoverWallpaper.loadFull`), erosi due volte per togliere i bordi, con un fit lineare del colore lungo x per la sfumatura;
    - **meteo e puzzle:** i pixel più lontani dal fondo del widget previsto pixel per pixel (sfondo sfocato con il tono misurato). Il colore mediano del riquadro non basta: sui widget chiari l'icona occupa più di metà del riquadro, e sotto il puzzle lo sfondo passa dal chiaro allo scuro.
  - **Quando lo scatto vale:**
    - solo a schermo acceso, chiuso e bloccato: da sbloccato vedrebbe la nostra replica e imparerebbe i propri colori;
    - il blocco compare in dissolvenza: a ~0,7 s l'orologio è ancora scuro (scarto del fit ~10). Si parte a 700 ms e si salva solo quando due letture a 400 ms di distanza coincidono.
    - Con uno sblocco molto rapido (sotto ~1,1 s) la lettura salta e restano i colori precedenti.
  - `ui/LockColorStore` ricorda le letture **per sfondo** (fino a 12, SharedPreferences `samples` in JSON: colori, impaginazione, modalità, seed e zona, impronta). Una nuova lettura sostituisce quella con lo stesso sfondo e la stessa modalità. `resolve`:
    - impaginazione: l'ultima letta con lo stesso sfondo, altrimenti `LockLayout.Default`;
    - colori in adattivo: gli ultimi letti con lo stesso sfondo, altrimenti il calcolo di `AdaptiveColor` con gli scostamenti di `LockColors.fromBase`;
    - colori con un colore scelto: gli ultimi letti in quella modalità, a prescindere dallo sfondo, altrimenti `LockColors.Measured`.
  - **Riconoscere lo sfondo:**
    - con l'impronta (`CoverWallpaper.fingerprint`: colori medi di una griglia 8×8 dello sfondo letto con `WallpaperManager`), uguale se lo scarto medio per canale è sotto 4;
    - per le letture senza impronta, con seed (±3 livelli) e zona (±10) di One UI. La zona varia anche con lo stesso sfondo (Baltic `#5C5C62`–`#606065`). Dopo un cambio di sfondo One UI aggiorna questi colori qualche secondo dopo (alle 17:41 dell'8/12 riportava ancora quelli di Baltic): per questo serve l'impronta.
  - **Cambio di sfondo istantaneo** (richiesta dell'utente, 8/12/2026): `cover/WallpaperWatcher` nel servizio ascolta
    - le impostazioni con "wallpaper" nel nome (arriva `custom_wallpaper_color_areas_lock`/`_home`) e `lock_adaptive_color_sub`;
    - il broadcast `WALLPAPER_CHANGED`;
    - `OnColorsChangedListener`, che però al cambio della FlexWindow non è arrivato.
    Dopo un segnale (raggruppati in 300 ms) `LockColorStore.refresh()` fa rileggere colori, impaginazione e sfondo sfocato, e lo ripete a 1, 2,5 e 5 s. Se il blocco è visibile, lo rilegge.
  - **Verificato l'8/12:**
    - scuro → Baltic e Baltic → scuro: la nostra schermata è giusta appena ricompare (~1,5 s dopo il cambio), senza passare dal blocco;
    - uno sfondo mai visto mostra impaginazione predefinita e colori calcolati, finché il blocco non resta visibile ~2–4 s una volta.
    La schermata aperta si aggiorna appena arriva una lettura e ricontrolla a ogni `onResume`.
  - **Sfondi eliminati** (11/12/2026, richiesta dell'utente: "quando viene eliminato uno sfondo eliminalo anche dalla memoria"; `LockColorStore.forgetRemovedWallpapers`).
    - Un'app non sa quale sfondo è stato eliminato: l'elenco (id dei profili di DressRoom) non è leggibile (vedi "Modifica del blocco e sfondi"). Si legge solo `Settings.System favorite_list_changed`, l'ora (millisecondi troncati a 32 bit) dell'ultima modifica dell'elenco.
    - Quel valore cambia anche a **ogni cambio di sfondo**: DressRoom ruota l'elenco per mettere davanti quello scelto (`FavoriteListManager: swipeFavorite` nel log). L'eliminazione è `profile_method_remove`, e lo sfondo in uso resta lo stesso.
    - Regola (scelta dell'utente: tenere solo lo sfondo in uso): 3 s dopo l'ultimo cambio dell'elenco o dello sfondo si confronta l'impronta dello sfondo in uso con quella del controllo precedente (preferenze `favorites` e `favorites_print`). Elenco cambiato e stesso sfondo → si dimenticano le letture di tutti gli altri sfondi (quelli che esistono ancora si rileggono dal blocco); sfondo cambiato → nessuna pulizia. Il controllo gira anche all'avvio del servizio e alla riaccensione dell'interruttore, per le modifiche fatte con l'app spenta.
    - **Limiti:** eliminare proprio lo sfondo in uso sembra un cambio di sfondo, e quello eliminato resta finché non esce dalle 12 letture; due sfondi con la stessa immagine contano come uno; senza sfondo leggibile (accesso a tutti i file) non si dimentica nulla.
    - `save` svuotava tutte le preferenze a ogni lettura; ora tiene `favorites` e `favorites_print`.
    - **Verificato l'11/12** (release firmata): eliminazione di uno sfondo non in uso → "Sfondo eliminato dall'elenco"; cambio di sfondo → "nessuno sfondo dimenticato". La prima versione, che puliva a ogni cambio dell'elenco, aveva dimenticato 3 sfondi a un semplice cambio. La pulizia con più sfondi in memoria è stata vista solo con quella prima versione (stesso filtro). Creazione di uno sfondo nuovo: DressRoom lo mette in testa all'elenco (`addFavoriteId`) e in uso, quindi è un cambio di sfondo: nessuno dimenticato, letto dal blocco poco dopo (4 sfondi ricordati).
  - **Verificato l'8/12:**
    - bianco fisso: orologio, data e meteo `#FAFAFF`, puzzle `#8A8F98`, replica uguale al blocco;
    - adattivo: orologio `9AB5CC→6D9FC5`, data `899DC3→6593BA`, meteo `A1CBDF`, puzzle `667C8B`.
    - cambio dello sfondo della FlexWindow (sfondo chiaro "Baltic"): colori riletti da soli al blocco successivo, adattivo `#B6DFF2` come il `colorThemeColor` del sistema.
- **Impaginazione letta dal blocco vero** (richiesta dell'utente, 8/12/2026: "copia tutto"). One UI cambia l'impaginazione con lo sfondo. Con lo sfondo chiaro "Baltic" (`wallpaperId 20261208010657`), rispetto a quello scuro:
  - **Orologio:**
    - più piccolo (~199 px invece di 222) e più spesso (`wght` ~720 invece di 500);
    - le cifre si allungano a scala verso il basso (`HEGT` per carattere, nei log di System UI `HEGTConverter: getHEGT: HEGT=104, viewHeightRatio=1.28`: 104/35/10/1/1 per "16:45", con `HEGT = (ratio−1)·264/0,7227 + 1`);
    - si allunga con `Stretch SpringAnimation` di ~0,7 s dopo la comparsa del blocco;
    - le viste per cifra (`ClockNonePaddingTextView`) sono comunque messe con gli avanzamenti del carattere, senza spaziatura extra (verificato su tre orari, scarto 0,4 px).
  - **Data:** più piccola (45 px invece di 49) e più in basso.
  - **Widget:** più in basso (y 452 invece di 407) e chiari.
  - **Cerchio della fotocamera:** chiaro.
  - **Misura:** la fa `ui/LockLayoutSampler` sullo stesso scatto dei colori, prima di loro (ne usa i riquadri). Si conosce l'ora mostrata (`LockLayout.timeText`/`dateText`, uguali a quelle della replica), quindi:
    - **fasce e caratteri:** le righe con testo (differenza dallo sfondo > 60) formano le fasce data, orologio e widget; nella fascia dell'orologio ogni carattere è una colonna separata;
    - **dimensione e peso dell'orologio:** insieme, dai bordi sinistro e destro di ogni carattere, provando i pesi (fit ai minimi quadrati di origine e scala). Ricavare la dimensione dall'altezza sbagliava dell'1% e il peso di ~30;
    - **bordi dei glifi:** dal contorno (`getTextPath` + `computeBounds`). `getTextBounds` arrotonda ai pixel e per "1" dà il margine sinistro 0;
    - **linea di base e `HEGT`:** la linea di base dalla cima delle cifre; l'`HEGT` di ogni carattere dal suo fondo, perché il glifo si allunga in modo lineare (`fontTools`: fondo del "0" da 0 a −2186 unità tra `HEGT` 1 e 1000);
    - **data:** dimensione dalla larghezza, posizione dal primo pixel;
    - **widget:** bordo alto = inizio della fascia sotto l'orologio, + 1; altrimenti 41 px sotto la cifra più lunga;
    - **toni di widget e fotocamera:** fit per canale `schermo = guadagno · sfocato + offset` sui bordi dei widget e sull'anello del cerchio. Baltic: widget ×0,96 −17; fotocamera ×0,33 +99.
  - **Sfondo sfocato** di widget e fotocamera: la replica lo rilegge a ogni ricomparsa (`refreshTick`). Altrimenti, dopo un cambio di sfondo con la schermata già aperta, il tono nuovo finiva sull'immagine vecchia (widget chiari sullo sfondo scuro). Corretto e provato solo riavviando l'app, non con un vero cambio di sfondo.
  - **Lettura salvata** solo quando anche l'impaginazione di due letture consecutive coincide (±2 px, peso ±15, `HEGT` ±4, stesso stile).
  - **Verificato l'8/12 su Baltic:**
    - lettura: 199–200 px, peso 713–727, `HEGT` 103–105/35–37/8–10/1–3/1, widget y 452;
    - replica uguale al blocco, puzzle `#A4B6C5`.
  - **Verificato l'8/12 sullo sfondo scuro (sul telefono):**
    - lettura: 221,6 px, peso 460, `HEGT` ~1, widget y 407, colori uguali a quelli del 7/12;
    - replica uguale al blocco: widget entro 2–4 livelli, cerchio della fotocamera entro 2.
    - Il peso vero è 458: nei log di System UI (`ClockNonePaddingTextView: fixFontType ... 'wght'`) al risveglio sale da 400 (Always On Display) a 458 in ~0,6 s. Il vecchio valore fisso 500 era troppo spesso. `LockLayout.Default` ora ha queste misure.
  - **Icona della fotocamera:** obiettivo e puntino sono trasparenti. L'anello è bianco al 37% sopra il cerchio, il centro e il puntino al 5% (uguale con i due sfondi).
  - **Screenshot di debug:** `files/lock_ok.png` (lettura salvata) o `lock_rejected.png` (scatto scartato), più `lock_wallpaper.png`, salvati da `LockScreenSampler` solo nelle build di debug. Non a ogni tentativo: i due PNG costavano ~0,95 s di CPU per tentativo (10/12/2026).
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
    Il 10/12 l'utente ha autorizzato di aggiungere `NotificationListenerService$Ranking;->isOngoingActivityTurnedOn` (vedi "Icone delle card").
    Senza eccezione `AdaptiveColor.load` restituisce null e si usano i colori misurati fissi (`LockColors.Measured`). Con l'eccezione, verificato l'8/12: l'app calcola `#A1CBE0`, uguale al `colorThemeColor` del sistema.
    - Le alternative pubbliche non bastano: `getWallpaperColors(17)` restituisce null; `WallpaperColors.fromBitmap` dà `#96B0DF` invece del seed `#5F6E88`; la media dei pixel della zona si avvicina ma non coincide.
  - Gli altri colori sono scostamenti fissi da quella base (tinta, saturazione e luminosità relative), misurati sul blocco vero. Con un colore base scuro (sfondi chiari) diventano scuri anche loro: non verificato sul blocco vero.
  - I colori si ricalcolano a ogni nuova `CoverActivity`. Il calcolo del sistema, per confronto: `adb logcat -d | grep -E "calcTextColor|colorThemeColor"`.
- **Meteo** (icona vera dal 10/12/2026, richiesta dell'utente: "prendile in automatico e non riprodurle"):
  - **temperatura:** `Settings.System` `clock_weather_temperature`.
  - **Icone:** quelle di One UI. L'Always On Display (vista `common_weather_icon`) prende i nomi dalla sua tabella `weather_solid_icon_names_one_ui_7_8`: 30 condizioni `stat_notify_*`, a un colore, tinte come la data. I disegni stanno in Samsung Meteo (`com.sec.android.daemonapp`, `createPackageContext` + `getIdentifier`). Le altre tabelle (`weather_mono_*`, `weather_icon_names_one_ui_8`, `weather_whitebg_*`) sono altri stili, non usati sul blocco.
  - **La condizione non è leggibile da un'app:**
    - il provider `com.sec.android.daemonapp.ap.accuweather.provider` non chiede permessi, ma `query` risponde solo alle app di un elenco di Samsung (`CheckCpCallerPermission`, `CorpAppInfo`). I percorsi veri sono `settings`, `weatherinfo`, `weatherinfo_hour`, `weatherinfo_daily`, `widget` e altri, ma restituiscono "No result found" anche alla shell;
    - l'altro provider (`...content.provider.level.system`) chiede `READ_SYSTEM_PROVIDER` (firma);
    - Samsung Meteo pubblica il meteo anche in AppSearch (l'AOD lo legge da lì), ma una `GlobalSearchSession` della nostra app non vede nessun documento di `com.sec.android.daemonapp`.
  - **Soluzione:** `LockLayoutSampler` riconosce l'icona nello scatto del blocco (`WeatherIcons.recognize`). Disegna ognuna delle 30 icone nel riquadro in cui la disegna la replica e la confronta con i pixel di testo (intersezione su unione). Prima prova l'ultima letta: se coincide all'80% si ferma. Sotto il 60% nessuna. Il 10/12 (luna con nuvole, `stat_notify_partly_cloud_night`): 89–94%, la seconda al 57%.
  - **Riquadro** in em della data, misurato sul blocco vero: lato 0,908, a 0,274 dall'avanzamento dell'ultimo carattere, centro 0,337 sopra la linea di base; la temperatura parte 0,01 em prima del bordo destro (`WeatherIcons.ICON_EM` ecc.).
  - **Memoria:** l'ultima icona letta sta in SharedPreferences `weather_icon` (nome e ora), non nella lettura per sfondo. Vale 3 ore; tra giorno e notte si volta la coppia (sole↔sereno, parzialmente nuvoloso, prevalentemente sereno, prevalentemente nuvoloso), con notte secondo alba e tramonto (`ui/DayNight.kt`, formule dell'Astronomical Almanac, posizione da `ACCESS_COARSE_LOCATION` concesso via adb, altrimenti dal fuso orario). Senza lettura valida: `stat_notify_sunny` o `stat_notify_clear`.
  - **Disegno:** maschera `ALPHA_8` (`WeatherIcons.mask`, a doppia risoluzione) disegnata con lo stesso `Paint` della data, quindi con sfumatura o vetro. La luna disegnata a mano resta solo se Samsung Meteo manca.
  - **Verificato il 10/12:** riga della data uguale al blocco vero ("gio 10 dic", luna con nuvole, "4°"), scarto medio 2,7 livelli nella zona dell'icona.
  - **Costo** (build `benchmark`, 10/12): 0,4–0,6 ms per tentativo (log "Icona del meteo: …, N ms"), 3,1 ms al primo, quando carica i disegni; maschera della replica 1,8 ms una volta per processo, sul thread principale con la schermata ancora nascosta dietro il blocco. La lettura salvata resta a ~0,23 s di CPU. Nessuna ottimizzazione fatta: niente di misurabile da guadagnare.
  - **Prova di debug:** `adb shell am broadcast -a com.homefilp.debug.WEATHER -p com.homefilp` salva in `files/` le quattro tabelle disegnate e in `files/wx/` le 30 icone piene a 420 px. Gli scatti di debug del blocco (`lock_ok.png` ecc.) stanno invece in `/sdcard/Android/data/com.homefilp/files/`.
- **Scorciatoia in basso a destra:** `Settings.System` `lock_application_shortcut` (JSON, `rightShortcut`), oggi la Fotocamera; si apre sul display 1.
- **Barra di stato:** sul display 1 non esiste una finestra `StatusBar` (solo `SubScreenQuickPanel`, `SubScreenLockWindow`, `SubHomeActivity`): Samsung la disegna dentro le sue finestre, quindi un'app non può mostrarla e va ridisegnata. La ridisegna `StatusBarReplica`:
  - a sinistra le icone delle notifiche, una per app nell'ordine della tendina, prese da `MediaListenerService` → `StatusIconRepository` (serve `QUERY_ALL_PACKAGES` per caricare le icone delle altre app);
  - al massimo **3 icone**, poi un puntino se ci sono altre app (corretto il 10/12; prima ne disegnavamo fino a 5). Il limite è quello di System UI: `max_notif_icons_on_lockscreen` e `config_simple_status_bar_max_notification_num` = 3 (letti con `aapt2 dump resources` dall'APK di System UI). Il puntino ha raggio 2 dp (`overflow_dot_radius`, 4,75 px), centro a (181,5, 41,5), cioè 14,5 px dentro il quarto posto, colore delle icone. Verificato con 4 app (Gmail, Twitch, Duolingo, debug wireless): barra uguale a quella del blocco vero.
  - **icone a colori** (10/12/2026, richiesta dell'utente: alcune app, per esempio TikTok, hanno l'icona colorata; regola automatica, senza elenchi di app). La regola di System UI, letta nel bytecode di One UI 9 (`StatusBarIconView.getIcon`, `StatusBarIconViewBinder.bindIconColors`) e del framework (`ContrastColorUtil.isGrayscaleIcon`, `ImageUtils.isGrayscale`), è in `media/GrayscaleIcon`:
    - si carica l'icona piccola; se è un'icona adattiva col livello monocromatico, si usa quello;
    - si tinge col colore della barra solo se è "in scala di grigi": vettoriale o `InsetDrawable` sempre; bitmap se non supera 256 dp, ogni pixel con alfa ≥ 50 ha R, G e B entro 20 livelli tra loro (ridotta a 64×64 se più grande) e almeno un pixel non è opaco; `LayerDrawable` e animazioni secondo il primo livello; i vettoriali di Samsung (`SemPathRenderingDrawable`) secondo la loro immagine; tutto il resto (icona adattiva senza monocromatico ecc.) resta a colori;
    - il vecchio controllo sulle app per Android precedenti al 5 (`icon_is_pre_L`) viene letto ma non conta più.
    - **Verificato il 10/12** con la notifica di prova (`... debug.ONGOING ... --es kind icon-red|icon-white|icon-opaque|icon-app`, tag `homefilp-status-probe`, che la nostra barra mostra solo nella build debug; serve `pm grant com.homefilp android.permission.POST_NOTIFICATIONS`): bitmap colorata a colori, bitmap bianca con trasparenza tinta, bitmap grigia piena **non** tinta (nessun pixel trasparente), icona adattiva dell'app col suo livello monocromatico tinto; uguali al blocco vero. L'icona adattiva da noi è appena più sfumata (passa da una bitmap di 37 px). Con TikTok vero non provato: non c'erano sue notifiche.
    - **Costo** (build `benchmark`, 10/12): il controllo dei colori 0,04 ms per aggiornamento delle icone (l'aggiornamento intero ~5 ms, quasi tutto per caricare le icone). Lasciato com'è.
  - a destra la batteria a pillola semitrasparente, letta da `ACTION_BATTERY_CHANGED`;
  - **impaginazione della pillola** (12/12/2026, issue #1 su GitHub: al 100% le cifre erano tagliate, perché stavano in un'area fissa di 50 px e "100" andava a capo). Misurata sul blocco vero simulando livello e stato con `dumpsys battery set level|status|ac`, `dumpsys battery unplug` e `settings put global low_power 1` (poi `dumpsys battery reset` e `low_power 0`):
    - la pillola finisce a x 907,5, è larga almeno 64,5 px;
    - **senza icona** le cifre sono centrate a x 875,25, anche "100" (852–898);
    - **con fulmine o foglia** le cifre finiscono a x≈893,3, il disegno dell'icona 5,2 px prima e la pillola parte 27 px (fulmine) o 28,5 px (foglia) prima della fine dell'icona: con "100" da x 810, con due cifre da ~826, con una cifra resta a 843;
    - **cifre:** One UI Sans peso 600 a 29 px (prima 700 a 30, 1–3 px più larghe), misurate dalla larghezza di "5", "11", "60", "99" e "100";
    - **non replicato:** con "11" e un'icona il blocco vero lascia le cifre più a sinistra (pillola da 827 invece che da 832; con "10" e la foglia ~1 px);
    - **batteria scarica** (20/12/2026, richiesta dell'utente: sul blocco vero era rossa, da noi no). Regole di System UI (`SamsungBatteryMeterDrawable.draw` nel bytecode di One UI 9), verificate sul blocco vero a 3, 5, 10, 15 e 16%, con e senza carica:
      - tra il 5% e il 15% la parte carica è larga sempre il 15% della pillola (arrotondato per difetto); **senza carica è rossa** `#D93E36` piena (`status_bar_battery_critical_level`), in carica ha il colore normale;
      - fino al 4% senza carica tutta la pillola ha il colore pieno e al posto dell'icona (anche della foglia) c'è un "!" rosso, `stat_sys_battery_warning_background_off` di System UI (vettore 9×11 già rosso, non tinto; disegno in x 859–864, y 32–52 con "3"); in carica la parte carica è vuota (non confrontato col vero);
      - dal 96% la pillola è piena;
      - il fondo semitrasparente sta solo nella parte scarica: prima lo disegnavamo sotto tutta la pillola e la parte carica veniva 244 invece di 227.
      - Verificato il 20/12 (release 0.3.3): rosso identico al vero, "!" entro ~0,5 px, parte piena 227 come il vero.
    - `cmd power set-mode 1` non sempre attiva il risparmio (si spegne da solo cambiando il livello simulato, `mSettingBatterySaverStickyAutoDisableEnabled`); `settings put global low_power 1` sì.
    - **Verificato il 12/12** (release firmata): 100%, 60%, 5% e 11% senza icona, in carica e con la foglia; 100% con la foglia uguale al blocco vero entro 1–2 px.
  - colori chiari o scuri come sul blocco vero (vedi "Stili del blocco").
  - Il lucchetto al centro non c'è, perché la nostra schermata compare da sbloccato.
- **Sfocatura dei widget:** la sfocatura di sistema tra finestre è spenta sul telefono (`mBlurEnabled=false`). `CoverWallpaper` legge lo sfondo della FlexWindow con `WallpaperManager.getDrawable(17)` (948×1048), lo sfoca da sé (gaussiana ~45 px, `blurSmall`). Ogni widget e il cerchio della fotocamera ne disegnano la parte che hanno sotto, con il tono misurato (`LockLayout.Tone`, un `ColorFilter`). Il tono predefinito è quello dello sfondo scuro: ×0,68/0,69/0,72 +8/9/9. Leggere lo sfondo richiede l'accesso a tutti i file: `adb shell appops set --uid com.homefilp MANAGE_EXTERNAL_STORAGE allow`. Senza questo permesso i widget tornano a uno sfondo scuro pieno. Esiste anche la sfocatura privata di Samsung (`android.view.SemBlurInfo`, `View.semSetBlurInfo`, raggiungibili via reflection, vedi `debug/BlurProbe.kt`), ma non è stata usata.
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
  - **Pressione lunga su orologio e widget:** sul blocco vero apre la modifica della schermata di blocco dopo lo sblocco. Un'app non può aprirla, quindi non è replicata. Indagato l'11/12/2026, quando l'utente l'ha chiesta e poi ha rinunciato (vedi "Modifica del blocco e sfondi").
  - **Batteria in carica:** fulmine, e la pillola si allarga a sinistra (vedi "impaginazione della pillola").
  - Per simulare tocchi controllare prima che il telefono sia chiuso (`dumpsys device_state`, `mCommittedState` = `CLOSED`): a telefono aperto `input -d 1` finisce sullo schermo interno.
- **Animazione di sblocco** (richiesta dell'utente, 8/12/2026, scelta "lucchetto + respiro"; non c'è sul blocco vero, che sblocca con una dissolvenza):
  - **Lucchetto** (`UnlockPadlock` in `LockReplica.kt`): al centro della barra di stato, dove il blocco vero ha il suo (x 458–490, y 21–63). L'archetto sale di 5 px e la gamba destra esce dal corpo in 200 ms, poi l'icona svanisce rimpicciolendosi a 0,85 in 280 ms.
  - **Respiro** (`CoverScreen`): i contenuti salgono a +3% in 170 ms, poi tornano con una molla (smorzamento 0,85, rigidità 180). La soglia di arresto è 0,0005, impostata sia sull'`Animatable` sia sullo `spring()`: con la soglia predefinita (0,01) la molla si fermava all'1% di scala, con uno scatto visibile.
  - **Partenza:** `CoverActivity.maybeAnimateUnlock`, una volta per comparsa, la chiama chi vede per primo lo sblocco: `onResume`, fuoco della finestra o servizio (`notifyUnlocked`). In `onResume` il blocco risulta spesso ancora attivo. Condizione: `CoverWatcherService.unlockedJustNow()`, cioè telefono sbloccato e prima bloccato, o sbloccato da meno di 1,5 s.
  - **Lucchetto chiuso fin dal primo fotogramma** (`UnlockPadlockState`: `Hidden`, `Closed`, `Opening`). Lo sblocco arriva ~100–150 ms dopo la comparsa: senza questo stato, il lucchetto spariva per quel tempo.
    - Diventa `Closed` in `onStart`, se il telefono è bloccato o appena sbloccato.
    - Diventa `Closed` anche in `onPause`, se lo schermo si spegne: Android rimostra per un fotogramma l'ultima immagine della finestra.
    - Senza sblocco entro 1,5 s dalla comparsa, il lucchetto sparisce.
  - **Verificato l'8/12** con `screenrecord`: il lucchetto del blocco vero passa al nostro senza fotogrammi vuoti, e il respiro si spegne senza scatti. Nelle prove precedenti restavano a volte 1–3 fotogrammi senza lucchetto: è la dissolvenza del blocco vero, che toglie il proprio lucchetto appena si sblocca.
- **Verifica:** confrontare sempre con uno screenshot preso controllando che `mCurrentFocus` sul display 1 sia `CoverActivity` prima e dopo lo scatto: se il telefono si riblocca, lo screenshot mostra il blocco vero.

## Now Bar (10/12/2026, `ui/NowBar.kt`, `media/NowBarRepository.kt`)

- **Richiesta:** la Now Bar della nostra schermata deve essere come quella del blocco vero, presa "in automatico" e rifatta con strumenti nativi.
- **Chi la disegna:** sulla FlexWindow è il sublauncher dentro l'APK dell'Always On Display (`com.samsung.android.app.sublauncher.presentation.view.nowbar.*`, layout `sub_launcher_nowbar_*`), non System UI. Non si può inserire nella nostra schermata: gira in un altro processo con classi interne.
- **Dati delle card:** i log di System UI (`SubLauncherNowBarMediaCardView: setNowbarItem NowBarItem{...}`) mostrano ogni card con testi, colori e azioni, ma un'app non può leggere i log.
  - **Attività in corso:** notifiche con extra `android.ongoingActivityNoti.*` ("notifiche live" di Samsung; elenco completo in `framework.jar`) o con il flag delle notifiche in evidenza di Android 16. `NowBarRepository` le legge come ascoltatore di notifiche, come System UI. Alcune app passano un layout pronto per la FlexWindow (`subScreenNowbarRemoteView`): lo applichiamo con `RemoteViews.apply`, quindi è identico. Senza layout: modello `sub_launcher_nowbar_ongoing_default_content` (icona in un cerchio, testo 14 sp peso 600, secondo testo 12 sp, cronometro).
  - **Quali app:** One UI mostra solo le app con "Notifiche live" consentite (`allowOngoingActivity=1` in `dumpsys notification`, impostazione per app non leggibile da un'app). La notifica di prova della nostra app compare solo nella barra di stato del blocco vero, mentre noi la mettiamo nella Now Bar. L'elenco delle app che possono attivarle è di Samsung (vedi "Icone delle card").
  - **Musica:** System UI pubblica solo un segnaposto vuoto (`MediaOngoingActivity`); la card si costruisce dalla sessione multimediale. L'immagine è `METADATA_KEY_ART` prima di `ALBUM_ART` (Spotify vi mette a volte una miniatura 16:9), adattata nel cerchio su nero.
- **Misure:** lette mentre l'app gira dalle risorse dell'Always On Display (`ui/SystemRes`, `createPackageContext` + `getIdentifier`), con One UI 9 come riserva. Card 164×56 dp a 14 dp dal bordo sinistro e 21/24/26 dp dal basso con 1/2/3 card; le card dietro spuntano come descritto in "Pila e scambio". Musica: copertina 32 dp a 11 dp, colonna di 102 dp con titolo da 11 dp (in dp, non sp), tre tasti da 30 dp distanziati 6 dp, onda 114×9 dp in basso.
- **Colori della musica:** One UI li calcola con uno schema di System UI che un'app non può chiamare. Il colore principale di `WallpaperColors.fromBitmap` della copertina coincide con il `bgColorPrimary` del log (#B41F11 contro #B82616).
  - Card: sfumatura verticale con la tinta di quel colore, L\* 22 e croma fino a 9 in alto, ×0,45 in basso. Misurata sul vero: beige L\* 22,2 C 6,9 (nostra 20,1/6,6); rossa L\* 19,7 C 7,7 con tinta più rosata della nostra.
  - Onda (`MediaLightingView`, solo mentre suona): tre creste di quel colore schiarito (L\* 84, croma ×1,5 fino a 70), tinte a 0 e ±25°, opache all'80%. Forma e movimento ricostruiti a occhio.
  - Titolo "titolo • artista": fermo se entra, altrimenti scorre con i bordi sfumati.
- **Barra di stato** (stesso giorno):
  - le notifiche silenziose (importanza bassa) non hanno l'icona: sul blocco vero mancavano Spotify e il segnaposto della Now Bar;
  - con il Risparmio energetico la pillola si allarga come in carica e mostra la foglia di System UI (`stat_sys_battery_background_off_power_saving_mode`); in carica vince il fulmine.
- **Verificato il 10/12** con quattro brani diversi, confrontando il blocco vero con la nostra schermata mostrata sopra il blocco: barra di stato uguale (anche una notifica di Gmail appena arrivata), card della musica uguale per posizione, testi, copertina e tasti; colori vicini.
  - I tasti sono le icone Material, non le animazioni Lottie di One UI (`media_prev.json` ecc.).
- **Timer dell'Orologio** (verificato il 10/12, card uguale al blocco vero):
  - Extra: `chipIcon`, `chipBgColor` (#4E9C9C), `nowbarPrimaryInfo` "Timer", `secondaryInfo`, `actionPrimarySet` 1 e `chronometerRemoteView` (layout dell'app col `Chronometer` del conto alla rovescia; `when` non porta il tempo).
  - La card vera mostra solo l'icona e il cronometro grande (17,5 sp) e a destra **Pausa**: le azioni sono [Annulla, Pausa], quindi si prendono le **ultime** `actionPrimarySet`, senza sfondo.
  - L'icona della card è quella piccola della notifica, non `chipIcon`. Fondo #242422 con un alone del colore `chipBgColor` al 40% attorno all'icona.
  - Il cerchio dell'icona ha il colore di `chipBgColor` (timer #4E9C9C, uguale al `color` della notifica): vedi "Icone delle card".
- **Navigazione di Google Maps** (verificato il 10/12, card uguale al blocco vero):
  - Extra: `nowbarPrimaryInfo` (distanza, per esempio "30 m"), `nowbarSecondaryInfo` (via), `nowbarIcon` (freccia di svolta), `chipBgColor` bianco; più `ProgressStyle` standard di Android 16 con l'avanzamento del percorso.
  - One UI mostra l'**icona dell'app** al posto del cerchio con la freccia, perché la notifica non chiede l'icona piccola (vedi "Icone delle card").
  - La card vera non ha la barra di avanzamento: si usano solo gli extra Samsung (`progressMax`), quelli standard solo per le notifiche in evidenza senza stile Samsung.
  - Per provarla: `adb shell am start -a android.intent.action.VIEW -d "google.navigation:q=...&mode=w" -p com.google.android.apps.maps`. Maps parte sulla FlexWindow ma resta in pausa finché il telefono non viene sbloccato; si chiude con `am force-stop com.google.android.apps.maps`.
  - L'Orologio pubblica anche un riepilogo di gruppo (`GROUP_SUMMARY`), da ignorare. Le attività in corso non hanno l'icona nella barra di stato.
- **Icone delle card** (10/12/2026, richiesta dell'utente dopo le icone a colori della barra di stato). Regole lette nel bytecode del sublauncher (`SubLauncherNowBarOngoingCardView`, metodi `U` per la card chiusa e `T` per quella espansa; `aod.m05.C0`, `aod.fn5.s`) e di System UI (`OngoingActivityData`, `OngoingActivityDataHelper.convertOngoingActivityData`, `OngoingActivityController.onEntryUpdated`), in `OngoingCard.appIcon`, `OngoingCard.iconBackground` e `rememberCardIcon`:
  - **icona dell'app o icona piccola:** l'icona dell'app (`nowbar_key_app_icon`) se `Settings.System show_notification_app_icon` è 1 (predefinito, attivo sul telefono) e la notifica non ha `android.showSmallIcon` (System UI lo passa come `nowbar_key_only_small_icon`). L'Orologio lo mette a vero per timer, cronometro e sveglie; Maps no. Prima usavamo "icona dell'app se `color` è 0", che dava lo stesso risultato solo per timer e Maps;
  - **icona piccola:** `nowbarIcon`, altrimenti quella della notifica; tinta di bianco (`SRC_ATOP`) solo se `ContrastColorUtil.isGrayscaleIcon` (chiamato per reflection, `aod.c06`): la stessa regola della barra di stato ("icone a colori", `media/GrayscaleIcon`), senza sostituire l'icona adattiva col suo livello monocromatico. Prima la tingevamo sempre, e di scuro sui cerchi chiari;
  - **colore del cerchio** (e del quadrato della card espansa): `NowBarItem.chipBackground`, cioè l'extra `chipBgColor` (0 = trasparente se manca); per le notifiche in evidenza di Android 16 (`FLAG_PROMOTED_ONGOING`, `mIsRon`) il `color` della notifica o, se è 0, `@android:color/notification_default_color_light` (#1B6CF7). Il `color` della notifica (`cardIconBg`) il sublauncher non lo usa per il cerchio.
  - **Verificato il 10/12 solo da noi** con le notifiche di prova (`kind samsung|samsung-small|samsung-red|promoted`): icona dell'app; cerchio blu di `chipBgColor` con icona bianca; stesso cerchio con icona a colori, anche nella card espansa; icona dell'app. Confronto col blocco vero non possibile con le notifiche di prova, e Maps non pubblica la navigazione col telefono bloccato. Timer e Maps danno lo stesso risultato di prima per costruzione.
  - **Perché la Now Bar vera non mostra le nostre notifiche di prova** (10/12):
    - System UI nasconde una card (`OngoingActivityDataHelper.shouldHide`, motivo nel log) se l'app è in primo piano (`Base component package match`: la nostra `CoverActivity` lo è sempre; per le prove serve prima `input -d 1 keyevent KEYCODE_HOME`), se non è "promossa" (`Not promoted state`), se ha stile > 1, se è un riepilogo di gruppo o di un altro profilo;
    - "promossa" = `Ranking.isOngoingActivityTurnedOn()`, cioè `allowOngoingActivity=1` in `dumpsys notification`, l'interruttore "Notifiche live" dell'app;
    - **da noi** (10/12, richiesta dell'utente): `NowBarRepository.isNowBarItem` applica le stesse regole che un'app può controllare: "Notifiche live" attive (`Ranking.isOngoingActivityTurnedOn()` per reflection) e stile non oltre 1; i riepiloghi di gruppo li toglie già `refresh`. Le card escluse tornano ad avere l'icona nella barra di stato, come sul blocco vero. Non replicate: app in primo piano (c'è la nostra schermata), altro profilo (riceviamo solo l'utente attuale), `mIsBindCutOff`, app in picture-in-picture. Se il metodo non è leggibile non si filtra, come prima.
    - `isOngoingActivityTurnedOn` è un'API nascosta "blocked": l'utente ha autorizzato (10/12) di aggiungerla all'eccezione delle API nascoste (vedi "Colori"): `adb shell "settings put global hidden_api_blacklist_exemptions 'Landroid/app/WallpaperManager;->semGetWallpaperColors,Landroid/app/SemWallpaperColors,Landroid/service/notification/NotificationListenerService\$Ranking;->isOngoingActivityTurnedOn'"` (da Git Bash). Vale per i processi avviati dopo.
    - **Verificato il 10/12** con `kind samsung-small` (HomeFilp non autorizzata, il metodo risponde `false`): nessuna card né sul blocco vero né da noi, icona nella barra di stato in entrambe. Non provato con un'app autorizzata (timer, Maps) dopo la modifica. Le notifiche di prova ora non compaiono più nella nostra Now Bar (servono solo a provare questa regola); nella build debug la nostra barra di stato mostra anche le notifiche del canale `nowbar_probe`.
    - **Costo** (10/12): `isNowBarItem` per tutte le notifiche di un aggiornamento (chiamato da Now Bar e barra di stato) 0,06–0,22 ms nella build `benchmark` con 6–18 notifiche normali; 0,5–2,3 ms in debug, uguale con e senza notifiche live (la reflection non si distingue dal rumore). Nessuna ottimizzazione fatta.
    - quell'interruttore compare nelle Impostazioni (`SecAppShowLiveNotificationController.isAvailable`) solo per le app dell'elenco di Samsung (`getAllowedOngoingActivityAppList`, 14 app) o, se l'elenco non è in uso, per quelle che dichiarano `POST_PROMOTED_NOTIFICATIONS`. Sul telefono l'elenco è in uso (`getOngoingActivityAllowListUsingState = true`): HomeFilp non può attivarle, anche col permesso (già dichiarato nella build debug).
- **Ordine delle card:** le attività seguono l'ordine della tendina (`orderedKeys`): con due timer One UI mette davanti la notifica id 0, che l'Orologio usa per il più recente. Una sessione musicale nuova va davanti (`onNowBarItemUpdated added`), altrimenti sta dietro. Lo scambio di `onSwapItemFromOtherScope` è quello fatto dall'utente con lo swipe (vedi sotto).
- **Non provate:** le attività in corso di altre app (Uber, registratore).
- **Chiamate** (11/12/2026, richiesta dell'utente: "implementa anche la parte relativa alle chiamate"; `OngoingCard.callType`, `CallCardContent` in `ui/NowBar.kt`).
  - **Quali notifiche:** System UI (`OngoingActivityDataHelper.isOnlyShownNowbar`) mette nella Now Bar **ogni notifica `Notification.CallStyle`**, di qualsiasi app, anche senza gli extra Samsung. L'app Telefono (`com.samsung.android.incallui`, uid 1001, canale `Ongoing_call`) usa `CallStyle` e aggiunge solo `nowbarCallChronometerWithText` (false) e `android.callChipBg` (per la pillola della barra di stato).
  - **"Notifiche live" non richieste:** l'app Telefono non ha `allowOngoingActivity` (non è nell'elenco di Samsung) e la card vera compare lo stesso; `isNowBarItem` non filtra le chiamate con `isOngoingActivityTurnedOn`. Come le altre attività, la chiamata non ha l'icona nella barra di stato (uguale al blocco vero).
  - **Card** (`sub_launcher_nowbar_call_layout`, `SubLauncherNowBarCallCardView`, scelta dal sublauncher per `nowbar_key_call_type` 1 in arrivo e 2 in corso; 3, filtro chiamate, usa la card normale):
    - icona come le altre attività (`S`: `nowbarIcon` o icona piccola, icona dell'app con `show_notification_app_icon` o `nowbar_key_only_app_icon`); cerchio col `color` della notifica (`cardIconBg`), non `chipBgColor`;
    - nome: `nowbarPrimaryInfo`, `primaryInfo` o `android.title`, 14 sp peso 600, una riga in marquee una volta dopo 1 s;
    - sotto, per la chiamata in corso con `when` > 0 (`nowbar_key_when`), il cronometro dal `when` della notifica, col colore e la dimensione del testo secondario (12 sp); il testo secondario (`android.text`, "Chiamata in corso…") resta accanto, a 6 dp, solo con `nowbarCallChronometerWithText`. Per la chiamata in arrivo solo il testo secondario;
    - niente tasti; alone (`SubLauncherNowbarCardGradientView`) col `color` della notifica.
  - **Alone misurato** (due scatti, verde #11A85F): il `color` mescolato al 15% col bianco, opacità 0,44 (le altre attività: colore puro, 0,4). Dopo la correzione entro 1–6 livelli.
  - **Tocco:** sul blocco vero la card **non** si espande, apre la schermata della chiamata (`InCallActivity`) sulla FlexWindow; da noi `onOpenIntent` col `contentIntent`.
  - Il `when` può ripartire: l'app ripubblica la notifica quando ricomincia una chiamata, e il blocco vero usa lo stesso valore.
  - **Durante la chiamata** la FlexWindow mostra `InCallActivity` sopra il blocco e la ripropone a ogni accensione; si chiude col gesto Home (da adb `input -d 1 keyevent KEYCODE_HOME` e `swipe` non bastano). Dopo, il servizio riapre la nostra schermata.
  - **Verificato l'11/12** con chiamate vere a telefono chiuso (build release firmata): card uguale al blocco vero per posizione dell'icona (entro 1–2 px), riga del nome (898–963 px), larghezza del testo (stesso carattere e dimensione) e scorrimento del nome che non entra, cronometro dello stesso colore; il tocco apre `InCallActivity` e la chiamata resta attiva.
  - **Non provate:** chiamata in arrivo (la copre la schermata della chiamata di Samsung), chiamate di altre app (WhatsApp ecc.), chiamata in attesa o due chiamate insieme.
  - **Per provare:** serve una chiamata vera (una notifica `CallStyle` di prova chiederebbe un servizio in primo piano o un `fullScreenIntent`: non fatta). Nel log `HomeFilp/NowBar` compaiono solo tipo e stile della chiamata, non nome e numero.
- **Pila e scambio** (10/12/2026, richiesta dell'utente: "se ci sono più barre ... che le possa intercambiare con lo swipe come nella schermata di blocco"; `NowBar` in `ui/NowBar.kt`):
  - **Forma della pila** (contorni sullo scatto del blocco vero, verificata entro 1 px): seconda card al 94% spostata di 7 dp, terza all'80% spostata di 14 dp, scalate attorno al centro come le `View` (spuntano 12 e 20 px sotto la prima). Nel log: `SubLauncherNowBarCardShowHideModel(cardState=SHOW_LAST_CARD, scale=0.8, translationY=33.0, depth=2)`. Una quarta card resta nascosta dietro la terza (stessa posizione, trasparente). Le card dietro sono appena più chiare del loro fondo (bianco al 5,5% e al 3%), senza contenuto.
  - **Gesto vero** (`SubLauncherNowBarCardStackView`, misurato con `input -d 1 swipe` e `screenrecord`):
    - la pila si scorre **in verticale**; la card segue il dito al ~78% in su e al ~30% in giù;
    - in su, oltre ~20 dp di spostamento della card (scambio a 54 px, ritorno a 40 px) o oltre 3000 px/s, la card davanti va **in fondo** (`swapTopItemToBottomByTouch`); l'animazione finisce in ~480 ms;
    - in giù, o in su sotto la soglia, torna al suo posto (`resetItemPosition`);
    - di lato torna al suo posto; oltre 121 dp (`sub_launcher_now_bar_dismiss_x_position_threshold`) le card che si possono scartare vengono scartate, ma non abbiamo provato quali (non replicato);
    - mentre si trascina, la card dietro sale al primo posto, si allarga e mostra il contenuto; al rilascio la vecchia scende dietro sfumando.
  - **Da noi:** ogni card ha una profondità animata (0 davanti) da cui dipendono posizione, scala, trasparenza e contenuto; trascinando, le card dietro salgono di un posto in proporzione. L'ordine scelto vive in `NowBarStackOrder` per tutto il processo: le card mandate in fondo ci restano, le nuove compaiono davanti a loro. Il gesto sulla pila consuma il trascinamento, quindi non chiude la schermata e non apre l'elenco app.
  - **Verificato il 10/12** con tre card (due timer e musica): il giro completo torna alla prima, gli swipe corti e in giù tornano indietro, con una sola card lo swipe non fa nulla, e il tocco espande sempre la card davanti. L'ordine non è sincronizzato con quello del blocco vero, che un'app non può leggere.
- **Quale sessione musicale** (corretto il 10/12): si sceglie quella che suona, altrimenti la prima con un brano. `MediaRepository` segue lo stato di **tutte** le sessioni: `OnActiveSessionsChangedListener` scatta solo quando una nasce o muore, e Spotify appena aperto nasce in pausa. Prima si seguiva solo la sessione scelta, e con due sessioni vecchie di Prime Video (attive, senza brano) davanti nell'elenco la card della musica non compariva più finché l'app non ripartiva. Verificato dall'utente chiudendo e riaprendo Spotify.
- **Musica in pausa:** One UI toglie la card ~60 s dopo la pausa (Spotify in pausa alle 17:04:14, card tolta alle 17:05:13). `NowPlaying.pausedAt` + `visibleAt()`, applicato in `CoverScreen`.
- **Card espanse** (10/12/2026, `ui/NowBarExpanded.kt`, richiesta dell'utente "verifica anche le versioni espanse"). Un tocco sulla card la espande; tocco fuori, Indietro o scorrimento la richiudono. Mentre è espansa la scorciatoia della fotocamera sparisce.
  - **Attività in corso** (verificato col timer, entro 1–5 px dal vero):
    - card 874×266 px (x 37–911, y 571–837), raggio 36 dp, bordo 0,5 dp bianco al 20%;
    - icona 44 dp in un quadrato arrotondato (18 dp) col colore del cerchio della card chiusa, o l'icona dell'app (vedi "Icone delle card");
    - cronometro 26 sp peso 400, testo secondario 13 sp; in alto le cifre a 41 px dal bordo;
    - in basso **tutte** le azioni della notifica come testo 13 sp marcato (650), separate da linee 1×16 dp.
    - Fondo: lo sfondo sfocato con tono ×0,29/0,28/0,27 +58/64/71 (One UI sfoca molto più di noi; fit sullo scatto, scarto ~7 livelli), più un alone del `chipBgColor` attorno all'icona.
  - **Altezza secondo il contenuto:** 112 dp col cronometro, 104 dp con testo principale e secondario (Maps: 247 px, y 590–837). Il testo principale non ha lo spostamento in alto del cronometro.
  - **Maps espanso** (verificato il 10/12, entro 2 px): testo principale 17 sp, "verso ..." 13 sp, azione "Esci dalla navigazione". A destra la freccia della svolta (`nowbarIcon`, 36 dp, nera per la tinta dell'`Icon`) quando a sinistra c'è l'icona dell'app (`OngoingCard.sideIcon`). La tinta si perde con `toBitmap()`: la drawable va ridisegnata su una bitmap nuova.
    - Maps alterna ogni 3–5 s due stati della notifica (per esempio "40 m / verso Via ..." e "0 m / Procedi verso est") quando il telefono è fermo: due scatti possono mostrare testi diversi senza che i dati siano vecchi.
    - Con la navigazione attiva Maps sta in primo piano sopra il blocco della FlexWindow; per vedere la Now Bar: `adb shell input -d 1 keyevent KEYCODE_HOME`.
  - **Musica** (verificato con due copertine, quasi uguale al vero): a tutto schermo.
    - Copertina tinta col colore principale (`artTint`: guadagno `0,15 + 0,32·c`, scostamento `12 + 27·c` per canale).
    - "Questo smartphone" e il tasto dell'uscita audio (`MediaRouter2.showSystemOutputSwitcher`), titolo 30 dp con l'icona dell'app, artista 20 dp.
    - Barra di avanzamento col colore acceso. I colori veri stanno nel log di System UI (`bindArtworkAndColor 2 PluginFaceWidgetColorScheme(...)`), non leggibile da un'app: la regola `accent()` (tinta −6°, saturazione 0,86, luminosità HSV 0,92) riproduce #EA4147 e #E52E00 delle copertine provate. `Palette` di AndroidX non serve (dava blu su una copertina marrone).
    - Onda bassa sulla parte suonata, tempi, cinque tasti (due azioni personalizzate dell'app, indietro/pausa/avanti con un cerchio bianco al 10%), barretta in basso a sinistra.
    - Tocco sullo sfondo: apre l'app.
  - **Non replicati:** l'animazione a cerchio dell'apertura (la nostra è ingrandimento e dissolvenza), le animazioni Lottie dei tasti, la forma esatta dell'onda.
- **Debug:**
  - `adb shell am broadcast -a com.homefilp.debug.ONGOING -p com.homefilp --es kind samsung|promoted|clear` pubblica o toglie una notifica di prova (`debug/NowBarProbe`, permesso `POST_NOTIFICATIONS` da concedere con `pm grant`).
  - `... debug.SHOW ... --ez locked true` mostra la nostra schermata sopra il blocco, per confrontarla senza sbloccare; intanto la lettura del blocco è sospesa. Si toglie con `SHOW` senza `locked`.
  - Ogni attività in corso nuova finisce nel log `HomeFilp/NowBar` con tutti i suoi extra.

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
- **App recenti** (10/12/2026, richiesta dell'utente: col solo gesto di sistema, scorrere dal bordo basso e tenere premuto, erano difficili da aprire). Dalla nostra schermata, scorrendo in su da qualsiasi punto e **fermando il dito** prima di rilasciare (salito di almeno 40 px, fermo entro 14 px per 300 ms) i contenuti si rimpiccioliscono all'88% con una vibrazione; al rilascio `CoverWatcherService.openRecents()` chiama `GLOBAL_ACTION_RECENTS`, che apre `RecentsActivity` del launcher **sulla FlexWindow**. Se il dito riparte prima del rilascio, si torna all'elenco app. Prima, uno scorrimento in su lento con pausa apriva l'elenco app.
  - Il sistema aprirebbe le recenti anche sopra il blocco (successo con `debug.SHOW --ez locked true`): `openRecents` non fa nulla se il telefono è bloccato.
  - Verificato il 10/12 con `input -d 1 motionevent` (telefono chiuso e sbloccato): pausa → recenti; pausa e poi ancora su → elenco app; scorrimento rapido → elenco app; Home dalle recenti → la nostra schermata (`RecentsActivity` seguita dalla home, vedi "gesto Home"). Non provato col dito dall'utente.

## Modifica del blocco e sfondi: non replicabile (11/12/2026)

- **Richiesta:** portare nella nostra schermata la scelta degli sfondi che il blocco vero apre con la pressione lunga e lo sblocco; poi rifarla da zero con anteprime ed elenchi di Samsung. **Annullata dall'utente** dopo l'indagine: nessun codice scritto, limite segnalato in `docs/limiti.md`.
- **Cosa fa il blocco vero:** `SubLockGestureDetector: onLongPressed` → `SubLauncherTransformer:Lock changeMode: Edit` → `isBouncerRequired Edit`, `requestBouncer`. Dopo lo sblocco (`keepLockScreenAfterUnlock=true`) entra in `PresentMode.Edit` **dentro `SubScreenLockWindow`**. Mostra: freccia indietro, schede impilate dei profili con il "−" per toglierle, barretta in basso.
- **Chi entra in `PresentMode.Edit`** (bytecode dell'APK AOD, `sget-object PresentMode.Edit`): solo i gesti sul blocco (`onLongPress`, il pizzico `onScaleEnd`) e `SubLauncherSettingsMainActivity`. Nessun broadcast o intent per aprirla da fuori.
- **Pagina di Samsung apribile:** `am start --display 1 -a com.samsung.android.app.aodservice.intent.action.SUB_LAUNCHER_SETTING_INTERNAL` apre `SubLauncherSettingsMainActivity_FullScreen` (esportata, senza permessi). È la pagina "Schermo esterno" delle Impostazioni, con in cima lo stesso carosello. Si vede bene sulla FlexWindow a telefono chiuso e sbloccato (se è bloccato resta dietro il blocco). Scorrere il carosello non ha cambiato lo sfondo; Indietro riporta alla nostra schermata. L'alias `_Default` del manifest qui non esiste. `CoverScreenConditionalLauncherActivity` rimanda alla stessa pagina.
- **Dati dei profili chiusi:**
  - li tiene DressRoom (`com.samsung.android.app.dressroom`, uid 1000), e System UI e AOD li chiedono con `call` (`profile_method_get_favorite_list`, `profile_method_get_favorite_sorted_id_list`, which 17; 9 profili sul telefono);
  - `DressRoomProvider` chiede `WRITE_SECURE_SETTINGS`, ma `call` passa anche da `RestrictionManagerImpl.isCallerAllowed`, che accetta solo chiamanti con la firma di `android` e rifiuta esplicitamente `com.android.shell` ("call: restricted call");
  - `DressRoomGtsProvider` (GTS, categoria `COVER_SCREEN`) esporterebbe solo lo sfondo attuale per il backup, e dalla shell risponde `null`;
  - i provider dell'AOD (`SUB_LAUNCHER_PROVIDER`, `SUB_SCREEN_PROVIDER`, `ACCESS_LOCK_SCREEN_DATA`, `AOD_PROVIDER`, `LOCK_PROVIDER`) e di DressRoom (`SHOW_MY_WALLPAPERS_PREVIEW`, `clock_provider`) sono `signature|privileged`;
  - nelle impostazioni leggibili ci sono solo `favorite_list_changed` e `favorite_list_initialized`.
- **Alternative scartate:**
  - **carosello nostro** con anteprime disegnate da `LockReplica`: l'elenco conterrebbe solo gli sfondi già visti dall'app, e scegliere non cambierebbe il profilo. Per cambiare almeno lo sfondo si potrebbe provare `WallpaperManager` con which 17, ma non è provato; orologio e colori non seguirebbero;
  - **aprire la pagina di Samsung** con la pressione lunga: funziona, ma ha l'aspetto delle Impostazioni.

## Interruttore generale (11/12/2026)

- **Richiesta:** aprendo l'app a telefono aperto si deve poter disattivare e riattivare tutto.
- `MainActivity` (schermo interno) ha in cima la card "HomeFlip attivo" con uno `Switch`; il valore sta in `AppSettings` (SharedPreferences `settings`, chiave `enabled`, predefinito acceso).
- **Spento**, senza togliere i permessi (un'app non può riabilitare da sola il proprio servizio di accessibilità):
  - `CoverWatcherService.applyEnabled()` chiude `CoverActivity`, ferma lettura del blocco, controllo dello sblocco, striscia del gesto Home e `WallpaperWatcher`, e con `setServiceInfo` azzera `eventTypes` (il sistema non manda più eventi; `dumpsys accessibility` mostra `eventTypes=`). `launchCoverScreen` e `onCoverStateChanged` non fanno nulla;
  - `MediaListenerService` chiama `requestUnbind()`; se il sistema lo ricollega (dopo un riavvio) si scollega di nuovo in `onListenerConnected`.
- **Acceso:** il servizio rimette gli eventi dell'XML, riavvia l'osservatore dello sfondo e ricontrolla lo schermo esterno; l'ascoltatore si ricollega con `NotificationListenerService.requestRebind`.
- **Comando di debug:** `adb shell am broadcast -a com.homefilp.debug.ENABLED -p com.homefilp --ez on false|true`.
- **Verificato l'11/12 da adb** (telefono aperto e schermo spento): spento → `eventTypes` vuoti, preferenza `false`, nel log di sistema `Disabling component com.homefilp/.media.MediaListenerService`; acceso → eventi rimessi, `Enabling component` e ascoltatore ricollegato, il servizio rilegge lo stato dello schermo esterno.
- **Verificato dall'utente l'11/12** sul telefono: interruttore toccato nell'app, spento → allo sblocco a telefono chiuso resta la home di One UI; riacceso → torna la nostra schermata.

## Interfaccia dell'app sullo schermo interno (11/12/2026)

- **Richiesta:** un aspetto "premium, come se l'avesse creata Samsung". `MainActivity` imita una pagina delle Impostazioni di One UI 9, misurata sugli screenshot di Bluetooth e Debug wireless sul telefono (schermo interno, densità 3):
  - barra in alto alta 64 dp con il titolo a 28 dp dal bordo, 19,2 sp in grassetto;
  - interruttore principale a pillola alta 52 dp (raggio 26 dp, margine 10 dp), "Attivato"/"Disattivato" 16 sp in grassetto; cursore disegnato a mano: pista 32×20 dp, pallino bianco da 16 dp a 2 dp dal bordo (lo `Switch` di Material3 è 52×32 dp);
  - descrizione 13,8 sp con interlinea 22,7 sp a 28 dp dal bordo;
  - titoletti di sezione 12,9 sp semigrassetto a 29 dp;
  - schede con margine 10 dp e raggio 26 dp, voci di almeno 64 dp, icona a un colore da 24 dp a 21 dp dal bordo della scheda, titolo 16,6 sp, valore 11,8 sp grigio, divisori di 1 dp `#3A3A3D` rientrati di 16 dp.
  - Dimensioni ricavate disegnando le stesse parole con One UI Sans (PIL) finché larghezza e altezza coincidevano con lo scatto.
- **Carattere:** `/system/fonts/OneUISans-VF.ttf` con i pesi 400/600/700 (`Font(File, FontWeight)`; l'asse `wght` lo imposta Compose). Il carattere predefinito di Compose non è One UI Sans.
- **Colori:** al buio, misurati sullo scatto: sfondo `#010101`, schede `system_neutral2_900`, titolo e "Attivato" `system_accent1_200`, cursore `system_accent1_300`, titoletti `system_accent2_300`, testo `#FCFCFF`, descrizione `#E9E9EC`, valori `#A3A3A7`; fondo dell'interruttore principale `#171512` (un grigio `#121212` tinto al 36% con `system_accent1_900`, mescolato in sRGB: il `lerp` di Compose dava `#120D07`).
- **Due tavolozze:** One UI dà alle sue app (Impostazioni, System UI, launcher) la tavolozza Samsung e alle app di terzi quella di Google (overlay `android:SemWT_G_MonetPalette`). Con la Tavolozza colori del telefono (seme `#BEA87E`, in `Settings.Secure theme_customization_overlay_packages`) `system_accent1_200` vale `#D3C5A8` per le Impostazioni e `#F6BD63` per HomeFlip, WhatsApp e Gmail. Si vede con `adb shell cmd overlay lookup <pacchetto> android:color/system_accent1_200`. La soluzione: leggere i colori da `createPackageContext("com.android.settings", 0)`, che restituisce quella Samsung.
- **Modalità chiara:** colori scelti a occhio, non misurati né provati sul telefono.
- **Verificato l'11/12** sulla build release: affiancata alla pagina Bluetooth, uguale per misure, carattere e colori; l'interruttore toccato da adb spegne e riaccende (log "HomeFlip disattivato"/"attivato").

## Prestazioni (10/12/2026)

Misurate sul telefono, una modifica alla volta, con la build `benchmark` salvo dove è scritto "debug".

- **Come si misura:**
  - lettura del blocco: log `HomeFilp/Lock` "Misura: tentativo N, … ms (CPU …): sfondo, impaginazione, colori, debug" e "lettura salvata al tentativo N, CPU totale". A telefono chiuso: `input keyevent KEYCODE_WAKEUP`, 9 s, `KEYCODE_SLEEP`, ripetuto 5 volte;
  - CPU a schermo spento: `/proc/<pid>/stat` (campi 14+15) e `/proc/<pid>/task/*/stat` per thread, leggibili dalla shell anche senza `run-as`, prima e dopo 120 s in `Dozing`;
  - profilo dei metodi: `am profile start --sampling 2000 --streaming com.homefilp /data/local/tmp/x.trace` (solo build debug; con Git Bash serve `MSYS_NO_PATHCONV=1`). `simpleperf` invece chiede `setprop security.perf_harden 0`: non usato;
  - CPU al minuto secondo il sistema: `adb logcat -b events | grep am_cpu`.
- **Partenza:**
  - a schermo spento la schermata nascosta dietro il blocco si ricomponeva **ogni secondo** (l'orologio aggiornava `now` al secondo, e Compose ricompone anche con l'Activity ferma): 1,2–1,8% di un core, solo per noi;
  - lettura del blocco: ~1,55 s di CPU per accensione (3 tentativi da ~520 ms, di cui ~415 ms per creare `Typeface` con variazioni); debug 4,7 s (più ~0,95 s di PNG per tentativo).
- **Modifiche tenute:**
  1. `LockReplica`: l'ora cambia al minuto e il ciclo gira solo con la schermata visibile (`repeatOnLifecycle(STARTED)`); idem per il cronometro della Now Bar (`chronometerText`). CPU a schermo spento: da 1,2–1,4% a 0,01–0,11% di un core. Verificato che il minuto cambia con la schermata visibile.
  2. PNG di debug solo per la lettura salvata o scartata (vedi sopra). Debug: lettura da 4,7 a 1,9 s di CPU per accensione (+0,95 s per i PNG finali).
  3. `LockLayoutSampler`: cache dei `Typeface` con le variazioni (`variedFaces`, per carattere e stringa di variazioni). La ricerca del peso prova sempre gli stessi valori. Impaginazione da ~415 a ~40 ms per tentativo; lettura da ~1,55 a ~0,48 s. Verificato che lo stesso scatto dà la stessa impaginazione al bit con e senza cache (9 letture).
  4. `LockScreenSampler.matchesSaved`: una lettura che coincide (tolleranze di `stable`) con una già salvata non aspetta la conferma. Di solito il 1° tentativo, nella dissolvenza, non coincide e si salva al 2° invece che al 3°: da ~0,48 a ~0,31 s, lettura pronta ~0,65 s prima.
  5. `CoverWallpaper`: drawable dello sfondo e sfocature tenuti per "generazione". `invalidate()` la cambia a ogni `LockColorStore.refresh()` (ricomparsa, cambio di sfondo) e a ogni `LockScreenSampler.start()`; si liberano 10 s dopo l'ultimo uso. Il drawable si disegna sempre con `setBounds`/`draw`, uno alla volta: disegnare la sua bitmap con un `Paint` simile dava pixel diversi rimpicciolendo. Verificato al pixel che le immagini sono identiche. Lettura da ~0,31 a ~0,22 s.
  6. `mediaColors`: risultato tenuto per contenuto della copertina (dimensioni e hash dei pixel, ultime 8). La sessione consegna una bitmap nuova a ogni aggiornamento e card ed espansa li chiedevano ognuna per sé (~0,45 s ciascuna in debug).
- **Confronto finale** (build `benchmark` di partenza contro quella nuova, telefono chiuso, senza musica):
  - CPU a schermo spento: da 1,74% a 0,03% di un core;
  - CPU del processo in 3 accensioni bloccate: da 6,68 a 2,67 s;
  - PSS dopo le 3 accensioni: da 155 a 99 MB (heap nativo da 91 a 33 MB). Una misura per build: in un'altra la partenza aveva 71 MB di heap nativo. Dopo un uso vero (debug, musica, gesti) l'heap nativo era di nuovo ~81 MB: la riduzione stabile non è dimostrata.
- **Verificato con l'utente il 10/12** (build debug):
  - 4 sblocchi a telefono chiuso: schermata già in primo piano prima dello sblocco, senza lampo del Now Brief, con il lucchetto;
  - funzionano elenco app, gesto Home, pannello, fotocamera e doppio tocco; nessun crash;
  - musica: i colori sono calcolati una volta per copertina (6 copertine, 6 calcoli; prima 2–4 per copertina);
  - fotogrammi in quella sessione: 1,77% persi, p50 5 ms, p90 9 ms, p99 23 ms. Prima, a inizio giornata, con un uso diverso: 2,47%, 10, 17 e 65 ms;
  - con sblocchi rapidi (~1 s) la lettura del blocco salta, come prima.
- **Scartati:** il controllo dello sblocco ogni 250 ms (~90 ms di CPU al minuto a schermo acceso e bloccato; l'alternativa richiede un permesso di sistema), il lavoro a ogni evento di accessibilità e l'osservatore delle impostazioni (non compaiono nei profili), la sfocatura in sé (~10–60 ms).
- **R8 e `shrinkResources`** nella release e quindi nella benchmark (10/12, `proguard-rules.pro` vuoto: la reflection tocca solo classi del sistema):
  - APK da 42,5 a 1,8 MB;
  - codice in memoria (PSS "Code") da 16,6 a 9,1 MB;
  - CPU in 3 accensioni bloccate da 2,67 a 1,68 s;
  - letture del blocco salvate, senza crash.
  - Provati dall'utente sulla build con R8 (10/12): 3 sblocchi a telefono chiuso con la schermata già in primo piano, elenco app e gesto Home; nessun crash. Fotogrammi 10,5% persi su 1048 (p50 5, p90 16, p99 42 ms): campione piccolo (3 sblocchi e 3 aperture dell'elenco app), senza un confronto senza R8.
  - Provata con R8 anche la card della musica (dopo la correzione della scelta della sessione, che con R8 non c'entrava). Simulati con `input -d 1` sulla build con R8 (telefono chiuso e sbloccato): scorrimento dal bordo alto → `SubScreenQuickPanel` in primo piano, Indietro lo chiude; trascinamento della fotocamera da (832, 755) → `com.sec.android.app.camera.Camera`, Home torna alla nostra schermata; doppio tocco (`input -d 1 tap` due volte a 0,12 s nello stesso `adb shell`) → schermo spento e bloccato. La build debug non cambia.
- **Baseline Profile: scartata** (10/12). `CoverActivity` creata da processo nuovo: 37–45 ms con `verify` (come dopo `adb install`), 22–38 ms con `speed-profile` o `speed` (`cmd package compile -m ... -f`). Guadagno ~10 ms su una schermata che nasce nascosta dietro il blocco; il sistema compila comunque `speed-profile` in background.
- **Notifiche: lasciate come sono** (10/12). Ogni evento fa tre `activeNotifications` e ridisegna le icone, ma a riposo non arrivano eventi in 60 s e con un timer 3 in 60 s, da 2–7 ms di CPU (il cronometro gira nella notifica). Nessun guadagno misurabile.
  - Per provare: `am start -a android.intent.action.SET_TIMER --ei android.intent.extra.alarm.LENGTH 300 --ez android.intent.extra.alarm.SKIP_UI true`. `DISMISS_TIMER` a telefono bloccato non lo ferma: va annullato a mano (non chiudere a forza l'Orologio, toglierebbe le sveglie).
- **Heap nativo con heapprofd** (10/12, build `benchmark`, che è `profileable`): `perfetto --txt -c - -o /data/misc/perfetto-traces/heap.pftrace --background` con `android.heapprofd`, `process_cmdline: "com.homefilp"`, campionamento 4 KB, avviato **prima** del processo (traccia solo le allocazioni successive); letto col pacchetto Python `perfetto` (`TraceProcessor`). Con R8 i metodi dell'app sono offuscati, quelli del sistema no. Sotto heapprofd i tempi delle letture raddoppiano: non usarli per la CPU.
  - Dopo 3 accensioni, ~27 MB tracciati ancora allocati: `Typeface` con variazioni 9,1 MB (la cache `variedFaces`), `Paint.getTextPath` 6,3 (cache dei glifi di Skia e minikin), decodifica dello sfondo 4,0 (`CoverWallpaper`, liberato 10 s dopo l'ultimo uso), `posix_memalign` 3,9, `malloc` 1,2. In tutto passano ~190 MB, soprattutto `getTextPath` (63) e `Bitmap.copy` (50: scatti del blocco e sfocature).
  - Modifica tenuta: dopo una ricerca tra tutti i caratteri (alla prima lettura dopo l'avvio, ~300 varianti da ~20 KB) `variedFaces` tiene solo le voci del carattere scelto. `Typeface` da 9,1 a 5,8 MB; heap nativo da ~41 a ~31–36 MB; CPU per lettura invariata (179–231 ms contro 187–189).
  - Provato e annullato: limite della cache a 160 voci. Stessa memoria, ma la lettura con lo stesso carattere usa ~130 voci e i tempi (presi solo sotto heapprofd) sembravano più alti; la pulizia dopo la ricerca non tocca le voci che si riusano.
- **Servizio a telefono aperto: lasciato attivo** (11/12/2026, domanda dell'utente: conviene disattivarlo in automatico dopo un tot di tempo, da aperto o a schermo spento?).
  - **Cosa resta attivo da aperto:**
    - `CoverActivity` viene chiusa (`onInnerStateChanged`);
    - controllo dello sblocco e lettura del blocco girano solo con la FlexWindow accesa e bloccata;
    - restano gli eventi di finestra dell'accessibilità (un `checkUnlock` per evento), l'ascoltatore delle notifiche e `WallpaperWatcher`. Quest'ultimo da aperto serve: lo sfondo della FlexWindow si cambia dallo schermo interno.
  - **Misure** (build 0.2.0, telefono aperto e acceso, CPU da `/proc/<pid>/stat`):
    - sulla home, quasi fermo: 10 ms in 120 s (0,008% di un core);
    - caso peggiore, 30 aperture e chiusure della tendina in 60 s (`cmd statusbar expand-notifications`/`collapse`): 180 ms (0,3% di un core), System UI 39 s nello stesso minuto;
    - a schermo spento: 0,03% di un core (misura del 10/12, sopra);
    - memoria: PSS 45 MB con il processo avviato da 8 minuti (~100 MB dopo un uso vero), priorità `oom` 100. Finché il servizio di accessibilità è attivo, il sistema non chiude il processo.
  - **Perché non si spegne:**
    - un servizio di accessibilità che si disattiva (`disableSelf`) va riattivato a mano; al massimo si sospendono gli eventi, come fa l'interruttore generale;
    - a schermo spento, la schermata va preparata dietro il blocco nell'istante in cui la FlexWindow si accende: con il servizio fermo tornerebbero il lampo del Now Brief e la lettura del blocco saltata;
    - sospendere gli eventi da aperto e rimetterli alla chiusura risparmierebbe ~3 ms per cambio di finestra, qualche secondo di CPU al giorno: non fatto.
  - **Unico costo reale:** la memoria tenuta dal processo. Svuotare le cache all'apertura renderebbe più cara la prima lettura del blocco dopo la chiusura: non provato né misurato.

## Scoperte sul telefono

- A telefono **aperto** `DisplayManager.getDisplays()` restituisce solo il display 0. Il display 1 ricompare quando si chiude, e spesso arriva solo `onDisplayChanged(1)`, non `onDisplayAdded`: il servizio cerca lo schermo esterno a ogni evento finché non lo trova.
- Il blocco della FlexWindow è la finestra `SubScreenLockWindow` di System UI. Un overlay di accessibilità ci starebbe sopra (provato e scartato: l'utente non lo vuole).
- Screenshot dello schermo esterno: `adb shell screencap -d <id-fisico> -p /sdcard/Download/x.png` (`<id-fisico>` da `dumpsys SurfaceFlinger --display-id`; quello del telefono di sviluppo è in `sfw_telefono.local.md`).
- Comandi di debug (solo build debug): `adb shell am broadcast -a com.homefilp.debug.DUMP|SHOW|SHOT -p com.homefilp` (`SHOT` rilegge subito i colori del blocco, se è visibile), log con tag `HomeFilp/Cover` e `HomeFilp/Media`.
- Attivare l'accessibilità da adb: `adb shell "settings put secure enabled_accessibility_services <elenco>:com.homefilp/com.homefilp.cover.CoverWatcherService"`, conservando i servizi già presenti (c'è "Collegamento a Windows"). Anche `am force-stop com.homefilp` lo toglie dall'elenco: dopo va rimesso. Se si rinomina il servizio, subito dopo `adb install` il sistema riscrive l'impostazione e cancella l'inserimento: va ripetuto qualche secondo dopo.
- Dopo `adb install` il servizio a volte resta in `Binding services` (`dumpsys accessibility`) e non parte: rimettere l'impostazione senza il nostro servizio e poi con, a 2 s di distanza.
- Il cavo USB si stacca spesso: si lavora con il **debug wireless** (già associato, si ricollega da solo via mDNS). Non usare `adb connect` a mano: il telefono compare due volte e `adb` rifiuta i comandi ("more than one device").

## Toolchain sul PC

- Android Studio in `C:\Program Files\Android\Android Studio`; SDK in `%LOCALAPPDATA%\Android\Sdk` con platform 34, 35, 36 e build-tools fino a 36.1.0 (la platform 37 non è installata).
- Java di sistema: Oracle JDK 25. Per Gradle conviene il JBR incluso in Android Studio.
- Da Git Bash con `MSYS_NO_PATHCONV=1`, `JAVA_HOME` va scritto `C:/Program Files/Android/Android Studio/jbr`: con `/c/...` Gradle fallisce e con `-q` l'errore non si vede. Controllare sempre l'ora dell'APK prima di installarlo.
- `ANDROID_HOME` non è impostata.
- **Stack:** Kotlin con Jetpack Compose, compileSdk/targetSdk/minSdk 36, AGP 8.13.0, Kotlin 2.2.10, Gradle 8.14.3.

## Repository e commit (dal 10/12/2026)

- **Repository pubblico:** https://github.com/DagoExe/HomeFlip, ramo `main`. La cartella locale si chiama ancora `HomeFilp`, il pacchetto resta `com.homefilp`.
- **Commit solo su richiesta** dell'utente; il push su `main` pubblica subito, perché il repository è pubblico.
- **Messaggi in italiano:** prima riga breve all'imperativo o descrittiva (sotto ~70 caratteri, senza punto finale), riga vuota, poi il perché e cosa è stato verificato sul telefono. Un commit per modifica logica, non per sessione.
- **Autore:** nel repository `user.email` è `86688635+DagoExe@users.noreply.github.com` (configurazione locale). Non usare l'email personale della configurazione globale: finirebbe nella cronologia pubblica.
- **Prima di ogni commit**, controllare `git status` e che nessun file aggiunto contenga dati privati: seriale ADB, nome del telefono, id fisico del display, percorsi `C:\Users\...`, email. Questi dati stanno in `sfw_telefono.local.md`, escluso da `.gitignore` come `keystore.properties`, `*.jks`, `*.apk`, `local.properties`, tracce (`*.trace`, `*.pftrace`, `*.hprof`) e `.claude/settings.local.json`. Gli scatti di debug del blocco restano sul telefono: non copiarli nel progetto.
- **Licenza:** Apache 2.0 (`LICENSE`, testo ufficiale non modificato), scelta dall'utente il 10/12/2026. Copyright "DagoExe" ed esclusione di responsabilità (l'autore non si assume responsabilità di alcun genere) in `NOTICE`, riassunta nel README. Il file NOTICE va incluso in ogni ridistribuzione.
- **Documentazione:** `README.md` e `docs/` vanno aggiornati quando cambiano funzioni, permessi o comandi. Questo file resta il diario tecnico.

## Versioni e release

- **Regola di versionamento** (11/12/2026, richiesta dell'utente). Il numero sta in `app/build.gradle.kts`: `versionName` `MAJOR.MINOR.PATCH`, senza suffissi.
  - **Quale numero sale:** si guarda cosa cambia per chi usa l'app dall'ultimo tag (`git log vX.Y.Z..HEAD`) e vale il cambiamento più grande.
    - **MAJOR:** l'aggiornamento obbliga l'utente a rifare qualcosa: reinstallare (chiave o pacchetto cambiati), concedere di nuovo permessi o ripetere i comandi adb, perdere impostazioni o letture salvate, oppure un telefono o una versione di One UI non è più supportata. Finché si è a 0.x questi cambiamenti alzano MINOR e vanno in cima alle note.
    - **MINOR** (PATCH torna a 0): una funzione nuova o cambiata che si vede (schermata, gesto, card della Now Bar, impostazione, pagina dell'app), uno stile del blocco riconosciuto in più, un permesso o un comando adb nuovo ma facoltativo.
    - **PATCH:** correzioni di difetti, misure, colori o posizioni più vicini al blocco vero, prestazioni e memoria, ritocchi grafici senza funzioni nuove.
    - **Nessuna release:** commit che toccano solo documentazione, CLAUDE.md, workflow, comandi di debug o la build debug.
  - **1.0.0:** solo quando l'utente dichiara l'app completa; da lì MAJOR segue la regola sopra.
  - **`versionCode`:** +1 a ogni release pubblicata, mai riusato né abbassato (Android non installa un `versionCode` più basso sopra uno più alto).
  - **Tag:** `vX.Y.Z`, uguale a `versionName` (il workflow ne ricava i nomi degli APK), sul commit "Versione X.Y.Z", che cambia solo il numero. Un tag pubblicato non si sposta né si cancella: se una release è sbagliata se ne pubblica una nuova, di solito PATCH.
  - **Niente pre-release con tag** (`-beta` ecc.): ogni tag `v*` crea una release pubblica. Per far provare una build prima si usa l'avvio manuale del workflow (vedi sotto) o l'APK locale.
  - **Quando:** solo su richiesta dell'utente. Claude propone il numero elencando i commit dall'ultimo tag e dicendo quale regola si applica; tag e push dopo il sì dell'utente.
- **Rilasciare una versione:**
  1. `git status` pulito, `main` allineato con `origin/main`;
  2. aggiornare `versionName` e `versionCode`, commit "Versione X.Y.Z", push di `main`;
  3. tag `vX.Y.Z` sul commit e push del tag (`git tag vX.Y.Z`, `git push origin vX.Y.Z`);
  4. GitHub Actions (`.github/workflows/build.yml`) compila debug, benchmark e release firmata e crea la release `HomeFlip X.Y.Z` con le note generate. Se la release esiste già (creata a mano con `gh release create`), il workflow non la tocca;
  5. **note in italiano**: le note generate da GitHub, con i commit diretti su `main`, hanno solo il link al confronto. Sezioni, solo quelle che servono: "Da fare dopo l'aggiornamento" (permessi, comandi adb, reinstallazione), "Novità", "Correzioni", "Prestazioni". Si scrivono in un file nello scratchpad (non nel repository) e si applicano con `gh release edit vX.Y.Z --repo DagoExe/HomeFlip --notes-file <file>`.
- **APK nella release:** `HomeFlip-X.Y.Z-benchmark.apk` (uso quotidiano), `-debug.apk`, `-release.apk`.
- **Firme:**
  - release: chiave `..\chiavi\homefilp-release.jks` (cartella `chiavi` accanto a quella del progetto) (alias `homefilp`, certificato `CN=HomeFlip, O=DagoExe`, SHA-256 `2f391878…fcfe21`), fuori dal repository. La password la conosce solo l'utente: sta in `keystore.properties` (locale) e nei secrets `HOMEFILP_*` di GitHub. Non leggerla né stamparla;
  - debug e benchmark: chiave di debug del PC; quelle compilate da GitHub Actions hanno un'altra chiave di debug e non si installano sopra le build locali.
- **Provare la firma senza pubblicare:** `gh workflow run build.yml --repo DagoExe/HomeFlip --ref main` compila anche la release firmata e allega gli APK all'esecuzione (`gh run download <id> --name apk`); verificare con `apksigner verify --print-certs`. Verificato il 10/12: firma uguale a quella locale.
- **Il `gh` del pannello Terminale non è autenticato** (quello del Bash di Claude sì): le operazioni che chiedono una password all'utente, come i secrets, si fanno dal browser in Settings → Secrets and variables → Actions.
- **Prima versione:** v0.1.0 (10/12/2026), pubblicata a mano con gli APK compilati sul PC.

## Convenzioni

- Rispondi in italiano.
