// Öffnet die veröffentlichte App in einem echten Chrome und zählt pro Laden, wie viele Produktbilder wirklich laden.
import puppeteer from 'puppeteer-core';
import { writeFileSync, mkdirSync } from 'node:fs';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const browser = await puppeteer.launch({ executablePath: process.env.CHROME_BIN || '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2 });
const failed = {};
page.on('requestfailed', (r) => { if (r.resourceType() === 'image') { const h = new URL(r.url()).host; (failed[h] ||= []).push(r.failure() && r.failure().errorText); } });
page.on('response', (r) => { if (r.request().resourceType() === 'image' && r.status() >= 400) { const h = new URL(r.url()).host; (failed[h] ||= []).push('HTTP ' + r.status()); } });
await page.goto('https://lirimdemiri123ld-lgtm.github.io/mein-ki-agent/#einkauf', { waitUntil: 'networkidle2', timeout: 90000 });
await sleep(6000);
const out = { tabs: [], suche: {} };
const count = async (sel) => {
  // jede Zeile ins Bild holen, damit auch die erst bei Bedarf geladenen Bilder kommen
  const n = await page.$$eval(sel, (rows) => rows.length);
  for (let i = 0; i < n; i += 3) { await page.evaluate((s, k) => { const r = document.querySelectorAll(s)[k]; if (r) r.scrollIntoView({ block: 'center' }); }, sel, i); await sleep(350); }
  await sleep(2500);
  return page.$$eval(sel, (rows) => ({
    zeilen: rows.length,
    mitBild: rows.filter((r) => { const i = r.querySelector('.thumb img'); return i && i.complete && i.naturalWidth > 0; }).length,
    buchstabe: rows.filter((r) => r.querySelector('.thumb .mono')).length,
    haengt: rows.filter((r) => { const i = r.querySelector('.thumb img'); return i && !(i.complete && i.naturalWidth > 0); }).length,
    beispiel: rows.slice(0, 2).map((r) => { const i = r.querySelector('.thumb img'); return (r.querySelector('.row-name') || {}).textContent + ' -> ' + (i ? i.currentSrc.slice(0, 90) : 'kein Bild'); }),
  }));
};
const tabs = await page.$$eval('#knownSrc .tab', (t) => t.map((x) => x.textContent));
for (let i = 0; i < tabs.length; i++) {
  await page.evaluate((k) => document.querySelectorAll('#knownSrc .tab')[k].click(), i);
  await sleep(500);
  for (let m = 0; m < 2; m++) { await page.evaluate(() => { const b = document.getElementById('knownMore'); if (b && !b.hidden) b.click(); }); await sleep(300); }
  out.tabs.push({ laden: tabs[i], ...(await count('#knownRows .row')) });
}
for (const term of ['Milch', 'Butter', 'Red Bull', 'Joghurt', 'Brot']) {
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.$eval('#findInput', (e) => { e.value = ''; });
  await page.type('#findInput', term);
  await page.click('#findBtn');
  await sleep(5000);
  out.suche[term] = await count('#results .row[aria-label]');
}
out.fehler = Object.fromEntries(Object.entries(failed).map(([h, list]) => [h, { anzahl: list.length, art: [...new Set(list)].slice(0, 3) }]));
mkdirSync('out', { recursive: true });
writeFileSync('out/bildtest.json', JSON.stringify(out, null, 1));
console.log(JSON.stringify(out, null, 1));
await browser.close();
