// Holt alle in CHF gemeldeten Preise von Open Prices (Open Food Facts) und verdichtet sie pro Produkt.
import { writeFileSync, mkdirSync, readFileSync } from 'node:fs';
const UA = 'KuehlschrankApp/0.3 (Prototyp; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const args = process.argv.slice(2);
const OUT = args.includes('--out') ? args[args.indexOf('--out') + 1] : 'data';
const all = [];
for (let page = 1; page <= 40; page++) {
  const res = await fetch(`https://prices.openfoodfacts.org/api/v1/prices?currency=CHF&size=100&page=${page}&order_by=-date`, { headers: { 'User-Agent': UA } });
  if (!res.ok) throw new Error(`Seite ${page}: HTTP ${res.status}`);
  const j = await res.json();
  all.push(...j.items);
  console.log(`Seite ${page}/${j.pages}: ${j.items.length} Preise`);
  if (page >= j.pages) break;
  await wait(1500);
}
const out = { stand: new Date().toISOString().slice(0, 10), quelle: 'Open Prices (Open Food Facts), ODbL', produkte: {} };
const stat = { total: all.length, behalten: 0, laender: {}, laeden: {}, typen: {} };
for (const it of all) {
  const loc = it.location || {};
  stat.typen[it.type] = (stat.typen[it.type] || 0) + 1;
  stat.laender[loc.osm_address_country_code || '?'] = (stat.laender[loc.osm_address_country_code || '?'] || 0) + 1;
  if (it.type !== 'PRODUCT' || !it.product_code || typeof it.price !== 'number') continue;
  if (!['CH', 'LI'].includes(loc.osm_address_country_code)) continue;
  const p = it.product || {};
  const shop = loc.osm_brand || loc.osm_name || '';
  stat.laeden[shop] = (stat.laeden[shop] || 0) + 1;
  const e = (out.produkte[it.product_code] ||= { n: (p.product_name || it.product_name || '').trim(), b: (p.brands || '').trim(), q: (p.quantity || '').trim(), i: p.image_url || '', a: [] });
  e.a.push({ l: shop, o: loc.osm_address_city || '', p: it.price, d: it.date, r: it.price_is_discounted ? 1 : 0 });
  stat.behalten++;
}
// Bilder, Namen und Mengen aus Open Food Facts nachtragen: Open Prices liefert das Bild meist nicht mit.
// Was die letzte Datei schon weiss, wird übernommen; nachgefragt wird höchstens alle 28 Tage pro Produkt.
let old = {};
try { old = JSON.parse(readFileSync('data/open-prices-ch.json', 'utf8')).produkte || {}; } catch (e) { /* erste Ausführung */ }
const today = out.stand, fresh = (d) => d && (Date.parse(today) - Date.parse(d)) / 864e5 < 28;
const need = [];
for (const [code, e] of Object.entries(out.produkte)) {
  const o = old[code] || {};
  if (!e.i && o.i) e.i = o.i;
  if (!e.n && o.n) e.n = o.n;
  if (!e.b && o.b) e.b = o.b;
  if (!e.q && o.q) e.q = o.q;
  if (o.x) e.x = o.x;
  if ((!e.i || !e.n) && !fresh(e.x) && /^\d{8,14}$/.test(code)) need.push(code);
}
console.log(`Open Food Facts: ${need.length} Produkte ohne Bild oder Namen werden nachgefragt`);
let filled = 0, pause = 650;
for (const [k, code] of need.entries()) {
  await wait(pause);
  const e = out.produkte[code];
  try {
    const res = await fetch(`https://world.openfoodfacts.org/api/v2/product/${code}.json?lc=de&fields=product_name,product_name_de,product_name_fr,brands,quantity,image_front_small_url,image_front_url,image_small_url,image_url`, { headers: { 'User-Agent': UA } });
    if (res.status === 429 || res.status >= 500) { pause = Math.min(4000, pause * 2); await wait(15000); continue; }
    const p = (await res.json()).product;
    e.x = today;
    if (!p) continue;
    const img = p.image_front_small_url || p.image_small_url || p.image_front_url || p.image_url || '';
    if (!e.i && /^https:\/\//.test(img)) { e.i = img; filled++; }
    if (!e.n) e.n = String(p.product_name_de || p.product_name || p.product_name_fr || '').trim();
    if (!e.b) e.b = String(p.brands || '').trim();
    if (!e.q) e.q = String(p.quantity || '').trim();
  } catch (err) { /* Netzfehler: beim nächsten Lauf wieder */ }
  if ((k + 1) % 100 === 0) console.log(`${k + 1}/${need.length} nachgefragt, ${filled} Bilder gefunden`);
}
stat.bilderNeu = filled;
stat.mitBild = Object.values(out.produkte).filter((e) => e.i).length;
stat.produkte = Object.keys(out.produkte).length;
stat.mitName = Object.values(out.produkte).filter((e) => e.n).length;
if (stat.behalten < 500) { console.error(`Nur ${stat.behalten} Preise erhalten. Abbruch, es wird nichts überschrieben.`); process.exit(1); }
mkdirSync(OUT, { recursive: true });
writeFileSync(`${OUT}/open-prices-ch.json`, JSON.stringify(out));
console.log(JSON.stringify(stat));
