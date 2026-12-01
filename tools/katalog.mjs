// Liest das öffentliche Sortiment eines Händlers: Name, Marke, Menge, Preis, Bild, Kategorie.
// Regeln: nur Seiten, die der Händler selbst auflistet (Sitemap oder Aktionsseite), nur was dessen
// robots.txt erlaubt, eine Anfrage nach der anderen mit Pause, und Abbruch, sobald der Händler ablehnt.
// Aufruf: node tools/katalog.mjs <aldi|lidl|volg|ottos|landi|denner> [--limit N] [--debug N] [--out Ordner]
import { writeFileSync, mkdirSync, readFileSync, existsSync } from 'node:fs';
import { gunzipSync } from 'node:zlib';

const UA = 'KuehlschrankApp/0.3 (Prototyp, wöchentlicher Abruf; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const args = process.argv.slice(2);
const opt = (name, def) => { const i = args.indexOf(`--${name}`); return i >= 0 ? args[i + 1] : def; };
const shopId = args[0];
const LIMIT = parseInt(opt('limit', '0'), 10) || 0;
const DEBUG = parseInt(opt('debug', '0'), 10) || 0;
const OUT = opt('out', 'data');
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const today = new Date().toISOString().slice(0, 10);

const decode = (s) => String(s ?? '')
  .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
  .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16)))
  .replace(/&quot;/g, '"').replace(/&apos;|&#39;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&')
  .replace(/\s+/g, ' ').trim();
const meta = (html, key) => {
  const a = html.match(new RegExp(`<meta[^>]+(?:property|name)=["']${key}["'][^>]*content=["']([^"']*)["']`, 'i'));
  const b = a || html.match(new RegExp(`<meta[^>]+content=["']([^"']*)["'][^>]*(?:property|name)=["']${key}["']`, 'i'));
  return b ? decode(b[1]) : '';
};
// Alle JSON-LD-Einträge einer Seite, auch verschachtelte (@graph)
const ldAll = (html) => {
  const out = [];
  for (const m of html.matchAll(/<script[^>]*type=["']application\/ld\+json["'][^>]*>([\s\S]*?)<\/script>/gi)) {
    try {
      const stack = [JSON.parse(m[1])];
      while (stack.length) {
        const x = stack.pop();
        if (Array.isArray(x)) { stack.push(...x); continue; }
        if (!x || typeof x !== 'object') continue;
        if (Array.isArray(x['@graph'])) stack.push(...x['@graph']);
        out.push(x);
      }
    } catch (e) { /* kein gültiges JSON */ }
  }
  return out;
};
const isType = (x, t) => x['@type'] === t || (Array.isArray(x['@type']) && x['@type'].includes(t));
const ldProduct = (html) => ldAll(html).find((x) => isType(x, 'Product') && x.offers) || null;
const offerOf = (p) => (Array.isArray(p.offers) ? p.offers[0] : p.offers) || {};
const crumbsOf = (html) => {
  const b = ldAll(html).find((x) => isType(x, 'BreadcrumbList'));
  return ((b && b.itemListElement) || []).slice().sort((a, c) => a.position - c.position).map((c) => decode(c.name || (c.item && c.item.name)));
};
const imageOf = (p) => { const i = Array.isArray(p.image) ? p.image[0] : p.image; return typeof i === 'string' ? i : (i && typeof i.url === 'string' ? i.url : ''); };
const num = (v) => { const n = parseFloat(String(v).replace(',', '.')); return Number.isFinite(n) && n > 0 && n < 10000 ? Math.round(n * 100) / 100 : null; };
const textOf = (html) => decode(html.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>|<svg[\s\S]*?<\/svg>/gi, ' ').replace(/<[^>]+>/g, ' '));
// Mengenangabe am Ende eines Textes: «500 g», «6 x 1.5 l», «10 Stück»
const SIZE = /((?:\d+\s?[x×]\s?)?\d+(?:[.,]\d+)?\s?(?:kg|g|l|dl|cl|ml|Stück|Stk\.?|Rollen|Blatt|Paar|m)(?:\s?[x×]\s?\d+(?:[.,]\d+)?\s?(?:kg|g|l|dl|cl|ml))?)\s*$/i;

async function get(url) {
  const res = await fetch(url, { headers: { 'User-Agent': UA, 'Accept-Language': 'de-CH,de;q=0.9' }, redirect: 'follow', signal: AbortSignal.timeout(45000) });
  let buf = Buffer.from(await res.arrayBuffer());
  if (buf[0] === 0x1f && buf[1] === 0x8b) { try { buf = gunzipSync(buf); } catch (e) { /* kein gzip */ } }
  return { status: res.status, text: buf.toString('utf8') };
}
const locs = (xml) => Array.from(xml.matchAll(/<loc>\s*(?:<!\[CDATA\[)?\s*([^<\]\s]+)/g), (m) => m[1].trim().replace(/&amp;/g, '&'));
async function sitemap(url) { await wait(1200); const r = await get(url); if (r.status !== 200) throw new Error(`Sitemap ${url}: HTTP ${r.status}`); return locs(r.text); }

// Landi nummeriert seine Kategorien: 20… sind Getränke, 21… Lebensmittel
const LANDI_FOOD = /_(?:20|21)\d+$/;

const SHOPS = {
  aldi: {
    name: 'Aldi', host: 'https://www.aldi-suisse.ch', minFresh: 2000,
    urls: async () => (await sitemap('https://www.aldi-suisse.ch/de/sitemap_products.xml')).filter((u) => u.includes('/de/produkt/')),
    parse(html) {
      const p = ldProduct(html);
      if (!p) return null;
      const crumbs = crumbsOf(html);
      const price = num(offerOf(p).price);
      // Die Menge steht im sichtbaren Text vor dem Preis: «Blattspinat 750 g (CHF 3.99/1 kg) CHF 2.99 inkl. MwSt.»
      // Zwischen Preis und «inkl. MwSt.» kann eine Fussnote oder ein alter Preis stehen: «CHF 5.39 ² CHF 8.99 inkl. MwSt.»
      const text = textOf(html), from = Math.max(0, text.indexOf('Startseite'));
      const at = price ? text.indexOf(`CHF ${price.toFixed(2)}`, from) : -1;
      const before = at >= 0 ? text.slice(Math.max(0, at - 140), at).replace(/\(CHF[^)]*\)/g, '').replace(/\([^)]*$/, '').trim() : '';
      const brand = decode(p.brand && p.brand.name);
      return { n: decode(p.name), b: brand === 'ALDI' ? '' : brand, p: price, i: imageOf(p), k: crumbs.length > 3 ? crumbs[2] : '', m: (before.match(SIZE) || [])[1] || '' };
    },
  },
  lidl: {
    name: 'Lidl', host: 'https://sortiment.lidl.ch', minFresh: 2000,
    urls: async () => (await sitemap('https://sortiment.lidl.ch/sitemaps/de.xml')).filter((u) => u.includes('/catalog/product/view/')),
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
  volg: {
    name: 'Volg', host: 'https://www.volgshop.ch', minFresh: 400,
    urls: async () => {
      const kids = (await sitemap('https://www.volgshop.ch/sitemap_index.xml')).filter((u) => /product-sitemap\d*\.xml/.test(u));
      const out = [];
      for (const k of kids) out.push(...(await sitemap(k)).filter((u) => u.includes('/product/')));
      return out;
    },
    parse(html) {
      const p = ldProduct(html);
      if (!p) return null;
      const name = decode(p.name).replace(/\s*[-–|]\s*Volg online Shop\s*$/i, '');
      return { n: name, b: '', p: num(offerOf(p).price), i: meta(html, 'og:image') || imageOf(p), k: decode(decode(p.category)).split('>')[0].trim(), m: '' };
    },
  },
  ottos: {
    name: "Otto's", host: 'https://www.ottos.ch', minFresh: 1200,
    urls: async () => {
      const kids = (await sitemap('https://www.ottos.ch/sitemap.xml')).filter((u) => /Product-de-/.test(u));
      const seen = new Set(), out = [];
      for (const k of kids) for (const u of await sitemap(k)) {
        const m = u.match(/\/de\/supermarkt-weine\/(?:lebensmittel|getraenke|bier)\/.*\/p\/(\w+)$/);
        if (m && !seen.has(m[1])) { seen.add(m[1]); out.push(u); }
      }
      return out;
    },
    parse(html) {
      const p = ldProduct(html);
      if (!p) return null;
      const o = offerOf(p);
      if (/outofstock/i.test(String(o.availability))) return { skip: true };
      const crumbs = crumbsOf(html);
      return { n: decode(p.name), b: '', p: num(o.price), i: imageOf(p), k: crumbs.length > 4 ? crumbs[3] : crumbs[2] || '', m: '' };
    },
  },
  landi: {
    name: 'Landi', host: 'https://www.landi.ch', minFresh: 300,
    urls: async () => {
      const all = (await sitemap('https://www.landi.ch/de/sitemap.xml')).filter((u) => /\/shop\/[^/]+_\d+\/[^/]+_\d+$/.test(u));
      return all.filter((u) => LANDI_FOOD.test(u.split('/')[4]));
    },
    parse(html) {
      const p = ldProduct(html);
      if (!p) return null;
      // Beschreibung der Seite: «Getränke, Spirituosen, Spirituosen Geschenkartikel. CHF 32.10»
      const cats = meta(html, 'description').split('. CHF')[0].split(',').map((x) => x.trim()).filter(Boolean);
      return { n: decode(p.name), b: decode(typeof p.brand === 'object' ? p.brand && p.brand.name : p.brand), p: num(offerOf(p).price), i: imageOf(p), k: [cats[1], cats[0]].find((c) => c && c.length <= 45 && !c.includes('.')) || '', m: '' };
    },
  },
  denner: {
    name: 'Denner', host: 'https://www.denner.ch', minFresh: 30, aktion: true,
    // Denner zeigt online nur die Wochenaktionen: Übersichtsseiten lesen, dann jede Produktseite
    urls: async () => {
      const seen = new Set(), out = [];
      for (const page of ['https://www.denner.ch/de/aktionen/aktuelle-aktionen', 'https://www.denner.ch/de/aktionen/aktionen-ab-donnerstag']) {
        await wait(1200);
        const r = await get(page);
        if (r.status !== 200) continue;
        for (const m of r.text.matchAll(/href="(\/de\/aktionen\/[^"?]*~p(\d+))[^"]*"/g)) if (!seen.has(m[2])) { seen.add(m[2]); out.push(`https://www.denner.ch${m[1]}`); }
      }
      return out;
    },
    parse(html) {
      const p = ldProduct(html);
      const text = textOf(html);
      const title = decode(p && p.name) || meta(html, 'og:title').replace(/\s*\|\s*Denner\s*$/i, '');
      // Sichtbarer Text: «27% 6.95 statt 9.60 Danone Actimel Joghurtdrink Erdbeere probiotisch, 12 x 100 g»
      const m = text.match(/(\d+\.\d{2})\s+statt\s+(\d+\.\d{2})/);
      const price = num(p ? offerOf(p).price : m && m[1]) || num(m && m[1]);
      const img = (p && imageOf(p)) || meta(html, 'og:image');
      const size = decode(p && p.description);
      // Bei «per 100 g» passt der hinterlegte Preis nicht immer zur Angabe: solche Einträge lieber weglassen
      if (/per 100 ?g/i.test(size) && price > 15) return { skip: true };
      return { n: title, b: '', p: price, i: /og-image\.png$/.test(img) ? '' : img, k: 'Aktion', m: size.length <= 60 ? size : '', s: m && num(m[1]) === price ? num(m[2]) : null };
    },
  },
};

const shop = SHOPS[shopId];
if (!shop) { console.error('Händler fehlt. Erlaubt: ' + Object.keys(SHOPS).join(', ')); process.exit(2); }

// Schon heute vollständig geladen? Dann den Händler nicht noch einmal belasten.
const existing = `data/katalog-${shopId}.json`;
if (!LIMIT && OUT !== 'data' && existsSync(existing)) {
  try { const old = JSON.parse(readFileSync(existing, 'utf8')); if (old.stand === today && old.produkte.length >= shop.minFresh) { console.log(`${shop.name}: heute schon geladen (${old.produkte.length} Produkte). Übersprungen.`); process.exit(0); } } catch (e) { /* alte Datei unlesbar: neu laden */ }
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

mkdirSync(OUT, { recursive: true });
const allowed = await robotsCheck();
const ONLY = opt('only', '');
let urls = ONLY ? ONLY.split(',') : await shop.urls();
const total = urls.length;
const blocked = urls.filter((u) => !allowed(u)).length;
urls = urls.filter(allowed);
if (LIMIT && urls.length > LIMIT) { const step = urls.length / LIMIT; urls = Array.from({ length: LIMIT }, (_, i) => urls[Math.floor(i * step)]); }
console.log(`${shop.name}: ${total} Produktseiten gefunden, ${blocked} laut robots.txt gesperrt, ${urls.length} werden gelesen.`);
if (!urls.length) { console.error('Keine Produktseiten gefunden. Abbruch, es wird nichts überschrieben.'); process.exit(1); }

const items = [], seen = new Set();
let fails = 0, streak = 0, done = 0, skipped = 0;
for (const url of urls) {
  await wait(700 + Math.floor(Math.random() * 300));
  done++;
  try {
    const r = await get(url);
    if (r.status === 403 || r.status === 429) { streak += 3; fails++; console.log(`HTTP ${r.status}: ${url}`); }
    else if (r.status !== 200) { fails++; streak++; }
    else {
      const p = shop.parse(r.text);
      if (done <= DEBUG) writeFileSync(`${OUT}/debug-${shopId}-${done}.txt`, `${url}\n${JSON.stringify(p)}\n\n` + Array.from(r.text.matchAll(/<meta[^>]+>/gi), (m) => m[0]).join('\n').slice(0, 3000) + '\n\n' + JSON.stringify(ldAll(r.text)).slice(0, 3000) + '\n\n' + textOf(r.text).slice(0, 7000));
      if (p && p.skip) { skipped++; streak = 0; }
      else if (p && p.n && p.p) {
        streak = 0;
        const key = `${p.n}|${p.b}|${p.p}`;
        if (!seen.has(key)) { seen.add(key); items.push({ ...p, u: url }); }
      } else { fails++; }
    }
  } catch (e) { fails++; streak++; }
  if (streak >= 12) { console.error('Der Händler lehnt ab oder antwortet nicht mehr. Abbruch, es wird nichts überschrieben.'); process.exit(1); }
  if (done % 100 === 0) console.log(`${done}/${urls.length} gelesen, ${items.length} Produkte, ${fails} ohne Ergebnis`);
}
if (items.length < (urls.length - skipped) * 0.5) { console.error(`Nur ${items.length} von ${urls.length} Seiten lesbar. Abbruch, es wird nichts überschrieben.`); process.exit(1); }
const ip = commonPrefix(items.map((x) => x.i || '').filter(Boolean)), up = commonPrefix(items.map((x) => x.u));
const out = {
  stand: today, haendler: shop.name, quelle: shop.host, ip, up,
  produkte: items.sort((a, b) => a.n.localeCompare(b.n, 'de')).map((x) => {
    const o = { n: x.n, p: x.p };
    if (x.b) o.b = x.b;
    if (x.m) o.m = x.m;
    if (x.k) o.k = x.k;
    if (x.s) o.s = x.s;
    if (x.i && ip && x.i.startsWith(ip)) o.i = x.i.slice(ip.length); else if (x.i) o.i = x.i;
    o.u = x.u.slice(up.length);
    return o;
  }),
};
if (shop.aktion) out.aktion = true;
writeFileSync(`${OUT}/katalog-${shopId}.json`, JSON.stringify(out));
console.log(`${shop.name}: ${items.length} Produkte gespeichert, ${skipped} nicht lieferbar übersprungen, ${fails} Seiten ohne Ergebnis.`);
