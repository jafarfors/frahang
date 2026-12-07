"use strict";
// «Обзор базы»: доли столбцов с флагами, группы столбцов, карта языков, распределения.
// Выбранная группа живёт здесь и не сбрасывается при автообновлении окна.

const pctText = (a, b) => (b ? a * 100 / b : 0).toLocaleString("ru", {maximumFractionDigits: 1}) + "%";

// ── Флаги: рисуем сами, чтобы не зависеть от сети и шрифтов ────────────────
function flag(kind, w) {
  const R = (x, y, width, height, fill) => s("rect", {x, y, width, height, fill});
  const kids = {
    iran: () => [R(0, 0, 30, 6.67, "#239F40"), R(0, 6.67, 30, 6.66, "#fff"), R(0, 13.33, 30, 6.67, "#DA0000")],
    tj: () => [R(0, 0, 30, 5.7, "#CC0000"), R(0, 5.7, 30, 8.6, "#fff"), R(0, 14.3, 30, 5.7, "#006600"),
      s("path", {d: "M12.2 12.4l-.5-2.4 1.6 1 .9-1.8.8 1.8.8-1.8.9 1.8 1.6-1-.5 2.4z", fill: "#F8C300"}),
      ...[[10.8, 8.6], [12.7, 7.2], [15, 6.7], [17.3, 7.2], [19.2, 8.6]].map(([cx, cy]) => s("circle", {cx, cy, r: .55, fill: "#F8C300"}))],
    un: () => [R(0, 0, 30, 20, "#5B92E5"), s("circle", {cx: 15, cy: 10, r: 5.6, fill: "none", stroke: "#fff", "stroke-width": 1}),
      s("circle", {cx: 15, cy: 10, r: 2.8, fill: "none", stroke: "#fff", "stroke-width": .8}),
      s("path", {d: "M9.4 10h11.2M15 4.4v11.2", stroke: "#fff", "stroke-width": .8})],
    uk: () => [R(0, 0, 30, 20, "#012169"), s("path", {d: "M0 0l30 20M30 0L0 20", stroke: "#fff", "stroke-width": 4}),
      s("path", {d: "M0 0l30 20M30 0L0 20", stroke: "#C8102E", "stroke-width": 1.6}),
      s("path", {d: "M15 0v20M0 10h30", stroke: "#fff", "stroke-width": 6.5}), s("path", {d: "M15 0v20M0 10h30", stroke: "#C8102E", "stroke-width": 3.8})],
    de: () => [R(0, 0, 30, 6.67, "#000"), R(0, 6.67, 30, 6.66, "#DD0000"), R(0, 13.33, 30, 6.67, "#FFCE00")],
    ru: () => [R(0, 0, 30, 6.67, "#fff"), R(0, 6.67, 30, 6.66, "#0039A6"), R(0, 13.33, 30, 6.67, "#D52B1E")],
  }[kind]();
  return s("svg", {class: "flag", viewBox: "0 0 30 20", width: w || 24, height: (w || 24) * 2 / 3, "aria-hidden": "true"}, kids);
}

const COUNTRIES = {
  iran: {name: "Иран", columns: ["persian_la", "persian_fa", "synonyms_per_la", "synonyms_per_fa"]},
  tj: {name: "Таджикистан", columns: ["persian_tg", "synonyms_per_tg"]},
  un: {name: "Неиранские синонимы", columns: ["synonyms_non_persian_la", "synonyms_non_persian_fa", "synonyms_non_persian_tg"]},
  uk: {name: "Британия", columns: ["english", "synonyms_en"]},
  de: {name: "Германия", columns: ["german", "synonyms_de"]},
  ru: {name: "Россия", columns: ["russian", "synonyms_ru"]},
};
const FLAG_OF = Object.fromEntries(Object.entries(COUNTRIES).flatMap(([k, c]) => c.columns.map(col => [col, k])));
const PRESETS = [
  ["persian_la · fa · tg", ["persian_la", "persian_fa", "persian_tg"]],
  ["Иранские синонимы", ["synonyms_per_la", "synonyms_per_fa", "synonyms_per_tg"]],
  ["Неиранские", COUNTRIES.un.columns],
  ["Переводы EN · RU · DE", ["english", "russian", "german"]],
  ["Синонимы переводов", ["synonyms_en", "synonyms_ru", "synonyms_de"]],
  ["Примеры", ["examples_per_la", "examples_per_fa", "examples_per_tg", "examples_en", "examples_ru"]],
];

