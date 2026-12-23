# Spike: posizione su richiesta, GPS spento da fermi

Documento di passaggio per implementare lo spike in un'altra sessione. Raccoglie le decisioni prese
in una discussione di design. Non è ancora architettura: quando lo spike è validato, il contenuto va
portato nelle pagine di `docs/architecture/` (elenco in fondo) e questo file va cancellato.

Prima di toccare il codice leggere `CLAUDE.md` e le pagine indicate per ogni area, in particolare
`docs/architecture/sending.md`, `sharing.md`, `push.md`, `places.md` e `history.md`.

---

## 1. Obiettivo

Oggi (vedi `docs/architecture/sending.md`):

- **in movimento**, la richiesta Fused ha un intervallo che segue la velocità, a gradini da 2 a 60 s
  (`fixIntervalMillis`, `nextFixIntervalMillis`), e ogni fix viene inviato;
- **da fermi**, una richiesta Fused ad alta accuratezza ogni 10 minuti (`STILL_FIX_INTERVAL_MILLIS`)
  fa da heartbeat e da timer che sveglia il telefono in Doze;
- **la presenza è dedotta dagli invii**: dopo 30 minuti senza posizioni il server annuncia "ha
  smesso di condividere" (`AGPresenceService.TIMEOUT`, job `/jobs/presence`).

Il nuovo modello:

