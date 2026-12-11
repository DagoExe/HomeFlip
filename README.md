# HomeFlip

App Android che riporta sullo **schermo esterno (FlexWindow) del Galaxy Z Flip7** lo stile di **One UI 8**, su un telefono che oggi ha One UI 9.

Quando sblocchi il telefono chiuso, al posto del Now Brief compare la schermata di HomeFlip: una **copia fedele della schermata di blocco** della FlexWindow (orologio, data, meteo, barra di stato, widget, scorciatoia della fotocamera) con la **Now Bar** di One UI 8 per musica, timer, navigazione di Google Maps, chiamate e attività in corso.

> Il nome del pacchetto e della cartella del progetto è `com.homefilp` / `HomeFilp`.

## Cosa fa

- **Replica del blocco vero.** Carattere, dimensione, peso, colori e impaginazione dell'orologio vengono **letti dalla schermata di blocco** a ogni accensione (screenshot del servizio di accessibilità) e ridisegnati uguali: qualsiasi carattere dell'orologio, colori adattivi o fissi, testo "a vetro" di One UI 9, orologio su due righe, data breve con meteo.
- **Now Bar.** Card della musica (copertina, colori, onda, tasti), timer e cronometro dell'Orologio, navigazione di Maps, chiamate in corso e "notifiche live" di Samsung; pila di card scambiabili con lo swipe e versioni espanse.
- **Barra di stato** ridisegnata: icone delle notifiche con le regole di System UI (massimo 3, icone a colori), batteria, risparmio energetico.
- **Gesti** come sul blocco vero: scorrimento per chiudere, doppio tocco per spegnere, pannello rapido dal bordo alto, fotocamera trascinando, elenco app e app recenti scorrendo in su.
- **Sblocco senza lampi**: la schermata è già pronta dietro il blocco e compare con un'animazione del lucchetto.
- **Interruttore generale**: aprendo l'app a telefono aperto si può disattivare HomeFlip (la FlexWindow torna quella di One UI) e riattivarlo, senza togliere i permessi.

Tutto senza root, solo con API pubbliche e permessi concessi dall'utente o via ADB.

## Requisiti

| | |
|---|---|
| Telefono | Samsung Galaxy Z Flip7 (provato su SM-F766B) |
| Sistema | Android 16+ (minSdk 36); sviluppata su Android 17 / One UI 9.0 |
| Per compilare | Android Studio (JBR 17+), Android SDK 36 |

Su altri modelli le misure (in pixel della FlexWindow 948×1048) e le risorse di Samsung lette a runtime potrebbero non coincidere.

## Installazione rapida

1. Scarica l'APK dalla pagina [Releases](https://github.com/DagoExe/HomeFlip/releases) (di solito `HomeFlip-<versione>-benchmark.apk`, ottimizzato e firmato con la chiave di debug).
2. Installa: `adb install -r HomeFlip-<versione>-benchmark.apk`
3. Apri **HomeFilp** sul telefono e concedi i permessi indicati, oppure da PC:

```powershell
adb shell appops set --uid com.homefilp MANAGE_EXTERNAL_STORAGE allow
adb shell pm grant com.homefilp android.permission.ACCESS_COARSE_LOCATION
```

Poi attiva il servizio di accessibilità *HomeFilp – schermata esterna* e l'accesso alle notifiche *HomeFilp – musica e attività*. Tutti i passaggi, compresa l'eccezione per le API nascoste, sono in [docs/installazione.md](docs/installazione.md).

## Compilare

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

| Variante | Comando | Per cosa |
|---|---|---|
| `debug` | `assembleDebug` | sviluppo: comandi di debug via broadcast, notifiche di prova |
| `benchmark` | `assembleBenchmark` | uso quotidiano e misure: R8, non debuggable, firmata con la chiave di debug (si installa sopra la debug) |
| `release` | `assembleRelease` | distribuzione: R8, firmata con la tua chiave (`keystore.properties`), altrimenti non firmata |

Dettagli in [docs/build-e-release.md](docs/build-e-release.md).

## Documentazione

- [Installazione e permessi](docs/installazione.md)
- [Funzionalità](docs/funzionalita.md)
- [Architettura](docs/architettura.md)
- [Build e release](docs/build-e-release.md)
- [Debug e misure](docs/debug.md)
- [Limiti noti](docs/limiti.md)

Il diario tecnico completo del progetto (misure, scoperte sul telefono, decisioni) è in [CLAUDE.md](CLAUDE.md), il file di contesto usato con Claude Code; [sfw_telefono.md](sfw_telefono.md) descrive il telefono di sviluppo.

## Licenza

Distribuito con la licenza [Apache 2.0](LICENSE). Copyright e avvertenze nel file [NOTICE](NOTICE).

## Esclusione di responsabilità

HomeFlip è un progetto personale e sperimentale, fornito **"così com'è", senza garanzie di alcun tipo**. Nella misura massima consentita dalla legge, **l'autore non si assume alcuna responsabilità, di alcun genere**, per danni diretti o indiretti derivanti dal suo uso: malfunzionamenti o danni al telefono, perdita di dati, problemi di sicurezza o privacy, perdita della garanzia, conseguenze dei comandi ADB e delle modifiche alle impostazioni descritti nella documentazione. Chi installa o modifica HomeFlip lo fa a proprio rischio. Testo completo in [NOTICE](NOTICE).

- Non affiliato a Samsung o Google. "Galaxy", "One UI", "FlexWindow" e "Now Bar" sono marchi dei rispettivi proprietari.
- Il repository non contiene risorse di Samsung: caratteri e icone vengono caricati a runtime dalle app di sistema già presenti sul telefono.
- L'app usa un servizio di accessibilità per aprire la propria schermata e fotografare la schermata di blocco (solo a telefono chiuso e bloccato); le immagini restano sul telefono.