let picked = new Set(PRESETS[0][1]);
let chartsData = null;
let shareBox = null, mapBox = null;

// Одна подсказка на все диаграммы
function hoverTip(host) {
  const tip = h("div", {class: "radar-tip", hidden: true});
  host.append(tip);
  return {
    show(e, kids) {
      tip.replaceChildren(...kids);
      tip.hidden = false;
      const b = host.getBoundingClientRect();
      tip.style.left = Math.max(4, Math.min(b.width - tip.offsetWidth - 4, e.clientX - b.left + 14)) + "px";
      tip.style.top = Math.max(4, e.clientY - b.top + 12) + "px";
    },
    hide() { tip.hidden = true; },
  };
}

function columnWord(n) {
  const a = n % 100, b = n % 10;
  if (a >= 11 && a <= 14) return "столбцов";
  return b === 1 ? "столбец" : b >= 2 && b <= 4 ? "столбца" : "столбцов";
}

function setPicked(columns) { picked = new Set(columns); drawPicked(); }
function samePicked(columns) { return columns.length === picked.size && columns.every(c => picked.has(c)); }

// ── Круг: выбранная группа и остальные. Две дуги, поэтому подписи прямые ────
function donut(share) {
  const r = 62, len = 2 * Math.PI * r, gap = share > 0 && share < 1 ? 3 : 0;
  const big = s("text", {x: 80, y: 78, "text-anchor": "middle", style: "fill:var(--text);font-size:23px;font-weight:600"});
  big.textContent = (share * 100).toLocaleString("ru", {maximumFractionDigits: 1}) + "%";
  const small = s("text", {x: 80, y: 97, "text-anchor": "middle", style: "fill:var(--muted);font-size:11px"});
  small.textContent = "выбранная группа";
  return s("svg", {viewBox: "0 0 160 160", width: 176, height: 176, role: "img", "aria-label": `Выбранная группа: ${big.textContent} всех значений`},
    s("circle", {cx: 80, cy: 80, r, fill: "none", "stroke-width": 15, style: "stroke:var(--line)"}),
    share > 0 ? s("circle", {cx: 80, cy: 80, r, fill: "none", "stroke-width": 15, "stroke-linecap": "butt", "stroke-dasharray": `${Math.max(1, len * share - gap)} ${len}`,
      transform: "rotate(-90 80 80)", style: "stroke:var(--accent)"}) : null, big, small);
}

