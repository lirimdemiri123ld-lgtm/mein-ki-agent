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
  // Open Food Facts liefert Fotos in 200 und 400 Pixeln; für den grossen Teller die grössere Fassung
  const largePic = (u) => /^https:\/\/images\.openfoodfacts\.org\//.test(u) ? u.replace(/\.(100|200)\.jpg$/, '.400.jpg')
    : /^https:\/\/dm\.emea\.cms\.aldi\.cx\//.test(u) ? u.replace('/scaleWidth/300/', '/scaleWidth/600/') : u;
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
  const SHOP_NAMES = { migros: 'Migros', coop: 'Coop', lidl: 'Lidl', aldi: 'Aldi', denner: 'Denner', volg: 'Volg', otto: "Otto's", landi: 'Landi' };
  const shopKey = (name) => { const s = String(name).toLowerCase(); return Object.keys(SHOP_NAMES).find((k) => s.includes(k)) || ''; };
  // «Coop Schaan», «Aldi Suisse» und ähnliche Filialnamen auf den Händler zurückführen
  const canonShop = (name) => { const k = shopKey(name); return k ? SHOP_NAMES[k] : String(name); };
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
  // Vergleichstext: klein, ohne Akzente, nur Buchstaben und Ziffern
  const plain = (v) => String(v || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/ß/g, 'ss').replace(/[^a-z0-9]+/g, ' ').trim();
  const wordsOf = (v) => plain(v).split(' ').filter(Boolean);
  // Wörter, die vor der eigentlichen Art des Produkts stehen dürfen: «Bio Butter», «Die Butter»
  const LEAD_WORDS = ['bio', 'die', 'der', 'das', 'le', 'la', 'les', 'il', 'schweizer', 'frische', 'frischer', 'frisches', 'feine', 'feiner', 'feines', 'premium', 'original'];
  // Sortiment eines Händlers für die Suche vorbereiten
  const prepCat = (id, data) => {
    if (!data || !Array.isArray(data.produkte)) return null;
    const ip = str(data.ip), up = str(data.up);
    const list = [];
    for (const x of data.produkte) {
      if (!x || !str(x.n) || typeof x.p !== 'number' || !(x.p > 0)) continue;
      const img = str(x.i), nw = wordsOf(x.n), sk = sizeKey(str(x.m)) || sizeKey(str(x.n));
      // Aldi führt Markenartikel als «Regular» mit Marke «RED BULL»: für die Anzeige die Marke voranstellen
      const lead = str(x.b) && nw.length <= 2 && !plain(x.n).includes(plain(x.b));
      const total = sk.match(/^(?:(\d+)x)?([\d.]+)(?:g|ml)$/);
      // Wörter des Namens vor dem ersten Komma, ohne Zahlen und Mengen; Bindestrich-Wörter bleiben ein Wort
      const toks = str(x.n).split(',')[0].split(/\s+/).map((t) => plain(t).replace(/ /g, '')).filter((t) => t && !/^\d/.test(t));
      const kindTok = toks.find((t) => !LEAD_WORDS.includes(t)) || '';
      list.push({
        title: lead ? `${brandOf(str(x.b).toLowerCase())} ${str(x.n)}` : str(x.n),
        per: total ? x.p / ((total[1] ? parseInt(total[1], 10) : 1) * parseFloat(total[2])) : Infinity,
        date: str(x.d), ort: str(x.o), ean: str(x.e),
        name: str(x.n), brand: str(x.b), size: str(x.m), cat: str(x.k), preis: x.p, statt: typeof x.s === 'number' && x.s > x.p ? x.s : 0,
        img: httpsUrl(/^https:/.test(img) ? img : img ? ip + img : ''), url: httpsUrl(up + str(x.u)),
        nw, bw: wordsOf(x.b), head: wordsOf(str(x.n).split(',')[0]).filter((w) => !/^\d/.test(w)).pop() || '',
        t1: kindTok, tk: toks.filter((t) => !LEAD_WORDS.includes(t)),
        sk,
      });
    }
    return { id, name: str(data.haendler) || id, stand: str(data.stand), aktion: data.aktion === true, reported: data.reported === true, list };
  };
  // Wie gut passt ein Produkt zu den Suchwörtern? 0 = passt nicht. Im Deutschen steht das Hauptwort hinten:
  // «Vollmilch» ist Milch, «Milchschokolade» nicht. Darum zählt ein Wortende mehr als ein Wortanfang.
  const fitScore = (words, x) => {
    let total = 0;
    for (const w of words) {
      let best = 0;
      for (const n of x.nw) {
        const v = n === w ? 5 : n.endsWith(w) ? 4 : n.startsWith(w) ? 2 : n.includes(w) ? 1 : 0;
        if (v > best) best = v;
      }
      if (best >= 4 && (x.head === w || x.head.endsWith(w))) best += 3;
      if (x.bw.includes(w) && best < 4) best = 4;
      // Zwei Suchwörter, die der Händler zusammenschreibt: «Energy Drink» und «Energydrink»
      const i = words.indexOf(w);
      if (best < 5 && ((i + 1 < words.length && x.nw.includes(w + words[i + 1])) || (i > 0 && x.nw.includes(words[i - 1] + w)))) best = 5;
      // Ein Suchwort, das der Händler getrennt schreibt: «Redbull» und «Red Bull»
      if (best < 5 && (x.bw.join('') === w || x.nw.some((n, k) => k + 1 < x.nw.length && n + x.nw[k + 1] === w))) best = 5;
      if (!best) return 0;
      total += best;
    }
    return total / words.length;
  };
  const byFit = (a, b) => b.f - a.f || a.x.nw.length - b.x.nw.length || a.x.preis - b.x.preis || a.x.name.localeCompare(b.x.name, 'de');
  // Suche über alle Sortimente
  const catSearch = (cats, term, limit) => {
    const words = wordsOf(term);
    if (!words.length) return [];
    const hits = [];
    for (const c of cats) for (const x of c.list) { const f = fitScore(words, x); if (f) hits.push({ x, c, f }); }
    return hits.sort(byFit).slice(0, limit);
  };
  // Pro Händler das am besten passende Produkt. Nur Treffer, bei denen jedes Wort als ganzes Wort, Wortende oder Marke passt.
  // Packung: Ist sie bekannt, zählt dieselbe Packung zuerst; sonst kommen einzelne Packungen vor Mehrfachpackungen.
  // Marke: Führen mindestens zwei Händler die Marke (Red Bull, Rivella), muss sie stimmen. Eigenmarken (Milsani) nicht.
  const catOffers = (cats, name, size, brand) => {
    const words = wordsOf(name).filter((w) => !/^\d/.test(w));
    if (!words.length) return [];
    let bwords = wordsOf(brand).filter((w) => w.length > 1 && !words.includes(w));
    const carries = (x) => bwords.every((w) => x.nw.includes(w) || x.bw.includes(w));
    if (bwords.length && cats.filter((c) => c.list.some(carries)).length < 2) bwords = [];
    // Ein einzelnes Suchwort muss die Art des Produkts sein, nicht eine Sorte: «Milch» passt zu «Vollmilch 3,5%»,
    // aber nicht zu «Lindor Milch» oder «Flüssigseife Milch+Honig».
    const one = words.length === 1 ? words[0] : '';
    // Steht die Marke vor der Art («Kinder Milchschnitte»), zählt das erste Wort nach der Marke
    const allB = wordsOf(brand);
    const kindOf = (x) => (x.tk || []).find((t) => !allB.includes(t) && !x.bw.includes(t)) || x.t1;
    const kind = (x) => { if (!one) return true; const k = kindOf(x); return x.t1 === one || x.t1.endsWith(one) || k === one || k.endsWith(one) || x.bw.includes(one) || x.bw.join('') === one || (x.tk || []).slice(0, 2).join('') === one; };
    // Ohne Mengenangabe gilt die Grösse, die die meisten Händler für dieses Produkt führen (Red Bull: 250 ml, nicht 355 ml)
    if (!size) {
      const count = new Map();
      for (const c of cats) { const seen = new Set(); for (const x of c.list) { if (!x.sk || /^\d+x/.test(x.sk) || seen.has(x.sk) || !kind(x) || fitScore(words, x) < 4) continue; if (bwords.length && !carries(x)) continue; seen.add(x.sk); count.set(x.sk, (count.get(x.sk) || 0) + 1); } }
      let top = '', n = 1;
      for (const [k, v] of count) if (v > n) { top = k; n = v; }
      size = top;
    }
    const multi = (k) => (/^\d+x/.test(k) ? 1 : 0);
    const rank = (a, b) => (size ? (b.x.sk === size) - (a.x.sk === size) : 0) || (size && multi(size) ? 0 : multi(a.x.sk) - multi(b.x.sk)) || b.f - a.f
      || (a.x.per === b.x.per ? 0 : a.x.per < b.x.per ? -1 : 1) || byFit(a, b);
    const out = [];
    for (const c of cats) {
      let best = null, branded = null;
      for (const x of c.list) {
        if (!kind(x)) continue;
        const f = fitScore(words, x);
        if (f < 4) continue;
        const cand = { x, c, f };
        if (!best || rank(cand, best) < 0) best = cand;
        // Marke stimmt, wenn sie genannt ist. Fehlt beim Händler jede Markenangabe und der Name hat keine weiteren Wörter («Nutella»), gilt sie auch.
        const sameBrand = carries(x) || (!x.bw.length && x.nw.every((w) => /^\d/.test(w) || words.includes(w)));
        if (bwords.length && sameBrand && (!branded || rank(cand, branded) < 0)) branded = cand;
      }
      const pick = branded || best;
      if (pick) out.push(Object.assign(pick, { same: !size || pick.x.sk === size, brandOk: !bwords.length || pick === branded }));
    }
    // Gibt es das Produkt nirgends einzeln, sondern überall nur in derselben Mehrfachpackung (Milchschnitte 5x28g), dann ist diese Packung gemeint
    if (size && !multi(size) && out.length && !out.some((o) => o.same)) {
      const packs = new Set(out.filter((o) => o.brandOk).map((o) => o.x.sk));
      const only = packs.size === 1 ? Array.from(packs)[0] : '';
      if (only && only.replace(/^\d+x/, '') === size) for (const o of out) if (o.x.sk === only) { o.same = true; o.pack = only; }
    }
    return out;
  };
  // Gemeldete Ladenpreise als Sortiment pro Händler, damit sie im Vergleich mitlaufen. Ältere Meldungen bleiben draussen.
  const reportedCats = (open, skip, since) => {
    const by = new Map();
    for (const [ean, e] of Object.entries((open && open.produkte) || {})) {
      if (!e || !str(e.n) || !Array.isArray(e.a)) continue;
      for (const a of latestPerShop(e.a)) {
        const k = shopKey(a.l);
        if (!k || skip.includes(k) || String(a.d) < since) continue;
        if (!by.has(k)) by.set(k, []);
        by.get(k).push({ n: e.n, b: str(e.b).split(',')[0], m: str(e.q), p: a.p, i: httpsUrl(e.i), u: '', d: a.d, o: a.o, e: ean });
      }
    }
    return Array.from(by, ([k, produkte]) => prepCat(`gemeldet-${k}`, { haendler: SHOP_NAMES[k], reported: true, ip: '', up: '', produkte })).filter(Boolean).sort((a, b) => a.name.localeCompare(b.name, 'de'));
  };
  const catLabel = (x) => [x.brand && !plain(x.title).includes(plain(x.brand)) ? brandOf(x.brand.toLowerCase()) : '', x.size].filter(Boolean).join(', ');
  // Mengenangabe vergleichbar machen, immer in g oder ml: «1,5 L» wird «1500ml», «6 x 50 cl» wird «6x500ml»
  const sizeKey = (v) => {
    const m = String(v || '').toLowerCase().replace(/,/g, '.').replace(/×/g, 'x').match(/(?:(\d+)\s?x\s?)?(\d+(?:\.\d+)?)\s?(kg|g|l|dl|cl|ml)(?![a-z])/);
    if (!m) return '';
    const f = { kg: 1000, g: 1, l: 1000, dl: 100, cl: 10, ml: 1 }[m[3]];
    const amount = Math.round(parseFloat(m[2]) * f * 100) / 100;
    return `${m[1] ? `${parseInt(m[1], 10)}x` : ''}${amount}${m[3] === 'kg' || m[3] === 'g' ? 'g' : 'ml'}`;
  };
  // Offizielles Produktbild aus einem Sortiment. Nur wenn Name, Marke und Menge übereinstimmen,
  // sonst lieber das eigene Foto als das Bild eines anderen Produkts.
  const officialPic = (cats, name, detail) => {
    const parts = String(detail || '').split(',').map((x) => x.trim()).filter(Boolean);
    const size = sizeKey(parts[parts.length - 1]) || sizeKey(name);
    const brand = wordsOf(parts.length && !sizeKey(parts[0]) ? parts[0] : '').filter((w) => w.length > 2);
    const words = wordsOf(name).filter((w) => !/^\d/.test(w));
    if (!size || !brand.length || !words.length) return null;
    let best = null;
    for (const c of cats) for (const x of c.list) {
      if (!x.img) continue;
      if (x.sk !== size) continue;
      if (!brand.some((w) => x.nw.includes(w) || x.bw.includes(w))) continue;
      const f = fitScore(words, x);
      if (f >= 4 && (!best || f > best.f)) best = { x, c, f };
    }
    return best ? { img: best.x.img, shop: best.c.name } : null;
  };
  // Was kostet der ganze Einkauf? Pro Händler die Summe der gefundenen Produkte, dazu die günstigste Mischung.
  const basket = (lines) => {
    const per = new Map();
    let mix = 0, mixN = 0;
    for (const l of lines) {
      if (!l.rows.length) continue;
      const seen = new Set();
      let min = Infinity;
      for (const r of l.rows) {
        const k = canonShop(r.shop);
        if (r.preis < min) min = r.preis;
        if (seen.has(k)) continue;
        seen.add(k);
        const e = per.get(k) || { shop: k, sum: 0, n: 0, have: [] };
        e.sum += r.preis * l.qty;
        e.n++;
        e.have.push(l);
        per.set(k, e);
      }
      mix += min * l.qty;
      mixN++;
    }
    const names = (list) => list.map((l) => l.name).filter(Boolean);
    const shops = Array.from(per.values()).map((e) => ({ shop: e.shop, sum: e.sum, n: e.n, missing: names(lines.filter((l) => !e.have.includes(l))) })).sort((a, b) => b.n - a.n || a.sum - b.sum);
    return { total: lines.length, mix: mixN ? { sum: mix, n: mixN, missing: names(lines.filter((l) => !l.rows.length)) } : null, shops };
  };
  // Entfernung zweier Punkte in Metern (Luftlinie)
  const distance = (a, b) => {
    const R = 6371000, r = Math.PI / 180, dLat = (b.lat - a.lat) * r, dLon = (b.lon - a.lon) * r;
    const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin(dLon / 2) ** 2;
    return Math.round(2 * R * Math.asin(Math.sqrt(h)));
  };
  const metres = (m) => (m < 950 ? `${Math.round(m / 10) * 10} m` : `${(m / 1000).toFixed(1).replace('.', ',')} km`);
  // Läden aus der Antwort von OpenStreetMap: Name, Kette, Ort, Entfernung; nächste zuerst
  const shopsNear = (elements, me, limit) => {
    const out = [], seen = new Set();
    for (const e of Array.isArray(elements) ? elements : []) {
      const t = e.tags || {}, lat = typeof e.lat === 'number' ? e.lat : e.center && e.center.lat, lon = typeof e.lon === 'number' ? e.lon : e.center && e.center.lon;
      const name = str(t.brand) || str(t.name);
      if (!name || typeof lat !== 'number' || typeof lon !== 'number') continue;
      // Preise kennt die App nur für die normalen Filialen, nicht für Pronto, Partner, Express und ähnliche Formate
      const both = `${t.brand || ''} ${t.name || ''}`, key = /pronto|partner|\bvoi\b|to go|teo|outlet|express|migrolino/i.test(both) ? '' : shopKey(both), d = distance(me, { lat, lon });
      const id = `${key || name}|${Math.round(lat * 2000)}|${Math.round(lon * 2000)}`;
      if (seen.has(id)) continue;
      seen.add(id);
      out.push({ name: key ? SHOP_NAMES[key] : name, label: str(t.name) || name, chain: name, key, lat, lon, d, addr: [[t['addr:street'], t['addr:housenumber']].filter(Boolean).join(' '), t['addr:city']].filter(Boolean).join(', ') });
    }
    return out.sort((a, b) => a.d - b.d).slice(0, limit);
  };
  // Aufgedrucktes Datum aus gelesenem Text: 12.03.2027, 12/03/27, 12-03-27, 12 03 27, 2027-03-12, 03.2027 (dann Monatsende).
  // Nur plausible Daten zählen (höchstens 60 Tage zurück, höchstens 6 Jahre voraus); stehen mehrere da, gilt das späteste.
  const readDate = (text, todayIso) => {
    const t = String(text || '').replace(/[oO]/g, '0').replace(/[lI|]/g, '1'), base = parseISO(todayIso);
    if (!base) return '';
    const lo = new Date(base), hi = new Date(base);
    lo.setDate(lo.getDate() - 60); hi.setFullYear(hi.getFullYear() + 6);
    const found = [];
    const take = (y, m, d) => {
      const year = y < 100 ? 2000 + y : y;
      if (m < 1 || m > 12 || year < 2000) return;
      const day = d || new Date(year, m, 0).getDate(), iso = `${year}-${pad(m)}-${pad(day)}`, dt = parseISO(iso);
      if (dt && dt >= lo && dt <= hi) found.push(iso);
    };
    let m;
    const dmy = /(?:^|[^\d])(\d{1,2})\s?[./\-\s]\s?(\d{1,2})\s?[./\-\s]\s?(\d{4}|\d{2})(?!\d)/g;
    while ((m = dmy.exec(t))) { take(+m[3], +m[2], +m[1]); dmy.lastIndex = m.index + 1; }
    const ymd = /(?:^|[^\d])(20\d{2})[./\-](\d{2})[./\-](\d{2})(?!\d)/g;
    while ((m = ymd.exec(t))) take(+m[1], +m[2], +m[3]);
    if (!found.length) { const my = /(?:^|[^\d./\-])(\d{1,2})\s?[./\-]\s?(20\d{2})(?!\d)/g; while ((m = my.exec(t))) take(+m[2], +m[1], 0); }
    // Nur Tag und Monat («14.03.»): das nächste solche Datum, höchstens 10 Monate voraus
    if (!found.length) {
      const dm = /(?:^|[^\d./\-])(?:(\d{2})\.(\d{2})\.?|(\d{1,2})\.(\d{1,2})\.)(?![\d.])/g, far = new Date(base);
      far.setMonth(far.getMonth() + 10); lo.setDate(lo.getDate() + 53);   // höchstens eine Woche zurück
      while ((m = dm.exec(t))) for (const y of [base.getFullYear(), base.getFullYear() + 1]) {
        const dd = +(m[1] || m[3]), mm = +(m[2] || m[4]), iso = `${y}-${pad(mm)}-${pad(dd)}`, dt = mm >= 1 && mm <= 12 ? parseISO(iso) : null;
        if (dt && dt >= lo && dt <= far) { found.push(iso); break; }
      }
    }
    return found.sort().pop() || '';
  };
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
  const state = { own: lsRead('kd.ownPrices', {}), items: [], shop: [], products: {}, prices: null, open: null, live: {}, knownLimit: 6, knownSrc: null, cats: [], tab: null, q: '', view: 'bestand', newId: null, openPrice: null, firstRows: true, firstStage: true };
  const rid = () => Math.random().toString(36).slice(2, 10) + Date.now().toString(36);
  const nowISO = () => new Date().toISOString();
  const saveItems = () => { lsWrite(LS.items, state.items); findBetterPics(); };
  const saveShop = () => lsWrite(LS.shop, state.shop);

  function load() {
    try { localStorage.setItem('kd.test', '1'); localStorage.removeItem('kd.test'); } catch (e) { storageOk = false; }
    const items = lsRead(LS.items, []), shop = lsRead(LS.shop, []), products = lsRead(LS.products, {});
    const ok = (x) => x && typeof x === 'object' && x.id && x.name;
    state.items = (Array.isArray(items) ? items : []).filter(ok).map((x) => Object.assign({}, x, { qty: qtyOf(x) }));
    state.shop = (Array.isArray(shop) ? shop : []).filter(ok).map((x) => Object.assign({}, x, { qty: qtyOf(x) }));
    state.products = products && typeof products === 'object' && !Array.isArray(products) ? products : {};
  }
  const CAT_IDS = ['aldi', 'denner', 'landi', 'lidl', 'ottos', 'volg'];
  // Offizielle Bilder für Produkte im Kühlschrank, sobald ein Sortiment sie hergibt
  const betterPics = new Map();
  function findBetterPics() {
    betterPics.clear();
    for (const it of state.items) {
      const pic = officialPic(state.cats, it.name, it.detail);
      if (pic) { betterPics.set(it.id, pic.img); continue; }
      if (httpsUrl(it.img)) continue;
      // Kein eigenes Bild (von Hand erfasst): das passendste Produkt mit Bild, Marke muss stimmen, wenn eine genannt ist
      const parts = String(it.detail || '').split(',').map((x) => x.trim()).filter(Boolean);
      const brand = parts.length && !sizeKey(parts[0]) ? parts[0] : '';
      const hit = catOffers(state.cats, it.name, sizeKey(it.detail) || sizeKey(it.name), brand).find((o) => o.x.img && o.brandOk);
      if (hit) betterPics.set(it.id, hit.x.img);
    }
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
    // Ganze Sortimente: jede Woche neu geladen
    for (const id of CAT_IDS) {
      loadJson(`data/katalog-${id}.json`).then((data) => {
        const cat = prepCat(id, data);
        if (!cat || !cat.list.length) return;
        state.cats = state.cats.filter((c) => c.id !== id).concat(cat).sort((a, b) => a.name.localeCompare(b.name, 'de'));
        const before = betterPics.size;
        findBetterPics();
        if (state.view === 'einkauf') renderShop();
        else if (betterPics.size !== before) { renderStage(); renderRows(); }
      });
    }
  }
  // Aktuelle Meldungen zu einer Artikelnummer direkt bei Open Prices nachfragen
  async function refreshLive(ean) {
    if (!ean || state.live[ean]) return;
    state.live[ean] = [];
    try {
      const r = await fetchJson(`https://prices.openfoodfacts.org/api/v1/prices?product_code=${encodeURIComponent(ean)}&currency=CHF&order_by=-date&size=50`, 9000);
      if (r.ok && r.json && Array.isArray(r.json.items)) {
        state.live[ean] = fromLive(r.json.items);
        priceMemo.clear();
        if (state.live[ean].length && state.view === 'einkauf') renderShop();
      }
    } catch (e) { delete state.live[ean]; }
  }
  const knownOf = (ean) => (ean && state.open && state.open.produkte && state.open.produkte[ean]) || null;
  // Alle Preise zu einem Listeneintrag: von Hand gepflegte und gemeldete, günstigster zuerst
  // Hat ein Listeneintrag kein eigenes Bild, zeigt er das des passendsten Produkts
  const picFromOffers = (s) => { const r = pricesFor(s).rows; const hit = r.find((o) => o.img && !o.other) || r.find((o) => o.img); return hit ? hit.img : ''; };
  let priceMemo = new Map();
  let reportedMemo = null;
  // Gemeldete Preise der letzten 18 Monate für Händler ohne eigenes Sortiment in der App
  function reportedPool() {
    const skip = state.cats.map((c) => shopKey(c.name)).filter(Boolean);
    const key = `${skip.join(',')}|${state.open ? state.open.stand : ''}`;
    if (!reportedMemo || reportedMemo.key !== key) reportedMemo = { key, cats: reportedCats(state.open, skip, toISO(addDays(-550))) };
    return reportedMemo.cats;
  }
  const ownKey = (s) => str(s.ean) || plain(`${s.name} ${s.detail || ''}`);
  function pricesFor(s) {
    const memoKey = `${s.id}|${s.name}|${s.ean || ''}`;
    if (priceMemo.has(memoKey)) return priceMemo.get(memoKey);
    const rows = [];
    const shops = (state.prices && state.prices.haendler) || {};
    const ship = (k) => (k && shops[k] ? shops[k].versand : '');
    const has = (k) => k && rows.some((o) => shopKey(o.shop) === k);
    // 0. Preise, die du selbst im Laden abgelesen und eingetragen hast
    for (const [k, v] of Object.entries(state.own[ownKey(s)] || {})) if (SHOP_NAMES[k] && typeof v.p === 'number') rows.push({ shop: SHOP_NAMES[k], preis: v.p, note: [`Von dir eingetragen am ${shortDate(v.d)}.`, ship(k)].filter(Boolean).join(' '), quelle: '', src: 'own' });
    // 1. Genau das gewählte Produkt aus einem Sortiment
    const own = s.kat && state.cats.find((c) => c.id === s.kat.h);
    const exact = own ? own.list.find((x) => x.url === s.kat.u) : null;
    const from = (c, x) => (c.reported ? `Gemeldet in ${x.ort || 'einem Laden'} am ${shortDate(x.date)}.`
      : c.aktion ? `Aktion diese Woche${x.statt ? `, statt ${money(x.statt)}` : ''}. Stand ${shortDate(c.stand)}.` : `Sortiment vom ${shortDate(c.stand)}.`);
    if (exact && !has(shopKey(own.name))) rows.push({ shop: own.name, preis: exact.preis, img: exact.img, note: [from(own, exact), ship(shopKey(own.name))].filter(Boolean).join(' '), quelle: exact.url, src: 'kat' });
    // 2. Für genau diese Artikelnummer im Laden gemeldete Preise
    const ean = str(s.ean), snap = knownOf(ean);
    for (const a of latestPerShop([].concat(snap ? snap.a : [], state.live[ean] || []))) {
      const k = shopKey(a.l);
      if (has(k)) continue;
      const where = `Gemeldet in ${a.o || 'einem Laden'} am ${shortDate(a.d)}${a.r ? ', Aktionspreis' : ''}.`;
      rows.push({ shop: a.l, preis: a.p, note: [where, ship(k)].filter(Boolean).join(' '), quelle: '', src: 'gemeldet' });
    }
    // 3. Von Hand erhobene Preise
    const entry = priceEntry(state.prices, `${s.name} ${s.detail || ''}`);
    if (entry) for (const o of offersOf(state.prices, entry)) if (!has(shopKey(o.shop))) rows.push({ shop: o.shop, preis: o.preis, note: o.versand, quelle: o.quelle, src: 'hand' });
    // 4. Bei den übrigen Händlern das am besten passende Produkt: aus ihrem Sortiment, bei Migros und Coop aus gemeldeten Preisen
    const parts = String(s.detail || '').split(',').map((x) => x.trim()).filter(Boolean);
    const q = exact ? { name: exact.name, brand: exact.brand, size: exact.sk } : { name: s.name, brand: parts.length && !sizeKey(parts[0]) ? parts[0] : '', size: sizeKey(s.detail) || sizeKey(s.name) };
    for (const o of catOffers(state.cats.concat(reportedPool()), q.name, q.size, q.brand)) {
      if (has(shopKey(o.c.name))) continue;
      const what = [o.x.title, catLabel(o.x)].filter(Boolean).join(', ');
      const label = !o.brandOk ? 'Andere Marke' : !o.same ? 'Andere Packung' : o.pack ? 'Packung' : 'Passendstes Produkt';
      rows.push({ shop: o.c.name, preis: o.x.preis, img: o.x.img, other: !o.same || !o.brandOk, note: [`${label}: ${what}. ${from(o.c, o.x)}`, ship(shopKey(o.c.name))].filter(Boolean).join(' '), quelle: o.x.url, src: o.c.reported ? 'gemeldet' : 'kat' });
    }
    rows.sort((a, b) => (a.other ? 1 : 0) - (b.other ? 1 : 0) || a.preis - b.preis || a.shop.localeCompare(b.shop, 'de'));
    const out = { rows, entry };
    priceMemo.set(memoKey, out);
    return out;
  }

  /* ---------- Bilder ---------- */
  // Produktfoto, sonst der Anfangsbuchstabe als Monogramm
  function fillPic(host, it, big) {
    host.replaceChildren();
    const mono = () => host.replaceChildren(el('span', 'mono', (String(it.name || '?').trim()[0] || '?').toUpperCase()));
    const small = httpsUrl((it.id && betterPics.get(it.id)) || it.img);
    if (!small) { mono(); return; }
    const large = big ? largePic(small) : small;
    const img = new Image();
    img.alt = '';
    img.decoding = 'async';
    if (!big) img.loading = 'lazy';
    img.referrerPolicy = 'no-referrer';
    img.addEventListener('error', () => { if (img.src !== small) img.src = small; else mono(); });
    img.src = large;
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
    if (bestand) { renderStage(state.firstStage); state.firstStage = false; renderRows(); } else { renderShop(); }
    state.newId = null;
  }

  /* ---------- Bühne: Produkte liegen wie Teller auf einem Drehteller ---------- */
  const TABS = [['zuerst', 'Zuerst essen'], ['frisch', 'Frisch'], ['alle', 'Alle']];
  const calm = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const slides = () => Array.from($('deck').children);
  const stageMap = new Map();
  function groupsOf() {
    const items = sortItems(state.items);
    return { zuerst: items.filter(isUrgent), frisch: items.filter((it) => !isUrgent(it)), alle: items };
  }
  // Jeder Teller bekommt seine Lage auf dem Bogen: --p = Abstand zur Mitte in Tellerbreiten
  function paintWheel() {
    const d = $('deck'), mid = d.scrollLeft + d.clientWidth / 2;
    let best = null, bestAbs = Infinity;
    for (const s of d.children) {
      const w = s.offsetWidth || 1, p = (s.offsetLeft + w / 2 - mid) / w, a = Math.abs(p);
      s.style.setProperty('--p', p.toFixed(3));
      s.style.setProperty('--d', Math.min(a, 1.8).toFixed(3));
      if (a < bestAbs) { bestAbs = a; best = s; }
    }
    if (best && !best.classList.contains('is-on')) activate(best);
  }
  function centre(slide, smooth) {
    const d = $('deck');
    d.scrollTo({ left: slide.offsetLeft - (d.clientWidth - slide.offsetWidth) / 2, behavior: smooth && !calm() ? 'smooth' : 'auto' });
  }
  function activate(slide) {
    slides().forEach((s) => s.classList.toggle('is-on', s === slide));
    const it = stageMap.get(slide.dataset.key);
    $('stage').dataset.tone = slide.dataset.tone || 'ok';
    const cap = $('cap');
    if (cap.dataset.key !== slide.dataset.key) {
      cap.dataset.key = slide.dataset.key;
      cap.classList.remove('is-swap');
      void cap.offsetWidth;
      cap.classList.add('is-swap');
    }
    const actions = $('capActions');
    actions.replaceChildren();
    const act = (text, ink, run) => { const b = el('button', ink ? 'pill is-ink' : 'pill', text); b.type = 'button'; b.addEventListener('click', run); actions.append(b); };
    if (!it) {
      $('capChip').hidden = true;
      $('capName').textContent = 'Halte einen Strichcode vor die Kamera';
      $('capMeta').textContent = 'Name und Foto kommen automatisch. Du trägst nur das Ablaufdatum ein.';
      act('Erstes Produkt scannen', true, openScanner);
      return;
    }
    const n = daysLeft(it.mhd);
    $('capChip').hidden = false;
    $('capChip').textContent = n === null ? 'Kein Datum' : n < 0 ? `Abgelaufen ${chipOf(n).toLowerCase()}` : n <= 1 ? `Läuft ${chipOf(n).toLowerCase()} ab` : `Noch ${n} Tage`;
    $('capName').textContent = it.name;
    $('capMeta').textContent = metaOf(it);
    act('Aufgebraucht', true, () => useOne(it, false));
    act('Mehr', false, () => openItem(it));
  }
  function plateOf(it, i) {
    const n = daysLeft(it.mhd);
    const s = el('button', 'slide');
    s.type = 'button';
    s.dataset.key = it.id;
    s.dataset.tone = toneOf(n);
    s.style.setProperty('--i', String(i));
    s.setAttribute('aria-label', `${it.name}, ${relLong(n)}`);
    const orbit = el('span', 'orbit'), plate = el('span', 'plate');
    fillPic(plate, it, true);
    orbit.append(plate);
    s.append(orbit);
    s.addEventListener('click', () => { if (s.classList.contains('is-on')) openItem(it); else centre(s, true); });
    return s;
  }
  function renderStage(spin) {
    const deck = $('deck'), g = groupsOf(), all = g.alle;
    const onNow = slides().find((s) => s.classList.contains('is-on'));
    let keepKey = onNow ? onNow.dataset.key : null;
    // Reiter: der gewählte bleibt, solange er Produkte hat; ein neues Produkt holt seinen Reiter nach vorn
    const fresh = state.newId ? all.find((it) => it.id === state.newId) : null;
    let tab = state.tab;
    if (fresh) { tab = isUrgent(fresh) ? 'zuerst' : 'frisch'; keepKey = fresh.id; spin = true; }
    if (!tab || !g[tab].length) tab = g.zuerst.length ? 'zuerst' : g.frisch.length ? 'frisch' : 'alle';
    if (tab !== state.tab) spin = true;
    state.tab = tab;
    const u = g.zuerst.length, n = all.length;
    $('title').textContent = !n ? 'Was ist im Kühlschrank?' : u ? `${u === 1 ? '1 Produkt' : `${u} Produkte`} zuerst essen` : 'Alles frisch';
    $('heroSub').textContent = !n ? 'Scanne dein erstes Produkt. Name und Foto kommen automatisch.'
      : u ? `${n === 1 ? '1 Produkt' : `${n} Produkte`} im Kühlschrank.`
      : `${n === 1 ? '1 Produkt' : `${n} Produkte`} im Kühlschrank, nichts drängt.`;
    $('cueBtn').textContent = !n ? 'So geht es' : u ? 'Zeigen, was zuerst' : 'Zeigen, was drin ist';
    const tabs = $('tabs');
    tabs.hidden = n === 0;
    tabs.replaceChildren(...TABS.map(([id, text]) => {
      const b = el('button', 'tab');
      b.type = 'button';
      b.append(el('span', '', text), el('span', 'tab-n', String(g[id].length)));
      b.setAttribute('aria-pressed', String(id === tab));
      b.disabled = g[id].length === 0;
      b.addEventListener('click', () => setTab(id));
      return b;
    }));
    stageMap.clear();
    let list;
    if (!n) {
      const s = el('div', 'slide');
      s.dataset.key = 'leer';
      s.dataset.tone = 'ok';
      s.style.setProperty('--i', '0');
      const orbit = el('span', 'orbit'), plate = el('span', 'plate');
      plate.append(el('span', 'bars'));
      orbit.append(plate);
      s.append(orbit);
      list = [s];
    } else {
      list = g[tab].map((it, i) => { stageMap.set(it.id, it); return plateOf(it, i); });
    }
    deck.classList.remove('is-leaving');
    const seen = deckSeen || calm();
    deck.classList.toggle('is-spin', !!spin && seen);
    deck.classList.toggle('is-wait', !!spin && !seen);
    deck.replaceChildren(...list);
    const target = list.find((s) => s.dataset.key === keepKey) || list[0];
    $('cap').dataset.key = spin ? '' : target.dataset.key;
    centre(target, false);
    activate(target);
    paintWheel();
  }
  function setTab(id) {
    if (id === state.tab) return;
    const go = () => { state.tab = id; renderStage(true); };
    if (calm()) { go(); return; }
    $('deck').classList.add('is-leaving');
    setTimeout(go, 260);
  }
  // Auftakt: Scrollen zieht den Kühlschrank zurück, Kippen des Handys kippt ihn mit
  let deckSeen = false, introRaf = 0;
  new IntersectionObserver((entries, io) => {
    if (!entries.some((e) => e.isIntersecting)) return;
    deckSeen = true;
    io.disconnect();
    const d = $('deck');
    if (d.classList.contains('is-wait')) { d.classList.remove('is-wait'); void d.offsetWidth; d.classList.add('is-spin'); }
  }, { threshold: 0.45 }).observe($('deck'));
  // Clips als Einzelbilder. Drei Rollen, eine pro Moment im Leben eines Produkts:
  // Kühlschrank = was drin ist, Milchtüte = verabschiedet sich, wenn etwas aufgebraucht ist, Tasche = was nachgekauft wird.
  function makeClip(canvasId, count, dir, inOrder) {
    const c = { frames: new Array(count).fill(null), shown: -1, at: 0, ctx: null, raf: 0, started: false, count };
    c.draw = (index) => {
      const want = Math.max(0, Math.min(count - 1, Math.round(index)));
      let pick = -1;
      for (let d = 0; d < count && pick < 0; d++) { if (c.frames[want - d]) pick = want - d; else if (c.frames[want + d]) pick = want + d; }
      if (pick < 0 || pick === c.shown) return pick >= 0;
      const el2 = $(canvasId);
      if (!c.ctx) c.ctx = el2.getContext('2d');
      c.ctx.clearRect(0, 0, el2.width, el2.height);
      c.ctx.drawImage(c.frames[pick], 0, 0, el2.width, el2.height);
      c.shown = pick;
      if (c.onDraw) c.onDraw();
      return true;
    };
    // Laden: der Reihe nach, wenn der Clip von vorn abgespielt wird; sonst erst grob (jedes achte Bild), dann die Lücken
    c.load = () => {
      if (c.started) return;
      c.started = true;
      const order = [];
      for (const step of inOrder ? [1] : [8, 4, 2, 1]) for (let k = 0; k < count; k += step) if (!order.includes(k)) order.push(k);
      if (!inOrder && !order.includes(count - 1)) order.splice(1, 0, count - 1);
      let next = 0;
      const one = () => {
        if (next >= order.length) return;
        const k = order[next++], img = new Image();
        img.decoding = 'async';
        img.onload = () => { c.frames[k] = img; c.shown = -1; c.draw(c.at); one(); };
        img.onerror = one;
        img.src = `img/${dir}/f${String(k).padStart(3, '0')}.webp`;
      };
      for (let k = 0; k < (inOrder ? 6 : 4); k++) one();
    };
    // Spielt mit fester Geschwindigkeit bis zum Zielbild, vorwärts oder rückwärts
    c.playTo = (target, fps, done) => {
      cancelAnimationFrame(c.raf);
      if (calm()) { c.at = target; c.draw(target); if (done) done(); return; }
      let last = performance.now();
      const step = (now) => {
        const left = target - c.at;
        if (!left) { if (done) done(); return; }
        c.at += Math.sign(left) * Math.min(Math.abs(left), Math.max(0.2, (now - last) / 1000 * fps));
        last = now;
        c.draw(c.at);
        c.raf = requestAnimationFrame(step);
      };
      c.raf = requestAnimationFrame(step);
    };
    return c;
  }
  const fridgeClip = makeClip('clip', 73, 'kuehl2', false);
  fridgeClip.onDraw = () => $('fridge').classList.add('is-live');
  const bagClip = makeClip('bagClip', 77, 'tasche', true);
  const byeClip = makeClip('byeClip', 74, 'tuete', true);
  // Kühlschrank: der erste Wisch nach unten spielt den ganzen Clip ab, zurück ganz oben läuft er rückwärts
  let fridgeOpen = false;
  function paintIntro() {
    const intro = $('intro'), pin = $('introPin');
    const hold = Math.max(0, intro.offsetHeight - pin.offsetHeight), top = -intro.getBoundingClientRect().top;
    intro.style.setProperty('--s', Math.min(1, Math.max(0, (top - hold) / (pin.offsetHeight * 0.7))).toFixed(3));
    if (!intro.classList.contains('is-scrub')) return;
    if (top > 10 && !fridgeOpen) { fridgeOpen = true; fridgeClip.playTo(fridgeClip.count - 1, 44); }
    else if (top <= 2 && fridgeOpen) { fridgeOpen = false; fridgeClip.playTo(0, 80); }
  }
  window.addEventListener('scroll', () => {
    if (introRaf) return;
    introRaf = requestAnimationFrame(() => { introRaf = 0; paintIntro(); });
  }, { passive: true });
  window.addEventListener('resize', paintIntro);
  // Nur mit Bewegung und genug Platz in der Höhe; sonst bleibt der Kühlschrank ein ruhiges Bild
  if (!calm() && window.innerHeight >= 560) {
    $('intro').classList.add('is-scrub');
    setTimeout(fridgeClip.load, 300);
    setTimeout(byeClip.load, 2500);
    $('fridge').addEventListener('click', () => { fridgeOpen = !fridgeOpen; fridgeClip.playTo(fridgeOpen ? fridgeClip.count - 1 : 0, fridgeOpen ? 44 : 80); });
  }
  // Tasche: so voll wie die Einkaufsliste. Ruhebilder des Clips: leer, Milch drin, Eier drin, Apfel drin.
  const BAG_REST = [0, 34, 52, 76];
  // Immer nur ein Produkt aufs Mal: bis zum nächsten Ruhebild spielen, kurz halten, dann erst das nächste
  let bagStep = 0, bagGoal = 0, bagTimer = 0, bagBusy = false;
  function bagNext() {
    clearTimeout(bagTimer);
    if (bagStep === bagGoal) { bagBusy = false; return; }
    bagBusy = true;
    bagStep += bagGoal > bagStep ? 1 : -1;
    bagClip.playTo(BAG_REST[bagStep], bagGoal >= bagStep ? 24 : 40, () => { bagTimer = setTimeout(bagNext, 650); });
  }
  function paintBag(openCount) {
    bagClip.load();
    bagGoal = Math.min(3, openCount);
    if (!bagBusy) bagNext();
  }
  // Milchtüte: winkt kurz und löst sich auf, wenn das letzte Stück eines Produkts weg ist
  let byeTimer = 0;
  function sayBye() {
    if (calm() || !byeClip.frames[0]) return;
    const b = $('bye');
    clearTimeout(byeTimer);
    b.hidden = false;
    b.classList.remove('is-out');
    byeClip.at = 0; byeClip.shown = -1; byeClip.draw(0);
    byeClip.playTo(byeClip.count - 1, 27, () => { b.classList.add('is-out'); byeTimer = setTimeout(() => { b.hidden = true; }, 350); });
  }
  $('cueBtn').addEventListener('click', () => ($('tabs').hidden ? $('deck') : $('tabs')).scrollIntoView({ behavior: calm() ? 'auto' : 'smooth', block: 'start' }));
  const tiltTo = (rx, ry) => { const f = $('fridge'); f.style.setProperty('--rx', `${rx.toFixed(2)}deg`); f.style.setProperty('--ry', `${ry.toFixed(2)}deg`); };
  const clampTo = (v, m) => Math.max(-m, Math.min(m, v));
  let rest = null;
  if (!calm()) {
    window.addEventListener('deviceorientation', (e) => {
      if (typeof e.beta !== 'number' || typeof e.gamma !== 'number') return;
      // Ruhelage folgt langsam der Haltung, damit der Kühlschrank nicht schief stehen bleibt
      rest = rest ? { b: rest.b * 0.97 + e.beta * 0.03, g: rest.g * 0.97 + e.gamma * 0.03 } : { b: e.beta, g: e.gamma };
      tiltTo(clampTo((rest.b - e.beta) * 0.5, 9), clampTo((e.gamma - rest.g) * 0.6, 12));
    }, { passive: true });
    $('intro').addEventListener('pointermove', (e) => {
      if (e.pointerType !== 'mouse') return;
      const r = $('intro').getBoundingClientRect();
      tiltTo(clampTo((0.5 - (e.clientY - r.top) / r.height) * 14, 9), clampTo(((e.clientX - r.left) / r.width - 0.5) * 20, 12));
    });
  }
  let wheelRaf = 0;
  $('deck').addEventListener('scroll', () => {
    if (wheelRaf) return;
    wheelRaf = requestAnimationFrame(() => { wheelRaf = 0; paintWheel(); });
  }, { passive: true });
  window.addEventListener('resize', () => { const on = slides().find((s) => s.classList.contains('is-on')); if (on && state.view === 'bestand') { centre(on, false); paintWheel(); } });
  $('deck').addEventListener('keydown', (e) => {
    if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
    const all = slides(), i = all.findIndex((s) => s.classList.contains('is-on')), next = all[i + (e.key === 'ArrowRight' ? 1 : -1)];
    if (!next) return;
    e.preventDefault();
    centre(next, true);
    if (next.focus) next.focus({ preventScroll: true });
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
  // Fehlt ein Preis, kannst du ihn im Laden ablesen und selbst eintragen: er bleibt auf diesem Gerät
  function ownPriceForm(s) {
    const f = el('form', 'own');
    const sel = el('select'); sel.setAttribute('aria-label', 'Laden');
    for (const [k, n] of Object.entries(SHOP_NAMES)) { const o = el('option', '', n); o.value = k; sel.append(o); }
    const inp = el('input'); inp.type = 'text'; inp.inputMode = 'decimal'; inp.placeholder = 'Preis, z. B. 2.95'; inp.setAttribute('aria-label', 'Preis in Franken');
    const btn = el('button', 'pill is-ink', 'Speichern'); btn.type = 'submit';
    const mine = () => (state.own[ownKey(s)] || {})[sel.value];
    const look = el('a', 'own-look', '');
    look.target = '_blank'; look.rel = 'noopener';
    const sync = () => {
      const m = mine(); inp.value = m ? m.p.toFixed(2) : '';
      const shop = SHOPS.find((x) => shopKey(x[0]) === sel.value);
      look.hidden = !shop;
      if (shop) { look.textContent = `Preis bei ${shop[0]} nachsehen`; look.href = shop[1](encodeURIComponent(s.name)); }
    };
    sel.addEventListener('change', sync);
    sync();
    f.append(el('span', 'own-title', 'Preis selbst eintragen'), sel, inp, btn, look, el('span', 'own-hint', 'Leer speichern löscht deinen Preis für diesen Laden.'));
    f.addEventListener('submit', (e) => {
      e.preventDefault();
      const v = parseFloat(inp.value.replace(',', '.').replace(/[^0-9.]/g, '')), key = ownKey(s);
      const mineAll = Object.assign({}, state.own[key]);
      if (inp.value.trim() === '') delete mineAll[sel.value];
      else if (v > 0 && v < 1000) mineAll[sel.value] = { p: Math.round(v * 100) / 100, d: toISO(today()) };
      else { inp.focus(); return; }
      if (Object.keys(mineAll).length) state.own[key] = mineAll; else delete state.own[key];
      lsWrite('kd.ownPrices', state.own);
      renderShop();
    });
    return f;
  }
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
      box.append(links, ownPriceForm(s));
      return box;
    }
    const qty = qtyOf(s);
    for (const o of rows) {
      const row = el('div', o.other ? 'offer is-part' : o.preis === rows[0].preis ? 'offer is-best' : 'offer');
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
    if (rows.some((o) => o.src === 'kat')) parts.push('Sortimentspreise stammen von den Produktseiten der Händler und werden jede Woche neu geladen.');
    if (rows.some((o) => o.src === 'hand')) parts.push(`Einzelne Preise von Hand erhoben am ${shortDate(state.prices.stand)}.`);
    if (rows.some((o) => o.src === 'gemeldet')) parts.push('Gemeldete Preise stammen von Open Prices und gelten für den genannten Laden und Tag.');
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
    box.append(foot, ownPriceForm(s));
    return box;
  }
  /* ---------- Wo einkaufen: online oder in der Nähe ---------- */
  const ONLINE = [['migros', 'Migros Online', 'https://www.migros.ch/de'], ['coop', 'Coop', 'https://www.coop.ch/de/'], ['volg', 'Volg', 'https://www.volgshop.ch/'], ['landi', 'Landi', 'https://www.landi.ch/shop']];
  let lastBasket = null, nearShops = null, nearMe = null, nearMap = null;
  const sumFor = (key) => (lastBasket && key ? lastBasket.shops.find((e) => shopKey(e.shop) === key) : null);
  const sumText = (key) => { const e = sumFor(key); return e ? (e.n === lastBasket.total ? `Dein Einkauf: ${money(e.sum)}` : `Dein Einkauf ist hier unvollständig: Preis fehlt für ${e.missing.length} von ${lastBasket.total} Produkten.`) : (lastBasket && lastBasket.total ? 'Für deine Liste ist hier kein Preis bekannt.' : ''); };
  function renderWhere() {
    const shops = (state.prices && state.prices.haendler) || {};
    const box = $('whereOnline');
    box.replaceChildren();
    for (const [key, name, url] of ONLINE) {
      const row = el('div', 'offer');
      const a = el('a', 'route', 'Zum Shop');
      a.href = url; a.target = '_blank'; a.rel = 'noopener';
      row.append(el('span', 'offer-shop', name), a, el('span', 'offer-ship', [sumText(key), shops[key] ? shops[key].versand : ''].filter(Boolean).join(' ')));
      box.append(row);
    }
    box.append(el('p', 'offers-foot', 'Aldi, Lidl und Denner verkaufen Lebensmittel nur in der Filiale.'));
    if (nearShops) paintNear();
  }
  function paintNear() {
    const list = $('nearList');
    list.replaceChildren();
    if (!nearShops.length) { $('nearMsg').textContent = 'In 20 km Umkreis kenne ich keinen Lebensmittelladen. Die Liste deckt die Schweiz ab.'; return; }
    $('nearMsg').textContent = `${nearShops.length} Läden in deiner Nähe, der nächste zuerst. Entfernung in Luftlinie.`;
    nearShops.forEach((x, i) => {
      const row = el('div', 'offer');
      const a = el('a', 'route', 'Route');
      a.href = `https://www.google.com/maps/dir/?api=1&destination=${x.lat},${x.lon}`; a.target = '_blank'; a.rel = 'noopener';
      row.append(el('span', 'offer-shop', x.label), el('span', 'offer-price', metres(x.d)), el('span', 'offer-ship', [x.addr, sumText(x.key)].filter(Boolean).join('. ')), a);
      list.append(row);
    });
  }
  const loadOnce = (tag, attrs) => new Promise((ok, bad) => { const n = document.createElement(tag); Object.assign(n, attrs); n.onload = ok; n.onerror = bad; document.head.append(n); });
  async function showMap() {
    const host = $('nearMap');
    host.hidden = false;
    try {
      if (!window.L) { await loadOnce('link', { rel: 'stylesheet', href: 'vendor/leaflet.css' }); await loadOnce('script', { src: 'vendor/leaflet.js' }); }
      const L = window.L;
      if (nearMap) nearMap.remove();
      nearMap = L.map(host, { zoomControl: true, attributionControl: true });
      L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '© OpenStreetMap' }).addTo(nearMap);
      const pts = [[nearMe.lat, nearMe.lon]];
      L.marker(pts[0], { icon: L.divIcon({ className: '', html: '<div class="map-pin is-me"></div>', iconSize: [18, 18] }), title: 'Du bist hier' }).addTo(nearMap);
      nearShops.forEach((x, i) => {
        pts.push([x.lat, x.lon]);
        const pin = el('div', 'map-tag', x.chain.length > 16 ? `${x.chain.slice(0, 15)}…` : x.chain);
        L.marker([x.lat, x.lon], { icon: L.divIcon({ className: 'map-tag-at', html: pin.outerHTML, iconSize: [0, 0] }), title: x.label, zIndexOffset: 1000 - i * 10 }).addTo(nearMap).bindPopup(el('span', '', `${x.label}, ${metres(x.d)}`));
      });
      nearMap.fitBounds(pts, { padding: [28, 28], maxZoom: 16 });
    } catch (e) { host.hidden = true; }
  }
  let shopFile = null;
  async function findNear() {
    const msg = $('nearMsg'), btn = $('nearBtn');
    if (!navigator.geolocation) { msg.textContent = 'Dieser Browser gibt keinen Standort her.'; return; }
    btn.disabled = true;
    msg.textContent = 'Ich frage deinen Standort ab …';
    let pos;
    try { pos = await new Promise((ok, bad) => navigator.geolocation.getCurrentPosition(ok, bad, { enableHighAccuracy: false, timeout: 15000, maximumAge: 300000 })); }
    catch (e) { btn.disabled = false; msg.textContent = e && e.code === 1 ? 'Ohne deine Zustimmung zeige ich keine Läden in der Nähe. Du kannst den Standort in den Einstellungen des Browsers für diese Seite erlauben.' : 'Der Standort liess sich nicht bestimmen. Versuch es draussen oder mit WLAN noch einmal.'; return; }
    // Auf rund 100 Meter gerundet: genau genug für Läden, ungenauer als deine Adresse
    nearMe = { lat: Math.round(pos.coords.latitude * 1000) / 1000, lon: Math.round(pos.coords.longitude * 1000) / 1000 };
    msg.textContent = 'Ich suche Läden in der Nähe …';
    // Die Ladenliste der Schweiz liegt bei der App: gesucht wird auf dem Gerät, der Standort geht dafür nirgends hin
    let found = null;
    try {
      if (!shopFile) { const r = await fetchJson('data/laeden-ch.json', 25000); if (r.ok && r.json && Array.isArray(r.json.laeden)) shopFile = r.json.laeden; }
      if (shopFile) {
        for (const km of [3, 8, 20]) {
          const dLat = km / 111, dLon = km / (111 * Math.cos(nearMe.lat * Math.PI / 180));
          const box = shopFile.filter((x) => Math.abs(x[0] - nearMe.lat) <= dLat && Math.abs(x[1] - nearMe.lon) <= dLon)
            .map((x) => ({ lat: x[0], lon: x[1], tags: { name: x[2], brand: x[3], 'addr:street': x[4], 'addr:city': x[5] } }));
          found = shopsNear(box, nearMe, 12).filter((x) => x.d <= km * 1000);
          if (found.length >= 3) break;
        }
      }
    } catch (e) { /* unten gemeldet */ }
    btn.disabled = false;
    if (!found) { msg.textContent = 'Die Ladenliste liess sich nicht laden. Prüf die Verbindung und versuch es noch einmal.'; return; }
    nearShops = found;
    btn.textContent = 'Standort neu abfragen';
    paintNear();
    if (found.length) showMap();
  }
  $('nearBtn').addEventListener('click', findNear);
  const whereTab = (near) => {
    $('whereOnlineBtn').setAttribute('aria-pressed', String(!near)); $('whereNearBtn').setAttribute('aria-pressed', String(near));
    $('whereOnline').hidden = near; $('whereNear').hidden = !near;
    if (near && nearMap) setTimeout(() => nearMap.invalidateSize(), 50);
  };
  $('whereOnlineBtn').addEventListener('click', () => whereTab(false));
  $('whereNearBtn').addEventListener('click', () => whereTab(true));
  function renderSum(openItems) {
    const box = $('sum');
    const b = basket(openItems.map((s) => ({ name: s.name, qty: qtyOf(s), rows: pricesFor(s).rows.filter((o) => !o.other) })));
    lastBasket = b;
    renderWhere();
    box.hidden = !b.mix || openItems.length < 2;
    if (box.hidden) return;
    const shops = (state.prices && state.prices.haendler) || {};
    const rows = $('sumRows');
    rows.replaceChildren();
    const lack = (list) => `Preis fehlt für: ${list.join(', ')}.`;
    const line = (title, price, note, cls) => {
      const r = el('div', cls ? `offer ${cls}` : 'offer');
      r.append(el('span', 'offer-shop', title), el('span', 'offer-price', price), el('span', 'offer-ship', note));
      rows.append(r);
    };
    // Eine Summe steht nur dort, wo für jedes Produkt der Liste ein Preis bekannt ist. Sonst steht, was fehlt.
    const full = b.shops.filter((e) => e.n === b.total), part = b.shops.filter((e) => e.n < b.total);
    if (b.mix.n === b.total) line('Günstigste Mischung', money(b.mix.sum), 'Jedes Produkt dort, wo es am wenigsten kostet.', 'is-best');
    else line('Günstigste Mischung', 'unvollständig', `${lack(b.mix.missing)} Die übrigen kosten zusammen ${money(b.mix.sum)}.`, 'is-part');
    for (const e of full) { const k = shopKey(e.shop); line(`Alles bei ${e.shop}`, money(e.sum), k && shops[k] ? shops[k].versand : '', ''); }
    for (const e of part.slice(0, 6)) line(`Bei ${e.shop}`, 'unvollständig', `${lack(e.missing)} Bekannt: ${money(e.sum)} für ${e.n} von ${b.total} Produkten.`, 'is-part');
    if (part.length || b.mix.n < b.total) rows.append(el('p', 'offers-foot', 'Fehlende Preise kannst du beim Produkt unter «Preis selbst eintragen» ergänzen, zum Beispiel vom Regal oder vom Kassenzettel.'));
  }
  function renderShop() {
    priceMemo = new Map();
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
      fillPic(thumb, s.img ? s : { name: s.name, img: picFromOffers(s) });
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
        tools.append(stepperOf(() => qtyOf(s), (v) => { s.qty = v; saveShop(); refreshPrice(); renderSum(state.shop.filter((x) => !x.done)); }, `Stückzahl ${s.name}`, true));
        const has = pricesFor(s).rows.length > 0;
        const line = el('button', has ? 'price-line' : 'price-line is-none');
        line.type = 'button';
        const label = el('span');
        line.append(label, svg('down'));
        const isOpen = () => state.openPrice === s.id;
        let panel = null;
        const paint = () => {
          const rows = pricesFor(s).rows, best = rows[0];
          label.textContent = best ? `ab ${money(best.preis * qtyOf(s))} bei ${joinNames(Array.from(new Set(rows.filter((o) => o.preis === best.preis && !o.other === !best.other).map((o) => o.shop))))}` : 'Noch kein Preis';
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
    const cnt = openItems.length;
    $('shopSub').textContent = !cnt ? 'Die Tasche ist noch leer.' : cnt === 1 ? '1 Produkt auf der Liste.' : `${cnt} Produkte auf der Liste.`;
    paintBag(cnt);
    renderSum(openItems);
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
    main.append(el('span', 'row-meta', x.line || `${x.best.l}${x.best.o ? ` ${x.best.o}` : ''}, ${shortDate(x.best.d)}`));
    row.append(pic, main, el('span', 'tag', money(x.best.p)));
    row.addEventListener('click', onPick);
    return row;
  }
  // Ein Sortimentsprodukt in der Form, die Zeilen und Einkaufsliste erwarten
  const catItem = (c, x) => ({ name: x.title, detail: catLabel(x), img: x.img, kat: { h: c.id, u: x.url }, line: [c.name, c.aktion ? (x.statt ? `Aktion, statt ${money(x.statt)}` : 'Aktion') : x.cat].filter(Boolean).join(', '), best: { l: c.name, o: '', d: c.stand, p: x.preis } });
  const count = (n) => n.toLocaleString('de-CH');
  function renderKnown() {
    const reported = knownList();
    const sources = state.cats.map((c) => ({ id: c.id, name: c.name, n: c.list.length }));
    if (reported.length) sources.push({ id: 'gemeldet', name: 'Gemeldet', n: reported.length });
    $('known').hidden = sources.length === 0;
    if (!sources.length) return;
    if (!sources.some((x) => x.id === state.knownSrc)) state.knownSrc = sources[0].id;
    const src = sources.find((x) => x.id === state.knownSrc);
    $('knownTally').textContent = `${count(sources.reduce((m, x) => m + x.n, 0))} Produkte`;
    $('knownSrc').replaceChildren(...sources.map((x) => {
      const b = el('button', 'tab');
      b.type = 'button';
      b.append(el('span', '', x.name), el('span', 'tab-n', count(x.n)));
      b.setAttribute('aria-pressed', String(x.id === src.id));
      b.addEventListener('click', () => { state.knownSrc = x.id; state.knownLimit = 6; renderKnown(); });
      return b;
    }));
    const cat = state.cats.find((c) => c.id === src.id);
    $('knownHint').textContent = cat
      ? (cat.aktion ? `Die Wochenaktionen von ${cat.name}, Stand ${shortDate(cat.stand)}. Das übrige Sortiment zeigt ${cat.name} online nicht.` : `Das Sortiment von ${cat.name} mit Preis und Bild, Stand ${shortDate(cat.stand)}. Wird jede Woche neu geladen.`)
      : 'Preise, die Leute in Schweizer Läden fotografiert und gemeldet haben, vor allem bei Migros und Coop.';
    const list = cat ? cat.list : reported;
    const ul = $('knownRows');
    ul.replaceChildren();
    for (const raw of list.slice(0, state.knownLimit)) {
      const x = cat ? catItem(cat, raw) : raw;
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
    if (p.kat && str(p.kat.h) && httpsUrl(p.kat.u)) row.kat = { h: str(p.kat.h), u: p.kat.u };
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
    const pick = (x) => () => { addToShop(x); $('findInput').value = ''; box.hidden = true; render(); };
    const fromCats = catSearch(state.cats, term, 10).map((h) => catItem(h.c, h.x));
    for (const x of fromCats) box.insertBefore(knownRow(x, pick(x)), msg);
    const priced = knownList().filter((x) => words.every((w) => `${x.name} ${x.detail}`.toLowerCase().includes(w))).slice(0, fromCats.length ? 3 : 5);
    for (const x of priced) box.insertBefore(knownRow(x, pick(x)), msg);
    const got = await findProducts(term);
    if (run !== findRun) return;
    const have = new Set(priced.map((x) => x.ean));
    const found = (got || []).filter((p) => !have.has(p.ean));
    if (got === null && !priced.length && !fromCats.length) { msg.textContent = 'Die Produktdatenbank antwortet gerade nicht. Du kannst den Artikel trotzdem so hinzufügen.'; return; }
    if (!found.length && !priced.length && !fromCats.length) { msg.textContent = 'Kein passendes Produkt gefunden.'; return; }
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
    fillPic($('itemPic'), it, true);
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
    if (before <= 1) sayBye();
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
    sayBye();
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
  /* Ablaufdatum lesen: nach dem Strichcode bleibt die Kamera offen und liest das aufgedruckte Datum */
  const ocr = { worker: null, loading: null, failed: false, canvas: document.createElement('canvas') };
  const wantDateScan = () => lsRead('kd.mhdScan', true) !== false;
  function loadOcr() {
    if (ocr.worker || ocr.failed) return Promise.resolve(ocr.worker);
    if (!ocr.loading) {
      ocr.loading = (async () => {
        const at = (f) => new URL(`vendor/tess/${f}`, location.href).href;
        if (!window.Tesseract) await loadScript('vendor/tess/tesseract.min.js');
        const w = await window.Tesseract.createWorker('eng', 1, { workerPath: at('worker.min.js'), corePath: at(''), langPath: at(''), gzip: true });
        await w.setParameters({ tessedit_char_whitelist: '0123456789./-: ', tessedit_pageseg_mode: '6' });
        ocr.worker = w;
        return w;
      })().catch(() => { ocr.failed = true; ocr.loading = null; return null; });
    }
    return ocr.loading;
  }
  // Der Ausschnitt im Rahmen, grau und kontrastreich: so liest die Texterkennung gedruckte Ziffern am besten
  function dateCrop(video) {
    const vw = video.videoWidth, vh = video.videoHeight;
    if (!vw || !vh) return null;
    // Das Video füllt den 4:3-Kasten (object-fit: cover). Gelesen wird nur ein schmaler Streifen in der Mitte: weniger Bild, schneller und genauer
    const boxRatio = 4 / 3, vr = vw / vh;
    const visW = vr > boxRatio ? vh * boxRatio : vw, visH = vr > boxRatio ? vh : vw / boxRatio;
    const sx = (vw - visW) / 2 + visW * 0.08, sy = (vh - visH) / 2 + visH * 0.36, sw = visW * 0.84, sh = visH * 0.28;
    const c = ocr.canvas, scale = Math.min(1.5, 820 / sw);
    c.width = Math.round(sw * scale); c.height = Math.round(sh * scale);
    const ctx = c.getContext('2d', { willReadFrequently: true });
    ctx.filter = 'grayscale(1) contrast(1.6)';
    ctx.drawImage(video, sx, sy, sw, sh, 0, 0, c.width, c.height);
    ctx.filter = 'none';
    return c;
  }
  function startDateScan(parsed) {
    scan.mode = 'date'; scan.pending = parsed; scan.seen = []; scan.reads = 0;
    $('camBox').classList.remove('is-hit');
    $('camBox').classList.add('is-date');
    // Aufgedruckte Daten sind klein: wenn die Kamera es kann, doppelt heranzoomen
    const track = scan.stream && scan.stream.getVideoTracks()[0], caps = track && track.getCapabilities ? track.getCapabilities() : {};
    if (caps.zoom && caps.zoom.max >= 1.5) track.applyConstraints({ advanced: [{ zoom: Math.min(caps.zoom.max, 2) }] }).catch(() => {});
    $('scanTitle').textContent = 'Ablaufdatum scannen';
    $('typeBtn').hidden = true; $('typeForm').hidden = true;
    $('skipDateBtn').hidden = false;
    $('scanMsg').textContent = ocr.worker ? 'Strichcode erkannt. Halte jetzt das aufgedruckte Datum in den schmalen Streifen.' : 'Strichcode erkannt. Die Texterkennung wird geladen …';
    scan.active = true;
    tick();
  }
  async function tickDate(v) {
    const crop = dateCrop(v);
    if (!crop) return;
    let iso = '', sure = false;
    // 1. Texterkennung des Handys, wo der Browser sie anbietet: sie ist am schnellsten
    if (ocr.native === undefined) { try { ocr.native = 'TextDetector' in window ? new window.TextDetector() : null; } catch (e) { ocr.native = null; } }
    if (ocr.native) {
      try { const found = await ocr.native.detect(crop); iso = readDate(found.map((x) => x.rawValue).join(' '), toISO(today())); sure = !!iso; }
      catch (e) { ocr.native = null; }
    }
    // 2. Sonst die mitgelieferte Texterkennung
    if (!iso) {
      const w = await loadOcr();
      if (scan.mode !== 'date' || !scan.active) return;
      if (!w && !ocr.native) { $('scanMsg').textContent = 'Die Texterkennung liess sich nicht laden. Trag das Datum von Hand ein.'; finishScan(scan.pending, false); return; }
      if (w) {
        try { const r = (await w.recognize(crop)).data; iso = readDate(r.text, toISO(today())); sure = !!iso && r.confidence >= 80; } catch (e) { iso = ''; }
      }
    }
    if (scan.mode !== 'date' || !scan.active) return;
    scan.reads++;
    if (iso) {
      // Sicher gelesen gilt sofort. Sonst erst, wenn dasselbe Datum zweimal kam: ein Lesefehler soll kein falsches Datum setzen
      if (sure || scan.seen.includes(iso)) { finishScan(Object.assign({}, scan.pending, { mhd: iso, art: 'mhd', read: true }), true); return; }
      scan.seen.push(iso);
      if (scan.seen.length > 4) scan.seen.shift();
    }
    $('scanMsg').textContent = scan.reads < 10 ? 'Halte das Datum in den schmalen Streifen, eine Handbreit entfernt.' : 'Ich kann das Datum nicht sicher lesen. Schalt das Licht ein oder trag es von Hand ein.';
  }
  async function tick() {
    if (!scan.active) return;
    const v = $('scanVideo');
    if (scan.mode === 'date') {
      if (v.readyState >= 2 && !scan.busy) { scan.busy = true; try { await tickDate(v); } finally { scan.busy = false; } }
      if (scan.active && scan.mode === 'date') scan.timer = setTimeout(tick, 30);
      return;
    }
    if (v.readyState >= 2 && !scan.busy) {
      scan.busy = true;
      let code = '';
      try { code = await readFrame(v); } catch (e) { code = ''; }
      scan.busy = false;
      if (code && scan.active) {
        const parsed = parseCode(code);
        if (parsed.ean) {
          // Stand das Datum nicht schon im Code, liest die Kamera es als Nächstes vom Aufdruck
          if (!parsed.mhd && wantDateScan()) { scan.active = false; if (navigator.vibrate) { try { navigator.vibrate(60); } catch (e) { /* ohne Vibration */ } } $('camBox').classList.add('is-hit'); setTimeout(() => { if ($('scanSheet').open && scan.stream) startDateScan(parsed); }, 320); return; }
          finishScan(parsed, true); return;
        }
        $('scanMsg').textContent = 'Das ist kein Produkt-Strichcode. Halte den Code mit den Ziffern darunter in den Rahmen.';
      }
    }
    scan.timer = setTimeout(tick, 120);
  }
  function stopCamera() {
    scan.active = false;
    scan.mode = 'code'; scan.pending = null;
    clearTimeout(scan.timer);
    if (scan.stream) { for (const t of scan.stream.getTracks()) t.stop(); scan.stream = null; }
    $('scanVideo').srcObject = null;
    $('camBox').classList.remove('is-hit', 'is-date');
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
    scan.mode = 'code'; scan.pending = null;
    $('camBox').classList.remove('is-date');
    $('scanTitle').textContent = 'Strichcode scannen';
    $('typeBtn').hidden = false; $('skipDateBtn').hidden = true;
    $('dateScanOn').checked = wantDateScan();
    if (wantDateScan()) loadOcr();          // schon laden, während der Strichcode gesucht wird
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
  $('skipDateBtn').addEventListener('click', () => { if (scan.pending) finishScan(scan.pending, false); });
  $('dateScanOn').addEventListener('change', () => {
    lsWrite('kd.mhdScan', $('dateScanOn').checked);
    if ($('dateScanOn').checked) loadOcr();
    else if (scan.mode === 'date' && scan.pending) finishScan(scan.pending, false);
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
    const dateNote = parsed.read ? ' Das Ablaufdatum habe ich vom Aufdruck gelesen: prüf es kurz.' : parsed.mhd ? ' Das Ablaufdatum stand im Code.' : '';
    if (r.hit) {
      $('fName').value = r.hit.name || '';
      $('fDetail').value = r.hit.detail || '';
      const official = officialPic(state.cats, r.hit.name, r.hit.detail);
      form.img = official ? official.img : httpsUrl(r.hit.img);
      fillPic($('foundPic'), { name: r.hit.name, img: form.img }, true);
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
