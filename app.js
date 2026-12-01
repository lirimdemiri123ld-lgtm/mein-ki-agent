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
  const statusOf = (it) => { const n = daysLeft(it.mhd); return n === null ? 'none' : n < 0 ? 'crit' : n <= 3 ? 'warn' : 'ok'; };
  const dateLabel = (it) => {
    const d = parseISO(it.mhd);
    if (!d) return '';
    const f = `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${String(d.getFullYear()).slice(2)}`;
    return it.art === 'verbrauch' ? `Verbr. bis ${f}` : it.art === 'geschaetzt' ? `Ca. bis ${f}` : `MHD ${f}`;
  };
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
  const sortItems = (list) => list.slice().sort((a, b) => {
    const da = parseISO(a.mhd) ? a.mhd : '9999', dbb = parseISO(b.mhd) ? b.mhd : '9999';
    return da < dbb ? -1 : da > dbb ? 1 : String(a.name).localeCompare(String(b.name), 'de');
  });

  const CATS = [
    ['milch', '🥛', 'Milch'], ['joghurt', '🥣', 'Joghurt'], ['kaese', '🧀', 'Käse'], ['butter', '🧈', 'Butter'],
    ['eier', '🥚', 'Eier'], ['fleisch', '🍗', 'Fleisch'], ['fisch', '🐟', 'Fisch'], ['aufschnitt', '🥓', 'Aufschnitt'],
    ['gemuese', '🥕', 'Gemüse'], ['salat', '🥬', 'Salat'], ['fruechte', '🍎', 'Früchte'], ['getraenk', '🧃', 'Getränke'],
    ['glas', '🫙', 'Glas, Sauce'], ['reste', '🍱', 'Reste'], ['fertig', '🍕', 'Fertiges'], ['sonstiges', '🛒', 'Sonstiges'],
  ];
  const CAT_KEYS = CATS.map((c) => c[0]);
  const GUESS = [
    ['getraenk', /saft|bier|wein|wasser|cola|eistee|ice ?tea|limo|sirup|smoothie|getränk|prosecco|schorle/],
    ['aufschnitt', /schinken|salami|aufschnitt|wurst|speck|cervelat|fleischkäse|landjäger|bündnerfleisch|mortadella/],
    ['joghurt', /jogh?urt|quark|skyr|pudding|dessert/],
    ['kaese', /käse|kaese|mozzarella|feta|gruy|emmentaler|parmesan|raclette|mascarpone|ricotta|halloumi/],
    ['butter', /butter|margarine/],
    ['eier', /(^|[^a-zäöü])ei(er)?($|[^a-zäöü])|eier/],
    ['milch', /milch|rahm|sahne|kefir|drink/],
    ['fisch', /fisch|lachs|thon|crevette|forelle|sushi/],
    ['fleisch', /poulet|huhn|hähnchen|fleisch|rind|schwein|hack|steak|kalb|lamm|trut|geschnetzelt/],
    ['glas', /konfi|marmelade|senf|ketchup|mayo|sauce|pesto|essiggurke|oliven|honig|aufstrich|dressing|hummus/],
    ['salat', /salat|rucola|spinat|nüssli/],
    ['gemuese', /rüebli|karotte|gemüse|gurke|tomate|zucchetti|paprika|peperoni|brokkoli|broccoli|lauch|zwiebel|kartoffel|pilz|champignon|kohl|sellerie|fenchel|aubergine|kürbis|radiesli|spargel/],
    ['fruechte', /apfel|äpfel|birne|banane|beere|traube|orange|zitrone|frucht|früchte|obst|kiwi|mango|melone|pfirsich|aprikose|kirsche|zwetschge|ananas/],
    ['fertig', /pizza|lasagne|fertig|teig|tortellini|ravioli|gnocchi|suppe|sandwich|wrap|tofu|vegi|plant/],
    ['reste', /rest/],
  ];
  const guessCat = (name) => { const s = String(name || '').toLowerCase(); const hit = GUESS.find((g) => g[1].test(s)); return hit ? hit[0] : 'sonstiges'; };
  const catOf = (it) => CATS.find((c) => c[0] === it.kat) || CATS.find((c) => c[0] === guessCat(it.name));
  const matches = (it, q) => { const s = q.trim().toLowerCase(); return !s || `${it.name} ${it.detail || ''}`.toLowerCase().includes(s); };

  // Kategorien von Open Food Facts auf die eigenen Symbole abbilden
  const OFF_CATS = [
    ['joghurt', /yogurt|yoghurt/],
    ['kaese', /cheese/],
    ['butter', /butters|margarine/],
    ['eier', /:eggs|chicken-eggs/],
    ['milch', /milks|creams|dairy-drinks|dairies/],
    ['getraenk', /beverages|juices|waters|sodas|beers|wines/],
    ['aufschnitt', /prepared-meats|hams|sausages|salami|charcuter|bacon/],
    ['fisch', /seafood|fishes|salmon|tunas/],
    ['fleisch', /meats|poultr|chicken|beef|pork/],
    ['fertig', /meals|pizzas|sandwich|doughs|soups/],
    ['glas', /jams|sauces|condiments|spreads|pickles|preserves|honeys|mustard/],
    ['salat', /lettuces|salads|leaf-vegetables/],
    ['gemuese', /vegetables|carrots|tomatoes|potatoes|mushrooms/],
    ['fruechte', /fruits|apples|berries|bananas|citrus/],
  ];
  const catFromOff = (tags, name) => {
    const s = (Array.isArray(tags) ? tags : []).filter((t) => !/plant-based-foods|fruits-and-vegetables-based/.test(String(t))).join(' ').toLowerCase();
    const hit = s ? OFF_CATS.find((c) => c[1].test(s)) : null;
    return hit ? hit[0] : guessCat(name);
  };
  const httpsUrl = (u) => typeof u === 'string' && /^https:\/\//.test(u) ? u : '';
  const offProduct = (j) => {
    const p = j && j.status === 1 && j.product ? j.product : null;
    if (!p) return null;
    const name = str(p.product_name_de) || str(p.product_name) || str(p.product_name_fr);
    if (!name) return null;
    const brand = str(p.brands).split(',')[0].trim();
    return {
      name: name.slice(0, 80),
      detail: [brand, str(p.quantity)].filter(Boolean).join(', ').slice(0, 80),
      img: httpsUrl(p.image_front_small_url) || httpsUrl(p.image_front_url),
      kat: catFromOff(p.categories_tags, name),
    };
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
  /* LOGIC-END */

  const exampleItems = () => [
    { id: 'ex1', name: 'Pouletbrust', detail: '300 g', mhd: toISO(addDays(-1)), art: 'verbrauch', kat: 'fleisch' },
    { id: 'ex2', name: 'Vollrahm', detail: '2.5 dl', mhd: toISO(addDays(1)), art: 'mhd', kat: 'milch' },
    { id: 'ex3', name: 'Naturejoghurt', detail: '500 g', mhd: toISO(addDays(3)), art: 'mhd', kat: 'joghurt' },
    { id: 'ex4', name: 'Rüebli', detail: '1 kg', mhd: toISO(addDays(9)), art: 'geschaetzt', kat: 'gemuese' },
  ];

  const ICON = {
    fridge: '<path d="M5 6a4 4 0 0 1 4-4h6a4 4 0 0 1 4 4v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6Z"/><path d="M5 10h14"/><path d="M15 7v6"/>',
    grid: '<rect x="4" y="4" width="6.5" height="6.5" rx="1.5"/><rect x="13.5" y="4" width="6.5" height="6.5" rx="1.5"/><rect x="4" y="13.5" width="6.5" height="6.5" rx="1.5"/><rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.5"/>',
    x: '<path d="M18 6 6 18"/><path d="m6 6 12 12"/>',
    out: '<path d="M7 17 17 7"/><path d="M8 7h9v9"/>',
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
  const state = { items: [], shop: [], products: {}, cat: 'all', q: '', view: 'bestand', newId: null };
  const rid = () => Math.random().toString(36).slice(2, 10) + Date.now().toString(36);
  const nowISO = () => new Date().toISOString();
  const saveItems = () => lsWrite(LS.items, state.items);
  const saveShop = () => lsWrite(LS.shop, state.shop);

  function load() {
    try { localStorage.setItem('kd.test', '1'); localStorage.removeItem('kd.test'); } catch (e) { storageOk = false; }
    const items = lsRead(LS.items, []), shop = lsRead(LS.shop, []), products = lsRead(LS.products, {});
    state.items = Array.isArray(items) ? items.filter((x) => x && typeof x === 'object' && x.id) : [];
    state.shop = Array.isArray(shop) ? shop.filter((x) => x && typeof x === 'object' && x.id) : [];
    state.products = products && typeof products === 'object' && !Array.isArray(products) ? products : {};
  }

  /* ---------- Darstellung ---------- */
  const onList = (name) => { const k = String(name).trim().toLowerCase(); return state.shop.some((s) => !s.done && String(s.name).trim().toLowerCase() === k); };
  const dayFmt = new Intl.DateTimeFormat('de-CH', { weekday: 'long', day: 'numeric', month: 'long' });

  function route() { state.view = location.hash === '#einkauf' ? 'einkauf' : 'bestand'; }

  // Produktfoto, sonst Kategoriebild, sonst Emoji
  function picOf(it, host) {
    const c = catOf(it);
    const icon = `icons/${c[0]}.webp`;
    const img = new Image();
    let photo = !!httpsUrl(it.img);
    img.alt = '';
    img.decoding = 'async';
    img.referrerPolicy = 'no-referrer';
    img.addEventListener('error', () => {
      if (photo) { photo = false; img.src = icon; return; }
      img.remove();
      host.append(el('span', 'emoji', c[1]));
    });
    img.src = photo ? it.img : icon;
    host.append(img);
  }

  function render() {
    const bestand = state.view === 'bestand';
    const isExample = state.items.length === 0;
    const all = sortItems(isExample ? exampleItems() : state.items);
    const open = state.shop.filter((x) => !x.done).length;
    const urgent = all.filter((it) => { const k = statusOf(it); return k === 'crit' || k === 'warn'; }).length;

    $('title').textContent = bestand ? 'Mein Kühlschrank' : 'Einkaufsliste';
    let sub;
    if (!bestand) sub = open === 0 ? 'Nichts offen' : open === 1 ? '1 Artikel offen' : `${open} Artikel offen`;
    else if (isExample) sub = dayFmt.format(today());
    else sub = `${all.length} ${all.length === 1 ? 'Produkt' : 'Produkte'} · ${urgent ? `${urgent} bald aufbrauchen` : 'alles frisch'}`;
    $('subline').textContent = sub;
    $('manualBtn').hidden = !bestand;
    $('searchBox').hidden = !bestand || isExample;
    $('storeNote').hidden = storageOk;

    $('viewBestand').hidden = !bestand;
    $('viewEinkauf').hidden = bestand;
    if (bestand) { $('tabBestand').setAttribute('aria-current', 'page'); $('tabEinkauf').removeAttribute('aria-current'); }
    else { $('tabEinkauf').setAttribute('aria-current', 'page'); $('tabBestand').removeAttribute('aria-current'); }
    $('shopCount').textContent = String(open);
    $('shopCount').hidden = open === 0;

    renderStock(all, isExample);
    renderShop();
    state.newId = null;
  }

  function renderCats(all) {
    const box = $('cats');
    const present = CATS.filter((c) => all.some((it) => catOf(it)[0] === c[0]));
    if (state.cat !== 'all' && !present.some((c) => c[0] === state.cat)) state.cat = 'all';
    box.hidden = present.length < 2;
    box.replaceChildren();
    if (box.hidden) return;
    const make = (key, label, fill) => {
      const b = el('button', 'cat');
      b.type = 'button';
      b.setAttribute('aria-pressed', String(state.cat === key));
      const pic = el('span', 'cat-img');
      fill(pic);
      b.append(pic, el('span', '', label));
      b.addEventListener('click', () => { state.cat = key; render(); });
      return b;
    };
    box.append(make('all', 'Alle', (pic) => pic.append(svg('grid'))));
    for (const c of present) {
      box.append(make(c[0], c[2], (pic) => {
        const img = new Image();
        img.alt = '';
        img.addEventListener('error', () => { img.remove(); pic.textContent = c[1]; });
        img.src = `icons/${c[0]}.webp`;
        pic.append(img);
      }));
    }
  }

  function gridOf(title, items, isExample, hot) {
    const group = el('div', 'group');
    const head = el('div', 'group-head');
    head.append(el('h2', '', title));
    if (!isExample) head.append(el('span', hot ? 'count is-hot' : 'count', String(items.length)));
    const grid = el('ul', 'grid');
    for (const it of items) { const li = el('li'); li.append(cardOf(it, isExample)); grid.append(li); }
    group.append(head, grid);
    return group;
  }

  function renderStock(all, isExample) {
    const box = $('groups');
    box.replaceChildren();
    $('welcome').hidden = !isExample;
    if (isExample) {
      $('cats').hidden = true;
      box.append(gridOf('So sieht es später aus', all, true, false));
      return;
    }
    renderCats(all);
    const list = all.filter((it) => (state.cat === 'all' || catOf(it)[0] === state.cat) && matches(it, state.q));
    const pick = (keys) => list.filter((it) => keys.includes(statusOf(it)));
    const urgent = pick(['crit', 'warn']), fresh = pick(['ok']), undated = pick(['none']);
    if (urgent.length) box.append(gridOf('Zuerst aufbrauchen', urgent, false, true));
    if (fresh.length) box.append(gridOf('Frisch', fresh, false, false));
    if (undated.length) box.append(gridOf('Ohne Datum', undated, false, false));
    if (!list.length) box.append(el('p', 'empty', state.q.trim() ? `Nichts gefunden für «${state.q.trim()}».` : 'In dieser Kategorie ist nichts.'));
  }

  function cardOf(it, isExample) {
    const n = daysLeft(it.mhd), key = statusOf(it);
    const card = el(isExample ? 'div' : 'button', 'card');
    if (!isExample) {
      card.type = 'button';
      card.setAttribute('aria-label', `${it.name}, ${relLong(n)}. Aktionen öffnen`);
      card.addEventListener('click', () => openItem(it));
      if (it.id === state.newId) card.classList.add('is-new');
    }
    const pic = el('span', 'card-img');
    pic.setAttribute('aria-hidden', 'true');
    pic.append(el('span', `badge b-${key}`, chipOf(n)));
    picOf(it, pic);
    const body = el('span', 'card-body');
    body.append(el('span', 'card-name', it.name));
    if (it.detail) body.append(el('span', 'card-meta', it.detail));
    const date = dateLabel(it);
    if (date) body.append(el('span', 'card-meta', date));
    card.append(pic, body);
    return card;
  }

  /* ---------- Einkaufsliste ---------- */
  function renderShop() {
    const byAge = (a, b) => String(a.createdAt) < String(b.createdAt) ? -1 : 1;
    const openItems = state.shop.filter((x) => !x.done).sort(byAge);
    const done = state.shop.filter((x) => x.done).sort(byAge);
    const ul = $('shopList');
    ul.replaceChildren();
    for (const s of openItems.concat(done)) {
      const li = el('li', s.done ? 'shop-row is-done' : 'shop-row');
      const cb = el('input');
      cb.type = 'checkbox'; cb.id = `shop-${s.id}`; cb.checked = !!s.done;
      cb.addEventListener('change', () => { s.done = cb.checked; saveShop(); render(); });
      const lab = el('label', '', s.name);
      lab.htmlFor = cb.id;
      const price = el('button', 'price-btn', 'Preise');
      price.type = 'button';
      price.hidden = !!s.done;
      price.setAttribute('aria-label', `Preise für ${s.name} ansehen`);
      price.addEventListener('click', () => openPrices(s.name));
      const rm = el('button', 'icon-btn');
      rm.type = 'button';
      rm.append(svg('x'));
      rm.setAttribute('aria-label', `${s.name} von der Liste entfernen`);
      rm.addEventListener('click', () => { state.shop = state.shop.filter((x) => x.id !== s.id); saveShop(); render(); });
      li.append(cb, lab, price, rm);
      ul.append(li);
    }
    const any = state.shop.length > 0;
    ul.hidden = !any;
    $('shopEmpty').hidden = any;
    $('shopActions').hidden = !any;
    $('clearDoneBtn').hidden = done.length === 0;
    $('copyBtn').hidden = openItems.length === 0;

    const chips = $('suggestChips');
    chips.replaceChildren();
    const seen = new Set();
    for (const it of sortItems(state.items)) {
      const key = statusOf(it), name = String(it.name || '').trim(), k = name.toLowerCase();
      if ((key !== 'crit' && key !== 'warn') || !name || seen.has(k) || onList(name)) continue;
      seen.add(k);
      const b = el('button', 'pick-chip', `+ ${name}`);
      b.type = 'button';
      b.addEventListener('click', () => addToShop(name));
      chips.append(b);
    }
    $('suggest').hidden = chips.childElementCount === 0;
  }

  function addToShop(name) {
    const n = String(name).trim().slice(0, 80);
    if (!n) return null;
    if (onList(n)) { toast(`${n} steht schon auf der Liste.`); return null; }
    const row = { id: rid(), name: n, done: false, createdAt: nowISO() };
    state.shop.push(row);
    saveShop();
    render();
    return row.id;
  }

  // Suche beim Händler öffnen. Die Adressen für Migros, Coop und Aldi sind nicht automatisch geprüft.
  const SHOPS = [
    ['Migros', (q) => `https://www.migros.ch/de/search?query=${q}`],
    ['Coop', (q) => `https://www.coop.ch/de/search/?text=${q}`],
    ['Aldi', (q) => `https://www.aldi-suisse.ch/de/suchergebnisse?q=${q}`],
    ['Lidl', (q) => `https://www.lidl.ch/q/de-CH/search?q=${q}`],
  ];
  function openPrices(name) {
    $('priceTitle').textContent = `${name}: Preise ansehen`;
    const box = $('priceLinks');
    box.replaceChildren();
    for (const shop of SHOPS) {
      const a = el('a', 'btn is-wide is-shop');
      a.href = shop[1](encodeURIComponent(name));
      a.target = '_blank';
      a.rel = 'noopener';
      a.append(el('span', '', shop[0]), svg('out'));
      box.append(a);
    }
    $('priceSheet').showModal();
  }

  /* ---------- Meldung unten ---------- */
  let toastTimer = null, toastUndo = null;
  function toast(text, undo) {
    $('toastText').textContent = text;
    toastUndo = undo || null;
    $('toastUndo').hidden = !undo;
    $('toast').hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { $('toast').hidden = true; toastUndo = null; }, undo ? 8000 : 4000);
  }
  $('toastUndo').addEventListener('click', () => { const u = toastUndo; toastUndo = null; $('toast').hidden = true; if (u) u(); });

  /* ---------- Bögen ---------- */
  const closeSheet = (id) => { const d = $(id); if (d.open) d.close(); };
  for (const id of ['scanSheet', 'formSheet', 'itemSheet', 'priceSheet', 'copySheet']) {
    const d = $(id);
    d.addEventListener('click', (e) => { if (e.target === d) d.close(); });
  }
  $('scanClose').addEventListener('click', () => closeSheet('scanSheet'));
  $('formClose').addEventListener('click', () => closeSheet('formSheet'));
  $('itemClose').addEventListener('click', () => closeSheet('itemSheet'));
  $('priceClose').addEventListener('click', () => closeSheet('priceSheet'));
  $('copyClose').addEventListener('click', () => closeSheet('copySheet'));

  /* ---------- Produkt ansehen ---------- */
  let current = null;
  function openItem(it) {
    current = it;
    const n = daysLeft(it.mhd), key = statusOf(it);
    const pic = $('itemPic');
    pic.replaceChildren();
    picOf(it, pic);
    $('itemTitle').textContent = it.name;
    const line = $('itemLine');
    line.replaceChildren(el('span', `badge is-inline b-${key}`, chipOf(n)));
    const meta = [it.detail, dateLabel(it)].filter(Boolean).join(' · ');
    if (meta) line.append(el('span', '', meta));
    const advice = key === 'crit'
      ? (it.art === 'verbrauch' ? 'Verbrauchsdatum überschritten. Nicht mehr essen.'
        : it.art === 'geschaetzt' ? 'Die geschätzte Haltbarkeit ist vorbei. Sieh dir das Produkt an, bevor du es verwendest.'
        : 'Mindesthaltbarkeit überschritten. Ansehen, riechen, probieren: oft ist es noch gut.')
      : key === 'warn' ? 'Als Nächstes aufbrauchen.'
      : it.art === 'geschaetzt' ? 'Das Datum ist geschätzt, nicht aufgedruckt.' : '';
    $('itemAdvice').textContent = advice;
    $('itemAdvice').hidden = !advice;
    $('itemSheet').showModal();
  }
  function consume(kind) {
    const it = current;
    if (!it) return;
    closeSheet('itemSheet');
    state.items = state.items.filter((x) => x.id !== it.id);
    saveItems();
    let shopId = null;
    if (kind === 'buy' && !onList(it.name)) shopId = addToShop(it.name);
    render();
    const text = kind === 'buy' ? `${it.name} steht jetzt auf der Einkaufsliste.`
      : kind === 'used' ? `${it.name} ist aufgebraucht.` : `${it.name} ist entsorgt.`;
    toast(text, () => {
      state.items.push(it);
      saveItems();
      if (shopId) { state.shop = state.shop.filter((x) => x.id !== shopId); saveShop(); }
      render();
    });
  }
  $('actBuy').addEventListener('click', () => consume('buy'));
  $('actUsed').addEventListener('click', () => consume('used'));
  $('actTrash').addEventListener('click', () => consume('trash'));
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
        if (parsed.ean) { finishScan(parsed); return; }
        $('scanMsg').textContent = 'Das ist kein Produkt-Strichcode. Halte den Code mit den Ziffern darunter in den Rahmen.';
      }
    }
    scan.timer = setTimeout(tick, 120);
  }
  function stopCamera() {
    scan.active = false;
    clearTimeout(scan.timer);
    if (scan.stream) { for (const t of scan.stream.getTracks()) t.stop(); scan.stream = null; }
    const v = $('scanVideo');
    v.srcObject = null;
    scan.torch = false;
    $('torchBtn').hidden = true;
  }
  function finishScan(parsed) {
    if (navigator.vibrate) { try { navigator.vibrate(60); } catch (e) { /* ohne Vibration */ } }
    stopCamera();
    closeSheet('scanSheet');
    onCode(parsed);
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
    finishScan(parsed);
  });
  for (const id of ['scanBtn', 'searchScan', 'firstScan']) $(id).addEventListener('click', openScanner);

  /* ---------- Produkt in der Datenbank suchen ---------- */
  async function lookup(ean) {
    const known = state.products[ean];
    if (known && known.name) return { hit: Object.assign({}, known), from: 'local' };
    const ctl = new AbortController();
    const timer = setTimeout(() => ctl.abort(), 9000);
    try {
      const url = `https://world.openfoodfacts.org/api/v2/product/${encodeURIComponent(ean)}.json?lc=de&fields=code,product_name,product_name_de,product_name_fr,brands,quantity,image_front_small_url,image_front_url,categories_tags`;
      const res = await fetch(url, { signal: ctl.signal });
      if (res.status === 404) return { hit: null, from: 'missing' };
      if (!res.ok) return { hit: null, from: 'offline' };
      const hit = offProduct(await res.json());
      return hit ? { hit, from: 'off' } : { hit: null, from: 'missing' };
    } catch (e) { return { hit: null, from: 'offline' }; }
    finally { clearTimeout(timer); }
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
      $('fCat').value = CAT_KEYS.includes(r.hit.kat) ? r.hit.kat : '';
      form.img = httpsUrl(r.hit.img);
      showFound();
      $('foundMsg').textContent = parsed.mhd ? `Gefunden.${dateNote}` : 'Gefunden. Trag jetzt das Ablaufdatum ein.';
    } else {
      $('foundMsg').textContent = r.from === 'offline'
        ? `Keine Verbindung zur Produktdatenbank. Gib den Namen von Hand ein.${dateNote}`
        : `Dieses Produkt kennt die Datenbank noch nicht. Gib den Namen ein, die App merkt ihn sich.${dateNote}`;
      $('fName').focus();
    }
  }

  /* ---------- Produkt erfassen und bearbeiten ---------- */
  const form = { mode: 'new', id: null, createdAt: null, ean: '', img: '' };
  {
    const sel = $('fCat');
    const auto = el('option', '', 'Automatisch');
    auto.value = '';
    sel.append(auto);
    for (const c of CATS) { const o = el('option', '', c[2]); o.value = c[0]; sel.append(o); }
  }
  function showFound() {
    const pic = $('foundPic');
    pic.replaceChildren();
    picOf({ name: $('fName').value, kat: $('fCat').value || guessCat($('fName').value), img: form.img }, pic);
  }
  function openForm(item, scanned) {
    form.mode = item ? 'edit' : 'new';
    form.id = item ? item.id : null;
    form.createdAt = item ? item.createdAt || null : null;
    form.ean = item ? item.ean || '' : scanned ? scanned.ean : '';
    form.img = item ? httpsUrl(item.img) : '';
    $('itemForm').reset();
    $('fName').value = item ? item.name || '' : '';
    $('fDetail').value = item ? item.detail || '' : '';
    $('fCat').value = item && CAT_KEYS.includes(item.kat) ? item.kat : '';
    $('fDate').value = item && parseISO(item.mhd) ? item.mhd : scanned && scanned.mhd ? scanned.mhd : '';
    $('fArt').value = item && item.art ? item.art : scanned && scanned.art ? scanned.art : 'mhd';
    $('formTitle').textContent = item ? 'Produkt bearbeiten' : 'Neues Produkt';
    $('formSave').textContent = item ? 'Speichern' : 'In den Kühlschrank';
    $('formSaveNext').hidden = !!item || !scanned || !hasCamera();
    $('formError').hidden = true;
    // Nach einem Scan steht das Datum zuoberst, sonst der Name
    const order = scanned ? ['fieldDate', 'fieldArt', 'fieldName', 'fieldMore'] : ['fieldName', 'fieldMore', 'fieldDate', 'fieldArt'];
    for (const id of order) $('itemForm').insertBefore($(id), $('formError'));
    $('foundBox').hidden = !scanned;
    if (scanned) {
      $('foundEan').textContent = `Nummer ${scanned.ean}`;
      $('foundMsg').textContent = 'Produkt wird gesucht …';
      showFound();
    }
    $('formSheet').showModal();
  }
  $('manualBtn').addEventListener('click', () => openForm(null, null));
  $('dateChips').addEventListener('click', (e) => {
    const b = e.target.closest('button');
    if (!b || b.dataset.plus === undefined) return;
    if (b.dataset.plus === '') { $('fDate').value = ''; return; }
    $('fDate').value = toISO(addDays(Number(b.dataset.plus)));
    $('fArt').value = 'geschaetzt';
  });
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
      kat: $('fCat').value || guessCat(name),
      mhd,
      art: mhd ? $('fArt').value : '',
      ean: form.ean || '',
      img: form.img || '',
      createdAt: form.createdAt || nowISO(),
    };
    const i = state.items.findIndex((x) => x.id === item.id);
    if (i >= 0) state.items[i] = item; else state.items.push(item);
    saveItems();
    if (item.ean) {
      state.products[item.ean] = { name: item.name, detail: item.detail, kat: item.kat, img: item.img };
      lsWrite(LS.products, state.products);
    }
    closeSheet('formSheet');
    state.cat = 'all';
    state.q = '';
    $('q').value = '';
    if (state.view !== 'bestand') { location.hash = '#bestand'; route(); }
    if (isNew) state.newId = item.id;
    render();
    toast(isNew ? `${item.name} ist im Kühlschrank.` : `${item.name} ist gespeichert.`);
    if (next) openScanner();
  }
  $('itemForm').addEventListener('submit', (e) => { e.preventDefault(); saveForm(false); });
  $('formSaveNext').addEventListener('click', () => saveForm(true));

  /* ---------- Einkaufsliste: Eingabe und Aktionen ---------- */
  $('shopForm').addEventListener('submit', (e) => {
    e.preventDefault();
    if (addToShop($('shopInput').value)) $('shopInput').value = '';
  });
  $('clearDoneBtn').addEventListener('click', () => { state.shop = state.shop.filter((x) => !x.done); saveShop(); render(); });
  $('copyBtn').addEventListener('click', () => {
    const lines = state.shop.filter((x) => !x.done).map((x) => `- ${x.name}`);
    const text = ['Einkaufsliste'].concat(lines).join('\n');
    const fallback = () => { $('copyText').value = text; $('copySheet').showModal(); $('copyText').select(); };
    try {
      if (!navigator.clipboard || !navigator.clipboard.writeText) { fallback(); return; }
      navigator.clipboard.writeText(text).then(() => toast('Die Liste ist kopiert.'), fallback);
    } catch (e) { fallback(); }
  });

  /* ---------- Suche, Ansicht, Tageswechsel ---------- */
  $('q').addEventListener('input', () => { state.q = $('q').value; renderStock(sortItems(state.items), false); });
  window.addEventListener('hashchange', () => {
    if (location.hash === '#scan') { history.replaceState(null, '', '#bestand'); route(); render(); openScanner(); return; }
    route(); render(); window.scrollTo(0, 0);
  });
  document.addEventListener('visibilitychange', () => { if (document.hidden) closeSheet('scanSheet'); else render(); });

  // Bilder, die nicht laden, durch eine einfache Form ersetzen
  {
    const logo = $('logoImg');
    const noLogo = () => { $('logo').replaceChildren(svg('fridge')); };
    logo.addEventListener('error', noLogo);
    if (logo.complete && logo.naturalWidth === 0) noLogo();
    const art = $('welcomeImg');
    const noArt = () => { art.parentElement.hidden = true; };
    art.addEventListener('error', noArt);
    if (art.complete && art.naturalWidth === 0) noArt();
  }

  load();
  const startWithScan = location.hash === '#scan';
  if (startWithScan) history.replaceState(null, '', '#bestand');
  route();
  render();
  if (startWithScan) openScanner();
})();