function drawShare() {
  const L = chartsData, total = L.columns.reduce((a, c) => a + c.values, 0);
  const sum = L.columns.filter(c => picked.has(c.column)).reduce((a, c) => a + c.values, 0);
  const sorted = [...L.columns].sort((a, b) => b.values - a.values);
  const max = sorted[0].values || 1;
  const tips = h("div", {class: "tip-host"});
  const tip = hoverTip(tips);
  const row = c => {
    const on = picked.has(c.column), f = FLAG_OF[c.column];
    const el = h("button", {class: "sharerow" + (on ? " on" : ""), "aria-pressed": on ? "true" : "false",
      onclick: () => { on ? picked.delete(c.column) : picked.add(c.column); drawPicked(); },
      onmousemove: e => tip.show(e, [h("strong", {}, c.column), h("br"), `${fmt(c.values)} значений · ${pctText(c.values, total)} всех`, h("br"), `заполнено строк: ${fmt(c.rows)} (${pctText(c.rows, L.rows)})`]),
      onmouseleave: () => tip.hide()},
      h("span", {class: "tick"}, on ? "✓" : ""),
      f ? flag(f) : h("span", {class: "flag noflag"}),
      h("span", {class: "c"}, c.column),
      h("span", {class: "bar6"}, h("i", {style: `width:${c.values ? Math.max(.6, c.values * 100 / max) : 0}%`, class: on ? null : "off"})),
      h("span", {class: "p"}, pctText(c.values, total)),
      h("span", {class: "n"}, fmt(c.values)));
    return el;
  };
  tips.prepend(h("div", {class: "sharegrid"}, sorted.map(row)));
  shareBox.replaceChildren(
    h("div", {class: "line"}, h("p", {class: "lbl grow", style: "margin:0"}, "Доля столбцов"),
      h("span", {class: "note"}, `Всего значений: ${fmt(total)}. В списках каждое слово считается отдельно.`)),
    h("div", {class: "line presets"}, PRESETS.map(([label, cols]) => h("button", {class: "small" + (samePicked(cols) ? " on" : ""), onclick: () => setPicked(cols)}, label)),
      h("button", {class: "small", onclick: () => setPicked(L.columns.map(c => c.column))}, "Все"),
      h("button", {class: "small", onclick: () => setPicked([])}, "Сбросить")),
    h("div", {class: "sharewrap"},
      h("div", {class: "donutbox"}, donut(total ? sum / total : 0),
        h("div", {class: "legend"},
          h("div", {}, h("span", {class: "sw", style: "background:var(--accent)"}), `Группа: ${picked.size} ${columnWord(picked.size)}`, h("b", {}, pctText(sum, total)), h("span", {class: "note"}, fmt(sum))),
          h("div", {}, h("span", {class: "sw", style: "background:var(--line)"}), "Остальные", h("b", {}, pctText(total - sum, total)), h("span", {class: "note"}, fmt(total - sum))))),
      tips));
}

