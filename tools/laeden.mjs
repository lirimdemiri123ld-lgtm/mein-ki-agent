// Lädt alle Lebensmittelläden der Schweiz aus OpenStreetMap und legt sie als kleine Datei ab.
// Die App sucht darin die Läden in der Nähe direkt auf dem Gerät: der Standort verlässt das Handy dafür nicht.
// Aufruf: node tools/laeden.mjs --out neu
import fs from 'node:fs';
import path from 'node:path';
const arg = (k, d) => { const i = process.argv.indexOf(k); return i > 0 ? process.argv[i + 1] : d; };
const out = arg('--out', 'data');
const UA = 'KuehlschrankApp-Ladenliste/1.0 (+https://github.com/lirimdemiri123ld-lgtm/mein-ki-agent; woechentlicher Abzug)';
const SERVER = ['https://overpass-api.de/api/interpreter', 'https://overpass.private.coffee/api/interpreter', 'https://overpass.kumi.systems/api/interpreter'];
const QUERY = '[out:json][timeout:240];area["ISO3166-1"="CH"][admin_level=2]->.a;nwr["shop"~"^(supermarket|convenience|country_store|agrarian)$"](area.a);out center tags;';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let elements = null;
for (let runde = 0; runde < 2 && !elements; runde++) {
  for (const h of SERVER) {
    try {
      const r = await fetch(h, { method: 'POST', headers: { 'User-Agent': UA, 'Content-Type': 'application/x-www-form-urlencoded' }, body: 'data=' + encodeURIComponent(QUERY), signal: AbortSignal.timeout(300000) });
      if (!r.ok) { console.log(`${h}: HTTP ${r.status}`); await sleep(5000); continue; }
      const j = await r.json();
      if (Array.isArray(j.elements) && j.elements.length) { elements = j.elements; console.log(`${h}: ${elements.length} Einträge`); break; }
    } catch (e) { console.log(`${h}: ${e.message}`); await sleep(5000); }
  }
}
if (!elements) { console.error('Kein Kartendienst hat geantwortet. Die alte Ladenliste bleibt stehen.'); process.exit(1); }
const s = (v) => (typeof v === 'string' ? v.trim().slice(0, 60) : '');
const rows = [], seen = new Set();
for (const e of elements) {
  const t = e.tags || {};
  if (t.disused || t.abandoned || t['disused:shop']) continue;
  const lat = typeof e.lat === 'number' ? e.lat : e.center && e.center.lat, lon = typeof e.lon === 'number' ? e.lon : e.center && e.center.lon;
  const name = s(t.name), brand = s(t.brand);
  if (typeof lat !== 'number' || typeof lon !== 'number' || !(name || brand)) continue;
  const id = `${(brand || name).toLowerCase()}|${Math.round(lat * 2000)}|${Math.round(lon * 2000)}`;
  if (seen.has(id)) continue;
  seen.add(id);
  rows.push([Math.round(lat * 1e5) / 1e5, Math.round(lon * 1e5) / 1e5, name, brand === name ? '' : brand, [s(t['addr:street']), s(t['addr:housenumber'])].filter(Boolean).join(' '), s(t['addr:city'])]);
}
if (rows.length < 3000) { console.error(`Nur ${rows.length} Läden: das ist zu wenig für die ganze Schweiz. Die alte Liste bleibt stehen.`); process.exit(1); }
rows.sort((a, b) => a[0] - b[0] || a[1] - b[1]);
fs.mkdirSync(out, { recursive: true });
const file = path.join(out, 'laeden-ch.json');
fs.writeFileSync(file, JSON.stringify({ stand: new Date().toISOString().slice(0, 10), quelle: 'OpenStreetMap-Mitwirkende, ODbL', felder: ['lat', 'lon', 'name', 'kette', 'strasse', 'ort'], laeden: rows }));
console.log(`${rows.length} Läden gespeichert in ${file} (${Math.round(fs.statSync(file).size / 1024)} KB)`);
