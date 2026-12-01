// Liest das öffentliche Sortiment eines Händlers: Name, Marke, Preis, Bild, Kategorie.
// Regeln: nur Seiten aus der Sitemap des Händlers, nur was dessen robots.txt erlaubt,
// eine Anfrage nach der anderen mit Pause, und Abbruch, sobald der Händler ablehnt.
// Aufruf: node tools/katalog.mjs <aldi|lidl> [--limit N] [--debug N] [--out Ordner]
import { writeFileSync, mkdirSync } from 'node:fs';

const UA = 'KuehlschrankApp/0.2 (Prototyp, wöchentlicher Abruf; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const args = process.argv.slice(2);
const opt = (name, def) => { const i = args.indexOf(`--${name}`); return i >= 0 ? args[i + 1] : def; };
const shopId = args[0];
const LIMIT = parseInt(opt('limit', '0'), 10) || 0;
const DEBUG = parseInt(opt('debug', '0'), 10) || 0;
const OUT = opt('out', 'data');
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

const decode = (s) => String(s || '')
  .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
  .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16)))
  .replace(/&quot;/g, '"').replace(/&apos;|&#39;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&')
  .replace(/\s+/g, ' ').trim();
const meta = (html, key) => {
  const a = html.match(new RegExp(`<meta[^>]+(?:property|name)=["']${key}["'][^>]*content=["']([^"']*)["']`, 'i'));
  const b = a || html.match(new RegExp(`<meta[^>]+content=["']([^"']*)["'][^>]*(?:property|name)=["']${key}["']`, 'i'));
  return b ? decode(b[1]) : '';
};
const ldBlocks = (html) => {
  const out = [];
  for (const m of html.matchAll(/<script[^>]*type=["']application\/ld\+json["'][^>]*>([\s\S]*?)<\/script>/gi)) {
    try { const j = JSON.parse(m[1]); out.push(...(Array.isArray(j) ? j : [j])); } catch (e) { /* kein gültiges JSON */ }
  }
  return out;
};
const num = (v) => { const n = parseFloat(String(v).replace(',', '.')); return Number.isFinite(n) && n > 0 && n < 10000 ? Math.round(n * 100) / 100 : null; };
const textOf = (html) => decode(html.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>|<svg[\s\S]*?<\/svg>/gi, ' ').replace(/<[^>]+>/g, ' '));
// Mengenangabe wie «500 g», «6 x 1.5 l», «10 Stück»
const SIZE = /((?:\d+\s?[x×]\s?)?\d+(?:[.,]\d+)?\s?(?:kg|g|l|dl|cl|ml|Stück|Stk\.?|Rollen|Blatt|Paar|m)(?:\s?[x×]\s?\d+(?:[.,]\d+)?\s?(?:kg|g|l|dl|cl|ml))?)\s*$/i;

const SHOPS = {
  aldi: {
    name: 'Aldi', host: 'https://www.aldi-suisse.ch', sitemap: 'https://www.aldi-suisse.ch/de/sitemap_products.xml',
    pick: (u) => u.includes('/de/produkt/'),
    parse(html) {
      const ld = ldBlocks(html);
      const p = ld.find((x) => x['@type'] === 'Product');
      if (!p || !p.offers) return null;
      const crumbs = (ld.find((x) => x['@type'] === 'BreadcrumbList') || {}).itemListElement || [];
      const cat = crumbs.filter((c) => c.position >= 3 && c.position < crumbs.length).map((c) => decode(c.name));
      const price = num(p.offers.price);
      // Die Menge steht im sichtbaren Text direkt vor dem Preis: «Blattspinat 750 g (CHF 3.99/1 kg) CHF 2.99 inkl. MwSt.»
      const text = textOf(html), at = price ? text.indexOf(`CHF ${price.toFixed(2)} inkl. MwSt.`) : -1;
      const before = at >= 0 ? text.slice(Math.max(0, at - 140), at).replace(/\(CHF[^)]*\)/g, '').trim() : '';
      const size = (before.match(SIZE) || [])[1] || '';
      const brand = decode(p.brand && p.brand.name);
      return { n: decode(p.name), b: brand === 'ALDI' ? '' : brand, p: price, i: Array.isArray(p.image) ? p.image[0] : p.image, k: cat[0] || '', m: size };
    },
  },
  lidl: {
    name: 'Lidl', host: 'https://sortiment.lidl.ch', sitemap: 'https://sortiment.lidl.ch/sitemaps/de.xml',
    pick: (u) => u.includes('/catalog/product/view/'),
    parse(html) {
      const price = num(meta(html, 'product:price:amount'));
      const title = (meta(html, 'og:title') || decode((html.match(/<title[^>]*>([^<]*)/i) || [])[1])).replace(/\s*\|\s*Lidl Schweiz\s*$/i, '');
      if (!price || !title) return null;
      // Sichtbarer Text: «11 . 95 * CHF pro 6x0,5l | 1L = 3.98 CHF Auf die Merkliste Feldschlösschen Alle Produkte»
      const text = textOf(html);
      const size = (text.match(/CHF pro ([^|]{1,28}?)(?: \||\s+Auf die Merkliste)/) || [])[1] || '';
      const brand = (text.match(/Auf die Merkliste (.{1,40}?) Alle Produkte/) || [])[1] || '';
      const img = meta(html, 'og:image');
      return { n: title, b: brand, p: price, i: /\/placeholder\//.test(img) ? '' : img, k: '', m: size.trim() };
    },
  },
};

const shop = SHOPS[shopId];
if (!shop) { console.error('Händler fehlt. Erlaubt: ' + Object.keys(SHOPS).join(', ')); process.exit(2); }

async function get(url) {
  const res = await fetch(url, { headers: { 'User-Agent': UA, 'Accept-Language': 'de-CH,de;q=0.9' }, redirect: 'follow', signal: AbortSignal.timeout(45000) });
  return { status: res.status, text: await res.text() };
}
// robots.txt: Regeln der Gruppe «*»; die längste passende Regel gilt
async function robotsCheck() {
  const r = await get(`${shop.host}/robots.txt`);
  if (r.status !== 200 || /<html/i.test(r.text.slice(0, 500))) throw new Error(`robots.txt nicht lesbar (HTTP ${r.status}). Ohne Regeln wird nichts abgerufen.`);
  const rules = [];
  let mine = false, lastWasAgent = false;
  for (const raw of r.text.split(/\r?\n/)) {
    const line = raw.replace(/#.*/, '').trim();
    const m = line.match(/^([a-z-]+)\s*:\s*(.*)$/i);
    if (!m) continue;
    const key = m[1].toLowerCase(), val = m[2].trim();
    if (key === 'user-agent') { mine = lastWasAgent ? (mine || val === '*') : val === '*'; lastWasAgent = true; continue; }
    lastWasAgent = false;
    if (mine && (key === 'allow' || key === 'disallow') && val) rules.push({ allow: key === 'allow', val });
  }
  const toRe = (v) => new RegExp('^' + v.replace(/[.+?^${}()|[\]\\]/g, '\\$&').replace(/\*/g, '.*').replace(/\\\$$/, '$'));
  return (url) => {
    const u = new URL(url), path = u.pathname + u.search;
    let best = null;
    for (const rule of rules) if (toRe(rule.val).test(path) && (!best || rule.val.length > best.val.length || (rule.val.length === best.val.length && rule.allow))) best = rule;
    return !best || best.allow;
  };
}
const commonPrefix = (list) => { if (!list.length) return ''; let p = list[0]; for (const s of list) { while (p && !s.startsWith(p)) p = p.slice(0, -1); if (!p) break; } return p.slice(0, p.lastIndexOf('/') + 1); };

const allowed = await robotsCheck();
if (!allowed(shop.sitemap)) throw new Error('Sitemap ist laut robots.txt gesperrt.');
await wait(1500);
const sm = await get(shop.sitemap);
if (sm.status !== 200) throw new Error(`Sitemap: HTTP ${sm.status}`);
let urls = Array.from(sm.text.matchAll(/<loc>\s*(?:<!\[CDATA\[)?([^<\]]+)/g), (m) => m[1].trim()).filter(shop.pick);
const total = urls.length;
const blocked = urls.filter((u) => !allowed(u)).length;
urls = urls.filter(allowed);
if (LIMIT && urls.length > LIMIT) { const step = urls.length / LIMIT; urls = Array.from({ length: LIMIT }, (_, i) => urls[Math.floor(i * step)]); }
console.log(`${shop.name}: ${total} Produktseiten in der Sitemap, ${blocked} laut robots.txt gesperrt, ${urls.length} werden gelesen.`);

mkdirSync(OUT, { recursive: true });
const items = [], seen = new Set();
let fails = 0, streak = 0, done = 0;
for (const url of urls) {
  await wait(700 + Math.floor(Math.random() * 300));
  done++;
  try {
    const r = await get(url);
    if (r.status === 403 || r.status === 429) { streak += 3; fails++; console.log(`HTTP ${r.status}: ${url}`); }
    else if (r.status !== 200) { fails++; streak++; }
    else {
      const p = shop.parse(r.text);
      if (done <= DEBUG) writeFileSync(`${OUT}/debug-${shopId}-${done}.txt`, `${url}\n${JSON.stringify(p)}\n\n` + Array.from(r.text.matchAll(/<meta[^>]+>/gi), (m) => m[0]).join('\n').slice(0, 5000) + '\n\n' + textOf(r.text).slice(0, 9000));
      if (p && p.n && p.p) {
        streak = 0;
        const key = `${p.n}|${p.b}|${p.p}`;
        if (!seen.has(key)) { seen.add(key); items.push({ ...p, u: url }); }
      } else { fails++; }
    }
  } catch (e) { fails++; streak++; }
  if (streak >= 12) { console.error('Der Händler lehnt ab oder antwortet nicht mehr. Abbruch, es wird nichts überschrieben.'); process.exit(1); }
  if (done % 100 === 0) console.log(`${done}/${urls.length} gelesen, ${items.length} Produkte, ${fails} ohne Ergebnis`);
}
if (items.length < urls.length * 0.5) { console.error(`Nur ${items.length} von ${urls.length} Seiten lesbar. Abbruch, es wird nichts überschrieben.`); process.exit(1); }
const ip = commonPrefix(items.map((x) => x.i || '').filter(Boolean)), up = commonPrefix(items.map((x) => x.u));
const out = {
  stand: new Date().toISOString().slice(0, 10), haendler: shop.name, quelle: shop.sitemap, ip, up,
  produkte: items.sort((a, b) => a.n.localeCompare(b.n, 'de')).map((x) => {
    const o = { n: x.n, p: x.p };
    if (x.b) o.b = x.b;
    if (x.m) o.m = x.m;
    if (x.k) o.k = x.k;
    if (x.i && ip && x.i.startsWith(ip)) o.i = x.i.slice(ip.length); else if (x.i) o.i = x.i;
    o.u = x.u.slice(up.length);
    return o;
  }),
};
writeFileSync(`${OUT}/katalog-${shopId}.json`, JSON.stringify(out));
console.log(`${shop.name}: ${items.length} Produkte gespeichert, ${fails} Seiten ohne Ergebnis.`);
