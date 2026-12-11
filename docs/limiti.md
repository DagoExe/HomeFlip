# Limiti noti

## Cosa un'app senza root non può fare

- **Diventare la home della FlexWindow:** HomeFlip si apre sopra `SubHomeActivity` e la riapre dopo il gesto Home.
- **Leggere direttamente i dati di One UI:** colore scelto per l'orologio, condizione del meteo, ordine della Now Bar del blocco, impostazione "Notifiche live" delle altre app stanno dietro provider protetti o nei log di sistema. Per questo l'app **fotografa il blocco** e ne ricava ciò che serve.
- **Mostrare la barra di stato vera:** sulla FlexWindow Samsung la disegna dentro le sue finestre; HomeFlip la ridisegna.
- **Aprire la modifica della schermata di blocco** con la pressione lunga, cioè il carosello per scegliere gli sfondi della FlexWindow. È una modalità della finestra del blocco di System UI, che nessuna app può aprire. Non si può nemmeno rifarla da zero: l'elenco dei profili, le loro anteprime e il cambio di profilo stanno nell'app degli sfondi di Samsung (DressRoom), che risponde solo alle app firmate come il sistema. Per cambiare sfondo si usa la pressione lunga sul blocco vero, oppure Impostazioni → Schermo esterno.

## Comportamenti da sapere

- Con uno sfondo mai visto, la prima volta l'impaginazione è quella predefinita e i colori calcolati, finché il blocco non resta visibile ~2–4 s.
- Con uno sblocco molto rapido (sotto ~1 s) la lettura del blocco salta e restano i valori precedenti.
- L'app non può sapere quale sfondo hai eliminato: si accorge solo che l'elenco è cambiato mentre lo sfondo in uso è rimasto lo stesso, e allora dimentica tutti gli altri. Se elimini proprio lo sfondo in uso, per l'app è un cambio di sfondo e la sua lettura resta in memoria (al massimo 12 sfondi).
- Le notifiche live delle app fuori dall'elenco di Samsung non compaiono nella Now Bar, come su One UI.
- I tasti della musica sono icone Material, non le animazioni Lottie di One UI; l'onda e l'apertura delle card espanse sono ricostruite a occhio.
- Provata solo sul Galaxy Z Flip7 SM-F766B con One UI 9.0: su altri modelli o versioni le misure e i nomi interni delle risorse potrebbero cambiare.

## Non ancora provato

- Attività in corso di altre app (Uber, registratore).
- Chiamate in arrivo (sulla FlexWindow le copre la schermata della chiamata di Samsung) e chiamate di app diverse dal Telefono di Samsung, per esempio WhatsApp.
- Card con un'app autorizzata alle notifiche live dopo il filtro `isOngoingActivityTurnedOn`.
