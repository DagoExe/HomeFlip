# Installazione e permessi

HomeFlip non usa root: tutto passa da permessi che concedi tu, dal telefono o via ADB.

## 1. Installare l'APK

Dalla pagina [Releases](https://github.com/DagoExe/HomeFlip/releases) scarica una delle varianti (vedi [build-e-release.md](build-e-release.md)):

- `HomeFlip-<versione>-benchmark.apk`: consigliata per l'uso quotidiano;
- `HomeFlip-<versione>-debug.apk`: per sviluppare e provare i comandi di debug.

Le due si installano una sopra l'altra senza perdere permessi e impostazioni, perché sono firmate con la stessa chiave. Una build compilata su un altro PC (o da GitHub Actions) ha una chiave di debug diversa: prima di passare dall'una all'altra va disinstallata.

```powershell
adb install -r HomeFlip-0.1.0-benchmark.apk
```

## 2. Servizio di accessibilità

Serve ad aprire la schermata sulla FlexWindow subito dopo lo sblocco (Android permette l'avvio dal background solo a un servizio di accessibilità) e a fotografare la schermata di blocco per copiarne carattere, colori e impaginazione.

Impostazioni → Accessibilità → App installate → **HomeFilp – schermata esterna** → attiva.

Se l'interruttore è grigio ("Impostazione con restrizioni"): Impostazioni → App → HomeFilp → menu ⋮ → **Consenti impostazioni con restrizioni**, poi riprova.

Da ADB, conservando i servizi già attivi:

```powershell
adb shell settings get secure enabled_accessibility_services
adb shell "settings put secure enabled_accessibility_services <elenco attuale>:com.homefilp/com.homefilp.cover.CoverWatcherService"
```

`am force-stop com.homefilp` toglie il servizio dall'elenco: va rimesso. Se dopo un `adb install` il servizio resta in `Binding services` (`dumpsys accessibility`), toglilo e rimettilo a 2 secondi di distanza.

## 3. Accesso alle notifiche

Serve per la Now Bar (musica, timer, Maps, attività in corso) e per le icone della barra di stato.

Impostazioni → Notifiche → Accesso alle notifiche → **HomeFilp – musica e attività**.

## 4. Permessi via ADB

| Permesso | Comando | Senza |
|---|---|---|
| Leggere lo sfondo (sfocatura di widget e fotocamera) | `adb shell appops set --uid com.homefilp MANAGE_EXTERNAL_STORAGE allow` | widget su fondo scuro pieno |
| Posizione approssimativa (alba e tramonto per l'icona del meteo) | `adb shell pm grant com.homefilp android.permission.ACCESS_COARSE_LOCATION` | alba e tramonto stimati dal fuso orario |

## 5. API nascoste (facoltativo)

Due funzioni usano API di sistema nascoste, che Android blocca. Si sbloccano con un'eccezione globale, limitata a quei metodi (comando da Git Bash, per gli apici):

```bash
adb shell "settings put global hidden_api_blacklist_exemptions 'Landroid/app/WallpaperManager;->semGetWallpaperColors,Landroid/app/SemWallpaperColors,Landroid/service/notification/NotificationListenerService\$Ranking;->isOngoingActivityTurnedOn'"
```

| API | Per cosa | Senza |
|---|---|---|
| `WallpaperManager.semGetWallpaperColors` | colore adattivo dell'orologio con uno sfondo mai visto | colori misurati fissi finché il blocco non viene letto una volta |
| `Ranking.isOngoingActivityTurnedOn` | mostrare nella Now Bar solo le app con "Notifiche live" attive, come One UI | nessun filtro |

L'eccezione vale per i processi avviati dopo. Per toglierla: `adb shell settings delete global hidden_api_blacklist_exemptions`.

## 6. Impostazioni consigliate su One UI

- **Now Brief spento** sulla FlexWindow: la home della FlexWindow mostra i widget e il gesto Home riporta a HomeFlip.
- **Accesso rapido di Samsung Wallet spento** sulla FlexWindow: altrimenti lo scorrimento in su dalla home apre Wallet invece di tornare a HomeFlip.

## Verifica

Chiudi il telefono, accendi la FlexWindow e sblocca: deve comparire HomeFlip al posto del Now Brief, con l'animazione del lucchetto. La prima volta con uno sfondo nuovo lascia il blocco visibile 2–4 secondi, così l'app lo legge.

Per tornare temporaneamente alla FlexWindow di One UI non serve togliere i permessi: apri HomeFlip a telefono aperto e spegni l'interruttore "HomeFlip attivo".
