# Telefono di sviluppo: Samsung Galaxy Z Flip7

Dati letti dal telefono via MTP e ADB il **7 dicembre 2026**. Se il firmware si aggiorna, rileggili con i comandi in fondo.

## Identità

| Voce | Valore |
|---|---|
| Modello | SM-F766B (Galaxy Z Flip7, versione internazionale) |
| Nome in codice (device) | `b7s` |
| Nome prodotto | `b7sxeea` |
| Nome dispositivo | *(privato, in `sfw_telefono.local.md`)* |
| Seriale ADB / USB | *(privato, in `sfw_telefono.local.md`)* |
| USB VID / PID | `04E8` / `6860` |

## Software

| Voce | Valore |
|---|---|
| Android | **17** (API / SDK **37**) |
| One UI | **9.0** (`ro.build.version.oneui` = 90000) |
| Android di lancio | 16 (API 36, `ro.product.first_api_level`) |
| Patch di sicurezza | **2026-11-05** |
| Aggiornamento di sistema Google Play | 2026-09-01 |
| Build ID | `CP2A.260605.016.F766BXXSECZK1` |
| PDA / bootloader / modem | `F766BXXSECZK1` |
| CSC | `F766BOXMECZK1`, sales code **EUX** (Europa, senza operatore) |
| Data build | 3 novembre 2026 |
| Fingerprint | `samsung/b7sxeea/b7s:17/CP2A.260605.016/F766BXXSECZK1_OXMECZK1:user/release-keys` |
| Kernel | Linux 6.6.127 (android15-8 GKI), aarch64 |
| Tipo build | `user`, `release-keys` |
| GMS | `17_202606`; Google Play Services 26.46.33; Play Store 54.7.11 |
| Lingua / fuso | `it-IT` / `Europe/Rome` |

### Come leggere il codice firmware `F766BXXSECZK1`

`F766B` modello · `XX` Europa open · `S` aggiornamento di sicurezza · `E` revisione bootloader · `C` numero di aggiornamenti importanti di Android · `Z` anno 2026 · `K` novembre · `1` prima build del mese.

## Sicurezza e integrità

- Bootloader **bloccato** (`ro.boot.flash.locked=1`)
- Verified boot **green**
- Knox intatto (`ro.boot.warranty_bit=0`): niente root, niente sblocco
- Cifratura per file (FBE)
- Esiste un profilo utente 150, quasi certamente la Cartella sicura: la shell ADB non vi ha accesso

> Per il progetto: **niente root**. L'app deve funzionare con le API pubbliche e i permessi concessi dall'utente o via ADB.

## Hardware

| Voce | Valore |
|---|---|
| SoC | Samsung Exynos 2500 (`s5e9955`, piattaforma `erd9955`) |
| ABI | `arm64-v8a` |
| RAM | ~11 GB (MemTotal 11 478 852 kB) |
| Memoria interna | 222 GB, **92% occupata** (circa 19 GB liberi al 7/12/2026) |
| Batteria | Li-ion, capacità residua (ASOC) 97%, BSOH 93 |

## Schermi

### Display 0: schermo interno (pieghevole)

| Voce | Valore |
|---|---|
| Risoluzione | **1080 × 2520** |
| Densità | **480 dpi** (density 3.0) |
| Refresh | fino a 120 Hz (120/80/60/48/30/24/10) |
| Foro della fotocamera | in alto al centro, rect (504,0)-(576,109), inset in alto 109 px |
| Angoli arrotondati | raggio 66 px |
| HDR | sì (tipi 2, 3, 4), luminanza max 450 nit (valore riportato) |

### Display 1: schermo esterno (Cover / FlexWindow)

| Voce | Valore |
|---|---|
| Risoluzione | **948 × 1048** |
| Densità | **380 dpi** (density 2.375) |
| Refresh | 60 / 120 Hz |
| Area delle fotocamere | **in basso a destra**, rect (428,839)-(948,1048), inset in basso 209 px |
| Angoli arrotondati | in alto 14 px, in basso 97 px |
| Flag | `FLAG_PRESENTATION`, `FLAG_EXTRA_BUILT_IN_DISPLAY`, `FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS` |
| Orientamento di installazione | ROTATION_90 (`installOrientation 1`) |

## App di sistema legate a lockscreen e UI

| Pacchetto | Versione |
|---|---|
| `com.android.systemui` | 17 |
| `com.samsung.android.app.aodservice` (Always On Display) | 8.9.67.3 |
| `com.sec.android.app.launcher` (One UI Home) | 18.0.07.59 |
| `com.samsung.android.dynamiclock` | 3.8.00.49 |
| `com.samsung.android.app.dressroom` (sfondi) | 3.0.10.38 |
| `com.samsung.android.goodlock` (Good Lock) | 3.0.16.6 |
| `com.samsung.android.lool` (Device care) | 13.8.95.3 |
| `com.sec.android.app.clockpackage` | presente |

Pacchetti totali: 665, di cui 164 installati dall'utente (Cartella sicura esclusa).

## ADB su questo PC

- Installato con winget: `Google.PlatformTools` 37.0.3 (adb 1.0.41)
- Percorso: `%LOCALAPPDATA%\Microsoft\WinGet\Packages\Google.PlatformTools_Microsoft.Winget.Source_8wekyb3d8bbwe\platform-tools\adb.exe`
- L'alias `adb` funziona nei terminali aperti dopo l'installazione
- Debug USB attivo, PC autorizzato

### Comandi per rileggere i dati

```powershell
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.oneui
adb shell getprop ro.build.version.security_patch
adb shell getprop ro.build.PDA
adb shell "dumpsys display | grep DisplayDeviceInfo"
adb shell df -h /data
```