// ── Карта: шестиугольники, страны — столбцы своего языка ───────────────────
const MAP = {lon0: -12, lon1: 113, lat0: 15, lat1: 72, k: 6, stretch: 1.35, step: 1.7};
const POLY = {
  land: [
    [[-9,37],[-9,43],[-2,43.5],[-1,46],[-4.5,48.5],[2,51],[4,52],[8,54],[8.5,57],[10.5,57.5],[10,54.5],[14,54],[19,54.5],[21,57],[24,59],[30,60],[23,60],[21.5,63],[25,65.5],[22,65.8],[17.5,62],[18.5,60],[16,56.5],[13,55.5],[11,59],[6,58],[5,62],[14,68],[25,71],[31,70],[41,67],[33,66.5],[38,64.5],[44,66],[44,68],[54,68.5],[60,69],[68,68.5],[67,72],[73,72],[74,68],[75,72],[85,73.5],[100,76],[113,74],[113,22],[108,21.5],[106,19],[109,13],[105,9],[100,13],[100,8],[103,2],[98,8],[98,16],[94,16],[92,22],[87,21],[80,15],[80,10],[77,8],[73,17],[72,21],[67,24.5],[61,25],[57,26.5],[54,26.5],[50,30],[48,30],[50,26],[51,24],[56,26],[59.5,22.5],[55,17],[45,13],[43,13],[39,21],[35,28],[34.5,31],[36,36],[30,36],[27,37],[26,40],[23,40],[23,36.5],[19.5,41],[13.5,45.5],[12.5,44],[18,40],[16,38],[12,42],[8.5,44],[3,43],[0,39],[-2,36.7],[-5.5,36]],
    [[-17,15],[-17,21],[-10,30],[-6,35.8],[10,37],[11,33],[20,32],[32,31],[34,28],[37,21],[39,15]],
    [[-10,52],[-6,52],[-6,55],[-10,54.5]],
  ],
  holes: [[[47,45],[53,46.5],[53,41],[54,37],[50,37],[49,41]], [[28,42],[28,45],[33,46],[38,46],[41,42],[36,41.5],[31,41]]],
  uk: [[-5.5,50],[1.5,51],[1.5,53],[-1.5,55.5],[-2,57.7],[-5,58.6],[-6,56],[-3,54],[-5,52]],
  de: [[6,51],[7,53.5],[9,54.8],[14,54],[15,51],[12.5,50],[13.5,48.6],[10,47.4],[7.6,47.6],[8.2,49],[6.2,49.5]],
  iran: [[44.5,39.5],[48,39],[49,37.5],[54,37],[56,38],[61,36.5],[61,31],[63,27],[61.5,25],[57,26.5],[54,26.5],[50,30],[48,30],[46,33],[44.8,37]],
  tj: [[67.5,37],[67.5,40.5],[70,41],[73,39.5],[75,38.5],[74.5,37],[71.5,37],[70,38]],
  ru: [[28,60],[28.5,56],[32,52.5],[40,49.5],[38,47],[37.5,45],[40,43.5],[48,42],[47,45.5],[49,46.5],[47,50],[55,51],[61,51],[61,54],[70,55],[77,53.5],[83,51],[87,49.5],[98,50.5],[104,50.5],[113,50],[113,74],[100,76],[85,73.5],[75,72],[73,72],[67,72],[68,68.5],[60,69],[54,68.5],[44,68],[44,66],[38,64.5],[33,66.5],[41,67],[31,70],[29,69],[30,62]],
};
// Где подпись страны: долгота и широта флажка
const PINS = {uk: [-5, 61], de: [12, 45], iran: [53, 32.5], tj: [72, 44], ru: [84, 62], un: [62, 19]};
const inPoly = (x, y, p) => { let c = false; for (let i = 0, j = p.length - 1; i < p.length; j = i++) { const [xi, yi] = p[i], [xj, yj] = p[j]; if ((yi > y) !== (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c; } return c; };
const mapXY = (lon, lat) => [(lon - MAP.lon0) * MAP.k, (MAP.lat1 - lat) * MAP.k * MAP.stretch];
const hexPaths = (() => {
  // Шестиугольники считаем один раз: на каждую страну и на сушу по одному пути, так окно не тяжелеет
  const out = {land: "", uk: "", de: "", iran: "", tj: "", ru: ""};
  const rad = MAP.step * MAP.k * .5;
  const hex = (x, y) => "M" + [...Array(6)].map((_, i) => { const a = Math.PI / 3 * i + Math.PI / 6; return `${(x + rad * .92 * Math.cos(a)).toFixed(1)} ${(y + rad * .92 * Math.sin(a)).toFixed(1)}`; }).join("L") + "Z";
  let row = 0;
  for (let lat = MAP.lat1; lat >= MAP.lat0; lat -= MAP.step * .87 / MAP.stretch, row++) {
    for (let lon = MAP.lon0 + (row % 2 ? MAP.step / 2 : 0); lon <= MAP.lon1; lon += MAP.step) {
      if (POLY.holes.some(p => inPoly(lon, lat, p))) continue;
      const [x, y] = mapXY(lon, lat);
      const c = ["tj", "de", "uk", "iran", "ru"].find(k => inPoly(lon, lat, POLY[k]));
      if (c) out[c] += hex(x, y);
      else if (POLY.land.some(p => inPoly(lon, lat, p))) out.land += hex(x, y);
    }
  }
  return out;
})();

function drawMap() {
  const L = chartsData, total = L.columns.reduce((a, c) => a + c.values, 0), by = Object.fromEntries(L.columns.map(c => [c.column, c]));
  const W = (MAP.lon1 - MAP.lon0) * MAP.k, H = (MAP.lat1 - MAP.lat0) * MAP.k * MAP.stretch;
  const svg = s("svg", {viewBox: `0 0 ${W} ${H}`, role: "img", "aria-label": "Карта: столбцы словаря по странам языков"},
    s("path", {d: hexPaths.land, style: "fill:var(--line)"}));
  const host = h("div", {class: "tip-host"});
  const tip = hoverTip(host);
  const describe = key => {
    const c = COUNTRIES[key], sum = c.columns.reduce((a, col) => a + by[col].values, 0);
    return [h("strong", {}, c.name), " · " + pctText(sum, total), h("br"), ...c.columns.flatMap(col => [`${col}: ${fmt(by[col].values)} (${pctText(by[col].values, total)})`, h("br")]), h("span", {class: "note"}, "нажмите, чтобы выбрать эту группу")];
  };
  for (const key of Object.keys(COUNTRIES)) {
    const c = COUNTRIES[key], on = c.columns.every(col => picked.has(col));
    const sum = c.columns.reduce((a, col) => a + by[col].values, 0);
    const g = s("g", {class: "country" + (on ? " on" : ""), tabindex: "0", role: "button", "aria-label": `${c.name}: ${pctText(sum, total)}`});
    if (hexPaths[key]) g.append(s("path", {d: hexPaths[key]}));
    const [x, y] = mapXY(...PINS[key]);
    const bg = s("rect", {x: x - 40, y: y - 15, width: 80, height: 30, rx: 10, class: "pinbg"});
    const fo = flag(key, 24); fo.setAttribute("x", x - 34); fo.setAttribute("y", y - 8);
    const t = s("text", {x: x - 5, y: y + 5, class: "pintext"}); t.textContent = pctText(sum, total);
    g.append(bg, fo, t);
    g.addEventListener("mousemove", e => tip.show(e, describe(key)));
    g.addEventListener("mouseleave", () => tip.hide());
    const pick = () => setPicked(c.columns);
    g.addEventListener("click", pick);
    g.addEventListener("keydown", e => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); pick(); } });
    svg.append(g);
  }
  host.prepend(svg);
  mapBox.replaceChildren(h("div", {class: "line"}, h("p", {class: "lbl grow", style: "margin:0"}, "Карта языков"),
    h("span", {class: "note"}, "Нажмите на страну: её столбцы станут группой")), h("div", {class: "mapwrap"}, host));
}

