# Mein Kühlschrank

Prototyp einer Web-App, die den Kühlschrank bewirtschaftet:

- Strichcode mit der Live-Kamera scannen, Name und Foto kommen von Open Food Facts
- Ablaufdatum und Stückzahl eintragen; oben steht gross, was zuerst gegessen werden muss
- Einkaufsliste mit Produktsuche und Preisvergleich für hinterlegte Produkte

Die App läuft ganz im Browser. Alle Einträge bleiben auf dem Gerät (localStorage), es gibt keinen Server.

## Aufbau

| Datei | Inhalt |
|---|---|
| `index.html` | Seite und Dialoge |
| `styles.css` | Gestaltung und Animationen |
| `app.js` | Logik: Scanner, Produktsuche, Bestand, Einkauf, Preise |
| `data/preise.json` | Von Hand gepflegte Preise je Händler, mit Quelle und Stand |
| `data/open-prices-ch.json` | Abzug aller in CHF gemeldeten Ladenpreise von Open Prices, pro Artikelnummer |
| `tools/preise.mjs` | Skript, das diesen Abzug erstellt (läuft als GitHub-Job im Zweig `diag`) |
| `vendor/zxing.min.js` | Strichcode-Leser für Browser ohne eingebauten Scanner (ZXing, MIT-Lizenz) |
| `fonts/` | Fraunces und Figtree (SIL Open Font License) |

## Preise pflegen

`data/preise.json` enthält pro Produkt die Suchwörter (`treffer`), Ausschlüsse (`ohne`) und die Angebote je Händler mit Preis und Quelle.
Versandangaben stehen einmal pro Händler unter `haendler`. Das Feld `stand` nennt das Datum der Erhebung.

## Daten

Produktdaten und Fotos stammen von [Open Food Facts](https://world.openfoodfacts.org) (ODbL, Fotos CC BY-SA).
Die Produktsuche läuft über `search.openfoodfacts.org`, gemeldete Ladenpreise kommen von [Open Prices](https://prices.openfoodfacts.org) (ODbL).
2D-Codes nach GS1 (DataMatrix, QR mit Digital Link) werden gelesen; steht ein Ablaufdatum im Code, wird es übernommen.
