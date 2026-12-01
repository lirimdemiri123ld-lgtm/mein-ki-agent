// Sonde: Wie sind die öffentlichen Produktseiten der Händler aufgebaut?
// Liest nur, was robots.txt erlaubt: Sitemaps und einzelne Produktseiten. Wenige Abrufe, mit Pause.
import { writeFileSync, mkdirSync } from 'node:fs';
const UA = 'KuehlschrankApp/0.1 (Prototyp; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
async function get(url) {
  await wait(2000);
  try {
    const res = await fetch(url, { headers: { 'User-Agent': UA, 'Accept-Language': 'de-CH,de;q=0.9' }, redirect: 'follow', signal: AbortSignal.timeout(40000) });
    const text = await res.text();
    return { status: res.status, url: res.url, type: res.headers.get('content-type') || '', text };
  } catch (e) { return { status: 0, url, type: '', text: '', error: String(e) }; }
}
const locs = (xml) => Array.from(xml.matchAll(/<loc>\s*(?:<!\[CDATA\[)?([^<\]]+)/g), (m) => m[1].trim());
const segStats = (urls) => {
  const c = {};
  for (const u of urls) { try { const p = new URL(u).pathname.split('/').filter(Boolean); const k = '/' + p.slice(0, 2).join('/'); c[k] = (c[k] || 0) + 1; } catch (e) { /* ungültige Adresse */ } }
  return Object.fromEntries(Object.entries(c).sort((a, b) => b[1] - a[1]).slice(0, 25));
};
function ld(html) {
  const out = [];
  for (const m of html.matchAll(/<script[^>]*type=["']application\/ld\+json["'][^>]*>([\s\S]*?)<\/script>/gi)) out.push(m[1].trim().slice(0, 3500));
  return out;
}
const hints = (html) => ({
  next: html.includes('__NEXT_DATA__'), nuxt: html.includes('__NUXT__'), og_image: (html.match(/<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)/i) || [])[1] || '',
  price_meta: (html.match(/<meta[^>]+(?:product:price:amount|itemprop=["']price["'])[^>]*>/i) || [])[0] || '',
  gtin: (html.match(/"gtin(?:13|8)?"\s*:\s*"?(\d{8,14})/i) || [])[1] || '', title: (html.match(/<title[^>]*>([^<]*)/i) || [])[1] || '', size: html.length,
});
const shops = {
  aldi: { maps: ['https://www.aldi-suisse.ch/de/sitemap_products.xml'], pick: () => true },
  lidl: { maps: ['https://sortiment.lidl.ch/sitemaps/de.xml'], pick: (u) => /\.html$|\/p\d|\/de\//.test(u) },
  denner: { maps: ['https://www.denner.ch/sitemap.xml'], pick: (u) => /~p\d|\/p\/|produkt|product|sortiment/i.test(u) },
  migros: { maps: ['https://www.migros.ch/sitemap.xml'], pick: (u) => /\/product\//.test(u) },
};
const report = {};
for (const [name, cfg] of Object.entries(shops)) {
  const r = (report[name] = { maps: [], pages: [] });
  let urls = [];
  for (const m of cfg.maps) {
    const res = await get(m);
    const isIndex = /<sitemapindex/i.test(res.text);
    const l = locs(res.text);
    r.maps.push({ url: m, status: res.status, type: res.type, index: isIndex, count: l.length, sample: l.slice(0, 12), head: res.text.slice(0, 300) });
    if (isIndex) {
      const kids = l.filter((u) => /de|product|produkt/i.test(u)).slice(0, 3);
      for (const k of (kids.length ? kids : l.slice(0, 2))) {
        const kr = await get(k);
        const kl = locs(kr.text);
        r.maps.push({ url: k, status: kr.status, index: /<sitemapindex/i.test(kr.text), count: kl.length, sample: kl.slice(0, 8), segs: segStats(kl) });
        urls.push(...kl);
      }
    } else { urls.push(...l); r.maps[r.maps.length - 1].segs = segStats(l); }
  }
  const cand = urls.filter(cfg.pick);
  r.candidates = cand.length;
  const chosen = [cand[0], cand[Math.floor(cand.length / 2)]].filter(Boolean);
  for (const u of chosen) {
    const p = await get(u);
    r.pages.push({ url: u, final: p.url, status: p.status, type: p.type, hints: hints(p.text), ld: ld(p.text), error: p.error || '' });
  }
}
mkdirSync('out', { recursive: true });
writeFileSync('out/sonde.json', JSON.stringify(report, null, 1));
console.log(JSON.stringify(report, null, 1).slice(0, 6000));
