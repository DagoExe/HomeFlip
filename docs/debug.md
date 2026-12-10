# Debug e misure

## Comandi di debug (solo build `debug`)

| Comando | Effetto |
|---|---|
| `adb shell am broadcast -a com.homefilp.debug.DUMP -p com.homefilp` | stato del servizio e dei display nel log |
| `adb shell am broadcast -a com.homefilp.debug.SHOW -p com.homefilp --ez locked true` | mostra la schermata sopra il blocco, per confrontarla senza sbloccare (`SHOW` senza `locked` la toglie) |
| `adb shell am broadcast -a com.homefilp.debug.SHOT -p com.homefilp` | rilegge subito il blocco, se è visibile |
| `adb shell am broadcast -a com.homefilp.debug.ENABLED -p com.homefilp --ez on false\|true` | come l'interruttore dell'app: spegne o riaccende HomeFlip |
| `adb shell am broadcast -a com.homefilp.debug.WEATHER -p com.homefilp` | salva in `files/` le tabelle e le 30 icone del meteo |
| `adb shell am broadcast -a com.homefilp.debug.ONGOING -p com.homefilp --es kind samsung\|samsung-small\|promoted\|clear` | pubblica o toglie una notifica di prova (serve `pm grant com.homefilp android.permission.POST_NOTIFICATIONS`) |

Log: tag `HomeFilp/Cover`, `HomeFilp/Lock`, `HomeFilp/Media`, `HomeFilp/NowBar`.

Gli scatti del blocco (`lock_ok.png`, `lock_rejected.png`, `lock_wallpaper.png`) stanno in `/sdcard/Android/data/com.homefilp/files/`.

## Screenshot e tocchi sulla FlexWindow

```powershell
adb shell dumpsys SurfaceFlinger --display-id
adb shell screencap -d <id-fisico> -p /sdcard/Download/x.png
adb shell input -d 1 swipe 474 600 474 200 250
```

Prima di simulare tocchi controlla che il telefono sia chiuso (`dumpsys device_state`, `mCommittedState` = `CLOSED`): da aperto `input -d 1` finisce sullo schermo interno.

Per confrontare con il blocco vero, verifica che `mCurrentFocus` sul display 1 sia `CoverActivity` prima e dopo lo scatto.

## Misure di prestazioni (build `benchmark`)

- Lettura del blocco: log `HomeFilp/Lock` "Misura: tentativo N, … ms (CPU …)".
- CPU a schermo spento: `/proc/<pid>/stat` prima e dopo 120 s.
- CPU al minuto: `adb logcat -b events | grep am_cpu`.
- Heap nativo: heapprofd con Perfetto (la build è `profileable`).

I risultati e le modifiche fatte sono nella sezione "Prestazioni" di [CLAUDE.md](../CLAUDE.md).
