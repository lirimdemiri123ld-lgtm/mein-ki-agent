// Holt alle in CHF gemeldeten Preise von Open Prices (Open Food Facts) und verdichtet sie pro Produkt.
import { writeFileSync, mkdirSync } from 'node:fs';
const UA = 'KuehlschrankApp/0.1 (Prototyp; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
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
stat.produkte = Object.keys(out.produkte).length;
stat.mitName = Object.values(out.produkte).filter((e) => e.n).length;
if (stat.behalten < 500) { console.error(`Nur ${stat.behalten} Preise erhalten. Abbruch, es wird nichts überschrieben.`); process.exit(1); }
mkdirSync(OUT, { recursive: true });
writeFileSync(`${OUT}/open-prices-ch.json`, JSON.stringify(out));
console.log(JSON.stringify(stat));
