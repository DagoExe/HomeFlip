# Architettura

Kotlin + Jetpack Compose, un solo modulo `:app`, pacchetto `com.homefilp`.

```
app/src/main/java/com/homefilp/
├── MainActivity.kt          configurazione: interruttore generale, stato dei permessi, prova della schermata
├── AppSettings.kt           interruttore generale (SharedPreferences `settings`)
├── cover/                   ciclo di vita sulla FlexWindow
├── media/                   notifiche, sessioni multimediali, Now Bar
├── ui/                      replica del blocco, Now Bar, colori, caratteri
└── debug/                   sonde usate solo per le prove
```

## Flusso

```mermaid
sequenceDiagram
    participant D as FlexWindow (display 1)
    participant S as CoverWatcherService
    participant L as LockScreenSampler
    participant A as CoverActivity
    D->>S: si blocca o si accende bloccata, telefono chiuso
    S->>A: avvio su display 1, o di nuovo davanti se coperta (nascosta dietro il blocco)
    S->>L: screenshot del blocco
    L->>L: impaginazione, colori, meteo
    L-->>A: LockColorStore aggiornato
    D->>S: sblocco (keyguard controllato ogni 250 ms)
    S->>A: notifyUnlocked → animazione del lucchetto
```

## `cover/`

| File | Ruolo |
|---|---|
| `CoverWatcherService` | servizio di accessibilità che non disegna nulla: osserva il display 1, apre `CoverActivity` con `ActivityOptions.setLaunchDisplayId`, rileva lo sblocco, la home di sistema e il gesto Home; apre elenco app (`ALL_APPS`) e recenti |
| `CoverActivity` | la schermata, tema trasparente con lo sfondo di sistema |
| `LockScreenSampler` | screenshot del blocco con l'API del servizio di accessibilità; salva una lettura quando due scatti coincidono |
| `WallpaperWatcher` | segnali di cambio sfondo (impostazioni, broadcast) → rilettura |
| `HomeGestureStrip` | striscia invisibile in basso per riconoscere il gesto Home sui widget di sistema |

## `ui/`

| File | Ruolo |
|---|---|
| `LockReplica` | disegno della schermata: orologio, data, meteo, widget, fotocamera, barra di stato, lucchetto |
| `LockLayoutSampler` | dallo scatto: carattere, dimensione, peso, `HEGT`, fasce, posizione dei widget, icona del meteo |
| `LockColorSampler` | dallo scatto: colori, sfumature, matrici del testo "a vetro" |
| `LockColorStore` | letture per sfondo (SharedPreferences), riconoscimento dello sfondo con un'impronta 8×8 |
| `LockLayout`, `LockColors` | modelli e valori predefiniti |
| `AdaptiveColor` | ricalcolo del colore adattivo di One UI (algoritmo letto nell'APK dell'AOD) |
| `ClockFonts` | copia e lettura dei caratteri dell'Always On Display (`createPackageContext`) |
| `CoverWallpaper` | sfondo della FlexWindow e sfocature |
| `WeatherIcons`, `DayNight` | icone di Samsung Meteo, alba e tramonto |
| `NowBar`, `NowBarExpanded` | card, pila e versioni espanse |
| `LockEffects`, `CoverScreen` | gesti e animazioni |
| `SystemRes` | misure lette dalle risorse dell'AOD |

## `media/`

| File | Ruolo |
|---|---|
| `MediaListenerService` | ascoltatore di notifiche |
| `MediaRepository` | sessioni multimediali, scelta di quella da mostrare |
| `NowBarRepository` | attività in corso (extra `android.ongoingActivityNoti.*`, notifiche in evidenza) |
| `StatusIconRepository` | icone della barra di stato |
| `GrayscaleIcon` | regola di System UI per tingere o no un'icona |

## Scelte principali

- **Niente overlay sopra il blocco:** HomeFlip compare dopo lo sblocco; il blocco resta quello di sistema.
- **Lettura invece di copia:** caratteri, icone e misure vengono letti a runtime dalle app di Samsung presenti sul telefono, non inclusi nell'APK.
- **Costo basso a schermo spento:** l'orologio si aggiorna solo con la schermata visibile, le letture usano cache di `Typeface` e sfondi (vedi "Prestazioni" in [CLAUDE.md](../CLAUDE.md)).

Il diario completo, con misure e motivazioni di ogni scelta, è in [CLAUDE.md](../CLAUDE.md).
