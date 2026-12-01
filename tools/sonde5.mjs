// Sonde 5: Wie schnell und wie zuverlässig liefert Open Food Facts Bilder pro Artikelnummer, einzeln und im Paket?
import { writeFileSync, mkdirSync } from 'node:fs';
const UA = 'KuehlschrankApp/0.3 (Prototyp; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const codes = '4056489426219,7613312426012,7630294502206,8801043022705,7627538244107,8715700125817,7613379895790,7613356484160,7613413894277,7610807087680,7613312433935,7610073950688'.split(',');
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const R = { einzeln: [], paket: [] };
for (const c of codes.slice(0, 5)) {
  const t = Date.now();
  try {
    const res = await fetch(`https://world.openfoodfacts.org/api/v2/product/${c}.json?fields=product_name,brands,quantity,image_front_small_url,image_small_url`, { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(30000) });
    const text = await res.text();
    let img = ''; try { const p = JSON.parse(text).product || {}; img = p.image_front_small_url || p.image_small_url || ''; } catch (e) { /* kein JSON */ }
    R.einzeln.push({ c, status: res.status, ms: Date.now() - t, img: img.slice(0, 80), head: res.status === 200 ? '' : text.slice(0, 120) });
  } catch (e) { R.einzeln.push({ c, status: 0, ms: Date.now() - t, error: String(e).slice(0, 100) }); }
  await wait(1000);
}
for (const [name, url] of [
  ['search-a-licious code:(…)', `https://search.openfoodfacts.org/search?q=${encodeURIComponent('code:(' + codes.join(' OR ') + ')')}&page_size=50&fields=code,product_name,brands,quantity,image_front_small_url`],
  ['search-a-licious codes', `https://search.openfoodfacts.org/search?q=${encodeURIComponent(codes.map((c) => 'code:"' + c + '"').join(' OR '))}&page_size=50&fields=code,product_name,brands,quantity,image_front_small_url`],
  ['api v2 search code=', `https://world.openfoodfacts.org/api/v2/search?code=${codes.join(',')}&fields=code,product_name,image_front_small_url&page_size=50`],
  ['api v3 products', `https://world.openfoodfacts.org/api/v3/product/${codes[0]}?fields=code,product_name,image_front_small_url`],
]) {
  const t = Date.now();
  try {
    const res = await fetch(url, { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(40000) });
    const text = await res.text();
    let n = -1, withImg = -1; try { const j = JSON.parse(text); const l = j.hits || j.products || (j.product ? [j.product] : []); n = l.length; withImg = l.filter((p) => p.image_front_small_url).length; } catch (e) { /* kein JSON */ }
    R.paket.push({ name, status: res.status, ms: Date.now() - t, treffer: n, mitBild: withImg, head: text.slice(0, 160) });
  } catch (e) { R.paket.push({ name, status: 0, ms: Date.now() - t, error: String(e).slice(0, 100) }); }
  await wait(1500);
}
mkdirSync('out', { recursive: true });
writeFileSync('out/sonde5.json', JSON.stringify(R, null, 1));
console.log(JSON.stringify(R, null, 1));