- **in movimento** si invia una posizione circa ogni 50 m, appena arriva;
- **da fermi** il GPS è spento e non si invia nulla;
- **quando qualcuno apre la mappa del gruppo**, il server manda una push ai membri fermi, che
  rispondono con una posizione one-shot (o con l'ultimo fix buono, se è migliore);
- **la presenza diventa esplicita**: "ha smesso di condividere" solo con `members/pause`. Le
  posizioni mostrano la loro età ("aggiornata alle …") e non diventano grigie con il tempo.

Motivazioni:

- meno batteria da fermi: nessuna richiesta GPS ogni 10 minuti né i relativi wake lock;
- meno codice su Android (sparisce la scala di intervalli);
- lo stesso modello è realizzabile su iOS, dove un heartbeat periodico da fermi non è affidabile;
- il server impara meno: sparisce la cadenza ogni 10 minuti che rivela chi è fermo.

```mermaid
stateDiagram-v2
    Moving: In movimento<br/>GPS + filtro 50 m, ogni fix inviato
    Still: Fermo<br/>GPS spento, niente invii
    Moving --> Still: attività "fermo"<br/>(invio dell'ultimo fix buono)
    Still --> Moving: attività di movimento (Android)<br/>liveUpdates riprende (iOS)
    Still --> Still: push "qualcuno guarda"<br/>fix one-shot e invio
```

---

## 2. Decisioni prese (e perché)

| Decisione | Perché |
|---|---|
| Android: Activity Recognition resta la fonte di verità su fermo e in movimento, in entrambe le direzioni | Funziona già (`ActivityService`) e le transizioni svegliano l'app anche in Doze tramite `PendingIntent`. |
| Android: intervallo della richiesta in base all'**attività**, non alla velocità, più `setMinUpdateDistanceMeters(50)` | Il filtro di distanza limita gli invii (la radio, il costo principale). L'intervallo limita il GPS: a piedi a 15 s il GPS può riposare, mentre un intervallo fisso a 2 s lo terrebbe acceso. |
| Nessun tetto massimo tra un invio e l'altro in movimento | Fermi al semaforo o in una stanza, l'ultima posizione è ancora corretta. Il tetto serviva solo come heartbeat di presenza, che nel nuovo modello non esiste più. |
| Android: niente geofence per riprendere il movimento | Il caso del treno o dell'auto fluida visti come "fermo" lo copre la push "qualcuno guarda", che prende un fix fresco. |
| Risposta alla push come normale `POST …/locations` | Un messaggio "confermo" distinto direbbe in chiaro al server "non si è mosso". Un post normale, con i campi a dimensione fissa, è indistinguibile da una posizione nuova e costa uguale. |
| Presenza esplicita (`members/pause`) invece del timeout di 30 minuti | Senza heartbeat il silenzio non significa più "ha smesso". |
| "Non raggiungibile" quando una push di richiesta non riceve risposta | Sostituisce il rilevamento del telefono spento o morto che oggi fa il timeout. |
| Servizio in primo piano Android sempre attivo mentre si condivide | Da Android 12 e 14 avviare un servizio di posizione dal background (da una transizione o da una push) è molto limitato. Senza GPS costa poco. |
| iOS (futuro): solo `CLLocationUpdate.liveUpdates` + `CLBackgroundActivitySession`; Location Push Service Extension per le richieste | Vedi §9. Non fa parte dello spike Android, ma il modello è pensato per funzionare anche lì. |

### Alternative scartate

- **Filtro di distanza con intervallo fisso a 2 s su Android:** GPS sempre acceso anche a piedi e
  al chiuso.
- **Messaggio "posizione confermata" distinto:** rivela al server la stillness, vedi sopra.
- **Geofence di quiete su Android:** non serve, lo copre la push.
- **Geofence di quiete su iOS come meccanismo principale:** ripresa lenta (Wi‑Fi e rete
  cellulare, centinaia di metri e minuti di ritardo). Resta un piano B se `liveUpdates` delude.
- **Core Motion per svegliare l'app su iOS:** impossibile. Core Motion consegna solo ad app attiva
  e non esiste un'API di risveglio per cambio di attività.
- **Push silenziose su iOS:** limitate dal sistema e non consegnate dopo una chiusura forzata. La
  push di tipo `location` non ha questi limiti.

---

## 3. Android: invio

File principali (`mobile_app/app/src/main/java/com/peppeosmio/lockate/`):

- `service/location/PositionProvider.kt`
- `platform_service/LocationService.kt`
- `platform_service/ActivityService.kt` (da non cambiare, salvo l'override di debug, §8)
- `service/anonymous_group/AnonymousGroupService.kt` (`holdSharing`, `sendLocationWhileEnabled`,
  `sendLocation`, `openPush`)
- `di/AppModule.kt` (costruzione di `PositionProvider`)
- test: `app/src/test/.../service/location/PositionProviderTest.kt`,
  `app/src/test/.../platform_service/LocationServiceTest.kt`

### 3.1 In movimento

- Una richiesta Fused condivisa, `PRIORITY_HIGH_ACCURACY`, con:
  - `setMinUpdateDistanceMeters(FIX_SPACING_METERS)`, dove `FIX_SPACING_METERS = 50f` esiste già;
  - intervallo dato dall'attività:

    | `UserActivity` | Intervallo |
    |---|---|
    | `InVehicle` | 2 s |
    | `OnBicycle` | 2 s (da tarare, forse 3 s) |
    | `OnFoot` | 15 s |
    | `Unknown` (all'avvio conta come movimento) | 5 s (da tarare) |

- `setMinUpdateIntervalMillis`: con il filtro di distanza il trucco del 90% contro i fix della mappa
  (`minFixIntervalMillis`) non serve più. I fix della mappa a 2 s vengono già scartati dal filtro
  se non si è fatta strada. Da verificare: se Fused applica il filtro rispetto all'ultimo fix
  **consegnato a quella richiesta**, il minimo può restare quello di default.
- Più send loop (uno per gruppo) condividono una richiesta. Oggi l'intervallo è il minimo dei
  `maxIntervalMillis` dei collector. Nel nuovo modello l'intervallo dipende dall'attività, che è
  unica per il telefono, quindi basta un solo valore: aggiornare la richiesta quando cambia
  l'attività. Mantenere il conteggio dei collector sotto lock come oggi.
- Ogni fix consegnato viene inviato subito, come oggi (`postEach`, un post alla volta).
- Si mantiene la regola del **warm-up alla ripresa**: l'ultimo fix buono è trattenuto finché non
  arriva un fix preciso, per al massimo `WARM_UP_MILLIS` (20 s).

### 3.2 Passaggio a fermo

- Quando `ActivityService` emette `Still`, si invia subito l'ultimo fix buono (`lastGoodFix`) con
  attività `Still`. Questo invio conferma anche le transizioni dei luoghi in attesa (§6).
- Si mantiene la logica attuale di `stillPositions()`: se non c'è un fix preciso recente, si tiene il
  GPS acceso finché ne arriva uno, o per al massimo `STILL_ACQUIRE_MILLIS`.
- Poi la richiesta GPS si rilascia e **non parte nessuna richiesta still**.
- Il fix passivo può restare: `getPassiveLocationUpdates` aggiorna `lastGoodFix` con i fix della
  mappa senza accendere il GPS.

### 3.3 Da fermi

- Nessuna richiesta di posizione e nessun invio.
- **Il send loop deve restare vivo senza posizioni.** Oggi `sendLocation` ha un timeout di 90 s
  (`LOCATION_TIMEOUT_MILLIS`), disattivato solo per `Still`. Nel nuovo modello il timeout in
  movimento non ha più senso: con il filtro di distanza nessun fix in 90 s è normale (semaforo,
  stanza). **Va rimosso**, insieme a `LocationTimeoutException` se non è usata altrove e allo stato
  `isLocationUnavailable` derivato da quel timeout. Va verificato cosa mostra oggi la UI per
  `isLocationUnavailable` e decidere se serve un sostituto (probabilmente no: resta
  `isLocationDisabled`).

### 3.4 Codice che sparisce

- `FIX_INTERVALS_MILLIS`, `MIN_FIX_INTERVAL_MILLIS`, `fixIntervalMillis`, `nextFixIntervalMillis`,
  `stepIntervalMillis` e la logica in `onFix` che aggiorna la richiesta.
- `minFixIntervalMillis` (vedi §3.1).
- `VEHICLE_MAX_FIX_INTERVAL_MILLIS` e `maxIntervalMillis` per collector.
- `requestFreshFix` e il `freshFix` di `PositionProvider`: il cambio tra due attività di movimento
  cambia l'intervallo della richiesta, e il primo fix arriva entro il nuovo intervallo. Da
  verificare: se passando da 15 s a 2 s Fused aspetta comunque i 15 s per il primo fix, tenere
  `requestFreshFix` solo per quel caso.
- `getStillLocationUpdates`, `STILL_FIX_INTERVAL_MILLIS`, `stillFixWakeLock`,
  `STILL_FIX_WAKE_LOCK_MILLIS`, `stillFixes` e `sharedStillFixes` in `PositionProvider`.
- `LOCATION_TIMEOUT_MILLIS` e il `timeoutJob` in `sendLocation` (§3.3).
- Commenti in `sendLocation` e `postEach` che parlano del "prossimo fix tra 10 minuti": da
  riscrivere. La logica di reinvio offline in `postEach` resta: un post fallito offline va reinviato
  al ritorno della rete, ancora di più ora che da fermi non arriva un fix successivo.

### 3.5 Codice che si aggiunge

- Una funzione pura `fixIntervalMillis(activity: UserActivity): Long`, testata.
- `LocationService.getLocationUpdates(activity)` o un `setActivity(activity)` che sostituisce la
  richiesta quando cambia l'intervallo.
- La gestione della push (§4.3).

---

## 4. Push "qualcuno guarda" (`location.request`)

### 4.1 Backend: quando inviarla

File (`backend/src/main/java/com/peppeosmio/lockate/anonymous_group/`):

- `sse/AGStreams.java` (`open(anonymousGroupId, memberId, emitter)`): è il punto in cui un membro
  apre lo stream del gruppo, cioè apre la mappa.
- `push/AGPushService.java` (`notifyMember`, `notifyTargets`), `push/AGPushSender.java`
- `dto/AGFrameDto.java`: nuovo tipo di frame.
- `live/MemberLiveRepository.java`, tabella `member_live` (`resources/db/changelog/member-live.sql`)
- `presence/AGPresenceService.java`

Regola proposta:

1. In `AGStreams.open`, dopo lo snapshot e fuori dal thread della richiesta (virtual thread, come le
   altre push), si chiama per esempio `AGLocationRequestService.requestFor(anonymousGroupId,
   viewerMemberId)`.
2. Destinatari: i membri del gruppo, escluso chi guarda, che:
   - sono **in condivisione** (`online_since IS NOT NULL`);
   - **non hanno inviato** da almeno N minuti (`recorded_at < now - N`). N è da tarare, per esempio
     2 minuti: chi è in movimento invia già;
   - **non hanno ricevuto una richiesta** da almeno M minuti (limite di frequenza). M è da tarare,
     per esempio 2–5 minuti.
3. Il limite di frequenza va nel DB, perché con più istanze la memoria non basta: una colonna
   `location_requested_at` su `member_live` (o su `ag_member`), aggiornata in modo atomico con
   `UPDATE … SET location_requested_at = :now WHERE member_id IN (…) AND (location_requested_at IS
   NULL OR location_requested_at < :cutoff) RETURNING member_id`. Si invia solo ai `member_id`
   restituiti. Lo schema si cambia con un nuovo changeset Liquibase.
4. Attenzione: gli stream SSE si riconnettono spesso (riavvio del server, cambio di rete, app che
   torna in primo piano). Il limite di frequenza copre anche questo, ma va verificato che una riconnessione
   non generi push inutili. Eventualmente si salta la richiesta se lo stesso viewer ha aperto uno
   stream da meno di M minuti.
5. Il frame: `AGFrameDto.LOCATION_REQUEST = "location.request"`, senza campi oltre a `type`. Il
   gruppo è già identificato dal registration id `r` della push. Va sigillato come le altre push
   (`push.md`).
6. Si invia solo tramite push, anche ai membri che hanno a loro volta lo stream aperto: avere la
   mappa aperta non significa inviare (da fermi non si invia), e una sola via di consegna è più
   semplice.

Opzionale, non per lo spike: un'azione "aggiorna" esplicita nella mappa
(`POST …/members/{id}/location-request`) con lo stesso limite di frequenza.

### 4.2 Relay

Su Android il relay non cambia: è un'altra push FCM `data` ad alta priorità. L'APNs serve solo per
iOS (§9).

### 4.3 Android: risposta

- `AnonymousGroupService.openPush`: aggiungere il caso `AGFrameDto.LOCATION_REQUEST`. Oggi i tipi
  sconosciuti finiscono in `else -> return@withContext null`, quindi **le app vecchie ignorano il
  nuovo frame**: il passo 1 è compatibile.
- Risposta:
  1. se il gruppo è in condivisione (sharing attivo, membro, gruppo esistente) e il send loop è
     in stato fermo;
  2. fix one-shot: `getCurrentLocation` con `PRIORITY_HIGH_ACCURACY` e `setMaxUpdateAgeMillis(0)`
     (come fa oggi `requestFreshFix`);
  3. si sceglie con `pickGoodFix(lastGoodFix, oneShot)`: al chiuso il one-shot è spesso impreciso e
     vince l'ultimo fix buono;
  4. si invia con un normale post `locations`, attività `Still`, passando dal tracker dei luoghi come
     ogni altra posizione.
- Se il send loop è in movimento, la push si ignora: sta già inviando.
- **Come farla passare dal send loop.** Il modo più pulito è che `PositionProvider` esponga un
  segnale "richiesta di posizione" (per esempio uno `SharedFlow<Unit>` alimentato da `openPush`).
  `stillPositions()` lo raccoglie e, a ogni richiesta, emette `Position(fix scelto, isFresh, Still)`.
  Così il post passa per la stessa strada (`postEach`, il tracker, `placesVersion`, il log). La push
  arriva per un gruppo, ma la posizione è unica per il telefono: un one-shot serve a tutti i gruppi
  e ognuno lo invia. Accettabile, oppure si filtra per gruppo nel send loop.
- Wake lock: `onMessageReceived` ha qualche secondo. Prendere un wake lock (`WakeLockService`) per la
  durata del fix più il post, con un timeout di circa 30 s.
- Log in `send-loop.log`: "location request" con l'esito (fix one-shot oppure ultimo fix buono, e
  la precisione).

### 4.4 Rischio da verificare

FCM può declassare i messaggi ad alta priorità che non portano a una notifica visibile. Va provato
su telefoni reali in Doze profondo (`adb shell dumpsys deviceidle force-idle` è solo
un'approssimazione), con il foreground service attivo.

---

## 5. Presenza e UI di chi guarda

### 5.1 Server

- `AGPresenceService`:
  - `onLocation` imposta `online_since` al primo post, come oggi (annuncia `online: true`);
  - `pause` lo azzera e annuncia `online: false`, come oggi;
  - `markOfflineWhoStopped` (job `/jobs/presence`, `TIMEOUT` di 30 minuti) **cambia**: o sparisce, o
    usa un timeout molto lungo (per esempio 24 ore) come pulizia per i telefoni spariti. Proposta:
    24 ore, configurabile. Vedi `docs/architecture/jobs.md` per il cron.
- Le push `member.presence` "ha smesso" generate dal timeout spariscono (o diventano rare con 24 ore).

### 5.2 App

- `ui/screens/anonymous_group_details/LastSeenText.kt`: oggi `LIVE_WINDOW = 15.minutes` e
  `RECENT_WINDOW = SHARING_TIMEOUT` (30 min) decidono verde, giallo e grigio. Nel nuovo modello:
  - in condivisione (`online`): il colore pieno del membro, con il testo "aggiornata N min fa" /
    "aggiornata alle HH:mm";
  - "ha smesso di condividere" solo dopo un `member.presence` con `online: false`;
  - "non raggiungibile" (§5.3).
- `docs/architecture/sharing.md` descrive i colori: va riscritta.
- Batteria: è quella dell'ultimo post, quindi mostrarla con l'età della posizione.

### 5.3 "Non raggiungibile"

- Lo decide l'app di chi guarda. Quando apre lo stream (lo snapshot ha l'ora dell'ultima posizione di
  ogni membro), per ogni membro in condivisione la cui ultima posizione è più vecchia di N minuti fa
  partire un timer di circa 90 s. Se entro il timer non arriva una posizione di quel membro, lo
  mostra come "non raggiungibile".
- Problema: l'app non sa se il server ha davvero mandato la push (il limite di frequenza può averla
  saltata). Per lo spike va bene così. Più avanti il server potrebbe dirlo con un campo nello
  snapshot.

---

## 6. Luoghi

Riferimento: `docs/architecture/places.md`, `service/geofence/GeofenceTracker.kt`.

- Il geofencing resta sul telefono e si calcola sui fix.
- Una transizione è confermata da un fix almeno un minuto dopo dallo stesso lato, **oppure dal
  passaggio a fermo**. Con il filtro di distanza, se si arriva in un luogo e ci si ferma, non arriva
  nessun fix successivo: **il passaggio a fermo diventa essenziale**. L'invio dell'ultimo fix buono
  su `Still` (§3.2) deve passare dal tracker e portare le transizioni confermate.
- Una transizione in attesa da più di 5 minuti viene scartata. Va verificato che con fix più radi
  (a piedi, 15 s di intervallo più 50 m) non si scartino transizioni valide.
- Limite accettato: se Activity Recognition vede "fermo" mentre ci si muove (treno), le transizioni
  in quel tratto si perdono o arrivano alla ripresa. Oggi arrivano al massimo 10 minuti dopo.
- `placesVersion`: invariato. Da fermi le modifiche ai luoghi si scoprono solo al prossimo post (push
  di richiesta o ripresa del movimento). Accettabile: da fermi non si attraversa nulla.

---

## 7. Storico

Riferimento: `docs/architecture/history.md`, `domain/history/DayTimeline.kt`,
`domain/history/SharingTrack.kt` (`SHARING_TIMEOUT = 30.minutes`),
`ui/screens/history/GroupHistoryScreen.kt`. Backend: `location/AGLastLocationService.history`.

Oggi:

- una sosta dura dalla sua prima all'ultima posizione: con l'heartbeat ogni 10 minuti la sosta è
  "piena";
- un buco di più di `SHARING_TIMEOUT` senza posizioni spezza gli spostamenti, e `SharingTrack` lo
  disegna come "non in condivisione" (tratteggio).

Nel nuovo modello, tre ore a casa possono avere **un solo** punto:

- `DayTimeline`: una posizione `Still` (o l'ultima di una sosta) dura **fino alla posizione
  successiva** o fino a una pausa, invece che fino a se stessa;
- `SharingTrack`: "non in condivisione" non si deduce più dai buchi ma dalle **pause esplicite**.
  Oggi il server **non conserva** quando qualcuno mette in pausa (`history.md` lo dice). Serve:
  - una tabella degli intervalli di pausa per membro (`ag_member_pause(member_id, paused_at,
    resumed_at)`), oppure eventi con l'ora;
  - esporli nell'endpoint dello storico;
  - applicare la stessa retention delle posizioni (`groups-and-auth.md#retention`).

  Sono ore che il server conosce già, quindi la scelta è coerente con lo zero-knowledge. Aggiornare
  `encryption.md#what-the-server-learns` se serve.
- Gli spostamenti senza punti intermedi restano "spostamento di attività sconosciuta".
- **Per lo spike** si può rimandare lo storico (passo 3), ma va tenuto in conto: senza questa parte,
  rimuovere l'heartbeat rende lo storico sbagliato.

---

## 8. Test e strumenti

### 8.1 Test JVM (Android)

- `PositionProviderTest`: riscrivere con finte sorgenti di attività e posizioni:
  - in movimento ogni fix è emesso;
  - su `Still` viene emesso subito l'ultimo fix buono, poi nulla (nessun fix still periodico);
  - una richiesta di posizione da fermi emette il one-shot oppure l'ultimo fix buono secondo
    `pickGoodFix`;
  - warm-up alla ripresa invariato;
  - una richiesta di posizione in movimento è ignorata.
- `LocationServiceTest`: `fixIntervalMillis(activity)` e la sostituzione della richiesta al cambio
  di attività. Rimuovere i test della scala.
- Test di `openPush` con il nuovo frame, se esiste un'infrastruttura di test per
  `AnonymousGroupService`.
- `GeofenceTracker`: un caso "arrivo e mi fermo" senza fix successivi, confermato dal passaggio a
  fermo.

### 8.2 Test backend

- `AGLocationRequestService` / `AGStreams.open`: chi riceve la richiesta (in condivisione, silenzioso
  da N minuti, non il viewer, limite di frequenza con due aperture ravvicinate e con due istanze).
- `AGPresenceService`: nessuna uscita a 30 minuti, pausa esplicita invariata.
- Seguire il TDD come chiede `CLAUDE.md`. I test usano PostgreSQL in Docker (vedi `backend/CLAUDE.md`).

### 8.3 Emulatore

- Activity Recognition non riporta mai nulla sull'emulatore (`mobile_app/CLAUDE.md`). Serve un
  **override di debug**: solo nella build debug, un `BroadcastReceiver` in `ActivityService` che
  accetta per esempio:

  ```
  adb shell am broadcast -a com.peppeosmio.lockate.DEBUG_ACTIVITY --es activity IN_VEHICLE -p <package>
  ```

  e lo tratta come una transizione vera (valori: `STILL`, `ON_FOOT`, `ON_BICYCLE`, `IN_VEHICLE`).
- Posizioni: percorso GPX nell'emulatore, oppure `adb emu geo fix <lon> <lat>`.
- Push: immagine con Google Play. Aprire la mappa da un secondo emulatore, o da un client finto
  contro il backend locale, e verificare in `send-loop.log` che il telefono fermo risponda.
- Doze: `adb shell dumpsys deviceidle force-idle`.
- `send-loop.log` (`Android/data/<package>/files/`): aggiungere l'intervallo per attività, la
  richiesta rilasciata da fermi e le richieste di posizione ricevute.

### 8.4 Telefono reale (necessario prima del rilascio del passo 3)

L'emulatore non mostra:

- Activity Recognition vera: confidenze, ritardi, semaforo, treno;
- la CPU che dorme e i wake lock;
- il declassamento di FCM;
- il consumo.

Servono qualche giorno d'uso normale con `send-loop.log` e Battery Historian, confrontati con la
versione attuale.

### 8.5 Comandi

Ogni modulo ha `make all` (formattazione, lint, test). Va eseguito in ogni modulo cambiato prima di
fare commit (`backend/`, `mobile_app/`).

---

## 9. iOS (futuro, non nello spike)

Annotato qui perché il modello è pensato per funzionare anche su iOS.

- **Posizioni:** `CLLocationUpdate.liveUpdates(configuration)` con `CLBackgroundActivitySession`
  (iOS 17+).
  - `liveUpdates` non ha un filtro di distanza: consegna circa una posizione al secondo in movimento.
    Il filtro dei 50 m si fa nel codice: si invia solo se la posizione è ad almeno 50 m dall'ultima
    inviata.
  - `LiveConfiguration` in base all'attività: `.automotiveNavigation`, `.otherNavigation` (bici),
    `.fitness` (a piedi). Al cambio si chiude la sequenza e se ne apre una nuova.
- **Fermo e ripresa:** decide Core Location. Su `isStationary` (`stationary` da iOS 18):
  - si invia l'ultima posizione ricevuta, anche se era a meno di 50 m dall'ultima inviata (è il punto
    di sosta);
  - con le transizioni dei luoghi;
  - con attività "fermo", qualunque cosa dica Core Motion.

  Il sistema mette in pausa gli aggiornamenti e spegne il GPS (da verificare con l'Energy Log), poi
  riprende quando ci si muove.
- **Attività:** `CMMotionActivityManager.startActivityUpdates`, tenuta in memoria e allegata a ogni
  post. Solo etichetta, non decide fermo o movimento. `automotive` + `stationary` conta come auto
  ferma. Alla ripresa la memoria è vecchia: si chiede `queryActivityStarting(from: now - 5 min, to:
  now)`. Core Motion **non può svegliare l'app**.
- **Rete di sicurezza:** `startMonitoringSignificantLocationChanges`, che rilancia l'app dopo un
  riavvio o una terminazione. Un geofence di quiete con `CLMonitor` solo se `liveUpdates` si rivela
  inaffidabile.
- **Richieste di posizione:** push APNs `apns-push-type: location`, gestita da una
  `CLLocationPushServiceExtension`. Parte anche con l'app chiusa a forza e non ha i limiti delle push
  silenziose.
  - Requisiti: entitlement `com.apple.developer.location.push` (da chiedere ad Apple), permesso
    "Sempre", chiave del gruppo e member token condivisi tramite un keychain access group, cifratura
    in un modulo condiviso.
  - Il relay deve parlare direttamente con APNs (FCM non gestisce questo tipo di push): estendere
    `push_relay/` e `docs/architecture/push-relay.md`.
- **Da prototipare su un iPhone reale:** ritardo di `isStationary` e della ripresa, consegna della
  location push con l'app chiusa, consumo.

---

## 10. Privacy (cosa impara il server)

- **Meno di oggi:** sparisce la cadenza di un post ogni 10 minuti che rivela chi è fermo.
- **Invariato:** in movimento la cadenza dei post (circa uno ogni 50 m) rivela grosso modo la
  velocità.
- **Nuovo:**
  - chi apre la mappa e quando: il server lo sa già dagli stream SSE;
  - le risposte alle push di richiesta: il server sa di averle mandate;
  - le ore di pausa e ripresa salvate per lo storico: le conosce già, ma ora le conserva. Rispettare
    la retention.
- Coordinate, attività, batteria ed eventi dei luoghi restano cifrati, con dimensione fissa. La
  risposta a una push è un post normale.
- Aggiornare `docs/architecture/encryption.md#what-the-server-learns` e l'invariante in `CLAUDE.md`
  se il testo cita il ritmo dei 10 minuti ("a still member posting every 10 minutes").

---

## 11. Piano a passi

### Passo 1: push `location.request` (additivo e compatibile)

- **Backend:** nuovo frame, `location_requested_at` con un changeset Liquibase, invio
  all'apertura dello stream con la regola di §4.1, test.
- **Android:** caso in `openPush`, segnale verso `PositionProvider`, risposta da fermi con fix
  one-shot o `pickGoodFix`, wake lock, log.
- **Heartbeat ancora attivo.** Le app vecchie ignorano il frame (`else -> null` in `openPush`).
- **Verifica:** un telefono fermo risponde entro pochi secondi quando un altro apre la mappa.

### Passo 2: invio in movimento con filtro di distanza e intervallo per attività

- **Android:** `LocationService` e `PositionProvider` come in §3.1, rimozione della scala (§3.4) e
  del timeout di 90 s.
- **La richiesta still ogni 10 minuti resta, per ora.** Il protocollo non cambia: il passo si
  rilascia da solo.
- **Verifica:** test JVM, emulatore con l'override, poi telefono reale per il consumo.

### Passo 3: rimozione dell'heartbeat, presenza esplicita, nuovo storico (rompe la compatibilità)

- **Android:** via la richiesta still (§3.4); `LastSeenText`, "non raggiungibile"; `DayTimeline` e
  `SharingTrack`.
- **Backend:** presenza (§5.1), salvataggio delle pause, endpoint dello storico, retention.
- **Rilascio:** nuova minor 0.x rilasciata insieme da backend e app (`docs/versioning.md`). Un'app
  vecchia segnerebbe i membri fermi come "ha smesso di condividere" dopo 30 minuti.

**Lo spike** può fermarsi ai passi 1 e 2, più un ramo sperimentale del passo 3 lato Android senza
storico, per misurare il consumo su un telefono reale.

---

## 12. Domande aperte

1. Gli intervalli per attività: bici a 2 o 3 s? `Unknown` a 5 s?
2. Fused applica `setMinUpdateDistanceMeters` rispetto all'ultimo fix consegnato a **quella**
   richiesta? Serve ancora un minimo per ignorare i fix della mappa?
3. Al passaggio da 15 s a 2 s, il primo fix arriva subito o dopo il vecchio intervallo? Da questo
   dipende se `requestFreshFix` serve ancora.
4. N (silenzio prima di chiedere) e M (limite di frequenza delle richieste): valori iniziali proposti
   2 minuti e 2–5 minuti.
5. FCM ad alta priorità senza notifica: viene declassato?
6. "Non raggiungibile": soglia di circa 90 s? Serve che il server indichi nello snapshot che la
   richiesta è stata inviata?
7. Pulizia della presenza: 24 ore o nessun timeout?
8. Storico: tabella delle pause o eventi? Come si mostrano le pause di oggi, che il server non ha
   salvato, dopo la migrazione?

---

## 13. Documentazione da aggiornare (a spike validato)

- `docs/architecture/sending.md`: quasi tutta.
- `docs/architecture/sharing.md`: presenza, colori, "non raggiungibile".
- `docs/architecture/push.md`: il nuovo frame e la risposta.
- `docs/architecture/realtime.md`: la push all'apertura dello stream.
- `docs/architecture/places.md`: la conferma al passaggio a fermo diventa essenziale.
- `docs/architecture/history.md`: soste e pause.
- `docs/architecture/jobs.md`: il job della presenza.
- `docs/architecture/encryption.md`: cosa impara il server.
- `docs/architecture/push-relay.md`: APNs, quando si fa iOS.
- `docs/roadmap.md`: togliere la voce "the server must tell the phone that someone watches" e
  aggiungere iOS.
- `CLAUDE.md`: l'invariante che cita il ritmo dei 10 minuti.
- `mobile_app/CLAUDE.md`: l'override di debug dell'attività.
