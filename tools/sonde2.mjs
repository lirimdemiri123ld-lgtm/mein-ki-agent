// Sonde: Welche weiteren Schweizer Läden zeigen ihr Sortiment öffentlich und erlauben das Lesen?
// Pro Laden: robots.txt, Sitemap, zwei bis drei Produktseiten. Wenige Abrufe, mit Pause.
import { writeFileSync, mkdirSync } from 'node:fs';
import { gunzipSync } from 'node:zlib';
const UA = 'KuehlschrankApp/0.2 (Prototyp; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
async function get(url) {
  await wait(1500);
  try {
    const res = await fetch(url, { headers: { 'User-Agent': UA, 'Accept-Language': 'de-CH,de;q=0.9' }, redirect: 'follow', signal: AbortSignal.timeout(40000) });
    let buf = Buffer.from(await res.arrayBuffer());
    if (buf[0] === 0x1f && buf[1] === 0x8b) { try { buf = gunzipSync(buf); } catch (e) { /* kein gzip */ } }
    return { status: res.status, url: res.url, text: buf.toString('utf8') };
  } catch (e) { return { status: 0, url, text: '', error: String(e).slice(0, 120) }; }
}
const locs = (xml) => Array.from(xml.matchAll(/<loc>\s*(?:<!\[CDATA\[)?\s*([^<\]\s]+)/g), (m) => m[1].trim().replace(/&amp;/g, '&'));
const segStats = (urls) => {
  const c = {};
  for (const u of urls) { try { const p = new URL(u).pathname.split('/').filter(Boolean); const k = '/' + p.slice(0, 2).join('/'); c[k] = (c[k] || 0) + 1; } catch (e) { /* ungültig */ } }
  return Object.fromEntries(Object.entries(c).sort((a, b) => b[1] - a[1]).slice(0, 10));
};
function products(html) {
  const out = [];
  for (const m of html.matchAll(/<script[^>]*type=["']application\/ld\+json["'][^>]*>([\s\S]*?)<\/script>/gi)) {
    try {
      const j = JSON.parse(m[1]);
      const stack = Array.isArray(j) ? [...j] : [j];
      while (stack.length) {
        const x = stack.pop();
        if (!x || typeof x !== 'object') continue;
        if (Array.isArray(x['@graph'])) stack.push(...x['@graph']);
        const t = x['@type'];
        if (t === 'Product' || (Array.isArray(t) && t.includes('Product'))) out.push(x);
      }
    } catch (e) { /* kein JSON */ }
  }
  return out;
}
const brief = (p) => {
  const o = Array.isArray(p.offers) ? p.offers[0] : p.offers || {};
  return {
    name: String(p.name || '').slice(0, 70), brand: typeof p.brand === 'object' ? (p.brand && p.brand.name) : p.brand,
    price: o.price ?? o.lowPrice ?? (o.priceSpecification && o.priceSpecification.price), currency: o.priceCurrency,
    gtin: p.gtin13 || p.gtin || p.gtin12 || p.gtin8 || p.gtin14 || '', sku: p.sku || '', image: String(Array.isArray(p.image) ? p.image[0] : (p.image && p.image.url) || p.image || '').slice(0, 160),
    size: p.size || p.weight || '', category: p.category || '',
  };
};
const SHOPS = ['volgshop.ch', 'volg.ch', 'farmy.ch', 'spar.ch', 'ottos.ch', 'landi.ch', 'brack.ch', 'galaxus.ch', 'aligro.ch', 'manor.ch', 'globus.ch', 'mueller.ch', 'rossmann.ch', 'migrolino.ch', 'alnatura.ch', 'topcc.ch', 'stash.ch', 'denner.ch'];
const PRODUCTISH = /\/p\/|\/pd\/|product|produkt|artikel|\/item|-p\d|\/\d{5,}|-\d{5,}/i;

async function probe(domain) {
  const host = `https://www.${domain}`;
  const r = { host };
  const rb = await get(`${host}/robots.txt`);
  r.robots = { status: rb.status, final: rb.url, html: /<html|<!doctype/i.test(rb.text.slice(0, 400)), error: rb.error || '' };
  if (rb.status !== 200 || r.robots.html) { r.verdict = 'robots.txt nicht lesbar oder abgewiesen'; return r; }
  const lines = rb.text.split(/\r?\n/).map((l) => l.replace(/#.*/, '').trim()).filter(Boolean);
  let mine = false, last = false; const dis = [];
  for (const l of lines) {
    const m = l.match(/^([a-z-]+)\s*:\s*(.*)$/i); if (!m) continue;
    const k = m[1].toLowerCase(), v = m[2].trim();
    if (k === 'user-agent') { mine = last ? (mine || v === '*') : v === '*'; last = true; continue; }
    last = false;
    if (mine && k === 'disallow' && v) dis.push(v);
  }
  r.robots.disallowAll = dis.includes('/');
  r.robots.disallow = dis.slice(0, 25);
  if (r.robots.disallowAll) { r.verdict = 'robots.txt sperrt alles'; return r; }
  const base = new URL(rb.url).origin;
  let maps = lines.filter((l) => /^sitemap\s*:/i.test(l)).map((l) => l.replace(/^sitemap\s*:\s*/i, ''));
  if (!maps.length) maps = [`${base}/sitemap.xml`];
  r.sitemaps = maps.slice(0, 8);
  r.maps = [];
  let urls = [];
  const queue = maps.filter((u) => /de|product|produkt|sitemap/i.test(u)).slice(0, 2);
  let fetched = 0;
  while (queue.length && fetched < 5) {
    const u = queue.shift(); fetched++;
    const res = await get(u);
    const l = locs(res.text), isIndex = /<sitemapindex/i.test(res.text);
    r.maps.push({ url: u, status: res.status, index: isIndex, count: l.length, sample: l.slice(0, 4), segs: isIndex ? undefined : segStats(l) });
    if (isIndex) {
      const kids = l.filter((x) => /product|produkt|artikel|pdp|item/i.test(x));
      const de = (kids.length ? kids : l).filter((x) => !/[/_.-](fr|it|en)[/_.-]/i.test(x));
      queue.unshift(...(de.length ? de : kids.length ? kids : l).slice(0, 2));
    } else urls.push(...l);
  }
  const cand = urls.filter((u) => PRODUCTISH.test(u));
  r.urls = urls.length; r.candidates = cand.length;
  const pool = cand.length ? cand : urls;
  const chosen = [pool[Math.floor(pool.length * 0.2)], pool[Math.floor(pool.length * 0.5)], pool[Math.floor(pool.length * 0.8)]].filter(Boolean);
  r.pages = [];
  for (const u of [...new Set(chosen)]) {
    const p = await get(u);
    const prods = products(p.text);
    r.pages.push({ url: u, status: p.status, size: p.text.length, products: prods.slice(0, 2).map(brief), ogImage: (p.text.match(/<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)/i) || [])[1] || '', priceMeta: (p.text.match(/<meta[^>]+product:price:amount[^>]*>/i) || [])[0] || '', title: (p.text.match(/<title[^>]*>([^<]{0,90})/i) || [])[1] || '', error: p.error || '' });
  }
  const ok = r.pages.filter((p) => p.products.some((x) => x.name && x.price));
  r.verdict = ok.length ? `Produktseiten mit Preis lesbar (${ok.length} von ${r.pages.length})` : 'keine Produktdaten mit Preis gefunden';
  return r;
}
const results = await Promise.all(SHOPS.map(async (d) => [d, await probe(d).catch((e) => ({ verdict: 'Fehler: ' + String(e).slice(0, 100) }))]));
const report = Object.fromEntries(results);
mkdirSync('out', { recursive: true });
writeFileSync('out/sonde2.json', JSON.stringify(report, null, 1));
for (const [d, r] of results) console.log(d.padEnd(14), r.verdict, '| URLs', r.urls ?? '-', '| Kandidaten', r.candidates ?? '-');
