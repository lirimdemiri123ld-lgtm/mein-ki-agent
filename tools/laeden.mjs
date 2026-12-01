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
// Nur Läden für den normalen Lebensmitteleinkauf: kein Grosshandel (nur mit Kundenkarte für Betriebe),
// keine Kioske und Tankstellenshops, keine Agrarhändler ausser Landi, keine Läden ohne Lebensmittel-Sortiment.
const KETTEN = [[/^aldi/i, 'Aldi'], [/^lidl/i, 'Lidl'], [/coop\s*pronto/i, 'Coop Pronto'], [/coop\s*to\s*go/i, 'Coop to go'], [/^coop\b/i, 'Coop'], [/denner/i, 'Denner'], [/migrolino/i, 'Migrolino'],
  [/\bvoi\b/i, 'VOI Migros Partner'], [/migros.?partner/i, 'Migros Partner'], [/migros\s*teo/i, 'Migros teo'], [/outlet/i, 'Migros Outlet'], [/^migros|\bmigros\b/i, 'Migros'], [/^volg/i, 'Volg'], [/^landi\b/i, 'Landi'],
  [/spar\s*express/i, 'Spar Express'], [/^(euro)?spar\b/i, 'Spar'], [/^avec\b/i, 'avec'], [/^prima\b/i, 'Prima'], [/top\s?shop/i, 'TopShop'], [/manor/i, 'Manor Food'], [/^globus/i, 'Globus'], [/^alnatura/i, 'Alnatura'], [/^m(ü|ue)ller reformhaus/i, 'Müller Reformhaus']];
const KEIN_EINKAUF = /prodega|transgourmet|aligro|topcc|top cc|growa|cash.?(and|&|\+)?.?carry|\bcc\b|grosshandel|kiosk|chiosco|kiosque|tabac|tabak|\b(bp|shell|eni|avia|agrola|socar|migrol|tamoil|coop mineral|esso|ruedi r(ü|ue)ssel)\b|tankstelle|station.?service|^action$|nestl(é|e)|claro|weltladen|bottega del mondo|magasin du monde|brauchtum|getr(ä|ae)nke|vending|automat|hofladen|selbstbedienung|jumbo|qualipet|paintball|imkerei|apicoltura|tigot|anmeldung|caf(é|e)|hotel|hôtel|boulangerie|b(ä|ae)ckerei|g(ä|ae)rtnerei/i;
const rows = [], seen = new Set(), weg = {};
for (const e of elements) {
  const t = e.tags || {};
  if (t.disused || t.abandoned || t['disused:shop'] || t.vending || t.wholesale || t.access === 'private' || t.access === 'customers') continue;
  const lat = typeof e.lat === 'number' ? e.lat : e.center && e.center.lat, lon = typeof e.lon === 'number' ? e.lon : e.center && e.center.lon;
  const name = s(t.name), brand = s(t.brand), beides = `${brand} ${name}`.trim();
  if (typeof lat !== 'number' || typeof lon !== 'number' || !beides) continue;
  const treffer = KETTEN.find(([re]) => re.test(brand) || re.test(name));
  const kette = treffer ? treffer[1] : '';
  const raus = (grund) => { weg[grund] = (weg[grund] || 0) + 1; };
  if (!kette && KEIN_EINKAUF.test(beides)) { raus('kein Einkaufsladen'); continue; }
  if (kette === 'TopShop' || kette === 'Spar Express' || (kette && /tankstelle|rastst(ä|ae)tte/i.test(name))) { raus('Tankstellenshop'); continue; }
  if ((t.shop === 'country_store' || t.shop === 'agrarian') && kette !== 'Landi') { raus('Agrarhandel'); continue; }
  if (t.shop === 'convenience' && !kette && !/laden|lädeli|laedeli|märt|markt|market|épicerie|epicerie|alimentari|negozio|bottega|butia|lebensmittel|konsum|supermar|primo|vis.?à.?vis|bio/i.test(beides)) { raus('kleiner Laden ohne erkennbares Lebensmittel-Sortiment'); continue; }
  const id = `${(kette || name).toLowerCase()}|${Math.round(lat * 2000)}|${Math.round(lon * 2000)}`;
  if (seen.has(id)) continue;
  seen.add(id);
  rows.push([Math.round(lat * 1e5) / 1e5, Math.round(lon * 1e5) / 1e5, name || kette, kette, [s(t['addr:street']), s(t['addr:housenumber'])].filter(Boolean).join(' '), s(t['addr:city'])]);
}
// Gemeldete Schliessungen und doppelt eingetragene Filialen (gleiche Kette, keine 150 m auseinander) entfernen
const meter = (a, b) => Math.hypot((a[0] - b[0]) * 111000, (a[1] - b[1]) * 111000 * Math.cos(a[0] * Math.PI / 180));
let zu = [];
try { zu = JSON.parse(fs.readFileSync(new URL('./laeden-korrektur.json', import.meta.url), 'utf8')).geschlossen || []; } catch (e) { console.log('Keine Korrekturliste gefunden.'); }
const fertig = [];
for (const r of rows) {
  if (zu.some((z) => z.kette === r[3] && meter([z.lat, z.lon], r) < 150)) { weg['gemeldet geschlossen'] = (weg['gemeldet geschlossen'] || 0) + 1; continue; }
  const doppelt = r[3] && fertig.findIndex((f) => f[3] === r[3] && Math.abs(f[0] - r[0]) < 0.002 && meter(f, r) < 150);
  if (typeof doppelt === 'number' && doppelt >= 0) { weg.doppelt = (weg.doppelt || 0) + 1; if (!fertig[doppelt][4] && r[4]) fertig[doppelt] = r; continue; }
  fertig.push(r);
}
rows.length = 0; rows.push(...fertig);
console.log('Aussortiert:', JSON.stringify(weg));
if (rows.length < 3000) { console.error(`Nur ${rows.length} Läden: das ist zu wenig für die ganze Schweiz. Die alte Liste bleibt stehen.`); process.exit(1); }
rows.sort((a, b) => a[0] - b[0] || a[1] - b[1]);
fs.mkdirSync(out, { recursive: true });
const file = path.join(out, 'laeden-ch.json');
fs.writeFileSync(file, JSON.stringify({ stand: new Date().toISOString().slice(0, 10), quelle: 'OpenStreetMap-Mitwirkende, ODbL', felder: ['lat', 'lon', 'name', 'kette', 'strasse', 'ort'], laeden: rows }));
console.log(`${rows.length} Läden gespeichert in ${file} (${Math.round(fs.statSync(file).size / 1024)} KB)`);
