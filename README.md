# ATAC merda

App Android **non ufficiale** per muoversi a Roma con bus, tram e metro. Fermate vicine con arrivi
in tempo reale, linee con percorso evidenziato e veicoli sulla mappa, pianificatore di viaggio
calcolato sul telefono e navigazione passo-passo. Codice aperto, senza server da mantenere e senza
servizi a pagamento.

> **Disclaimer.** App non ufficiale, senza alcun legame con ATAC, Roma Servizi per la Mobilità o
> Roma Mobilità. Nessun logo ATAC viene usato. I dati arrivano dai feed aperti pubblicati da
> Roma Mobilità ([romamobilita.it/open-data](https://romamobilita.it/it/open-data)); possono essere
> incompleti o in ritardo: verifica sempre il servizio reale. Il nome è ironico.

## Funzionalità

- **Vicino** — mappa MapLibre (stile chiaro/scuro locale, tile OpenFreeMap) con le fermate reali
  più vicine alla posizione del telefono (pulsante "Usa la mia posizione"; senza permesso usa
  Piazza Venezia come riferimento), ordinate per distanza, e i prossimi passaggi con badge
  `GPS` / `Stimato` / `Programmato` ed ETA aggiornata ogni secondo.
- **Linee** — elenco filtrabile per Metro / Bus / Tram, con numero di veicoli tracciati in tempo reale.
- **Dettaglio linea** — percorso reale (shape GTFS semplificata), fermate in timeline, direzioni
  invertibili, veicoli live posizionati lungo la traccia (tocca un veicolo per i dettagli).
- **Dettaglio fermata** — mappa centrata sulla fermata, arrivi ordinati per ETA con legenda dei
  badge, accesso alla linea, preferiti.
- **Pianifica** — partenza/destinazione (luoghi, fermate, **ricerca di vie, piazze e indirizzi** su
  OpenStreetMap/Nominatim oppure **posizione corrente** con permesso di localizzazione), partenza
  adesso / +15 / +30 min, percorsi alternativi calcolati **sul dispositivo** con un pianificatore
  time-dependent sulla rete GTFS; scheda dettaglio con timeline a linea continua (grigio a piedi,
  colore della linea in mezzi), salvataggio del percorso e **navigazione passo-passo** con mappa.
- **Percorsi salvati** — i percorsi salvati dai risultati compaiono in cima al pianificatore e in
  Salvati, con anteprima delle linee; un tocco li ricalcola al volo.
- **Salvati** — percorsi, fermate e linee preferite (DataStore) con anteprima dei prossimi arrivi.
- **Ricerca** — fermate, linee (per nome, codice, destinazione) e luoghi di Roma.
- **Impostazioni** (ingranaggio nella home):
  - **Stile** — Sistema / Chiaro / Scuro, applicato sia a Compose sia alla mappa.
  - **Dati di trasporto** — snapshot GTFS incluso nell'APK e aggiornabile da GitHub Pages, stato,
    validità, tempo reale e pulsante "Aggiorna dati".
  - **Aggiornamenti** — controllo automatico settimanale, "Controlla ora", ultimo controllo, esito,
    versione installata, download e installazione dell'APK quando c'è una nuova release.
- **Tema chiaro/scuro** di sistema o forzato, edge-to-edge, animazioni brevi (120–320 ms) che
  rispettano l'impostazione di sistema "Rimuovi animazioni" (durata 0).

## Architettura dei dati (ibrida, zero server)

```
Roma Mobilità Open Data
 ├── GTFS statico (~69 MB zip, ~400 MB decompresso, aggiornato quasi ogni giorno)
 │      └─ GitHub Actions (data-refresh.yml, ogni notte)
 │           scripts/build_snapshot.py → gtfs_snapshot.json.gz (~1,1 MB)
 │           pubblicato su GitHub Pages (branch gh-pages, cartella /data)
 │                └─ app: scarica lo snapshot, lo valida (gzip+JSON+md5) e lo cachea
 │
 └── GTFS-Realtime (vehicle positions + trip updates, aggiornati ~60 s, flotte ATAC e Roma TPL)
        └─ app in foreground: polling ogni 30 s e decodifica protobuf sul dispositivo
```

- **Snapshot compatto** (`scripts/build_snapshot.py`): mantiene 429 linee, 8127 fermate, fino a due
  direzioni canoniche per linea (sequenza fermate, shape semplificata a 25 m, tempi di percorrenza,
  fascia di servizio, frequenza media e prima partenza). I 257 000 trip e i 363 MB di `stop_times`
  non vengono mai scaricati sul telefono.
- **Aggiornamento**: all'avvio l'app usa lo snapshot incluso nell'APK (`assets/`) o quello in cache
  e, se GitHub Pages è configurato, confronta `gtfs_snapshot.meta.json`: se l'md5 è cambiato scarica
  il nuovo snapshot, lo valida e sostituisce la cache. In Impostazioni c'è anche "Aggiorna dati".
- **Tempo reale**: ogni 30 s (solo app in primo piano) l'app scarica i feed `.pb` ufficiali, li
  decodifica con un lettore protobuf minimale (`GtfsRt.kt`) e li applica alla rete locale:
  - `GPS` = fermata con `TripUpdate` e veicolo corrispondente con `VehiclePosition` recente;
  - `Stimato` = `TripUpdate` senza posizione recente;
  - `Programmato` = nessun dato live per quella linea/direzione, si usa l'orario statico.
- **Pianificatore on-device**: `JourneyPlanner` (Dijkstra dipendente dall'orario) lavora sulla rete
  GTFS caricata in memoria, con trasferimenti a piedi tra fermate entro 300 m
  (`Footpaths.kt`, griglia geografica) e percorsi a piedi da/per luogo. Usa gli orari statici
  (frequenza media per direzione); i ritardi live non sono applicati al piano.
- **Solo dati reali**: l'app usa esclusivamente la rete GTFS reale (snapshot incluso nell'APK o
  aggiornato da GitHub Pages) e i feed GTFS-RT; se il tempo reale non risponde ripiega sugli orari
  programmati dello snapshot.
- **Geocodifica e posizione**: la ricerca di vie e piazze usa Nominatim (OpenStreetMap, nessuna
  chiave API, User-Agent identificativo e una richiesta al secondo). La posizione corrente viene
  chiesta solo su azione dell'utente e gestita con `LocationManager` di sistema (nessun Google Play
  Services); se il permesso è negato o il GPS non è disponibile si continua a cercare per nome.

### Limiti noti

- Lo snapshot usa una frequenza media per direzione, non tutti gli orari esatti: gli arrivi
  `Programmato` sono una stima dell'orario e non tengono conto di scioperi, deviazioni o servizi
  straordinari.
- I feed GTFS-RT di Roma Mobilità coprono solo le flotte ATAC e Roma TPL; le altre aziende del
  feed statico compaiono solo con orari programmati. Se il feed live non risponde, l'app torna agli
  orari programmati e lo segnala nelle Impostazioni.
- Il pianificatore non applica i ritardi in tempo reale e non conosce le corse esatte oltre la
  fascia di servizio stimata.
- La home mostra le fermate vicine a Piazza Venezia come riferimento iniziale; nel pianificatore
  "Usa la posizione corrente" legge GPS e rete del telefono su richiesta esplicita (con fallback
  all'ultima posizione nota). Senza connessione la ricerca su strade e piazze non è disponibile,
  ma fermate e luoghi del catalogo restano cercabili.
- La firma degli APK: solo le release firmate con la stessa chiave dell'app installata possono
  aggiornarla (la verifica avviene prima di aprire l'installer).

## Stack

- Kotlin + Jetpack Compose (Material 3), minSdk 26, target/compile SDK 35
- MapLibre Native Android 11.8.0 (nessun Google Play Services)
- Navigation Compose, Lifecycle/ViewModel, Preferences DataStore
- WorkManager (controllo aggiornamenti settimanale), DownloadManager + FileProvider (APK in-app)
- Un solo `TransitViewModel` condiviso; un solo ticker da 1 s attivo solo mentre l'app è in foreground
- Nessuna libreria protobuf: decodifica GTFS-RT implementata in `GtfsRt.kt`
- R8 + shrinkResources per la release

## Struttura

```
app/src/main/java/it/atacmerda/app/
  AtacMerdaApp.kt, MainActivity.kt
  data/
    Models, Geo, Formatters, TransitNetwork, TransitEngine, TransitDataSource
    RomePlaces.kt, SavedRoute.kt              luoghi di riferimento e percorsi salvati
    GtfsSnapshot.kt (RealNetwork)             parser snapshot GTFS compatto
    SnapshotRepository.kt                     asset + cache + refresh da GitHub Pages
    GtfsRt.kt                                 decodifica GTFS-RT + download feed
    RealTransitEngine.kt                      arrivi/veicoli/pianificatore su dati reali
    JourneyPlanner.kt, Footpaths.kt            pianificatore time-dependent e percorsi a piedi
    AppSettings.kt                            DataStore impostazioni
    UpdateRepository.kt, ApkDownloadManager.kt, UpdateNotification.kt   aggiornamenti
    FavoritesRepository.kt                    preferiti e percorsi salvati (DataStore)
    Geocoding.kt, LocationProvider.kt         ricerca Nominatim e posizione di sistema
  ui/        TransitViewModel, AtacMerdaRoot (nav + bottom bar), theme/, components/, map/, screens/
app/src/main/assets/   style_light.json, style_dark.json, gtfs_snapshot.json.gz (baseline)
app/src/test/          7 test JUnit (snapshot reale, motore, planner, GTFS-RT, geocodifica, percorsi salvati, versioni/release)
scripts/build_snapshot.py                  generatore snapshot compatto
.github/workflows/     ci.yml, release.yml, data-refresh.yml
```

## Compilare ed eseguire

Requisiti: JDK 17, Android SDK con platform 35 e build-tools 35.0.0. Puntare `sdk.dir` in
`local.properties` (oppure `ANDROID_HOME`) all'SDK.

```bash
./gradlew :app:testDebugUnitTest    # 7 test unitari
./gradlew :app:assembleDebug        # APK debug: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # APK release (minificato; firmato solo se configuri la chiave)
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n it.atacmerda.app.debug/it.atacmerda.app.MainActivity
```

I test usano fixture in `app/src/test/resources/`: snapshot compatto e feed GTFS-RT reali scaricati
da Roma Mobilità.

### Rigenerare lo snapshot in locale

```bash
python3 scripts/build_snapshot.py --download --out dist/data/gtfs_snapshot.json.gz
# oppure con uno zip già scaricato:
python3 scripts/build_snapshot.py --zip /percorso/rome_static_gtfs.zip --out dist/data/gtfs_snapshot.json.gz
```

Lo script richiede solo Python 3 (nessuna dipendenza esterna), impiega ~20 s e produce
`gtfs_snapshot.json.gz` (~1,1 MB) + `gtfs_snapshot.meta.json`. Per aggiornare la baseline inclusa
nell'APK, copia il nuovo `.gz` in `app/src/main/assets/gtfs_snapshot.json.gz`.

## Configurazione GitHub (una tantum)

1. Crea un repository **pubblico** su GitHub, ad esempio `TUO-UTENTE/atac-merda`.
2. Sostituisci i placeholder in `gradle.properties`:
   ```properties
   atacmerda.github.owner=TUO-UTENTE
   atacmerda.github.repo=atac-merda
   ```
   (oppure passa `-Patacmerda.github.owner=... -Patacmerda.github.repo=...`).
   Da questi valori dipendono il controllo aggiornamenti (`releases/latest`) e l'URL dei dati
   (`https://TUO-UTENTE.github.io/atac-merda/data`). Finché restano `tuo-utente` l'app funziona
   con lo snapshot incluso e segnala nelle Impostazioni che gli aggiornamenti non sono configurati.
3. Esegui il push del progetto e, in **Settings → Pages**, imposta come sorgente il branch
   `gh-pages` (cartella `/`). Il branch viene creato dal workflow *Data refresh*.
4. Avvia manualmente il workflow **Data refresh (GTFS snapshot)** (Actions → Run workflow): pubblica
   `gtfs_snapshot.json.gz` e `gtfs_snapshot.meta.json` su GitHub Pages.
5. Per firmare le release, genera una keystore (non condividerla e non committarla) e aggiungi i
   segreti del repository:
   - `KEYSTORE_BASE64` = `base64 -w0 release.keystore`
   - `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
6. Crea una release: `git tag v1.0.0 && git push origin v1.0.0`. Il workflow **Release** esegue i
   test, compila l'APK release con `versionName` dal tag e `versionCode = major*10000+minor*100+patch`,
   e lo allega alla GitHub Release. Senza i segreti di firma l'APK non viene pubblicato (resta
   unsigned) e il workflow lo segnala.

### Workflow

- `ci.yml` — su push/PR: test unitari, build debug e upload dell'APK debug come artifact.
- `data-refresh.yml` — ogni notte (03:17 UTC) e manuale: scarica il GTFS statico, verifica l'MD5
  pubblicato da Roma Mobilità, rigenera lo snapshot e lo pubblica su `gh-pages`.
- `release.yml` — su tag `v*`: test, build release firmata, GitHub Release con APK.

## Aggiornamenti dell'app

- **Controllo automatico**: WorkManager pianifica un controllo settimanale (con rete disponibile)
  e all'avvio, se sono passati almeno 7 giorni dall'ultimo controllo. Disattivabile dalle
  Impostazioni; "Controlla ora" forza il controllo immediato.
- **Confronto versioni**: `tag_name` della release più recente (es. `v1.2.0`) contro la versione
  installata; `versionCode` opzionale con una riga `versionCode=123` nelle note o `#123` nel tag.
  Vengono ignorate bozze, prerelease e release senza asset `.apk` firmato (gli asset `unsigned`/
  `debug` sono scartati).
- **Notifica** (facoltativa, Android 13+ richiede `POST_NOTIFICATIONS`): un avviso quando viene
  trovata una nuova versione, una sola volta per tag.
- **Download in-app** (solo build release): `DownloadManager` scarica l'APK in
  `Android/data/it.atacmerda.app/files/Download/`, poi l'app verifica che il pacchetto abbia lo
  stesso `applicationId`, un `versionCode` maggiore e la stessa firma dell'app installata. Solo
  allora abilita "Installa aggiornamento" (con flusso "installa app sconosciute" se necessario).
  Le build di debug mostrano solo un avviso con il link alla pagina Releases.
- Nessun aggiornamento silenzioso: l'installazione richiede sempre un tap dell'utente.

## Privacy

Nessun account, nessun tracciamento, nessuna pubblicità, nessun server dell'autore. L'app contatta
solo: feed GTFS-RT e (se configurato) snapshot su GitHub Pages, API GitHub delle release, tile
vettoriali OpenFreeMap, geocodifica Nominatim/OpenStreetMap (solo per le ricerche di vie e piazze) e
posizione GPS di sistema (solo su richiesta). Impostazioni, preferiti e percorsi salvati restano in
locale (DataStore).

## Licenza e attribuzioni

- Codice sorgente: **GNU General Public License v3.0** (vedi [`LICENSE`](LICENSE)).
- Dati di trasporto: feed aperti GTFS e GTFS-RT di **Roma Mobilità / ATAC**, pubblicati su
  [romamobilita.it/open-data](https://romamobilita.it/it/open-data); consulta il sito per i termini
  d'uso e l'attribuzione richiesta. Questo progetto non è affiliato né approvato da ATAC o Roma
  Mobilità.
- Mappe: © OpenStreetMap contributors · tile vettoriali [OpenFreeMap](https://openfreemap.org);
  geocodifica tramite [Nominatim](https://nominatim.openstreetmap.org) secondo la sua usage policy.
- Icone: Material Icons (Apache 2.0).