function drawPicked() { if (!chartsData || !shareBox || !shareBox.isConnected) return; drawShare(); drawMap(); }

// Столбики: один ряд значений, подпись над каждым
function histChart(title, note, items) {
  const max = Math.max(1, ...items.map(i => i.n)), total = items.reduce((a, i) => a + i.n, 0);
  const host = h("div", {class: "tip-host"});
  const tip = hoverTip(host);
  host.prepend(h("div", {class: "hist"}, items.map(i => h("div", {class: "col",
    onmousemove: e => tip.show(e, [h("strong", {}, i.label), h("br"), `${fmt(i.n)} строк · ${pctText(i.n, total)}`]), onmouseleave: () => tip.hide()},
    h("span", {class: "v"}, fmt(i.n)), h("div", {class: "track"}, h("i", {style: `height:${i.n ? Math.max(1.5, i.n * 100 / max) : 0}%`})), h("span", {class: "x"}, i.label)))));
  return h("section", {class: "glass", "aria-label": title}, h("p", {class: "lbl"}, title), h("div", {class: "note", style: "margin:-4px 0 8px"}, note), host);
}

function chartsSections(L) {
  chartsData = L;
  shareBox = h("section", {class: "glass", "aria-label": "Доля столбцов"});
  mapBox = h("section", {class: "glass", "aria-label": "Карта языков"});
  const hist = (o, keys, label) => keys.map(k => ({label: label ? label(k) : k, n: o[k] || 0}));
  const charts = h("div", {class: "histgrid"},
    histChart("Полнота строк", "Сколько из 6 главных столбцов заполнено: латиница, арабица, кириллица, EN, RU, DE", hist(L.row_fill, ["0", "1", "2", "3", "4", "5", "6"])),
    histChart("Слов в записи", "persian_la: одно слово или сочетание", hist(L.word_count, ["1", "2", "3", "4", "5"], k => k === "5" ? "5+" : k)),
    histChart("Синонимов у слова", "Иранские и неиранские вместе", hist(L.synonym_count, ["0", "1", "2–3", "4–6", "7+"])));
  drawShare(); drawMap();
  return {shareBox, mapBox, charts};
}
