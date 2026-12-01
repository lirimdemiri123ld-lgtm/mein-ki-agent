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
| `data/katalog-<laden>.json` | Sortiment pro Laden (Aldi, Lidl, Volg, Landi, Denner-Aktionen) mit Name, Marke, Menge, Preis und Bildadresse |
| `tools/preise.mjs` | Skript, das den Open-Prices-Abzug erstellt |
| `tools/katalog.mjs` | Skript, das die Sortimente liest |
| `vendor/zxing.min.js` | Strichcode-Leser für Browser ohne eingebauten Scanner (ZXing, MIT-Lizenz) |
| `fonts/` | Fraunces und Figtree (SIL Open Font License) |

## Preise pflegen

`data/preise.json` enthält pro Produkt die Suchwörter (`treffer`), Ausschlüsse (`ohne`) und die Angebote je Händler mit Preis und Quelle.
Versandangaben stehen einmal pro Händler unter `haendler`. Das Feld `stand` nennt das Datum der Erhebung.

## Daten

Produktdaten und Fotos stammen von [Open Food Facts](https://world.openfoodfacts.org) (ODbL, Fotos CC BY-SA).
Die Produktsuche läuft über `search.openfoodfacts.org`, gemeldete Ladenpreise kommen von [Open Prices](https://prices.openfoodfacts.org) (ODbL).
2D-Codes nach GS1 (DataMatrix, QR mit Digital Link) werden gelesen; steht ein Ablaufdatum im Code, wird es übernommen.

## Preisdaten: jede Woche neu

Der GitHub-Job `Preise aktualisieren` (Datei `.github/workflows/preise-woche.yml` im Standardzweig) läuft jeden Montag und legt die Dateien unter `data/` neu ab.

- **Aldi, Lidl, Volg, Landi:** Das Skript liest die Produktseiten, die die Händler in ihrer Sitemap selbst auflisten, und entnimmt Name, Marke, Menge, Preis und Bildadresse. Bei Landi nur Getränke und Lebensmittel.
- **Denner:** Online stehen nur die Wochenaktionen; diese werden gelesen.
- **Regeln für alle:** Das Skript hält sich an die `robots.txt` der Händler, stellt eine Anfrage pro Sekunde und bricht ab, sobald ein Händler ablehnt. Die Bilder bleiben beim Händler; die App verlinkt sie nur.
- **Migros, Coop, Globus, Müller, Brack, Farmy, Otto's:** Diese Seiten weisen automatische Abrufe ab (Stand 1.12.2026). Für Migros und Coop gibt es die Preise, die Leute bei Open Prices gemeldet haben. Ein vollständiges Sortiment braucht eine Vereinbarung mit dem Händler.
- **Spar, Migrolino, Aligro, TopCC, Manor:** zeigen online kein Lebensmittelsortiment mit Preisen.
- **Vor einem öffentlichen Start:** Nutzungsbedingungen der Händler und Bildrechte klären.
