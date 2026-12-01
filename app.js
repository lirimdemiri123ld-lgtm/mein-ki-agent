(() => {
  'use strict';
  const $ = (id) => document.getElementById(id);

  /* LOGIC-START */
  const DAY = 86400000;
  const pad = (n) => String(n).padStart(2, '0');
  const str = (v) => typeof v === 'string' ? v.trim() : '';
  const today = () => { const d = new Date(); return new Date(d.getFullYear(), d.getMonth(), d.getDate()); };
  const toISO = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  const parseISO = (s) => {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(typeof s === 'string' ? s : '');
    if (!m) return null;
    const d = new Date(+m[1], +m[2] - 1, +m[3]);
    return d.getFullYear() === +m[1] && d.getMonth() === +m[2] - 1 && d.getDate() === +m[3] ? d : null;
  };
  const addDays = (n) => { const d = today(); d.setDate(d.getDate() + n); return d; };
  const daysLeft = (iso) => { const d = parseISO(iso); return d ? Math.round((d - today()) / DAY) : null; };
  // Reifegrad: bestimmt Farbe und Dringlichkeit
  const toneOf = (n) => n === null ? 'none' : n < 0 ? 'over' : n === 0 ? 'today' : n <= 3 ? 'soon' : 'ok';
  const isUrgent = (it) => { const n = daysLeft(it.mhd); return n !== null && n <= 3; };
  const countWord = (n) => n < 0 ? 'Abgelaufen' : n === 0 ? 'Heute' : n === 1 ? 'Morgen' : `${n} Tage`;
  const chipOf = (n) => n === null ? 'Kein Datum'
    : n < -1 ? `Seit ${-n} Tagen`
    : n === -1 ? 'Seit gestern'
    : n === 0 ? 'Heute'
    : n === 1 ? 'Morgen'
    : `${n} Tage`;
  const relLong = (n) => n === null ? 'ohne Datum'
    : n < -1 ? `seit ${-n} Tagen abgelaufen`
    : n === -1 ? 'seit gestern abgelaufen'
    : n === 0 ? 'läuft heute ab'
    : n === 1 ? 'läuft morgen ab'
    : `noch ${n} Tage`;
  const dateLabel = (it) => {
    const d = parseISO(it.mhd);
    if (!d) return '';
    const f = `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${String(d.getFullYear()).slice(2)}`;
    return it.art === 'verbrauch' ? `Verbrauchen bis ${f}` : it.art === 'geschaetzt' ? `Etwa bis ${f}` : `Haltbar bis ${f}`;
  };
  const qtyOf = (x) => Math.min(99, Math.max(1, parseInt(x && x.qty, 10) || 1));
  const metaOf = (it) => [it.detail, qtyOf(it) > 1 ? `${qtyOf(it)} Stück` : '', dateLabel(it)].filter(Boolean).join(', ');
  const sortItems = (list) => list.slice().sort((a, b) => {
    const da = parseISO(a.mhd) ? a.mhd : '9999', dbb = parseISO(b.mhd) ? b.mhd : '9999';
    return da < dbb ? -1 : da > dbb ? 1 : String(a.name).localeCompare(String(b.name), 'de');
  });
  const matches = (it, q) => { const s = q.trim().toLowerCase(); return !s || `${it.name} ${it.detail || ''}`.toLowerCase().includes(s); };
  const longestWord = (s) => String(s).split(/\s+/).reduce((m, w) => Math.max(m, w.length), 1);
  const money = (n) => `CHF ${Number(n).toFixed(2)}`;

  const httpsUrl = (u) => typeof u === 'string' && /^https:\/\//.test(u) ? u : '';
  // Marke: als Text ("Red Bull, X") oder als Liste von Kennungen ("xx:red-bull")
  const brandOf = (b) => {
    const first = Array.isArray(b) ? String(b[0] || '') : String(b || '').split(',')[0];
    const s = first.replace(/^[a-z]{2}:/, '').replace(/-/g, ' ').trim();
    return s && s === s.toLowerCase() ? s.replace(/(^|\s)\S/g, (c) => c.toUpperCase()) : s;
  };
  const offProduct = (j) => {
    const p = j && j.status === 1 && j.product ? j.product : null;
    if (!p) return null;
    const name = str(p.product_name_de) || str(p.product_name) || str(p.product_name_fr);
    if (!name) return null;
    return {
      name: name.slice(0, 80),
      detail: [brandOf(p.brands), str(p.quantity)].filter(Boolean).join(', ').slice(0, 80),
      img: httpsUrl(p.image_front_small_url) || httpsUrl(p.image_front_url) || httpsUrl(p.image_url),
      ean: /^\d{8,14}$/.test(str(p.code)) ? str(p.code) : '',
    };
  };
  // Suchtreffer ordnen: Name passt zum Suchwort, dann oft gescannt; Schweizer Artikelnummern zählen vierfach
  const rankHits = (hits, term) => {
    const words = String(term).toLowerCase().split(/\s+/).filter(Boolean);
    const seen = new Set();
    return (Array.isArray(hits) ? hits : []).map((h) => {
      const p = offProduct({ status: 1, product: h });
      if (!p) return null;
      const hay = `${p.name} ${p.detail}`.toLowerCase();
      const scans = Number(h.unique_scans_n) || 0;
      return { p, fit: words.every((w) => hay.includes(w)) ? 1 : 0, score: (scans + 3) * (/^76/.test(p.ean) ? 4 : 1) };
    }).filter((x) => {
      if (!x) return false;
      const k = `${x.p.name}|${x.p.detail}`.toLowerCase();
      if (seen.has(k)) return false;
      seen.add(k);
      return true;
    }).sort((a, b) => b.fit - a.fit || b.score - a.score).slice(0, 10).map((x) => x.p);
  };

  // Strichcode-Inhalt lesen: einfache Nummer, GS1-Datenkette oder GS1 Digital Link
  const gs1Date = (v) => {
    if (!/^\d{6}$/.test(v)) return '';
    const year = 2000 + +v.slice(0, 2), mm = +v.slice(2, 4);
    let dd = +v.slice(4, 6);
    if (mm < 1 || mm > 12) return '';
    if (dd === 0) dd = new Date(year, mm, 0).getDate();
    const iso = `${year}-${pad(mm)}-${pad(dd)}`;
    return parseISO(iso) ? iso : '';
  };
  const normGtin = (s) => {
    let d = String(s).replace(/\D/g, '');
    if (d.length === 14 && d[0] === '0') d = d.slice(1);
    if (d.length === 12) d = `0${d}`;
    return /^\d{8}$|^\d{13,14}$/.test(d) ? d : '';
  };
  const FIXED = { '00': 18, '01': 14, '02': 14, '11': 6, '12': 6, '13': 6, '15': 6, '16': 6, '17': 6, '20': 2 };
  const parseAis = (input) => {
    const ais = {};
    const s = String(input);
    if (s.includes('(')) {
      const re = /\((\d{2,4})\)([^(]*)/g;
      let m;
      while ((m = re.exec(s))) ais[m[1]] = m[2].trim();
      return ais;
    }
    let i = 0;
    while (i < s.length) {
      if (s[i] === '\u001d') { i++; continue; }
      const ai = s.slice(i, i + 2);
      if (FIXED[ai]) { ais[ai] = s.slice(i + 2, i + 2 + FIXED[ai]); i += 2 + FIXED[ai]; continue; }
      const end = s.indexOf('\u001d', i);
      const chunk = s.slice(i, end < 0 ? s.length : end);
      const len = /^(10|21|22)/.test(chunk) ? 2 : /^(24|25|40|41|42)\d/.test(chunk) ? 3 : 4;
      ais[chunk.slice(0, len)] = chunk.slice(len);
      i = end < 0 ? s.length : end + 1;
    }
    return ais;
  };
  const fromAis = (ais) => {
    const out = { ean: normGtin(ais['01'] || ''), mhd: '', art: '' };
    if (ais['17'] && gs1Date(ais['17'])) { out.mhd = gs1Date(ais['17']); out.art = 'verbrauch'; }
    else if (ais['15'] && gs1Date(ais['15'])) { out.mhd = gs1Date(ais['15']); out.art = 'mhd'; }
    return out;
  };
  const parseCode = (raw) => {
    let s = String(raw || '').trim();
    if (/^https?:\/\//i.test(s)) {
      const ais = {};
      const path = s.split(/[?#]/)[0].split('/').slice(3);
      for (let i = 0; i + 1 < path.length; i++) if (/^\d{2,4}$/.test(path[i])) { ais[path[i]] = decodeURIComponent(path[i + 1]); i++; }
      const query = (s.split('?')[1] || '').split('#')[0];
      for (const pair of query.split('&')) { const kv = pair.split('='); if (/^\d{2,4}$/.test(kv[0]) && kv[1]) ais[kv[0]] = decodeURIComponent(kv[1]); }
      return fromAis(ais);
    }
    if (/^\d+$/.test(s) && s.length <= 14) return { ean: normGtin(s), mhd: '', art: '' };
    s = s.replace(/^\][A-Za-z]\d/, '');
    if (s[0] === '\u001d') s = s.slice(1);
    if (/^\(?01\)?\d{14}/.test(s)) return fromAis(parseAis(s));
    return { ean: '', mhd: '', art: '' };
  };

  // Preisdaten: Eintrag zu einem Artikelnamen finden und Angebote ordnen
  const priceEntry = (data, name) => {
    const s = ` ${String(name || '').toLowerCase()} `;
    const list = data && Array.isArray(data.produkte) ? data.produkte : [];
    return list.find((p) => (p.treffer || []).some((t) => s.includes(String(t).toLowerCase())) && !(p.ohne || []).some((t) => s.includes(String(t).toLowerCase()))) || null;
  };
  const offersOf = (data, entry) => {
    const shops = (data && data.haendler) || {};
    return (entry.angebote || [])
      .filter((a) => typeof a.preis === 'number' && shops[a.haendler])
      .map((a) => ({ id: a.haendler, shop: shops[a.haendler].name, preis: a.preis, versand: shops[a.haendler].versand || '', quelle: httpsUrl(a.quelle) }))
      .sort((a, b) => a.preis - b.preis || a.shop.localeCompare(b.shop, 'de'));
  };
  const joinNames = (names) => names.length <= 1 ? names.join('') : `${names.slice(0, -1).join(', ')} und ${names[names.length - 1]}`;
  // Gemeldete Ladenpreise (Open Prices): je Laden den neusten Eintrag behalten
  const shortDate = (iso) => { const d = parseISO(String(iso || '').slice(0, 10)); return d ? `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${String(d.getFullYear()).slice(2)}` : ''; };
  const shopKey = (name) => { const s = String(name).toLowerCase(); return ['migros', 'coop', 'lidl', 'aldi', 'denner'].find((k) => s.includes(k)) || ''; };
  // «Coop Schaan», «Aldi Suisse» und ähnliche Filialnamen auf den Händler zurückführen
  const canonShop = (name) => { const k = shopKey(name); return k ? k[0].toUpperCase() + k.slice(1) : String(name); };
  const latestPerShop = (list) => {
    const by = new Map();
    for (const a of Array.isArray(list) ? list : []) {
      if (!a || typeof a.p !== 'number' || !a.l) continue;
      const key = canonShop(a.l), cur = by.get(key);
      if (!cur || String(a.d) > String(cur.d)) by.set(key, { l: key, o: a.o || '', p: a.p, d: a.d, r: a.r ? 1 : 0 });
    }
    return Array.from(by.values()).sort((a, b) => a.p - b.p || a.l.localeCompare(b.l, 'de'));
  };
  const fromLive = (items) => (Array.isArray(items) ? items : [])
    .filter((it) => it && it.type === 'PRODUCT' && typeof it.price === 'number' && it.currency === 'CHF' && it.location)
    .map((it) => ({ l: it.location.osm_brand || it.location.osm_name || '', o: it.location.osm_address_city || '', p: it.price, d: it.date, r: it.price_is_discounted ? 1 : 0 }));
  /* LOGIC-END */

  const ICON = {
    plus: '<path d="M5 12h14"/><path d="M12 5v14"/>',
    minus: '<path d="M5 12h14"/>',
    x: '<path d="M18 6 6 18"/><path d="m6 6 12 12"/>',
    down: '<path d="m6 9 6 6 6-6"/>',
  };
  const svg = (name) => {
    const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    s.setAttribute('viewBox', '0 0 24 24');
    s.setAttribute('aria-hidden', 'true');
    s.innerHTML = ICON[name];
    return s;
  };
  const el = (tag, cls, text) => { const n = document.createElement(tag); if (cls) n.className = cls; if (text !== undefined) n.textContent = text; return n; };

  /* ---------- Speicher auf dem Gerät ---------- */
  const LS = { items: 'kd.items.v1', shop: 'kd.shop.v1', products: 'kd.products.v1' };
  let storageOk = true;
  const lsRead = (k, fallback) => { try { const v = JSON.parse(localStorage.getItem(k) || 'null'); return v === null ? fallback : v; } catch (e) { return fallback; } };
  const lsWrite = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) { storageOk = false; } };
  const state = { items: [], shop: [], products: {}, prices: null, open: null, live: {}, knownLimit: 6, q: '', view: 'bestand', newId: null, openPrice: null, firstRows: true };
  const rid = () => Math.random().toString(36).slice(2, 10) + Date.now().toString(36);
  const nowISO = () => new Date().toISOString();
  const saveItems = () => lsWrite(LS.items, state.items);
  const saveShop = () => lsWrite(LS.shop, state.shop);

  function load() {
    try { localStorage.setItem('kd.test', '1'); localStorage.removeItem('kd.test'); } catch (e) { storageOk = false; }
    const items = lsRead(LS.items, []), shop = lsRead(LS.shop, []), products = lsRead(LS.products, {});
    const ok = (x) => x && typeof x === 'object' && x.id && x.name;
    state.items = (Array.isArray(items) ? items : []).filter(ok).map((x) => Object.assign({}, x, { qty: qtyOf(x) }));
    state.shop = (Array.isArray(shop) ? shop : []).filter(ok).map((x) => Object.assign({}, x, { qty: qtyOf(x) }));
    state.products = products && typeof products === 'object' && !Array.isArray(products) ? products : {};
  }
  async function loadJson(url) {
    try { const res = await fetch(url, { cache: 'no-cache' }); return res.ok ? await res.json() : null; }
    catch (e) { return null; }
  }
  async function loadPrices() {
    const [hand, open] = await Promise.all([loadJson('data/preise.json'), loadJson('data/open-prices-ch.json')]);
    if (hand && Array.isArray(hand.produkte)) state.prices = hand;
    if (open && open.produkte && typeof open.produkte === 'object') state.open = open;
    if (state.view === 'einkauf') renderShop();
  }
  // Aktuelle Meldungen zu einer Artikelnummer direkt bei Open Prices nachfragen
  async function refreshLive(ean) {
    if (!ean || state.live[ean]) return;
    state.live[ean] = [];
    try {
      const r = await fetchJson(`https://prices.openfoodfacts.org/api/v1/prices?product_code=${encodeURIComponent(ean)}&currency=CHF&order_by=-date&size=50`, 9000);
      if (r.ok && r.json && Array.isArray(r.json.items)) {
        state.live[ean] = fromLive(r.json.items);
        if (state.live[ean].length && state.view === 'einkauf') renderShop();
      }
    } catch (e) { delete state.live[ean]; }
  }
  const knownOf = (ean) => (ean && state.open && state.open.produkte && state.open.produkte[ean]) || null;
  // Alle Preise zu einem Listeneintrag: von Hand gepflegte und gemeldete, günstigster zuerst
  function pricesFor(s) {
    const rows = [];
    const entry = priceEntry(state.prices, `${s.name} ${s.detail || ''}`);
    const shops = (state.prices && state.prices.haendler) || {};
    if (entry) for (const o of offersOf(state.prices, entry)) rows.push({ shop: o.shop, preis: o.preis, note: o.versand, quelle: o.quelle, hand: true });
    const ean = str(s.ean), snap = knownOf(ean);
    for (const a of latestPerShop([].concat(snap ? snap.a : [], state.live[ean] || []))) {
      const k = shopKey(a.l);
      if (k && rows.some((o) => o.hand && shopKey(o.shop) === k)) continue;
      const where = `Gemeldet in ${a.o || 'einem Laden'} am ${shortDate(a.d)}${a.r ? ', Aktionspreis' : ''}.`;
      rows.push({ shop: a.l, preis: a.p, note: [where, k && shops[k] ? shops[k].versand : ''].filter(Boolean).join(' '), quelle: '', hand: false });
    }
    rows.sort((a, b) => a.preis - b.preis || a.shop.localeCompare(b.shop, 'de'));
    return { rows, entry };
  }

  /* ---------- Bilder ---------- */
  // Produktfoto, sonst der Anfangsbuchstabe als Monogramm
  function fillPic(host, it) {
    host.replaceChildren();
    const mono = () => host.replaceChildren(el('span', 'mono', (String(it.name || '?').trim()[0] || '?').toUpperCase()));
    if (!httpsUrl(it.img)) { mono(); return; }
    const img = new Image();
    img.alt = '';
    img.decoding = 'async';
    img.referrerPolicy = 'no-referrer';
    img.addEventListener('error', mono);
    img.src = it.img;
    host.append(img);
  }

  /* ---------- Darstellung ---------- */
  const onList = (name) => { const k = String(name).trim().toLowerCase(); return state.shop.find((s) => !s.done && String(s.name).trim().toLowerCase() === k) || null; };
  function route() { state.view = location.hash === '#einkauf' ? 'einkauf' : 'bestand'; }

  function render() {
    const bestand = state.view === 'bestand';
    const open = state.shop.filter((x) => !x.done).length;
    $('viewBestand').hidden = !bestand;
    $('viewEinkauf').hidden = bestand;
    if (bestand) { $('tabBestand').setAttribute('aria-current', 'page'); $('tabEinkauf').removeAttribute('aria-current'); }
    else { $('tabEinkauf').setAttribute('aria-current', 'page'); $('tabBestand').removeAttribute('aria-current'); }
    $('shopCount').textContent = String(open);
    $('shopCount').hidden = open === 0;
    $('storeNote').hidden = storageOk;
    if (bestand) { renderStage(); renderRows(); } else { renderShop(); }
    state.newId = null;
  }

  /* ---------- Bühne: ein Produkt pro Farbfläche ---------- */
  let deckWatch = null;
  const slides = () => Array.from($('deck').children);
  function activate(slide) {
    const all = slides(), i = all.indexOf(slide);
    if (i < 0) return;
    all.forEach((s) => s.classList.toggle('is-on', s === slide));
    Array.from($('dots').children).forEach((d, k) => d.classList.toggle('is-on', k === i));
    $('prevBtn').disabled = i === 0;
    $('nextBtn').disabled = i === all.length - 1;
  }
  function slideOf(o) {
    const s = el('article', 'slide');
    s.dataset.tone = o.tone;
    s.dataset.key = o.key;
    s.setAttribute('aria-roledescription', 'Folie');
    s.setAttribute('aria-label', o.label);
    const mask = el('p', 'count-mask');
    const word = el('span', 'count', o.word);
    word.style.setProperty('--len', String(longestWord(o.word)));
    mask.append(word);
    const body = el('div', 'slide-body');
    const text = el('div', 'slide-text');
    text.append(el('h2', 'slide-name', o.name));
    if (o.meta) text.append(el('p', 'slide-meta', o.meta));
    const art = el('div', 'art');
    art.append(o.art);
    body.append(text, art);
    const actions = el('div', 'slide-actions');
    for (const a of o.actions) {
      const b = el('button', a.ink ? 'pill is-ink' : 'pill', a.text);
      b.type = 'button';
      b.addEventListener('click', a.run);
      actions.append(b);
    }
    s.append(el('p', 'kicker', o.kicker), mask, body, actions);
    return s;
  }
  function renderStage() {
    const deck = $('deck');
    const before = slides(), onNow = before.find((s) => s.classList.contains('is-on'));
    const keepKey = onNow ? onNow.dataset.key : null;
    const items = sortItems(state.items);
    const urgent = items.filter(isUrgent);
    const list = [];
    if (!items.length) {
      list.push(slideOf({
        key: 'leer', tone: 'ok', label: 'Kühlschrank ist leer', kicker: 'Noch leer', word: 'Scannen',
        name: 'Halte einen Strichcode vor die Kamera.', meta: 'Name und Foto kommen automatisch. Du trägst nur das Ablaufdatum ein.',
        art: el('div', 'bars'), actions: [{ text: 'Erstes Produkt scannen', ink: true, run: openScanner }],
      }));
    } else if (!urgent.length) {
      const next = items.find((it) => daysLeft(it.mhd) !== null);
      const art = el('div', 'photo');
      if (next) fillPic(art, next);
      list.push(slideOf({
        key: 'frisch', tone: 'ok', label: 'Alles frisch', kicker: 'Nichts drängt', word: 'Alles frisch',
        name: next ? `Als Nächstes: ${next.name}` : 'Kein Produkt hat ein Datum.', meta: next ? relLong(daysLeft(next.mhd)) : '',
        art: next ? art : el('div', 'bars'), actions: next ? [{ text: 'Ansehen', ink: true, run: () => openItem(next) }] : [{ text: 'Scannen', ink: true, run: openScanner }],
      }));
    } else {
      urgent.forEach((it, i) => {
        const n = daysLeft(it.mhd);
        const art = el('div', 'photo');
        fillPic(art, it);
        list.push(slideOf({
          key: it.id, tone: toneOf(n), label: `${i + 1} von ${urgent.length}: ${it.name}, ${relLong(n)}`,
          kicker: n < -1 ? `Seit ${-n} Tagen` : n === -1 ? 'Seit gestern' : 'Zuerst essen',
          word: countWord(n), name: it.name, meta: metaOf(it), art,
          actions: [{ text: 'Aufgebraucht', ink: true, run: () => useOne(it, false) }, { text: 'Mehr', run: () => openItem(it) }],
        }));
      });
    }
    let idx = Math.max(0, list.findIndex((s) => s.dataset.key === keepKey));
    if (keepKey !== null && list[idx].dataset.key === keepKey) list[idx].classList.add('is-on');   // gleiche Fläche: ohne erneuten Auftritt
    deck.replaceChildren(...list);
    const dots = $('dots');
    dots.replaceChildren(...list.map(() => el('i')));
    $('deckFoot').hidden = list.length < 2;
    if (deckWatch) deckWatch.disconnect();
    deckWatch = new IntersectionObserver((entries) => { for (const e of entries) if (e.isIntersecting && e.intersectionRatio >= 0.6) activate(e.target); }, { root: deck, threshold: [0.6] });
    list.forEach((s) => deckWatch.observe(s));
    if (idx > 0) deck.scrollLeft = idx * deck.clientWidth;
    const first = list[idx];
    requestAnimationFrame(() => requestAnimationFrame(() => activate(first)));
  }
  // Beim Wischen bewegen sich Wort, Text und Foto unterschiedlich schnell
  let depthRaf = 0;
  $('deck').addEventListener('scroll', () => {
    if (depthRaf) return;
    depthRaf = requestAnimationFrame(() => {
      depthRaf = 0;
      const d = $('deck'), w = d.clientWidth || 1;
      for (const s of d.children) s.style.setProperty('--p', ((s.offsetLeft - d.scrollLeft) / w).toFixed(3));
    });
  }, { passive: true });
  const stepDeck = (dir) => { const d = $('deck'); d.scrollBy({ left: dir * d.clientWidth, behavior: 'smooth' }); };
  $('prevBtn').addEventListener('click', () => stepDeck(-1));
  $('nextBtn').addEventListener('click', () => stepDeck(1));
  $('deck').addEventListener('keydown', (e) => {
    if (e.key === 'ArrowRight') { e.preventDefault(); stepDeck(1); }
    if (e.key === 'ArrowLeft') { e.preventDefault(); stepDeck(-1); }
  });

  /* ---------- Liste ---------- */
  function renderRows() {
    const items = sortItems(state.items);
    $('shelf').hidden = items.length === 0;
    $('searchBox').hidden = items.length < 7;
    const list = items.filter((it) => matches(it, state.q));
    $('tally').textContent = items.length === 1 ? '1 Produkt' : `${items.length} Produkte`;
    const ul = $('rows');
    ul.replaceChildren();
    ul.classList.toggle('is-first', state.firstRows && list.length > 0);
    if (state.firstRows && list.length) { state.firstRows = false; setTimeout(() => ul.classList.remove('is-first'), 1600); }
    let order = 0;
    for (const it of list) {
      const n = daysLeft(it.mhd);
      const li = el('li');
      li.style.setProperty('--i', String(order++));
      const row = el('button', 'row');
      row.type = 'button';
      row.setAttribute('aria-label', `${it.name}, ${relLong(n)}. Öffnen`);
      row.addEventListener('click', () => openItem(it));
      if (it.id === state.newId) row.classList.add('is-new');
      const thumb = el('span', 'thumb');
      thumb.setAttribute('aria-hidden', 'true');
      fillPic(thumb, it);
      const main = el('span', 'row-main');
      main.append(el('span', 'row-name', it.name));
      const meta = [it.detail, dateLabel(it)].filter(Boolean).join(', ');
      if (meta) main.append(el('span', 'row-meta', meta));
      const end = el('span', 'row-end');
      if (qtyOf(it) > 1) end.append(el('span', 'qty', `${qtyOf(it)}×`));
      const left = el('span', 'left', chipOf(n));
      left.dataset.tone = toneOf(n);
      end.append(left);
      row.append(thumb, main, end);
      li.append(row);
      ul.append(li);
    }
    if (!list.length && items.length) { const li = el('li'); li.append(el('p', 'empty', `Nichts gefunden für «${state.q.trim()}».`)); ul.append(li); }
  }

  /* ---------- Mengen-Knöpfe ---------- */
  function bump(out, n) { out.textContent = String(n); out.classList.remove('is-bump'); void out.offsetWidth; out.classList.add('is-bump'); }
  function stepperOf(get, set, label, small) {
    const box = el('div', small ? 'stepper is-small' : 'stepper');
    box.setAttribute('role', 'group');
    box.setAttribute('aria-label', label);
    const minus = el('button'), plus = el('button'), out = el('output', '', String(get()));
    minus.type = 'button'; plus.type = 'button';
    minus.setAttribute('aria-label', 'Eins weniger');
    plus.setAttribute('aria-label', 'Eins mehr');
    minus.append(svg('minus')); plus.append(svg('plus'));
    const sync = () => { minus.disabled = get() <= 1; plus.disabled = get() >= 99; };
    minus.addEventListener('click', () => { set(Math.max(1, get() - 1)); bump(out, get()); sync(); });
    plus.addEventListener('click', () => { set(Math.min(99, get() + 1)); bump(out, get()); sync(); });
    sync();
    box.append(minus, out, plus);
    return box;
  }

  /* ---------- Einkauf ---------- */
  const SHOPS = [
    ['Migros', (q) => `https://www.migros.ch/de/search?query=${q}`],
    ['Coop', (q) => `https://www.coop.ch/de/search/?text=${q}`],
    ['Aldi', (q) => `https://www.aldi-suisse.ch/de/suchergebnisse?q=${q}`],
    ['Lidl', (q) => `https://www.lidl.ch/q/de-CH/search?q=${q}`],
  ];
  function offersPanel(s) {
    const box = el('div', 'offers');
    const { rows, entry } = pricesFor(s);
    if (!rows.length) {
      box.append(el('p', 'results-msg', 'Für dieses Produkt ist noch kein Preis bekannt. Du kannst beim Händler nachsehen:'));
      const links = el('div', 'actions');
      for (const shop of SHOPS) {
        const a = el('a', 'pill', shop[0]);
        a.href = shop[1](encodeURIComponent(s.name));
        a.target = '_blank';
        a.rel = 'noopener';
        links.append(a);
      }
      box.append(links);
      return box;
    }
    const qty = qtyOf(s);
    for (const o of rows) {
      const row = el('div', o.preis === rows[0].preis ? 'offer is-best' : 'offer');
      row.append(el('span', 'offer-shop', o.shop));
      row.append(el('span', 'offer-price', qty > 1 ? `${qty} × ${o.preis.toFixed(2)} = ${money(o.preis * qty)}` : money(o.preis)));
      if (o.note) row.append(el('span', 'offer-ship', o.note));
      box.append(row);
    }
    if (entry) {
      for (const id of entry.fehlt || []) {
        const shop = state.prices.haendler && state.prices.haendler[id];
        if (!shop || rows.some((o) => shopKey(o.shop) === id)) continue;
        const row = el('div', 'offer');
        row.append(el('span', 'offer-shop', shop.name), el('span', 'offer-price', 'kein Preis'), el('span', 'offer-ship', 'Für diesen Händler habe ich keinen Preis gefunden.'));
        box.append(row);
      }
    }
    const foot = el('p', 'offers-foot');
    const parts = [];
    if (rows.some((o) => o.hand)) parts.push(`Von Hand erhoben am ${shortDate(state.prices.stand)}.`);
    if (rows.some((o) => !o.hand)) parts.push('Gemeldete Preise stammen von Open Prices und gelten für den genannten Laden und Tag.');
    foot.append(document.createTextNode(`${parts.join(' ')} Ohne Gewähr.`));
    const src = rows.filter((o) => o.quelle);
    if (src.length) {
      foot.append(document.createTextNode(' Quellen: '));
      src.forEach((o, k) => {
        if (k) foot.append(document.createTextNode(', '));
        const a = el('a', '', o.shop);
        a.href = o.quelle; a.target = '_blank'; a.rel = 'noopener';
        foot.append(a);
      });
      foot.append(document.createTextNode('.'));
    }
    box.append(foot);
    return box;
  }
  function renderShop() {
    const byAge = (a, b) => String(a.createdAt) < String(b.createdAt) ? -1 : 1;
    const openItems = state.shop.filter((x) => !x.done).sort(byAge);
    const done = state.shop.filter((x) => x.done).sort(byAge);
    const ul = $('shopList');
    ul.replaceChildren();
    for (const s of openItems.concat(done)) {
      const li = el('li', s.done ? 'shop-item is-done' : 'shop-item');
      const top = el('div', 'shop-top');
      const cb = el('input');
      cb.type = 'checkbox'; cb.id = `shop-${s.id}`; cb.checked = !!s.done;
      cb.setAttribute('aria-label', `${s.name} gekauft`);
      cb.addEventListener('change', () => { s.done = cb.checked; saveShop(); render(); });
      const thumb = el('span', 'thumb');
      thumb.setAttribute('aria-hidden', 'true');
      fillPic(thumb, s);
      const text = el('div', 'row-main');
      text.append(el('span', 'shop-name', s.name));
      if (s.detail) text.append(el('span', 'row-meta', s.detail));
      const rm = el('button', 'icon-btn');
      rm.type = 'button';
      rm.append(svg('x'));
      rm.setAttribute('aria-label', `${s.name} von der Liste entfernen`);
      rm.addEventListener('click', () => { state.shop = state.shop.filter((x) => x.id !== s.id); saveShop(); render(); });
      top.append(cb, thumb, text, rm);
      li.append(top);
      if (!s.done) {
        const tools = el('div', 'shop-tools');
        tools.append(stepperOf(() => qtyOf(s), (v) => { s.qty = v; saveShop(); refreshPrice(); }, `Stückzahl ${s.name}`, true));
        const has = pricesFor(s).rows.length > 0;
        const line = el('button', has ? 'price-line' : 'price-line is-none');
        line.type = 'button';
        const label = el('span');
        line.append(label, svg('down'));
        const isOpen = () => state.openPrice === s.id;
        let panel = null;
        const paint = () => {
          const rows = pricesFor(s).rows, best = rows[0];
          label.textContent = best ? `ab ${money(best.preis * qtyOf(s))} bei ${joinNames(Array.from(new Set(rows.filter((o) => o.preis === best.preis).map((o) => o.shop))))}` : 'Noch kein Preis';
          line.setAttribute('aria-expanded', String(isOpen()));
          if (panel) { panel.remove(); panel = null; }
          if (isOpen()) { panel = offersPanel(s); li.append(panel); }
        };
        const refreshPrice = paint;
        line.addEventListener('click', () => { state.openPrice = isOpen() ? null : s.id; if (state.openPrice) refreshLive(str(s.ean)); renderShop(); });
        tools.append(line);
        li.append(tools);
        paint();
      }
      ul.append(li);
    }
    const any = state.shop.length > 0;
    $('shopEmpty').hidden = any;
    $('shopActions').hidden = !any;
    $('clearDoneBtn').hidden = done.length === 0;
    $('copyBtn').hidden = openItems.length === 0;
    renderKnown();
  }
  // Produkte mit gemeldetem Preis, neuste Meldung zuerst
  function knownList() {
    const all = state.open && state.open.produkte ? Object.entries(state.open.produkte) : [];
    return all.filter((e) => e[1] && (e[1].n || e[1].b) && Array.isArray(e[1].a) && e[1].a.length)
      .map((e) => {
        const best = latestPerShop(e[1].a), newest = e[1].a.reduce((m, a) => String(a.d) > m ? String(a.d) : m, '');
        return { ean: e[0], name: e[1].n || e[1].b, detail: [e[1].n ? brandOf(e[1].b) : '', e[1].q].filter(Boolean).join(', '), img: httpsUrl(e[1].i), best: best[0], newest };
      }).filter((x) => x.best).sort((a, b) => a.newest < b.newest ? 1 : a.newest > b.newest ? -1 : a.name.localeCompare(b.name, 'de'));
  }
  function knownRow(x, onPick) {
    const row = el('button', 'row');
    row.type = 'button';
    row.setAttribute('aria-label', `${x.name}, ${money(x.best.p)}. Auf die Liste`);
    const pic = el('span', 'thumb');
    pic.setAttribute('aria-hidden', 'true');
    fillPic(pic, x);
    const main = el('span', 'row-main');
    main.append(el('span', 'row-name', x.name));
    if (x.detail) main.append(el('span', 'row-meta', x.detail));
    main.append(el('span', 'row-meta', `${x.best.l}${x.best.o ? ` ${x.best.o}` : ''}, ${shortDate(x.best.d)}`));
    row.append(pic, main, el('span', 'tag', money(x.best.p)));
    row.addEventListener('click', onPick);
    return row;
  }
  function renderKnown() {
    const list = knownList();
    $('known').hidden = list.length === 0;
    if (!list.length) return;
    $('knownTally').textContent = `${list.length} Produkte`;
    const ul = $('knownRows');
    ul.replaceChildren();
    for (const x of list.slice(0, state.knownLimit)) {
      const li = el('li');
      li.append(knownRow(x, () => { addToShop(x); render(); }));
      ul.append(li);
    }
    $('knownMore').hidden = state.knownLimit >= list.length;
  }
  $('knownMore').addEventListener('click', () => { state.knownLimit += 20; renderKnown(); });
  function addToShop(p, quiet) {
    const name = String(p.name || '').trim().slice(0, 80);
    if (!name) return null;
    const have = onList(name);
    if (have) {
      have.qty = Math.min(99, qtyOf(have) + 1);
      saveShop();
      if (!quiet) toast(`${name}: jetzt ${have.qty} Stück auf der Liste.`);
      return { id: have.id, bumped: true };
    }
    const row = { id: rid(), name, detail: str(p.detail).slice(0, 80), img: httpsUrl(p.img), ean: str(p.ean), qty: 1, done: false, createdAt: nowISO() };
    state.shop.push(row);
    saveShop();
    if (!quiet) toast(`${name} steht auf der Liste.`);
    return { id: row.id, bumped: false };
  }

  // Produktsuche über Open Food Facts
  async function fetchJson(url, ms) {
    const ctl = new AbortController();
    const timer = setTimeout(() => ctl.abort(), ms);
    try { const res = await fetch(url, { signal: ctl.signal }); return { ok: res.ok, status: res.status, json: res.ok ? await res.json() : null }; }
    finally { clearTimeout(timer); }
  }
  const OFF_FIELDS = 'code,product_name,product_name_de,product_name_fr,brands,quantity,image_front_small_url,image_front_url';
  async function findProducts(term) {
    // Zwei Abfragen: die am besten passenden und die am häufigsten gescannten Treffer
    const base = `https://search.openfoodfacts.org/search?q=${encodeURIComponent(term)}&langs=de,fr,en&page_size=40&fields=${OFF_FIELDS},unique_scans_n`;
    const ask = async (url) => { try { const r = await fetchJson(url, 12000); return r.ok && r.json && Array.isArray(r.json.hits) ? r.json.hits : null; } catch (e) { return null; } };
    const [fit, popular] = await Promise.all([ask(base), ask(`${base}&sort_by=-unique_scans_n`)]);
    if (fit === null && popular === null) return null;
    return rankHits([].concat(popular || [], fit || []), term);
  }
  let findRun = 0;
  $('findForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const term = $('findInput').value.trim();
    const box = $('results');
    if (!term) { box.hidden = true; return; }
    const run = ++findRun;
    box.hidden = false;
    box.replaceChildren();
    const own = el('button', 'row');
    own.type = 'button';
    const ownPic = el('span', 'thumb');
    fillPic(ownPic, { name: term });
    const ownMain = el('span', 'row-main');
    ownMain.append(el('span', 'row-name', `«${term}» so auf die Liste`));
    const ownAdd = el('span', 'add-btn');
    ownAdd.append(svg('plus'));
    own.append(ownPic, ownMain, ownAdd);
    own.addEventListener('click', () => { addToShop({ name: term }); $('findInput').value = ''; box.hidden = true; render(); });
    const msg = el('p', 'results-msg', 'Suche läuft …');
    msg.setAttribute('role', 'status');
    box.append(own, msg);
    const words = term.toLowerCase().split(/\s+/).filter(Boolean);
    const priced = knownList().filter((x) => words.every((w) => `${x.name} ${x.detail}`.toLowerCase().includes(w))).slice(0, 5);
    for (const x of priced) box.insertBefore(knownRow(x, () => { addToShop(x); $('findInput').value = ''; box.hidden = true; render(); }), msg);
    const got = await findProducts(term);
    if (run !== findRun) return;
    const have = new Set(priced.map((x) => x.ean));
    const found = (got || []).filter((p) => !have.has(p.ean));
    if (got === null && !priced.length) { msg.textContent = 'Die Produktdatenbank antwortet gerade nicht. Du kannst den Artikel trotzdem so hinzufügen.'; return; }
    if (!found.length && !priced.length) { msg.textContent = 'Kein passendes Produkt gefunden.'; return; }
    msg.remove();
    for (const p of found) {
      const row = el('button', 'row');
      row.type = 'button';
      row.setAttribute('aria-label', `${p.name} auf die Liste`);
      const pic = el('span', 'thumb');
      fillPic(pic, p);
      const main = el('span', 'row-main');
      main.append(el('span', 'row-name', p.name));
      if (p.detail) main.append(el('span', 'row-meta', p.detail));
      const add = el('span', 'add-btn');
      add.append(svg('plus'));
      row.append(pic, main, add);
      row.addEventListener('click', () => { addToShop(p); $('findInput').value = ''; box.hidden = true; render(); });
      box.append(row);
    }
  });
  $('clearDoneBtn').addEventListener('click', () => { state.shop = state.shop.filter((x) => !x.done); saveShop(); render(); });
  $('copyBtn').addEventListener('click', () => {
    const lines = state.shop.filter((x) => !x.done).map((x) => `- ${qtyOf(x) > 1 ? `${qtyOf(x)}× ` : ''}${x.name}`);
    const text = ['Einkaufsliste'].concat(lines).join('\n');
    const fallback = () => { $('copyText').value = text; $('copySheet').showModal(); $('copyText').select(); };
    try {
      if (!navigator.clipboard || !navigator.clipboard.writeText) { fallback(); return; }
      navigator.clipboard.writeText(text).then(() => toast('Die Liste ist kopiert.'), fallback);
    } catch (e) { fallback(); }
  });

  /* ---------- Meldung unten ---------- */
  let toastTimer = null, toastUndo = null;
  function toast(text, undo) {
    $('toastText').textContent = text;
    toastUndo = undo || null;
    $('toastUndo').hidden = !undo;
    $('toast').hidden = true;
    void $('toast').offsetWidth;
    $('toast').hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { $('toast').hidden = true; toastUndo = null; }, undo ? 8000 : 4000);
  }
  $('toastUndo').addEventListener('click', () => { const u = toastUndo; toastUndo = null; $('toast').hidden = true; if (u) u(); });

  /* ---------- Bögen ---------- */
  const closeSheet = (id) => { const d = $(id); if (d.open) d.close(); };
  for (const id of ['scanSheet', 'formSheet', 'itemSheet', 'copySheet']) {
    const d = $(id);
    d.addEventListener('click', (e) => { if (e.target === d) d.close(); });
  }
  $('scanClose').addEventListener('click', () => closeSheet('scanSheet'));
  $('formClose').addEventListener('click', () => closeSheet('formSheet'));
  $('itemClose').addEventListener('click', () => closeSheet('itemSheet'));
  $('copyClose').addEventListener('click', () => closeSheet('copySheet'));

  /* ---------- Produkt ansehen, aufbrauchen ---------- */
  let current = null;
  function paintItem() {
    const it = current;
    if (!it) return;
    const n = daysLeft(it.mhd), tone = toneOf(n);
    fillPic($('itemPic'), it);
    $('itemTitle').textContent = it.name;
    const line = $('itemLine');
    const left = el('span', 'left', chipOf(n));
    left.dataset.tone = tone;
    line.replaceChildren(left);
    const meta = [it.detail, dateLabel(it)].filter(Boolean).join(', ');
    if (meta) line.append(el('span', '', meta));
    const advice = tone === 'over'
      ? (it.art === 'verbrauch' ? 'Verbrauchsdatum überschritten. Nicht mehr essen.'
        : it.art === 'geschaetzt' ? 'Die geschätzte Haltbarkeit ist vorbei. Sieh dir das Produkt an, bevor du es verwendest.'
        : 'Mindesthaltbarkeit überschritten. Ansehen, riechen, probieren: oft ist es noch gut.')
      : tone === 'today' || tone === 'soon' ? 'Als Nächstes aufbrauchen.'
      : it.art === 'geschaetzt' ? 'Das Datum ist geschätzt, nicht aufgedruckt.' : '';
    const box = $('itemAdvice');
    box.textContent = advice;
    box.dataset.tone = tone === 'ok' || tone === 'none' ? 'none' : tone;
    box.hidden = !advice;
    $('itemQty').textContent = String(qtyOf(it));
    $('itemMinus').disabled = qtyOf(it) <= 1;
    $('itemPlus').disabled = qtyOf(it) >= 99;
    const many = qtyOf(it) > 1;
    $('actBuy').textContent = many ? 'Eins aufgebraucht und nachkaufen' : 'Aufgebraucht und nachkaufen';
    $('actUsed').textContent = many ? 'Eins aufgebraucht' : 'Aufgebraucht';
    $('actTrash').textContent = many ? 'Alle entsorgt' : 'Entsorgt';
  }
  function openItem(it) { current = it; paintItem(); $('itemSheet').showModal(); }
  function setItemQty(v) {
    const it = current;
    if (!it) return;
    it.qty = v;
    saveItems();
    bump($('itemQty'), v);
    paintItem();
    renderStage();
    renderRows();
  }
  $('itemMinus').addEventListener('click', () => current && setItemQty(Math.max(1, qtyOf(current) - 1)));
  $('itemPlus').addEventListener('click', () => current && setItemQty(Math.min(99, qtyOf(current) + 1)));
  // Eines aufbrauchen: Stückzahl sinkt, das letzte Stück entfernt den Eintrag
  function useOne(it, rebuy) {
    closeSheet('itemSheet');
    const before = qtyOf(it);
    const wasIndex = state.items.indexOf(it);
    if (before > 1) it.qty = before - 1; else state.items = state.items.filter((x) => x !== it);
    saveItems();
    const added = rebuy ? addToShop(it, true) : null;
    render();
    const rest = before > 1 ? ` Noch ${before - 1} übrig.` : '';
    toast(rebuy ? `${it.name} aufgebraucht und auf der Liste.${rest}` : `${it.name} aufgebraucht.${rest}`, () => {
      if (before > 1) it.qty = before; else if (!state.items.includes(it)) state.items.splice(Math.max(0, wasIndex), 0, it);
      saveItems();
      if (added) {
        const row = state.shop.find((x) => x.id === added.id);
        if (row && added.bumped) row.qty = Math.max(1, qtyOf(row) - 1);
        else state.shop = state.shop.filter((x) => x.id !== added.id);
        saveShop();
      }
      render();
    });
  }
  function discard(it) {
    closeSheet('itemSheet');
    const wasIndex = state.items.indexOf(it);
    state.items = state.items.filter((x) => x !== it);
    saveItems();
    render();
    toast(`${it.name} entsorgt.`, () => { state.items.splice(Math.max(0, wasIndex), 0, it); saveItems(); render(); });
  }
  $('actBuy').addEventListener('click', () => current && useOne(current, true));
  $('actUsed').addEventListener('click', () => current && useOne(current, false));
  $('actTrash').addEventListener('click', () => current && discard(current));
  $('actEdit').addEventListener('click', () => { const it = current; closeSheet('itemSheet'); if (it) openForm(it, null); });

  /* ---------- Scanner mit Live-Kamera ---------- */
  const scan = { stream: null, engine: null, active: false, busy: false, timer: 0, canvas: document.createElement('canvas'), torch: false };
  const hasCamera = () => !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia);
  function loadScript(src) {
    return new Promise((resolve, reject) => {
      const s = document.createElement('script');
      s.src = src;
      s.onload = resolve;
      s.onerror = () => reject(new Error('Skript nicht geladen'));
      document.head.append(s);
    });
  }
  async function getEngine() {
    if (scan.engine) return scan.engine;
    if ('BarcodeDetector' in window) {
      try {
        const want = ['ean_13', 'ean_8', 'upc_a', 'upc_e', 'data_matrix', 'qr_code'];
        const have = await window.BarcodeDetector.getSupportedFormats();
        const formats = want.filter((f) => have.includes(f));
        if (formats.includes('ean_13')) { scan.engine = { kind: 'native', det: new window.BarcodeDetector({ formats }) }; return scan.engine; }
      } catch (e) { /* weiter mit der eingebauten Bibliothek */ }
    }
    if (!window.ZXing) await loadScript('vendor/zxing.min.js');
    const Z = window.ZXing;
    const hints = new Map();
    hints.set(Z.DecodeHintType.POSSIBLE_FORMATS, [Z.BarcodeFormat.EAN_13, Z.BarcodeFormat.EAN_8, Z.BarcodeFormat.UPC_A, Z.BarcodeFormat.DATA_MATRIX, Z.BarcodeFormat.QR_CODE]);
    const reader = new Z.MultiFormatReader();
    reader.setHints(hints);
    scan.engine = { kind: 'zxing', Z, reader };
    return scan.engine;
  }
  async function readFrame(video) {
    const eng = scan.engine;
    if (eng.kind === 'native') {
      const found = await eng.det.detect(video);
      return found.length ? String(found[0].rawValue || '') : '';
    }
    const vw = video.videoWidth, vh = video.videoHeight;
    if (!vw || !vh) return '';
    const s = Math.min(1, 1000 / vw), c = scan.canvas;
    c.width = Math.round(vw * s);
    c.height = Math.round(vh * s);
    c.getContext('2d', { willReadFrequently: true }).drawImage(video, 0, 0, c.width, c.height);
    try {
      const bitmap = new eng.Z.BinaryBitmap(new eng.Z.HybridBinarizer(new eng.Z.HTMLCanvasElementLuminanceSource(c)));
      return eng.reader.decodeWithState(bitmap).getText();
    } catch (e) { return ''; }
    finally { eng.reader.reset(); }
  }
  async function tick() {
    if (!scan.active) return;
    const v = $('scanVideo');
    if (v.readyState >= 2 && !scan.busy) {
      scan.busy = true;
      let code = '';
      try { code = await readFrame(v); } catch (e) { code = ''; }
      scan.busy = false;
      if (code && scan.active) {
        const parsed = parseCode(code);
        if (parsed.ean) { finishScan(parsed, true); return; }
        $('scanMsg').textContent = 'Das ist kein Produkt-Strichcode. Halte den Code mit den Ziffern darunter in den Rahmen.';
      }
    }
    scan.timer = setTimeout(tick, 120);
  }
  function stopCamera() {
    scan.active = false;
    clearTimeout(scan.timer);
    if (scan.stream) { for (const t of scan.stream.getTracks()) t.stop(); scan.stream = null; }
    $('scanVideo').srcObject = null;
    $('camBox').classList.remove('is-hit');
    scan.torch = false;
    $('torchBtn').hidden = true;
  }
  function finishScan(parsed, flash) {
    scan.active = false;
    clearTimeout(scan.timer);
    if (navigator.vibrate) { try { navigator.vibrate(60); } catch (e) { /* ohne Vibration */ } }
    const done = () => { stopCamera(); closeSheet('scanSheet'); onCode(parsed); };
    if (!flash) { done(); return; }
    $('camBox').classList.add('is-hit');     // Rahmen leuchtet kurz auf
    $('scanMsg').textContent = 'Erkannt.';
    setTimeout(done, 260);
  }
  async function openScanner() {
    if ($('scanSheet').open) return;
    $('typeForm').hidden = true;
    $('typeInput').value = '';
    $('camBox').hidden = false;
    $('scanMsg').textContent = 'Kamera wird gestartet …';
    $('scanSheet').showModal();
    if (!hasCamera()) {
      $('camBox').hidden = true;
      $('typeForm').hidden = false;
      $('scanMsg').textContent = 'Dieser Browser gibt die Kamera nicht frei. Öffne die Seite in Chrome oder Safari, oder tipp die Nummer ein.';
      return;
    }
    try {
      scan.stream = await navigator.mediaDevices.getUserMedia({ audio: false, video: { facingMode: { ideal: 'environment' }, width: { ideal: 1920 }, height: { ideal: 1080 } } });
    } catch (e) {
      $('camBox').hidden = true;
      $('typeForm').hidden = false;
      $('scanMsg').textContent = e && e.name === 'NotAllowedError'
        ? 'Die Kamera ist für diese Seite gesperrt. Tipp in der Adressleiste auf das Schloss und erlaube die Kamera. Oder tipp die Nummer ein.'
        : e && e.name === 'NotFoundError' ? 'Keine Kamera gefunden. Tipp die Nummer unter dem Strichcode ein.'
        : 'Die Kamera lässt sich nicht starten. Schliess andere Kamera-Apps und versuch es noch einmal, oder tipp die Nummer ein.';
      return;
    }
    if (!$('scanSheet').open) { stopCamera(); return; }
    const v = $('scanVideo');
    v.srcObject = scan.stream;
    try { await v.play(); } catch (e) { /* startet mit autoplay */ }
    const track = scan.stream.getVideoTracks()[0];
    const caps = track && track.getCapabilities ? track.getCapabilities() : {};
    $('torchBtn').hidden = !caps.torch;
    $('torchBtn').textContent = 'Licht an';
    $('torchBtn').setAttribute('aria-pressed', 'false');
    try { await getEngine(); }
    catch (e) { $('scanMsg').textContent = 'Der Scanner konnte nicht geladen werden. Prüf die Verbindung oder tipp die Nummer ein.'; $('typeForm').hidden = false; return; }
    if (!$('scanSheet').open || !scan.stream) return;
    $('scanMsg').textContent = 'Halte den Strichcode in den Rahmen.';
    scan.active = true;
    tick();
  }
  $('scanSheet').addEventListener('close', stopCamera);
  $('torchBtn').addEventListener('click', async () => {
    const track = scan.stream && scan.stream.getVideoTracks()[0];
    if (!track) return;
    try {
      await track.applyConstraints({ advanced: [{ torch: !scan.torch }] });
      scan.torch = !scan.torch;
      $('torchBtn').textContent = scan.torch ? 'Licht aus' : 'Licht an';
      $('torchBtn').setAttribute('aria-pressed', String(scan.torch));
    } catch (e) { $('torchBtn').hidden = true; }
  });
  $('typeBtn').addEventListener('click', () => { $('typeForm').hidden = false; $('typeInput').focus(); });
  $('typeForm').addEventListener('submit', (e) => {
    e.preventDefault();
    const parsed = parseCode($('typeInput').value.replace(/\s/g, ''));
    if (!parsed.ean) { $('scanMsg').textContent = 'Die Nummer hat 8 oder 13 Ziffern. Prüf sie und versuch es noch einmal.'; return; }
    finishScan(parsed, false);
  });
  $('scanBtn').addEventListener('click', openScanner);

  /* ---------- Produkt in der Datenbank suchen ---------- */
  async function lookup(ean) {
    const known = state.products[ean];
    if (known && known.name) return { hit: Object.assign({}, known), from: 'local' };
    try {
      const r = await fetchJson(`https://world.openfoodfacts.org/api/v2/product/${encodeURIComponent(ean)}.json?lc=de&fields=${OFF_FIELDS}`, 9000);
      if (r.status === 404) return { hit: null, from: 'missing' };
      if (!r.ok) return { hit: null, from: 'offline' };
      const hit = offProduct(r.json);
      return hit ? { hit, from: 'off' } : { hit: null, from: 'missing' };
    } catch (e) { return { hit: null, from: 'offline' }; }
  }
  async function onCode(parsed) {
    openForm(null, parsed);
    const ean = parsed.ean;
    const r = await lookup(ean);
    if (!$('formSheet').open || form.ean !== ean) return;
    const dateNote = parsed.mhd ? ' Das Ablaufdatum stand im Code.' : '';
    if (r.hit) {
      $('fName').value = r.hit.name || '';
      $('fDetail').value = r.hit.detail || '';
      form.img = httpsUrl(r.hit.img);
      fillPic($('foundPic'), { name: r.hit.name, img: form.img });
      $('foundMsg').textContent = parsed.mhd ? `Gefunden.${dateNote}` : 'Gefunden. Trag jetzt das Ablaufdatum ein.';
    } else {
      $('foundMsg').textContent = r.from === 'offline'
        ? `Keine Verbindung zur Produktdatenbank. Gib den Namen von Hand ein.${dateNote}`
        : `Dieses Produkt kennt die Datenbank noch nicht. Gib den Namen ein, die App merkt ihn sich.${dateNote}`;
      $('fName').focus();
    }
  }

  /* ---------- Produkt erfassen und bearbeiten ---------- */
  const form = { mode: 'new', id: null, createdAt: null, ean: '', img: '', qty: 1, guess: false };
  const setFormQty = (v) => { form.qty = v; bump($('fQty'), v); $('qtyMinus').disabled = v <= 1; $('qtyPlus').disabled = v >= 99; };
  $('qtyMinus').addEventListener('click', () => setFormQty(Math.max(1, form.qty - 1)));
  $('qtyPlus').addEventListener('click', () => setFormQty(Math.min(99, form.qty + 1)));
  function openForm(item, scanned) {
    form.mode = item ? 'edit' : 'new';
    form.id = item ? item.id : null;
    form.createdAt = item ? item.createdAt || null : null;
    form.ean = item ? item.ean || '' : scanned ? scanned.ean : '';
    form.img = item ? httpsUrl(item.img) : '';
    form.guess = item ? item.art === 'geschaetzt' : false;
    $('itemForm').reset();
    $('fName').value = item ? item.name || '' : '';
    $('fDetail').value = item ? item.detail || '' : '';
    $('fDate').value = item && parseISO(item.mhd) ? item.mhd : scanned && scanned.mhd ? scanned.mhd : '';
    const art = item && item.art ? item.art : scanned && scanned.art ? scanned.art : 'mhd';
    $('artVerbrauch').checked = art === 'verbrauch';
    $('artMhd').checked = art !== 'verbrauch';
    form.qty = item ? qtyOf(item) : 1;
    $('fQty').textContent = String(form.qty);
    $('qtyMinus').disabled = form.qty <= 1;
    $('qtyPlus').disabled = form.qty >= 99;
    $('formTitle').textContent = item ? 'Bearbeiten' : 'Neues Produkt';
    $('formSave').textContent = item ? 'Speichern' : 'In den Kühlschrank';
    $('formSaveNext').hidden = !!item || !scanned || !hasCamera();
    $('formError').hidden = true;
    // Nach einem Scan steht das Datum zuoberst, sonst der Name
    const order = scanned ? ['fieldDate', 'fieldQty', 'fieldName', 'fieldMore'] : ['fieldName', 'fieldMore', 'fieldDate', 'fieldQty'];
    for (const id of order) $('itemForm').insertBefore($(id), $('formError'));
    $('foundBox').hidden = !scanned;
    if (scanned) {
      $('foundEan').textContent = `Nummer ${scanned.ean}`;
      $('foundMsg').textContent = 'Produkt wird gesucht …';
      fillPic($('foundPic'), { name: '…' });
    }
    $('formSheet').showModal();
  }
  $('manualBtn').addEventListener('click', () => openForm(null, null));
  $('dateChips').addEventListener('click', (e) => {
    const b = e.target.closest('button');
    if (!b || b.dataset.plus === undefined) return;
    if (b.dataset.plus === '') { $('fDate').value = ''; form.guess = false; return; }
    $('fDate').value = toISO(addDays(Number(b.dataset.plus)));
    form.guess = true;
  });
  $('fDate').addEventListener('input', () => { form.guess = false; });
  function saveForm(next) {
    $('formError').hidden = true;
    const name = $('fName').value.trim();
    if (!name) { $('formError').textContent = 'Gib einen Produktnamen ein.'; $('formError').hidden = false; $('fName').focus(); return; }
    const mhd = parseISO($('fDate').value) ? $('fDate').value : '';
    const isNew = form.mode === 'new';
    const item = {
      id: form.id || rid(),
      name: name.slice(0, 80),
      detail: $('fDetail').value.trim().slice(0, 80),
      qty: form.qty,
      mhd,
      art: !mhd ? '' : form.guess ? 'geschaetzt' : $('artVerbrauch').checked ? 'verbrauch' : 'mhd',
      ean: form.ean || '',
      img: form.img || '',
      createdAt: form.createdAt || nowISO(),
    };
    const i = state.items.findIndex((x) => x.id === item.id);
    if (i >= 0) state.items[i] = item; else state.items.push(item);
    saveItems();
    if (item.ean) {
      state.products[item.ean] = { name: item.name, detail: item.detail, img: item.img };
      lsWrite(LS.products, state.products);
    }
    closeSheet('formSheet');
    state.q = '';
    $('q').value = '';
    if (state.view !== 'bestand') { location.hash = '#bestand'; route(); }
    if (isNew) state.newId = item.id;
    render();
    toast(isNew ? `${item.name} ist im Kühlschrank.` : `${item.name} gespeichert.`);
    if (next) openScanner();
  }
  $('itemForm').addEventListener('submit', (e) => { e.preventDefault(); saveForm(false); });
  $('formSaveNext').addEventListener('click', () => saveForm(true));

  /* ---------- Suche, Ansicht, Tageswechsel ---------- */
  $('q').addEventListener('input', () => { state.q = $('q').value; renderRows(); });
  window.addEventListener('hashchange', () => {
    if (location.hash === '#scan') { history.replaceState(null, '', '#bestand'); route(); render(); openScanner(); return; }
    route(); render(); window.scrollTo(0, 0);
  });
  let lastDay = toISO(today());
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { closeSheet('scanSheet'); return; }
    if (toISO(today()) !== lastDay) { lastDay = toISO(today()); render(); }
  });

  load();
  const startWithScan = location.hash === '#scan';
  if (startWithScan) history.replaceState(null, '', '#bestand');
  route();
  render();
  loadPrices();
  if (startWithScan) openScanner();
})();
