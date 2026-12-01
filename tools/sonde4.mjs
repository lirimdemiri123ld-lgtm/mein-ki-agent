// Sonde 4: Lassen Migros und Coop einen als Roboter erkennbaren Abruf zu? Wenige Abrufe, ehrlicher Absender.
import { writeFileSync, mkdirSync } from 'node:fs';
const UA = 'KuehlschrankApp/0.3 (Prototyp; github.com/lirimdemiri123ld-lgtm/mein-ki-agent)';
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const R = [];
for (const url of [
  'https://www.migros.ch/robots.txt',
  'https://www.migros.ch/sitemap.xml',
  'https://www.migros.ch/sitemap-content-pages.xml',
  'https://www.migros.ch/de',
  'https://www.migros.ch/de/brand/red-bull',
  'https://www.coop.ch/robots.txt',
  'https://www.coop.ch/de/',
]) {
  await wait(3000);
  try {
    const res = await fetch(url, { headers: { 'User-Agent': UA, 'Accept-Language': 'de-CH,de;q=0.9' }, redirect: 'follow', signal: AbortSignal.timeout(40000) });
    const text = await res.text();
    R.push({ url, status: res.status, final: res.url, server: res.headers.get('server') || '', size: text.length,
      title: (text.match(/<title[^>]*>([^<]{0,80})/i) || [])[1] || '', locs: (text.match(/<loc>/g) || []).length,
      ld: (text.match(/application\/ld\+json/g) || []).length, hasPrice: /"price"\s*:/.test(text),
      schutz: /datadome|captcha|enable JS|maintenance|Access Denied|akamai/i.test(text.slice(0, 3000)) ? (text.slice(0, 3000).match(/datadome|captcha|enable JS|maintenance|Access Denied|akamai/i) || [''])[0] : '',
      head: text.slice(0, 200).replace(/\s+/g, ' ') });
  } catch (e) { R.push({ url, status: 0, error: String(e).slice(0, 150) }); }
}
mkdirSync('out', { recursive: true });
writeFileSync('out/sonde4.json', JSON.stringify(R, null, 1));
for (const r of R) console.log(r.status, r.url, r.schutz || '', r.title || '');
