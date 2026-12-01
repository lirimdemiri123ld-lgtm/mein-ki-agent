// Sonde 3: genauer hinsehen bei Volg, Otto's, Landi, Spar, Denner-Aktionen und ein paar weiteren Läden.
import { writeFileSync, mkdirSync } from 'node:fs';
import { gunzipSync } from 'node:zlib';
const UA = 'KuehlschrankApp/0.2 (Prototyp; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
async function get(url) {
  await wait(1500);
  try {
    const res = await fetch(url, { headers: { 'User-Agent': UA, 'Accept-Language': 'de-CH,de;q=0.9' }, redirect: 'follow', signal: AbortSignal.timeout(45000) });
    let buf = Buffer.from(await res.arrayBuffer());
    if (buf[0] === 0x1f && buf[1] === 0x8b) { try { buf = gunzipSync(buf); } catch (e) { /* kein gzip */ } }
    return { status: res.status, url: res.url, text: buf.toString('utf8') };
  } catch (e) { return { status: 0, url, text: '', error: String(e).slice(0, 160) }; }
}
const locs = (xml) => Array.from(xml.matchAll(/<loc>\s*(?:<!\[CDATA\[)?\s*([^<\]\s]+)/g), (m) => m[1].trim().replace(/&amp;/g, '&'));
const decode = (s) => String(s || '').replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n))).replace(/&quot;/g, '"').replace(/&#39;|&apos;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&').replace(/\s+/g, ' ').trim();
const textOf = (html) => decode(html.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>|<svg[\s\S]*?<\/svg>/gi, ' ').replace(/<[^>]+>/g, ' '));
const ldRaw = (html) => Array.from(html.matchAll(/<script[^>]*type=["']application\/ld\+json["'][^>]*>([\s\S]*?)<\/script>/gi), (m) => m[1].trim().slice(0, 2500));
const metas = (html) => Array.from(html.matchAll(/<meta[^>]+(?:og:|product:|itemprop)[^>]*>/gi), (m) => m[0]).join('\n').slice(0, 1500);
const around = (text, re, n = 500) => { const m = text.match(re); return m ? text.slice(Math.max(0, m.index - 200), m.index + n) : ''; };
const R = {};
async function robots(host) { const r = await get(`${host}/robots.txt`); return { status: r.status, final: r.url, error: r.error || '', body: /<html|<!doctype/i.test(r.text.slice(0, 300)) ? '(HTML)' : r.text.slice(0, 900) }; }

await Promise.all([
  (async () => { // Volg: alle Produkt-Sitemaps zählen, eine Seite genau ansehen
    const r = (R.volg = {});
    const idx = await get('https://www.volgshop.ch/sitemap_index.xml');
    r.children = locs(idx.text);
    r.counts = {};
    for (const c of r.children.filter((u) => /product-sitemap/.test(u))) { const m = await get(c); r.counts[c] = locs(m.text).filter((u) => u.includes('/product/')).length; }
    const p = await get('https://www.volgshop.ch/product/mini-baby-bel-netzli-132g/');
    r.page = { status: p.status, ld: ldRaw(p.text), metas: metas(p.text), text: around(textOf(p.text), /Mini Babybel/, 700) };
  })(),
  (async () => { // Otto's: wie viele Lebensmittel, wie sieht eine Seite aus
    const r = (R.ottos = {});
    const idx = await get('https://www.ottos.ch/sitemap.xml');
    r.children = locs(idx.text).map((u) => u.slice(0, 70));
    r.food = 0; r.sample = []; r.segs = {};
    for (const c of locs(idx.text).filter((u) => /Product-de/.test(u))) {
      const m = await get(c);
      const food = locs(m.text).filter((u) => u.includes('/de/supermarkt-weine/'));
      r.food += food.length;
      for (const u of food) { const k = u.split('/').slice(5, 6).join('/'); r.segs[k] = (r.segs[k] || 0) + 1; }
      if (food.length && r.sample.length < 3) r.sample.push(food[Math.floor(food.length / 2)]);
    }
    r.pages = [];
    for (const u of r.sample.slice(0, 2)) { const p = await get(u); r.pages.push({ url: u, status: p.status, ld: ldRaw(p.text).filter((x) => /"Product"/.test(x)), text: around(textOf(p.text), /CHF|Fr\./, 500) }); }
  })(),
  (async () => { // Landi
    const r = (R.landi = { robots: await robots('https://www.landi.ch') });
    const sm = await get('https://www.landi.ch/de/sitemap.xml');
    const l = locs(sm.text);
    r.map = { status: sm.status, count: l.length, sample: l.slice(0, 8), index: /<sitemapindex/i.test(sm.text) };
    let urls = l;
    if (r.map.index) { urls = []; for (const c of l.slice(0, 4)) { const m = await get(c); const x = locs(m.text); urls.push(...x); (r.kids ||= []).push({ url: c, count: x.length, sample: x.slice(0, 3) }); } }
    const food = urls.filter((u) => /lebensmittel|getraenk|essen|trinken|food/i.test(u));
    r.food = food.length; r.foodSample = food.slice(0, 6);
    const pick = food.filter((u) => /_\d+|\/\d{4,}|-\d{4,}/.test(u));
    r.pages = [];
    for (const u of [pick[0], pick[Math.floor(pick.length / 2)]].filter(Boolean)) { const p = await get(u); r.pages.push({ url: u, status: p.status, ld: ldRaw(p.text).filter((x) => /"Product"/.test(x)), metas: metas(p.text) }); }
  })(),
  (async () => { // Spar: stehen Preise auf den Artikelseiten?
    const p = await get('https://www.spar.ch/sortiment/artikel/6-korn-brot');
    R.spar = { status: p.status, metas: metas(p.text), hasPrice: /CHF|Fr\.\s?\d|\d+\.\d{2}/.test(textOf(p.text)), text: around(textOf(p.text), /6 Korn Brot/, 600) };
  })(),
  (async () => { // Denner: aktuelle Aktionen
    const p = await get('https://www.denner.ch/de/aktionen/aktuelle-aktionen');
    const t = textOf(p.text);
    R.denner = { status: p.status, size: p.text.length, ld: ldRaw(p.text).length, text: around(t, /statt|\d+\.\d{2}/, 1500), priceCount: (t.match(/\d+\.\d{2}/g) || []).length, productLinks: Array.from(new Set(Array.from(p.text.matchAll(/href="(\/de\/[^"]*~p\d+[^"]*)"/g), (m) => m[1]))).slice(0, 6) };
  })(),
  ...[['farmy', 'https://farmy.ch'], ['farmyWww', 'https://www.farmy.ch'], ['alfies', 'https://www.alfies.ch'], ['rio', 'https://www.rio-getraenke.ch'], ['drinks', 'https://www.drinks.ch'], ['brack', 'https://www.brack.ch'], ['coopvitality', 'https://www.coopvitality.ch']].map(([k, host]) => (async () => {
    const r = (R[k] = { robots: await robots(host) });
    if (r.robots.status !== 200 || r.robots.body === '(HTML)') return;
    const sm = (r.robots.body.match(/sitemap\s*:\s*(\S+)/i) || [])[1] || `${host}/sitemap.xml`;
    const m = await get(sm);
    let l = locs(m.text);
    r.map = { url: sm, status: m.status, count: l.length, index: /<sitemapindex/i.test(m.text), sample: l.slice(0, 6) };
    if (r.map.index) { const kid = l.find((u) => /product|produkt/i.test(u)) || l[0]; if (kid) { const k2 = await get(kid); l = locs(k2.text); r.kid = { url: kid, count: l.length, sample: l.slice(0, 4) }; } }
    const u = l[Math.floor(l.length / 2)];
    if (u) { const p = await get(u); r.page = { url: u, status: p.status, ld: ldRaw(p.text).filter((x) => /"Product"/.test(x)).map((x) => x.slice(0, 900)), metas: metas(p.text).slice(0, 600) }; }
  })()),
]);
mkdirSync('out', { recursive: true });
writeFileSync('out/sonde3.json', JSON.stringify(R, null, 1));
console.log(JSON.stringify(R).length, 'Zeichen');
