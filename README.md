# Mein Kühlschrank

Prototyp einer Web-App, die den Kühlschrank bewirtschaftet:

- Strichcode mit der Live-Kamera scannen
- Produktname und Foto kommen automatisch von Open Food Facts
- Ablaufdatum eintragen, die App sortiert nach «zuerst aufbrauchen»
- Aufgebrauchtes landet auf der Einkaufsliste, mit Links zur Suche bei Migros, Coop, Aldi und Lidl

Die App läuft ganz im Browser. Alle Einträge bleiben auf dem Gerät (localStorage), es gibt keinen Server.

## Aufbau

| Datei | Inhalt |
|---|---|
| `index.html` | Seite und Dialoge |
| `styles.css` | Gestaltung |
| `app.js` | Logik: Scanner, Produktsuche, Bestand, Einkaufsliste |
| `vendor/zxing.min.js` | Strichcode-Leser für Browser ohne eingebauten Scanner (ZXing, MIT-Lizenz) |
| `icons/`, `img/` | Kategoriebilder, App-Icon, Illustration |

## Daten

Produktdaten und Fotos stammen von [Open Food Facts](https://world.openfoodfacts.org) (ODbL, Fotos CC BY-SA).
2D-Codes nach GS1 (DataMatrix, QR mit Digital Link) werden gelesen; steht ein Ablaufdatum im Code, wird es übernommen.
