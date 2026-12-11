# Build e release

## Varianti

| Variante | Ottimizzata (R8) | Debuggable | Firma | Uso |
|---|---|---|---|---|
| `debug` | no | sì | chiave di debug | sviluppo, comandi `com.homefilp.debug.*`, notifiche di prova |
| `benchmark` | sì | no (`profileable`) | chiave di debug | uso quotidiano e misure di prestazioni; si installa sopra la debug |
| `release` | sì | no | chiave di release (`keystore.properties`) | distribuzione; senza chiave l'APK è **non firmato** e non si installa |

## Compilare in locale

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug assembleBenchmark assembleRelease
```

APK prodotti:

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/benchmark/app-benchmark.apk`
- `app/build/outputs/apk/release/app-release.apk` (o `app-release-unsigned.apk`)

Da Git Bash: `JAVA_HOME` va scritto `C:/Program Files/Android/Android Studio/jbr`.

## Firmare la release

1. Crea una chiave, **fuori** dal repository:

   ```powershell
   & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore ..\chiavi\homefilp-release.jks -alias homefilp -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Copia `keystore.properties.example` in `keystore.properties` e compila i campi. Il file è in `.gitignore`.
3. `.\gradlew.bat assembleRelease`

In alternativa la build legge le variabili d'ambiente `HOMEFILP_STORE_FILE`, `HOMEFILP_STORE_PASSWORD`, `HOMEFILP_KEY_ALIAS`, `HOMEFILP_KEY_PASSWORD`.

Conserva chiave e password: gli aggiornamenti di un'app firmata si installano solo con la stessa chiave.

## Numeri di versione

`versionName` è `MAJOR.MINOR.PATCH`, il tag è `vMAJOR.MINOR.PATCH`:

- **MAJOR**: l'aggiornamento chiede di rifare qualcosa (reinstallare, concedere di nuovo i permessi o ripetere i comandi adb) o toglie il supporto a un telefono o a una versione di One UI. Finché la versione è 0.x, questi cambiamenti alzano MINOR e sono segnalati in cima alle note;
- **MINOR**: funzioni nuove o cambiate;
- **PATCH**: correzioni, prestazioni, ritocchi grafici.

`versionCode` sale di 1 a ogni release. Un tag pubblicato non viene mai spostato: una release sbagliata si corregge con una nuova.

## Pubblicare una release su GitHub

### A mano

1. Aumenta `versionCode` e `versionName` in `app/build.gradle.kts`.
2. Compila le varianti e rinomina gli APK in `HomeFlip-<versione>-<variante>.apk`.
3. Crea tag e release:

   ```powershell
   git tag v0.1.0
   git push origin v0.1.0
   gh release create v0.1.0 dist\*.apk --title "HomeFlip 0.1.0" --notes-file NOTE.md
   ```

### Con GitHub Actions

Il workflow [`.github/workflows/build.yml`](../.github/workflows/build.yml):

- a ogni push e pull request compila `debug` e `benchmark` e li allega all'esecuzione come artefatti;
- a ogni tag `v*` compila tutte e tre le varianti e crea la release con gli APK.
- con l'avvio manuale (Actions → Build → *Run workflow*) compila tutte e tre le varianti, compresa la release firmata, e le allega all'esecuzione senza pubblicare niente: serve a provare la firma.

Per firmare la release anche lì, aggiungi questi *secrets* al repository (Settings → Secrets and variables → Actions):

| Secret | Valore |
|---|---|
| `HOMEFILP_KEYSTORE_BASE64` | la chiave `.jks` in base64 (`[Convert]::ToBase64String([IO.File]::ReadAllBytes("homefilp-release.jks"))`) |
| `HOMEFILP_STORE_PASSWORD` | password della chiave |
| `HOMEFILP_KEY_ALIAS` | alias (`homefilp`) |
| `HOMEFILP_KEY_PASSWORD` | password dell'alias |

Senza secrets la release di Actions contiene l'APK di release non firmato.

Attenzione: le build di Actions sono firmate con una chiave di debug diversa da quella del tuo PC, quindi non si installano sopra le tue build locali.
