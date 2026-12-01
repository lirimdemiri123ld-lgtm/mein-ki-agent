// Prüft die Ladensuche der Live-App in einem echten Browser mit freigegebenem Standort (Pratteln)
import puppeteer from 'puppeteer-core';
import fs from 'node:fs';
const out = { server: [], app: {} };
const q = '[out:json][timeout:20];nwr["shop"~"^(supermarket|convenience|country_store|agrarian)$"](around:3000,47.521,7.694);out center tags 150;';
for (const h of ['https://overpass-api.de/api/interpreter', 'https://overpass.private.coffee/api/interpreter', 'https://overpass.kumi.systems/api/interpreter', 'https://maps.mail.ru/osm/tools/overpass/api/interpreter']) {
  const t = Date.now();
  try {
    const r = await fetch(`${h}?data=${encodeURIComponent(q)}`, { headers: { Origin: 'https://lirimdemiri123ld-lgtm.github.io' }, signal: AbortSignal.timeout(30000) });
    const text = await r.text();
    let n = -1; try { n = JSON.parse(text).elements.length; } catch (e) {}
    out.server.push({ h, status: r.status, ms: Date.now() - t, cors: r.headers.get('access-control-allow-origin'), n, kopf: n < 0 ? text.slice(0, 200) : '' });
  } catch (e) { out.server.push({ h, fehler: String(e), ms: Date.now() - t }); }
}
const browser = await puppeteer.launch({ executablePath: process.env.CHROME_BIN, args: ['--no-sandbox'] });
const url = 'https://lirimdemiri123ld-lgtm.github.io/mein-ki-agent/';
await browser.defaultBrowserContext().overridePermissions(new URL(url).origin, ['geolocation']);
const page = await browser.newPage();
await page.setViewport({ width: 412, height: 900, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
await page.setGeolocation({ latitude: 47.5213, longitude: 7.6942 });
const netz = [], fehler = [];
page.on('response', (r) => { const u = r.url(); if (/overpass|tile\.openstreetmap|leaflet/.test(u)) netz.push({ u: u.slice(0, 90), s: r.status() }); });
page.on('requestfailed', (r) => { const u = r.url(); if (/overpass|tile\.openstreetmap|leaflet/.test(u)) netz.push({ u: u.slice(0, 90), fail: r.failure() && r.failure().errorText }); });
page.on('pageerror', (e) => fehler.push(String(e)));
page.on('console', (m) => { if (m.type() === 'error') fehler.push(m.text().slice(0, 200)); });
await page.goto(url, { waitUntil: 'networkidle2', timeout: 60000 });
await page.evaluate(() => { document.querySelector('[data-view="shop"], #tabShop, #navShop')?.click(); });
await new Promise((r) => setTimeout(r, 800));
out.app.sichtbar = await page.evaluate(() => { const w = document.getElementById('where'); return !!w && w.offsetHeight > 0; });
await page.evaluate(() => { document.getElementById('whereNearBtn').click(); document.getElementById('nearBtn').click(); });
const t0 = Date.now();
await page.waitForFunction(() => !document.getElementById('nearBtn').disabled, { timeout: 70000 }).catch(() => {});
await new Promise((r) => setTimeout(r, 4000));
out.app.ms = Date.now() - t0;
out.app.meldung = await page.evaluate(() => document.getElementById('nearMsg').textContent);
out.app.liste = await page.evaluate(() => Array.from(document.querySelectorAll('#nearList > *')).slice(0, 12).map((x) => x.textContent.replace(/\s+/g, ' ').slice(0, 90)));
out.app.karte = await page.evaluate(() => { const m = document.getElementById('nearMap'); return { hidden: m.hidden, h: m.offsetHeight, kacheln: m.querySelectorAll('img.leaflet-tile-loaded').length, pins: m.querySelectorAll('.map-pin').length }; });
out.app.netz = netz.slice(0, 30); out.app.fehler = fehler.slice(0, 10);
await page.evaluate(() => document.getElementById('where').scrollIntoView());
await page.screenshot({ path: 'out/nah.png' });
await browser.close();
fs.writeFileSync('out/nahtest.json', JSON.stringify(out, null, 1));
console.log(JSON.stringify(out, null, 1));
