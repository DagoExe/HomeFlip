# Funzionalità

## Quando compare

- Solo sullo **schermo esterno** (FlexWindow, display 1), a telefono chiuso.
- La schermata di blocco resta quella di One UI 9. HomeFlip si apre **dietro** il blocco appena la FlexWindow si accende e compare allo sblocco, al posto del Now Brief, senza lampi.
- Torna anche col gesto Home da un'app o dai widget della FlexWindow.
- Aprendo il telefono si chiude.
- Si può **disattivare** dall'app, aprendola sullo schermo interno (interruttore "HomeFlip attivo"): la FlexWindow torna quella di One UI, il servizio di accessibilità non apre più la schermata e non legge il blocco, l'ascoltatore delle notifiche si scollega. I permessi restano concessi; riattivando, tutto riparte subito.

## Replica della schermata di blocco

A ogni accensione bloccata della FlexWindow l'app fotografa il blocco vero e ne ricava:

- **orologio:** carattere (uno dei 33 dell'Always On Display, compresi quelli disegnati a mano e a strisce), dimensione, peso, allungamento delle cifre (`HEGT`), una o due righe, centrato o a sinistra;
- **data:** dimensione e posizione, forma breve con meteo ("mar 8 dic ☾ 6°");
- **meteo:** l'icona vera di Samsung Meteo, riconosciuta tra 30 condizioni, e la temperatura;
- **colori:** sfumature, colore adattivo o scelto, testo "a vetro" di One UI 9 (sfondo sfocato e ricolorato);
- **widget e cerchio della fotocamera:** posizione e tono della sfocatura;
- **barra di stato:** chiara o scura.

Le letture sono ricordate per sfondo (fino a 12): cambiando sfondo la schermata si aggiorna subito con l'ultima lettura di quello sfondo. Quando elimini uno sfondo della FlexWindow, l'app dimentica le letture di tutti gli sfondi tranne quello in uso: quelli che esistono ancora si rileggono da soli la prima volta che il blocco resta visibile.

## Barra di stato

- Icone delle notifiche nell'ordine della tendina, al massimo 3 più un puntino, con le regole di System UI per le icone a colori o tinte; niente icone per le notifiche silenziose.
- Batteria a pillola, carica e risparmio energetico; batteria scarica in rosso e "!" sotto il 5%, come sul blocco vero.

## Now Bar

| Card | Contenuto |
|---|---|
| Musica | copertina, "titolo • artista" che scorre, tre tasti, onda colorata mentre suona; sparisce ~60 s dopo la pausa |
| Timer / cronometro | icona, cronometro grande, Pausa |
| Google Maps | distanza, via, freccia della svolta |
| Chiamate | icona dell'app, nome che scorre se non entra, durata della chiamata in corso; per ogni app che pubblica la chiamata in stile `CallStyle` (Telefono, app di messaggistica) |
| Attività in corso | notifiche live di Samsung e notifiche in evidenza di Android 16; layout pronti per la FlexWindow applicati come sono |

- Con più card: **pila** come in One UI, swipe in su per mandare in fondo quella davanti.
- **Tocco:** card espansa (a tutto schermo per la musica, con barra di avanzamento, tempi e uscita audio). La card della chiamata invece apre la schermata della chiamata sulla FlexWindow, come su One UI.

## Gesti

| Gesto | Effetto |
|---|---|
| Scorrimento in qualsiasi direzione | i contenuti svaniscono; oltre la soglia la schermata si chiude |
| Scorrimento in su | elenco app vero di One UI |
| Scorrimento in su e dito fermo | app recenti |
| Scorrimento dal bordo alto | pannello rapido |
| Doppio tocco | blocca e spegne lo schermo |
| Trascinare l'icona della fotocamera | apre la Fotocamera |
| Tocco sul meteo | apre Samsung Meteo |

## Sblocco

Lucchetto che si apre al centro della barra di stato e un leggero "respiro" dei contenuti (non presente su One UI, aggiunto su richiesta).
