"use strict";
const $ = id => document.getElementById(id);

function h(tag, attrs, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
    else if (k === "class") el.className = v;
    else if (k === "value") el.value = v;
    else if (k === "checked" || k === "disabled" || k === "selected") el[k] = !!v;
    else el.setAttribute(k, v === true ? "" : v);
  }
  for (const kid of kids.flat()) if (kid !== null && kid !== undefined && kid !== false) el.append(kid);
  return el;
}

async function api(path, body) {
  const r = await fetch("/api/" + path, {
    method: "POST", headers: {"Content-Type": "application/json", "X-Frahang": "1"}, body: JSON.stringify(body || {}),
  });
  const data = await r.json();
  if (data.error && r.status >= 400) { toast("Ошибка: " + data.error); throw new Error(data.error); }
  return data;
}

function toast(text, actions, ms) {
  const box = h("div", {class: "toast"}, h("span", {}, text));
  for (const [label, fn] of actions || []) box.append(h("button", {class: "small", onclick: () => { box.remove(); fn(); }}, label));
  $("toasts").append(box);
  setTimeout(() => box.remove(), ms || (actions && actions.length ? 12000 : 4000));
}

let META = null;
const IS_FA = c => c.endsWith("_fa");
const isArray = c => META.arrays.includes(c);
const READONLY = new Set(["id", "created_at", "is_checked", "is_wrong"]);
const DEFAULT_ORDER = ["id", "persian_la", "persian_fa", "persian_tg", "english", "russian", "german", "synonyms_per_la", "synonyms_per_fa", "synonyms_per_tg", "synonyms_en", "synonyms_ru", "synonyms_de",
  "synonyms_non_persian_la", "synonyms_non_persian_fa", "synonyms_non_persian_tg", "examples_per_la", "examples_per_fa", "examples_per_tg", "examples_en", "examples_ru", "created_at", "is_checked", "is_wrong"];
const DEFAULT_WIDTH = {id: 70, persian_la: 190, persian_fa: 180, english: 190, russian: 190, synonyms_per_la: 260, synonyms_per_fa: 260, created_at: 96, is_checked: 80, is_wrong: 70};
const DEFAULT_VISIBLE = ["id", "persian_la", "persian_fa", "english", "russian", "synonyms_per_la", "synonyms_per_fa", "created_at"];

function loadPref(key, fallback) { try { const v = localStorage.getItem(key); return v ? JSON.parse(v) : fallback; } catch (e) { return fallback; } }
function savePref(key, v) { try { localStorage.setItem(key, JSON.stringify(v)); } catch (e) { /* только удобство */ } }

const state = {
  visible: loadPref("visible", DEFAULT_VISIBLE), widths: loadPref("widths", {}),
  q: "", mode: "all", conditions: [], filter: {}, sort: null, desc: false,
  total: 0, pages: new Map(), generation: 0, selected: new Set(), focus: null, loading: new Set(),
};
const ROW_H = 30, PAGE = 100;
const widthOf = c => state.widths[c] || DEFAULT_WIDTH[c] || 180;

// ── Таблица ─────────────────────────────────────────────────────────────────
function renderHead() {
  const head = $("head");
  head.replaceChildren(...state.visible.map(c => {
    const mark = state.sort === c ? (state.desc ? " ↓" : " ↑") : "";
    const grip = h("span", {class: "resize", onmousedown: e => startResize(e, c), onclick: e => e.stopPropagation()});
    return h("div", {class: "cell", style: `width:${widthOf(c)}px`, title: "Сортировать по " + c, onclick: () => setSort(c)}, grip, c + mark);
  }));
  const total = state.visible.reduce((s, c) => s + widthOf(c), 0);
  $("spacer").style.width = total + "px";
}

function startResize(e, c) {
  e.preventDefault(); e.stopPropagation();
  const x0 = e.clientX, w0 = widthOf(c);
  const move = ev => { state.widths[c] = Math.max(50, w0 + ev.clientX - x0); renderHead(); renderRows(); };
  const up = () => { document.removeEventListener("mousemove", move); document.removeEventListener("mouseup", up); savePref("widths", state.widths); };
  document.addEventListener("mousemove", move); document.addEventListener("mouseup", up);
}

function setSort(c) {
  if (state.sort === c) { if (state.desc) { state.sort = null; state.desc = false; } else state.desc = true; }
  else { state.sort = c; state.desc = false; }
  reload();
}

function querySpec(offset, limit) {
  return {q: state.q, mode: state.mode, conditions: state.conditions, filter: state.filter, sort: state.sort, desc: state.desc, offset, limit};
}

async function fetchPage(n) {
  if (state.pages.has(n) || state.loading.has(n)) return;
  const gen = state.generation;
  state.loading.add(n);
  try {
    const res = await api("query", querySpec(n * PAGE, PAGE));
    if (gen !== state.generation) return;
    state.pages.set(n, res.rows);
    setTotal(res.total);
    renderRows();
  } finally { state.loading.delete(n); }
}

function setTotal(n) {
  state.total = n;
  $("spacer").style.height = n * ROW_H + "px";
  $("statusLeft").textContent = `Показано строк: ${n.toLocaleString("ru")}`;
}

function reload(keepPages) {
  state.generation++;
  if (!keepPages) $("scroller").scrollTop = 0;
  state.pages.clear();
  state.loading.clear();
  renderHead();
  renderRows();
}

function rowAt(i) { const p = state.pages.get(Math.floor(i / PAGE)); return p ? p[i % PAGE] : null; }

function cellText(row, c) {
  const v = row[c];
  if (Array.isArray(v)) return v.join(" · ");
  if (c === "created_at" && v) return v.slice(0, 10);
  if (c === "id" && v < 0) return "новая";
  if (c === "is_checked" || c === "is_wrong") return v ? "да" : "";
  return v === null || v === undefined ? "" : String(v);
}

function cellIssue(row, c) {
  const list = ((row.issues || {})[c] || []).filter(i => i.level !== "hint");   // подсказки только в окне правки
  if (!list.length) return null;
  return {level: list.some(i => i.level === "error") ? "err" : "warn", msg: list.map(i => i.msg).join("\n")};
}

function renderRows() {
  const sc = $("scroller"), top = sc.scrollTop - ROW_H, height = sc.clientHeight;
  const first = Math.max(0, Math.floor(Math.max(0, top) / ROW_H) - 5);
  const last = Math.min(state.total || PAGE, first + Math.ceil(height / ROW_H) + 12);
  const out = [];
  for (const n of [Math.floor(first / PAGE), Math.floor(last / PAGE)]) fetchPage(n);
  for (let i = first; i < last; i++) {
    const row = rowAt(i);
    const style = `top:${i * ROW_H}px`;
    if (!row) { out.push(h("div", {class: "row data", style}, state.visible.map(c => h("div", {class: "cell empty", style: `width:${widthOf(c)}px`}, "")))); continue; }
    const cells = state.visible.map(c => {
      const issue = cellIssue(row, c), text = cellText(row, c);
      const cls = ["cell", IS_FA(c) ? "fa" : "", c === "id" ? "id" : "", issue ? issue.level : "",
        state.focus && state.focus.id === row.id && state.focus.col === c ? "focus" : ""].filter(Boolean).join(" ");
      return h("div", {class: cls, style: `width:${widthOf(c)}px`, title: issue ? issue.msg : text, dir: IS_FA(c) ? "rtl" : null,
        "data-col": c, "data-i": i}, text);
    });
    out.push(h("div", {class: "row data" + (state.selected.has(row.id) ? " selected" : "") + (row.touched ? " touched" : ""), style, "data-i": i}, cells));
  }
  $("rows").replaceChildren(...out);
}

$("scroller").addEventListener("scroll", () => requestAnimationFrame(renderRows));
window.addEventListener("resize", renderRows);

$("rows").addEventListener("click", e => {
  const cell = e.target.closest(".cell"); if (!cell || cell.dataset.i === undefined) return;
  const i = +cell.dataset.i, row = rowAt(i), col = cell.dataset.col; if (!row) return;
  if (col === "id") {
    if (e.metaKey || e.ctrlKey) { state.selected.has(row.id) ? state.selected.delete(row.id) : state.selected.add(row.id); }
    else if (e.shiftKey && state.anchor !== undefined) {
      for (let k = Math.min(state.anchor, i); k <= Math.max(state.anchor, i); k++) { const r = rowAt(k); if (r) state.selected.add(r.id); }
    } else { state.selected = new Set([row.id]); openRow(row.id); }
    state.anchor = i;
    updateSelection();
  } else {
    // Двойной щелчок считаем сами: первый щелчок перерисовывает строки, и dblclick до ячейки не доходит
    const again = state.lastClick && state.lastClick.id === row.id && state.lastClick.col === col && Date.now() - state.lastClick.at < 450;
    state.lastClick = {id: row.id, col, at: Date.now()};
    state.focus = {id: row.id, col, i};
    state.selected = new Set([row.id]);
    updateSelection();
    if (again) { state.lastClick = null; renderRows(); startCellEdit(row, col, i); return; }
    $("scroller").focus();
  }
  renderRows();
});
$("scroller").addEventListener("keydown", e => {
  if (e.target.tagName === "TEXTAREA" || !state.focus) return;
  const f = state.focus, ci = state.visible.indexOf(f.col);
  const go = (di, dc) => {
    const i = Math.max(0, Math.min(state.total - 1, f.i + di)), col = state.visible[Math.max(0, Math.min(state.visible.length - 1, ci + dc))];
    const row = rowAt(i); if (!row) return;
    state.focus = {id: row.id, col, i}; state.selected = new Set([row.id]); updateSelection();
    const sc = $("scroller");
    if (i * ROW_H < sc.scrollTop + ROW_H) sc.scrollTop = (i - 1) * ROW_H;
    if ((i + 2) * ROW_H > sc.scrollTop + sc.clientHeight) sc.scrollTop = (i + 2) * ROW_H - sc.clientHeight;
    renderRows(); e.preventDefault();
  };
  if (e.key === "ArrowDown") go(1, 0); else if (e.key === "ArrowUp") go(-1, 0);
  else if (e.key === "ArrowLeft") go(0, -1); else if (e.key === "ArrowRight" || e.key === "Tab") go(0, 1);
  else if (e.key === "Enter") { const row = rowAt(f.i); if (row) { startCellEdit(row, f.col, f.i); e.preventDefault(); } }
  else if (e.key.length === 1 && !e.metaKey && !e.ctrlKey && !e.altKey) { const row = rowAt(f.i); if (row) { startCellEdit(row, f.col, f.i, e.key); e.preventDefault(); } }
});

// Значения списка из поля правки: каждое с новой строки или через запятую.
// В примерах запятая — часть предложения, там делит только перенос строки. Окно «Добавить» разбирает текст по-своему
function splitItems(col, text) {
  const sep = col.startsWith("examples") ? /\n/ : /[\n,،]/;
  return text.split(sep).map(v => v.trim()).filter(Boolean);
}

function startCellEdit(row, col, i, typed) {
  if (READONLY.has(col)) { if (col === "id") openRow(row.id); return; }
  const left = state.visible.slice(0, state.visible.indexOf(col)).reduce((s, c) => s + widthOf(c), 0);
  const arr = isArray(col);
  const value = arr ? (row[col] || []).join("\n") : (row[col] || "");
  const ta = h("textarea", {class: "cell-editor", dir: IS_FA(col) ? "rtl" : "auto", spellcheck: "false",
    style: `left:${left}px;top:${i * ROW_H}px;width:${Math.max(widthOf(col), 240)}px;height:${arr ? Math.min(220, 30 + 20 * Math.max(3, (row[col] || []).length)) : 34}px`,
    placeholder: arr ? (col.startsWith("examples") ? "по одному примеру в строке" : "через запятую или с новой строки") : ""}, );
  ta.value = value;
  let closed = false;
  const close = save => {
    if (closed) return; closed = true;
    const next = ta.value;
    ta.remove();
    $("scroller").focus();
    if (save && next !== value) saveCell(row, col, arr ? splitItems(col, next) : next);
  };
  ta.addEventListener("blur", () => close(true));
  ta.addEventListener("keydown", e => {
    e.stopPropagation();
    if (e.key === "Escape") close(false);
    else if (e.key === "Enter" && (!arr || e.metaKey || e.ctrlKey)) { e.preventDefault(); close(true); }
  });
  $("spacer").append(ta);
  ta.focus();
  if (typed) { ta.value = typed; ta.setSelectionRange(1, 1); } else ta.select();
}

async function saveCell(row, col, value, also) {
  const other = META.pairs[col] || Object.keys(META.pairs).find(k => META.pairs[k] === col);
  const res = await api("save", {id: row.id, fields: {[col]: value, ...(also !== undefined && other ? {[other]: also} : {})}, label: col});
  afterChange(res);
  reload(true);
  const issues = (res.row.issues || {})[col] || [];
  const fix = issues.find(i => i.fix !== undefined);
  if (fix && !isArray(col)) toast(fix.msg, [["Исправить", () => saveCell(res.row, col, fix.fix, fix.also)]]);
  else if (issues.length) toast(issues[0].msg);
  // Столбец-сестра пуст: предлагаем конвертацию
  const sister = META.pairs[col] || Object.keys(META.pairs).find(k => META.pairs[k] === col);
  if (sister && !isArray(col) && !res.row[sister] && res.row[col]) {
    const a = await api("convert", {text: res.row[col], to: META.pairs[col] ? "fa" : "la"});
    toast(`${sister}: ${a.text} (${KIND[a.kind]})`, [["Подставить", () => saveCell(res.row, sister, a.text)]]);
  }
}

function afterChange(res) {
  if (res.pending !== undefined) setPending(res.pending);
  if (res.undo) setUndo(res.undo);
}
function setPending(n) { const b = $("pendingBadge"); b.hidden = !n; b.textContent = n; }
function setUndo(u) {
  $("btnUndo").disabled = !u.undo; $("btnUndo").title = u.undo ? "Отменить: " + u.undo : "Отменить";
  $("btnRedo").disabled = !u.redo; $("btnRedo").title = u.redo ? "Вернуть: " + u.redo : "Вернуть";
}
function updateSelection() { $("btnMove").disabled = !(state.focus && MOVE_COLUMNS[state.focus.col]); $("btnDelete").disabled = !state.selected.size; $("btnMerge").disabled = !state.selected.size; $("statusRight").textContent = state.selected.size > 1 ? `выбрано: ${state.selected.size}` : ""; }

// ── Верхние кнопки ──────────────────────────────────────────────────────────
let searchTimer;
$("q").addEventListener("input", () => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => {
    state.q = $("q").value;
    if (/^\s*-?\d+(\s*[,\s-]\s*\d+)*\s*$/.test(state.q) && state.q.match(/[,\s-]/)) { state.mode = "id"; $("mode").value = "id"; }
    reload();
  }, 180);
});
$("mode").addEventListener("change", () => { state.mode = $("mode").value; reload(); });
$("btnUndo").onclick = async () => { const r = await api("undo"); afterChange(r); if (r.label) toast("Отменено: " + r.label); reload(true); };
$("btnRedo").onclick = async () => { const r = await api("redo"); afterChange(r); if (r.label) toast("Возвращено: " + r.label); reload(true); };
$("btnDelete").onclick = async () => {
  const ids = [...state.selected];
  if (!confirm(`Удалить строк: ${ids.length}? Это можно отменить кнопкой «Отмена». С сервера они удалятся только при загрузке.`)) return;
  afterChange(await api("delete", {ids}));
  state.selected.clear(); updateSelection(); reload(true);
};
$("btnNewEmpty").onclick = async () => {
  const res = await api("new_empty"); afterChange(res);
  state.sort = null; state.q = ""; $("q").value = ""; reload();
  openRow(res.row.id);
};
document.addEventListener("keydown", e => {
  if (e.target.matches("input, textarea")) return;
  if ((e.metaKey || e.ctrlKey) && e.key === "z") { e.preventDefault(); (e.shiftKey ? $("btnRedo") : $("btnUndo")).click(); }
});

// ── Редактор пары и полей: один и тот же в окне «Добавить» и в окне строки ──
const KIND = {exact: "есть в словаре", composed: "собрано из слов", close: "похожее слово, проверьте", guess: "догадка, проверьте"};
const linksFor = fa => h("span", {class: "links"}, Object.entries(META.links).map(([name, url]) =>
  h("a", {href: url.replace("{}", encodeURIComponent(fa || "")), target: "_blank", rel: "noopener"}, name)));

// Куда можно переместить значение: только между основным словом и двумя видами синонимов
const MOVE_TARGETS = {main: ["synonyms_non_persian", "synonyms_per"], synonyms_per: ["synonyms_non_persian", "main"], synonyms_non_persian: ["synonyms_per", "main"]};
const MOVE_LABEL = {main: "в persian", synonyms_per: "в synonyms_per", synonyms_non_persian: "в non_persian"};
const MOVE_TITLE = {main: "Сделать основным словом (persian_la/fa). Прежнее основное слово займёт место этого значения",
  synonyms_per: "Переместить в synonyms_per_la/fa", synonyms_non_persian: "Переместить в synonyms_non_persian_la/fa"};

function makePair(cols, card, onChange, removable, move) {
  // cols: [столбец латиницы, столбец арабицы]; card: {la, fa, from, kind, alternatives, notes}
  const st = {la: card.la || "", fa: card.fa || "", from: card.from};
  const tgDirty = {value: false};   // таджикский написан вручную: автоматически больше не меняем
  const la = h("input", {dir: "ltr", spellcheck: "false", placeholder: cols[0], value: st.la});
  const fa = h("input", {class: "fa-input", dir: "rtl", spellcheck: "false", placeholder: cols[1], value: st.fa});
  const tg = h("input", {class: "tg-input", spellcheck: "false", placeholder: "таджикский (сам следует за латиницей)", value: card.tg || "",
    oninput: () => { tgDirty.value = true; onChange(); }});
  const tools = h("div", {class: "pair-tools"});
  const issues = h("div", {});
  const root = h("div", {}, h("div", {class: "pair"}, la, fa), tg, issues, tools);
  let tgTimer;
  function refreshTg() {
    clearTimeout(tgTimer);
    tgTimer = setTimeout(async () => {
      if (tgDirty.value) return;
      const a = la.value.trim(), f = fa.value.trim();
      if (!a) { tg.value = ""; return; }
      tg.value = (await api("tg", {la: a, fa: f})).tg;
    }, 200);
  }
  let info = card;
  function drawTools() {
    const parts = [];
    if (info && info.kind && st.from) parts.push(h("span", {class: "kind " + info.kind}, KIND[info.kind]));
    for (const alt of (info && info.alternatives) || []) {
      parts.push(h("button", {class: "small chip", title: "Другой вариант", onclick: () => {
        (st.from === "la" ? fa : la).value = alt; sync(); drawTools();
      }}, alt));
    }
    parts.push(h("span", {class: "grow"}));
    if (move) for (const to of MOVE_TARGETS[move.from]) parts.push(h("button", {class: "small", title: MOVE_TITLE[to], onclick: () => move.go(api_, to)}, MOVE_LABEL[to]));
    parts.push(linksFor(st.fa));
    if (removable) parts.push(h("button", {class: "small", title: "Убрать", onclick: () => { root.remove(); removable(api_); onChange(); }}, "✕"));
    tools.replaceChildren(...parts);
    const notes = ((info && info.notes) || []).map(n => h("div", {class: "note"}, n));
    root.querySelectorAll(":scope > .note").forEach(n => n.remove());
    notes.forEach(n => root.insertBefore(n, tools));
  }
  function sync() { st.la = la.value.trim(); st.fa = fa.value.trim(); refreshTg(); onChange(); }
  async function convertFrom(side) {
    const text = side === "la" ? la.value.trim() : fa.value.trim();
    if (!text) return;
    const a = await api("convert", {text, to: side === "la" ? "fa" : "la"});
    (side === "la" ? fa : la).value = a.text;
    st.from = side; info = a; sync(); drawTools();
  }
  // Конвертируем, пока столбец-сестра пуст или заполнен программой; ручную правку не перезаписываем
  la.addEventListener("change", () => {
    sync();
    if (st.from === "la" || !fa.value.trim()) convertFrom("la"); else drawTools();
  });
  fa.addEventListener("change", () => {
    sync();
    if (st.from === "fa" || !la.value.trim()) convertFrom("fa");
    else { if (st.from === "la") { st.from = null; info = null; } drawTools(); }
  });
  la.addEventListener("input", sync); fa.addEventListener("input", sync);
  const api_ = {
    root, get: () => [la.value.trim(), fa.value.trim()],
    tgValue: () => (tgDirty.value ? tg.value.trim() : null),
    card: () => ({...(info || {}), la: la.value.trim(), fa: fa.value.trim(), from: st.from, tg: tg.value.trim(), tgDirty: tgDirty.value}),
    set(next) {
      la.value = next.la || ""; fa.value = next.fa || ""; tg.value = next.tg || "";
      tgDirty.value = !!next.tgDirty;
      st.la = la.value; st.fa = fa.value; st.from = next.from; info = next;
      drawTools();
    },
    setIssues(list, side) {
      issues.replaceChildren(...list.map(it => h("div", {class: "issue " + it.level}, it.msg,
        it.fix !== undefined ? h("button", {class: "small", onclick: () => {
          (it.col === cols[1] ? fa : la).value = it.fix;
          if (it.also !== undefined) (it.col === cols[1] ? la : fa).value = it.also;     // لا → لاً и сразу -an в латинице
          sync();
        }}, "Исправить") : null)));
    },
    focus: () => la.focus(),
  };
  tgDirty.value = !!card.tgDirty;
  drawTools();
  if (!card.tg && st.la) refreshTg();
  return api_;
}

const ALL_EXTRA = () => ["synonyms_per", "synonyms_non_persian", "english", "russian", "german", "synonyms_en", "synonyms_ru", "synonyms_de", "examples_per", "examples_en", "examples_ru"];
const GROUP_LABEL = {synonyms_per: "synonyms_per_la / _fa / _tg", synonyms_non_persian: "synonyms_non_persian_la / _fa / _tg", examples_per: "examples_per_la / _fa / _tg"};

function makeEditor(data, opts) {
  // data: как строка в интерфейсе. opts: {main: карточка главного слова, extra: группы, открытые сразу, onChange}
  const root = h("div", {});
  const sections = h("div", {});
  const groups = new Map();
  let lintTimer;
  const onChange = () => { clearTimeout(lintTimer); lintTimer = setTimeout(lint, 250); if (opts.onChange) opts.onChange(); };

  const move = from => ({from, go: (pair, to) => movePair(from, pair, to)});
  const main = makePair(["persian_la", "persian_fa"], opts.main || {la: data.persian_la, fa: data.persian_fa, tg: data.persian_tg}, onChange, null, move("main"));
  const mainNote = h("div", {class: "warnbox", hidden: true}, "Основное слово пусто: в приложении заголовок этой строки будет пустым. Сделайте основным один из синонимов кнопкой «в persian».");
  const mainSuspect = h("div", {class: "warnbox", hidden: true});
  root.append(h("div", {class: "label"}, "persian_la / persian_fa / persian_tg"), main.root, mainSuspect, mainNote);

  function placePair(g, card) {
    const rec = groups.get(g) || addPairGroup(g, []);
    for (const r of [...rec.rows]) {       // пустая строка ввода больше не нужна
      const p = r.get();
      if (!p[0] && !p[1]) { r.root.remove(); rec.rows.splice(rec.rows.indexOf(r), 1); }
    }
    if (!rec.rows.some(r => { const p = r.get(); return p[0] === card.la && p[1] === card.fa; })) rec.addRow(card);
  }
  function movePair(from, pair, to) {
    const card = pair.card();
    if (!card.la && !card.fa) return;
    if (from !== "main") { pair.root.remove(); const rows = groups.get(from).rows; rows.splice(rows.indexOf(pair), 1); }
    if (to === "main") {                   // в persian только одно значение: прежнее встаёт на место этого
      const old = main.card();
      main.set(card);
      if (old.la || old.fa) placePair(from === "main" ? "synonyms_per" : from, old);
    } else {
      if (from === "main") main.set({});
      placePair(to, card);
    }
    const [mla, mfa] = main.get();
    mainNote.hidden = !!(mla || mfa);
    refreshPicker();
    onChange();
  }

  function addPairGroup(g, cards) {
    if (groups.has(g)) return groups.get(g);
    const cols = [g + "_la", g + "_fa"];
    const list = h("div", {}), rows = [];
    const addRow = card => {
      const p = makePair(cols, card, onChange, x => rows.splice(rows.indexOf(x), 1), MOVE_TARGETS[g] ? move(g) : null);
      rows.push(p); list.append(p.root); return p;
    };
    const box = h("div", {class: "field"}, h("div", {class: "line"}, h("span", {class: "label"}, GROUP_LABEL[g]),
      h("button", {class: "small", onclick: () => addRow({}).focus()}, "+ ещё")), list);
    sections.append(box);
    (cards || []).forEach(addRow);
    if (!cards || !cards.length) addRow({});
    const rec = {type: "pair", cols, rows, box, addRow};
    groups.set(g, rec);
    return rec;
  }
  function addPlain(col, value) {
    if (groups.has(col)) return groups.get(col);
    const arr = isArray(col);
    const input = arr ? h("textarea", {rows: Math.max(2, (value || []).length), spellcheck: "false", placeholder: col.startsWith("examples") ? "по одному примеру в строке" : "через запятую или с новой строки"})
      : h("input", {spellcheck: "false", style: "width:100%"});
    input.value = arr ? (value || []).join("\n") : (value || "");
    input.addEventListener("input", onChange);
    const issues = h("div", {});
    // Английский: каждое слово можно открыть в английской Википедии
    const wiki = col === "english" || col === "synonyms_en" ? h("div", {class: "links wiki"}) : null;
    if (wiki) {
      const draw = () => {
        const words = arr ? splitItems(col, input.value) : [input.value.trim()].filter(Boolean);
        wiki.replaceChildren(...(words.length ? [h("span", {class: "note"}, "Википедия:")] : []), ...words.map(w =>
          h("a", {href: META.wiki_en.replace("{}", encodeURIComponent(w.replace(/ /g, "_"))), target: "_blank", rel: "noopener", title: "Открыть в английской Википедии"}, w)));
      };
      input.addEventListener("input", draw); draw();
    }
    const box = h("div", {class: "field"}, h("label", {}, col), input, wiki, issues);
    sections.append(box);
    const rec = {type: "plain", col, input, issues, arr};
    groups.set(col, rec);
    return rec;
  }
  function open(g, data2) {
    if (["synonyms_per", "synonyms_non_persian", "examples_per"].includes(g)) {
      const la = (data2 && data2[g + "_la"]) || [], fa = (data2 && data2[g + "_fa"]) || [];
      const n = Math.max(la.length, fa.length);
      return addPairGroup(g, Array.from({length: n}, (_, i) => ({la: la[i] || "", fa: fa[i] || "", tg: ((data2 && data2[g + "_tg"]) || [])[i] || ""})));
    }
    return addPlain(g, data2 && data2[g]);
  }
  root.append(sections);
  const picker = h("select", {onchange: () => { if (picker.value) { open(picker.value, null); picker.value = ""; refreshPicker(); } }});
  function refreshPicker() {
    picker.replaceChildren(h("option", {value: ""}, "+ открыть столбец…"),
      ...ALL_EXTRA().filter(g => !groups.has(g)).map(g => h("option", {value: g}, GROUP_LABEL[g] || g)));
  }
  root.append(h("div", {class: "line"}, picker));

  function getFields() {
    const out = {};
    [out.persian_la, out.persian_fa] = main.get();
    out.persian_tg = main.tgValue();
    for (const g of groups.values()) {
      if (g.type === "pair") {
        const filled = g.rows.filter(r => { const p = r.get(); return p[0] || p[1]; });
        out[g.cols[0]] = filled.map(r => r.get()[0]); out[g.cols[1]] = filled.map(r => r.get()[1]);
        out[g.cols[0].replace(/_la$/, "_tg")] = filled.map(r => r.tgValue());
      } else out[g.col] = g.arr ? splitItems(g.col, g.input.value) : g.input.value.trim();
    }
    return out;
  }
  let lastIssues = {};
  async function lint() {
    const res = await api("lint", {row: getFields()});
    lastIssues = res.issues;
    mainSuspect.hidden = !res.suspect; mainSuspect.textContent = res.suspect || "";
    const pick = (cols, idx) => cols.flatMap(c => (res.issues[c] || []).filter(i => (idx === null ? i.index === undefined : i.index === idx || i.index === undefined && idx === 0)).map(i => ({...i, col: c})));
    main.setIssues(pick(["persian_la", "persian_fa"], null));
    for (const g of groups.values()) {
      if (g.type === "pair") {
        const filled = g.rows.filter(r => { const p = r.get(); return p[0] || p[1]; });
        g.rows.forEach(r => r.setIssues([]));
        filled.forEach((r, n) => r.setIssues(pick(g.cols, n)));
      } else {
        g.issues.replaceChildren(...(res.issues[g.col] || []).map(i => h("div", {class: "issue " + i.level}, i.msg,
          i.fix !== undefined ? h("button", {class: "small", onclick: () => {
            if (g.arr) { const lines = splitItems(g.col, g.input.value); lines[i.index] = i.fix; g.input.value = lines.join("\n"); }
            else g.input.value = i.fix;
            onChange();
          }}, "Исправить") : null)));
      }
    }
    if (opts.onLint) opts.onLint(res.issues);
  }
  for (const g of opts.extra || []) open(g, data);
  refreshPicker();
  lint();
  return {root, getFields, open, refreshPicker, groups, main, errors: () => Object.values(lastIssues).flat().filter(i => i.level === "error"), lint};
}

// Удаление одной строки из окна строки и из списка совпадений. На сервере строка удалится только при загрузке
async function deleteRow(id, text) {
  if (!confirm(`Удалить строку ${id < 0 ? "(новая)" : id}: ${text}?\nЭто можно отменить кнопкой «Отмена».`)) return false;
  afterChange(await api("delete", {ids: [id]}));
  state.selected.delete(id); updateSelection();
  if (state.openRowId === id) $("rowPanel").hidden = true;
  reload(true);
  document.dispatchEvent(new CustomEvent("rowdeleted", {detail: id}));
  toast(`Строка ${id < 0 ? "(новая)" : id} удалена`, [["Отменить", () => $("btnUndo").click()]]);
  return true;
}

// ── Перемещение из таблицы: сразу сохраняется, отменяется кнопкой «Отмена» ─────
const MOVE_COLUMNS = {persian_la: "main", persian_fa: "main", persian_tg: "main", synonyms_per_la: "synonyms_per", synonyms_per_fa: "synonyms_per", synonyms_per_tg: "synonyms_per",
  synonyms_non_persian_la: "synonyms_non_persian", synonyms_non_persian_fa: "synonyms_non_persian", synonyms_non_persian_tg: "synonyms_non_persian"};

function movedFields(row, from, index, to) {
  // Новые значения шести столбцов. Правила те же, что в окне строки
  const list = {synonyms_per: [(row.synonyms_per_la || []).slice(), (row.synonyms_per_fa || []).slice()],
    synonyms_non_persian: [(row.synonyms_non_persian_la || []).slice(), (row.synonyms_non_persian_fa || []).slice()]};
  let mla = row.persian_la || "", mfa = row.persian_fa || "";
  const place = (g, la, fa) => {
    if (!list[g][0].some((x, i) => x === la && list[g][1][i] === fa)) { list[g][0].push(la); list[g][1].push(fa); }
  };
  const la = from === "main" ? mla : list[from][0][index], fa = from === "main" ? mfa : list[from][1][index];
  if (from !== "main") { list[from][0].splice(index, 1); list[from][1].splice(index, 1); }
  if (to === "main") {
    const oldLa = mla, oldFa = mfa;
    mla = la; mfa = fa;
    if (oldLa || oldFa) place(from === "main" ? "synonyms_per" : from, oldLa, oldFa);
  } else {
    if (from === "main") { mla = ""; mfa = ""; }
    place(to, la, fa);
  }
  return {persian_la: mla, persian_fa: mfa, synonyms_per_la: list.synonyms_per[0], synonyms_per_fa: list.synonyms_per[1],
    synonyms_non_persian_la: list.synonyms_non_persian[0], synonyms_non_persian_fa: list.synonyms_non_persian[1]};
}

function closeMoveMenu() { $("moveMenu").hidden = true; }

function openMoveMenu(row, from, x, y) {
  const menu = $("moveMenu");
  const la = from === "main" ? [row.persian_la] : row[from + "_la"] || [], fa = from === "main" ? [row.persian_fa] : row[from + "_fa"] || [];
  const body = [h("div", {class: "line", style: "margin-bottom:6px"}, h("strong", {}, `Строка ${row.id < 0 ? "(новая)" : row.id}: переместить`), h("span", {class: "grow"}),
    h("button", {class: "small", onclick: closeMoveMenu}, "Закрыть"))];
  if (from !== "main" && la.length !== fa.length) {
    body.push(h("div", {class: "warnbox"}, `Разное число значений: латиница ${la.length}, арабица ${fa.length}. Откройте строку и выровняйте значения.`));
  } else if (!la.some(Boolean) && !fa.some(Boolean)) {
    body.push(h("div", {class: "note"}, "В этом столбце нет значений."));
  } else {
    la.forEach((v, i) => body.push(h("div", {class: "move-item"}, h("span", {class: "word"}, v || ""), h("span", {dir: "rtl", class: "fa-text"}, fa[i] || ""), h("span", {class: "grow"}),
      MOVE_TARGETS[from].map(to => h("button", {class: "small", title: MOVE_TITLE[to], onclick: async () => {
        const res = await api("save", {id: row.id, fields: movedFields(row, from, i, to), label: "Перемещение"});
        afterChange(res);
        reload(true);
        toast(`${v || fa[i]}: ${MOVE_LABEL[to]}`, [["Отменить", () => $("btnUndo").click()]]);
        if (!res.row.persian_la && !res.row.persian_fa) toast("Основное слово пусто: в приложении заголовок строки будет пустым");
        if (from === "main") closeMoveMenu(); else openMoveMenu(res.row, from, x, y);  // список остаётся, чтобы переместить следующее
      }}, MOVE_LABEL[to])))));
  }
  menu.replaceChildren(...body);
  menu.hidden = false;
  menu.style.left = Math.max(8, Math.min(x, innerWidth - menu.offsetWidth - 8)) + "px";
  menu.style.top = Math.max(8, Math.min(y, innerHeight - menu.offsetHeight - 8)) + "px";
}

$("rows").addEventListener("contextmenu", e => {
  const cell = e.target.closest(".cell"); if (!cell || cell.dataset.i === undefined) return;
  const from = MOVE_COLUMNS[cell.dataset.col], row = rowAt(+cell.dataset.i);
  if (!from || !row) return;
  e.preventDefault();
  state.focus = {id: row.id, col: cell.dataset.col, i: +cell.dataset.i};
  state.selected = new Set([row.id]); updateSelection(); renderRows();
  openMoveMenu(row, from, e.clientX, e.clientY);
});
$("btnMove").onclick = () => {
  const f = state.focus, row = f && rowAt(f.i);
  if (!row || row.id !== f.id || !MOVE_COLUMNS[f.col]) return;
  const box = $("btnMove").getBoundingClientRect();
  openMoveMenu(row, MOVE_COLUMNS[f.col], box.left, box.bottom + 4);
};

// ── Окно строки ─────────────────────────────────────────────────────────────
async function openRow(id) {
  const res = await api("row", {id});
  const row = res.row, panel = $("rowPanel");
  if (!row) { toast("Строки уже нет"); return; }
  state.openRowId = id;
  const extra = ALL_EXTRA().filter(g => (row[g] && row[g].length) || (row[g + "_la"] && row[g + "_la"].length) || (row[g + "_fa"] && row[g + "_fa"].length));
  for (const g of ["english", "russian", "synonyms_per"]) if (!extra.includes(g)) extra.push(g);
  const ed = makeEditor(row, {extra});
  const save = async () => {
    if (ed.errors().length && !confirm("Есть ошибки правописания:\n" + ed.errors().map(i => i.msg).join("\n") + "\n\nСохранить всё равно?")) return;
    const r = await api("save", {id, fields: ed.getFields()});
    afterChange(r); panel.hidden = true; reload(true); toast(`Строка ${id < 0 ? "новая" : id} сохранена`);
  };
  panel.replaceChildren(
    h("div", {class: "panel-head"}, h("h2", {}, id < 0 ? "Новая строка" : `Строка ${id}`), h("span", {class: "grow"}),
      h("button", {onclick: () => deleteRow(id, summary(row))}, "Удалить"),
      h("button", {onclick: () => panel.hidden = true}, "Закрыть"), h("button", {class: "primary", onclick: save}, "Сохранить")),
    ed.root,
    h("div", {class: "note"}, row.created_at ? "Создана: " + row.created_at.slice(0, 10) : ""));
  panel.hidden = false;
}

// ── Окно «Добавить» ─────────────────────────────────────────────────────────
const ADD_COLUMNS = ["persian_la", "persian_fa", "persian_tg", "synonyms_per_la", "synonyms_per_fa", "synonyms_non_persian_la", "synonyms_non_persian_fa",
  "examples_per_la", "examples_per_fa", "english", "synonyms_en", "russian", "synonyms_ru", "german", "synonyms_de", "examples_en", "examples_ru"];

function openAdd(preset) {
  const panel = $("addPanel");
  const column = h("select", {}, ADD_COLUMNS.map(c => h("option", {value: c}, c)));
  if (preset && preset.column) column.value = preset.column;
  const target = h("input", {placeholder: "id строки или слово", spellcheck: "false", value: preset && preset.target ? String(preset.target) : ""});
  const targetInfo = h("div", {class: "note"});
  const targetBox = h("div", {class: "field"}, h("label", {}, "В какую строку"), target, targetInfo);
  const text = h("textarea", {rows: 5, spellcheck: "false", dir: "auto", placeholder: "jâygah\nили: šâdmâní, fuzuní, gusastá\nили: sipúzidan/sipúxtan, dargéréftan"});
  const cards = h("div", {});
  const confirmAll = h("button", {class: "primary", hidden: true}, "Подтвердить все");
  let targetId = null;
  const needsTarget = () => !["persian_la", "persian_fa"].includes(column.value);
  async function resolveTarget() {
    targetId = null; targetInfo.textContent = "";
    const t = target.value.trim(); if (!t) return;
    const res = /^-?\d+$/.test(t) ? await api("query", {q: t, mode: "id", limit: 1}) : await api("query", {q: t, mode: "word", limit: 1});
    if (res.rows[0]) {
      const r = res.rows[0]; targetId = r.id;
      targetInfo.textContent = `Строка ${r.id}: ${r.persian_la || ""} ${r.persian_fa || ""} (${r.english || r.russian || "без перевода"})` + (res.total > 1 ? `. Найдено ещё ${res.total - 1}, для точности введите id` : "");
    } else targetInfo.textContent = "Строка не найдена";
  }
  target.addEventListener("change", resolveTarget);
  const hint = text.placeholder;
  const syncTarget = () => {
    targetBox.hidden = !needsTarget();
    text.placeholder = column.value === "persian_tg" ? "таджикское написание кириллицей, например: дӯстӣ" : hint;
  };
  column.addEventListener("change", syncTarget); syncTarget();
  if (preset && preset.target) resolveTarget();

  async function ok() {
    if (!text.value.trim()) return;
    if (needsTarget() && targetId === null) { await resolveTarget(); if (targetId === null) { toast("Укажите строку, куда добавить"); return; } }
    const res = await api("parse", {column: column.value, text: text.value});
    cards.replaceChildren();
    if (res.entries) { res.entries.forEach(e => cards.append(entryCard(e, refreshAll))); confirmAll.hidden = !res.entries.length; refreshAll(); }
    else cards.append(appendCard(column.value, targetId, res));
  }
  function refreshAll() {
    const left = [...cards.querySelectorAll(".card")].filter(c => !c.classList.contains("done"));
    confirmAll.textContent = `Подтвердить все (${left.filter(c => c._ready && c._ready()).length} из ${left.length})`;
  }
  confirmAll.onclick = async () => {
    const list = [...cards.querySelectorAll(".card")].filter(c => !c.classList.contains("done") && c._ready && c._ready());
    let n = 0;
    for (const c of list) { if (await c._confirm(true)) n++; }
    refreshAll();
    const left = [...cards.querySelectorAll(".card")].filter(c => !c.classList.contains("done")).length;
    toast(`Подтверждено: ${n}` + (left ? `. Ждут вашего решения: ${left}` : ""));
  };
  panel.replaceChildren(
    h("div", {class: "panel-head"}, h("h2", {}, "Добавить"), h("span", {class: "grow"}), confirmAll, h("button", {onclick: () => panel.hidden = true}, "Закрыть")),
    h("div", {class: "field"}, h("label", {}, "Куда грузить"), column),
    targetBox,
    h("div", {class: "field"}, h("label", {}, "Слова. Запятая разделяет записи, / означает синонимы внутри записи"), text),
    h("div", {class: "line", style: "margin-bottom:12px"}, h("button", {class: "primary", onclick: ok}, "ОК")),
    cards);
  panel.hidden = false;
  text.focus();
}
$("btnAdd").onclick = () => openAdd();

function summary(r) {
  return [r.persian_la, r.persian_fa].filter(Boolean).join("  ") + (r.english || r.russian ? ` (${[r.english, r.russian].filter(Boolean).join(", ")})` : "");
}

function entryCard(entry, refresh) {
  const card = h("div", {class: "card"});
  let decided = entry.same.length ? null : "new";     // при совпадении решает автор
  const synCards = entry.synonyms.map(s => s);
  const data = {synonyms_per_la: synCards.map(s => s.la), synonyms_per_fa: synCards.map(s => s.fa)};
  const ed = makeEditor(data, {main: entry.main, extra: synCards.length ? ["synonyms_per"] : [], onChange: () => {}});
  if (synCards.length) {          // показываем, откуда взята арабица синонимов
    const g = ed.groups.get("synonyms_per");
    g.rows.forEach(r => r.root.remove()); g.rows.length = 0;
    synCards.forEach(g.addRow);
  }
  const title = h("span", {class: "card-title"}, entry.main.la || entry.main.fa);
  const state_ = h("span", {class: "note"});
  const btn = h("button", {class: "primary small", onclick: () => doConfirm(false)}, "Подтвердить");
  const skip = h("button", {class: "small", onclick: () => finish("Пропущено")}, "Пропустить");
  const sameBox = h("div", {class: "same"});
  function drawSame() {
    if (!entry.same.length) { sameBox.hidden = true; return; }
    sameBox.replaceChildren(
      h("div", {}, entry.same.some(s => s.exact) ? "Это слово уже есть в базе:" : "Похожее написание уже есть в базе:"),
      ...entry.same.map(s => h("div", {class: "same-row"},
        h("span", {class: "word"}, s.persian_la || "(нет латиницы)"), h("span", {dir: "rtl"}, s.persian_fa || ""),
        h("span", {class: "note"}, `${s.where === "main" ? "основное слово" : "оно в синонимах этой"} строки ${s.id}. ${s.english || s.russian || ""}`),
        h("button", {class: "small", onclick: () => openRow(s.id)}, "Открыть"),
        h("button", {class: "small", onclick: () => { decided = {synonym: s.id, label: s.persian_la}; update(); }}, "Синоним к ней"),
        // Строку, где слово только в синонимах, отсюда не удаляем: пропадёт другое слово
        s.where === "main" ? h("button", {class: "small", onclick: () => deleteRow(s.id, summary(s))}, "Удалить") : null)),
      h("div", {class: "same-row"},
        h("button", {class: "small", onclick: () => finish("То же слово, ничего не добавлено")}, "То же слово, не добавлять"),
        h("button", {class: "small", onclick: () => { decided = "new"; update(); }}, "Другое слово: новая строка")));
  }
  function update() {
    state_.textContent = decided === "new" ? (entry.same.length ? "будет новая строка" : "новая строка") :
      decided ? `войдёт в синонимы строки ${decided.synonym}` : "выберите: то же слово, синоним или новая строка";
    btn.disabled = !decided;
    refresh();
  }
  function finish(msg) {
    const f = ed.getFields();
    card.classList.add("done");
    card.replaceChildren(h("div", {class: "line"}, h("span", {class: "card-title"}, f.persian_la || f.persian_fa || entry.main.la || entry.main.fa), h("span", {class: "note"}, msg)));
    refresh();
  }
  async function doConfirm(batch) {
    await ed.lint();
    const f = ed.getFields();
    if (![f.persian_la, f.persian_fa, ...(f.synonyms_non_persian_la || []), ...(f.synonyms_per_la || [])].some(Boolean)) { toast("Пустая запись"); return false; }
    if (ed.errors().length && !confirm(`${f.persian_la || f.persian_fa}: ошибки правописания:\n${ed.errors().map(i => i.msg).join("\n")}\n\nСохранить всё равно?`)) return false;
    let res;
    if (decided === "new") {
      res = await api("commit", {new: [f], label: "Добавлено: " + (f.persian_la || f.persian_fa || entry.main.la || entry.main.fa)});
      finish("Добавлена новая строка. Загрузится на сервер, когда нажмёте «На сервер»");
    } else {
      const la = [f.persian_la, ...(f.synonyms_per_la || [])], fa = [f.persian_fa, ...(f.synonyms_per_fa || [])];
      const append = {synonyms_per_la: la, synonyms_per_fa: fa};
      res = await api("commit", {update: [{id: decided.synonym, append}], label: `Синоним к ${decided.synonym}`});
      finish(`Добавлено в синонимы строки ${decided.synonym}`);
    }
    afterChange(res);
    reload(true);
    return true;
  }
  const onDeleted = e => {
    if (!card.isConnected) { document.removeEventListener("rowdeleted", onDeleted); return; }
    if (card.classList.contains("done") || !entry.same.some(s => s.id === e.detail)) return;
    entry.same = entry.same.filter(s => s.id !== e.detail);
    if (decided && decided.synonym === e.detail) decided = null;
    if (!entry.same.length) decided = "new";    // совпадений не осталось: слово можно добавлять
    drawSame(); update();
  };
  document.addEventListener("rowdeleted", onDeleted);
  card._ready = () => !!decided;
  card._confirm = doConfirm;
  card.append(h("div", {class: "line", style: "margin-bottom:8px"}, title, state_, h("span", {class: "grow"}), skip, btn), sameBox, ed.root);
  drawSame(); update();
  return card;
}

function appendCard(column, targetId, res) {
  // Добавление в столбец существующей строки
  const card = h("div", {class: "card"});
  const isPair = !!res.items;
  const pairCols = isPair ? (META.pairs[column] ? [column, META.pairs[column]] : [Object.keys(META.pairs).find(k => META.pairs[k] === column), column]) : null;
  const rows = [];
  const list = h("div", {});
  if (isPair) res.items.forEach(it => { const p = makePair(pairCols, it, () => {}, x => rows.splice(rows.indexOf(x), 1)); rows.push(p); list.append(p.root); });
  const plain = !isPair ? h("textarea", {rows: Math.max(2, res.plain.length), spellcheck: "false"}) : null;
  if (plain) plain.value = res.plain.join("\n");
  const go = async () => {
    const append = {};
    if (isPair) {
      const pairs = rows.map(r => r.get()).filter(p => p[0] || p[1]);
      const lint = await api("lint", {row: {[pairCols[0]]: pairs.map(p => p[0]), [pairCols[1]]: pairs.map(p => p[1])}});
      const errs = Object.values(lint.issues).flat().filter(i => i.level === "error");
      if (errs.length && !confirm("Ошибки правописания:\n" + errs.map(i => i.msg).join("\n") + "\n\nСохранить всё равно?")) return;
      append[pairCols[0]] = pairs.map(p => p[0]); append[pairCols[1]] = pairs.map(p => p[1]);
    } else {
      append[column] = isArray(column) ? plain.value.split("\n").map(s => s.trim()).filter(Boolean) : plain.value.trim();
    }
    const r = await api("commit", {update: [{id: targetId, append}], label: `В строку ${targetId}: ${column}`});
    afterChange(r); reload(true);
    card.classList.add("done");
    card.replaceChildren(h("div", {class: "note"}, `Добавлено в строку ${targetId}, столбец ${column}`));
  };
  card.append(h("div", {class: "line", style: "margin-bottom:8px"}, h("span", {class: "card-title"}, `Строка ${targetId}: ${column}`), h("span", {class: "grow"}),
    h("button", {class: "small", onclick: () => openRow(targetId)}, "Открыть строку"), h("button", {class: "primary small", onclick: go}, "Подтвердить")), list, plain);
  return card;
}

// ── Фильтр ──────────────────────────────────────────────────────────────────
function countFilter() {
  const f = state.filter;
  return Object.values(f).filter(v => Array.isArray(v) ? v.length : !!v).length;
}
function applyFilter() {
  const n = countFilter(); $("filterBadge").hidden = !n; $("filterBadge").textContent = n;
  reload();
}
$("btnFilter").onclick = () => {
  const panel = $("filterPanel");
  if (!panel.hidden) { panel.hidden = true; return; }
  const f = state.filter;
  const check = (key, label) => h("label", {}, h("input", {type: "checkbox", checked: f[key], onchange: e => { if (e.target.checked) f[key] = true; else delete f[key]; applyFilter(); }}), " " + label);
  const select = (key, options) => {
    const s = h("select", {onchange: e => { if (e.target.value) f[key] = e.target.value; else delete f[key]; applyFilter(); }}, options.map(([v, l]) => h("option", {value: v}, l)));
    s.value = f[key] || ""; return s;
  };
  const date = key => h("input", {type: "date", value: f[key] || "", onchange: e => { if (e.target.value) f[key] = e.target.value; else delete f[key]; applyFilter(); }});
  const colCheck = c => h("label", {}, h("input", {type: "checkbox", checked: state.visible.includes(c), onchange: e => {
    state.visible = DEFAULT_ORDER.filter(x => x === c ? e.target.checked : state.visible.includes(x)); savePref("visible", state.visible); renderHead(); renderRows();
  }}), " " + c);
  const emptySel = c => {
    const s = h("select", {onchange: e => {
      f.empty = (f.empty || []).filter(x => x !== c); f.filled = (f.filled || []).filter(x => x !== c);
      if (e.target.value === "empty") f.empty.push(c); if (e.target.value === "filled") f.filled.push(c);
      if (!f.empty.length) delete f.empty; if (!f.filled.length) delete f.filled; applyFilter();
    }}, h("option", {value: ""}, "любой"), h("option", {value: "empty"}, "пусто (null)"), h("option", {value: "filled"}, "заполнено"));
    s.value = (f.empty || []).includes(c) ? "empty" : (f.filled || []).includes(c) ? "filled" : "";
    return h("div", {class: "line", style: "justify-content:space-between;margin-bottom:2px"}, h("span", {}, c), s);
  };
  panel.replaceChildren(
    h("div", {class: "panel-head"}, h("h2", {}, "Фильтр"), h("span", {class: "grow"}),
      h("button", {onclick: () => { state.filter = {}; applyFilter(); panel.hidden = true; $("btnFilter").click(); }}, "Сбросить"),
      h("button", {onclick: () => panel.hidden = true}, "Закрыть")),
    h("div", {class: "field"}, h("div", {class: "label"}, "Строки"), check("no_translation", "без перевода (нет english и russian)"), check("no_arabic", "без арабицы"), check("is_checked", "is_checked"), check("is_wrong", "is_wrong")),
    h("div", {class: "field"}, h("div", {class: "label"}, "Повторы (строки одной группы стоят рядом)"), select("dups", [["", "все строки"], ["any", "любые повторы"], ["english", "тот же english в нескольких строках"], ["main", "то же основное слово (persian) в нескольких строках"], ["persian", "основное слово есть в другой строке: в persian или synonyms"]])),
    h("div", {class: "field"}, h("div", {class: "label"}, "Правописание"), select("issues", [["", "любое"], ["errors", "только с ошибками"], ["warnings", "только с предупреждениями"], ["any", "с ошибками или предупреждениями"]])),
    h("div", {class: "field"}, h("div", {class: "label"}, "Скрытые в приложении (нет арабицы и перевода)"), select("hidden", [["", "все строки"], ["without", "только видимые в приложении"], ["only", "только скрытые"]])),
    h("div", {class: "field"}, h("div", {class: "label"}, "Изменения"), select("changed", [["", "все строки"], ["any", "изменённые мной и новые"], ["new", "только новые"]])),
    h("div", {class: "field"}, h("div", {class: "label"}, "Дата создания"), h("div", {class: "line"}, "с", date("created_from"), "по", date("created_to")),
      META.dates_loaded ? null : h("div", {class: "note"}, "Даты старых строк ещё загружаются с сервера (около минуты после первого запуска).")),
    h("div", {class: "field"}, h("div", {class: "label"}, "Столбец пуст или заполнен"), META.fields.map(emptySel)),
    h("div", {class: "field"}, h("div", {class: "label"}, "Показывать столбцы"), h("div", {class: "checks"}, DEFAULT_ORDER.filter(c => c !== "id").map(colCheck))));
  panel.hidden = false;
};

// ── Расширенный поиск ───────────────────────────────────────────────────────
const OPS = [["contains", "содержит"], ["equals", "равно"], ["starts", "начинается с"], ["ends", "заканчивается на"], ["regex", "регулярное выражение"], ["empty", "пусто"], ["notempty", "не пусто"]];
$("btnAdvanced").onclick = () => {
  const list = h("div", {});
  const conds = state.conditions.length ? state.conditions.map(c => ({...c})) : [{column: "persian_la", op: "contains", value: "", exact: false}];
  function draw() {
    list.replaceChildren(...conds.map((c, i) => h("div", {class: "line", style: "margin-bottom:6px"},
      (() => { const s = h("select", {onchange: e => c.column = e.target.value}, DEFAULT_ORDER.map(x => h("option", {value: x}, x))); s.value = c.column; return s; })(),
      (() => { const s = h("select", {onchange: e => { c.op = e.target.value; draw(); }}, OPS.map(([v, l]) => h("option", {value: v}, l))); s.value = c.op; return s; })(),
      c.op === "empty" || c.op === "notempty" ? null : h("input", {value: c.value, spellcheck: "false", dir: "auto", style: "flex:1;min-width:120px", oninput: e => c.value = e.target.value}),
      c.op === "regex" || c.op === "empty" || c.op === "notempty" ? null : h("label", {title: "Различать â, é, š и регистр"}, h("input", {type: "checkbox", checked: c.exact, onchange: e => c.exact = e.target.checked}), " точно"),
      h("button", {class: "small", onclick: () => { conds.splice(i, 1); draw(); }}, "✕"))));
  }
  draw();
  const close = () => { $("modal").hidden = true; };
  const apply = () => {
    state.conditions = conds.filter(c => c.op === "empty" || c.op === "notempty" || c.value);
    $("advBadge").hidden = !state.conditions.length; $("advBadge").textContent = state.conditions.length;
    close(); reload();
  };
  $("modalBody").replaceChildren(h("h2", {}, "Расширенный поиск"),
    h("div", {class: "note", style: "margin-bottom:10px"}, "Все условия вместе. Без галочки «точно» â и a, š и sh считаются одной буквой, как в приложении. В массивах достаточно совпадения одного значения."),
    list,
    h("div", {class: "line", style: "margin-top:10px"}, h("button", {onclick: () => { conds.push({column: "persian_la", op: "contains", value: "", exact: false}); draw(); }}, "+ условие"),
      h("span", {class: "grow"}), h("button", {onclick: () => { conds.length = 0; apply(); }}, "Сбросить"), h("button", {onclick: close}, "Отмена"), h("button", {class: "primary", onclick: apply}, "Найти")));
  $("modal").hidden = false;
};

// ── На сервер ───────────────────────────────────────────────────────────────
const short = v => Array.isArray(v) ? v.join(" · ") : (v === null || v === undefined ? "∅" : String(v));

// В длинном массиве показываем только то, что изменилось
function diffView(c) {
  if (Array.isArray(c.old) && Array.isArray(c.new)) {
    const gone = c.old.filter(v => !c.new.includes(v)), added = c.new.filter(v => !c.old.includes(v));
    if (!gone.length && !added.length) return h("span", {class: "note"}, "значения повторяются или идут в другом порядке");
    return [gone.length ? h("del", {}, gone.join(" · ")) : null, gone.length && added.length ? " → " : null, added.length ? h("ins", {}, "+ " + added.join(" · ")) : null];
  }
  return [c.old !== null ? h("del", {}, short(c.old)) : null, c.old !== null && c.new !== null ? " → " : null, c.new !== null ? h("ins", {}, short(c.new)) : null];
}

async function openUpload() {
  const body = $("modalBody");
  const res = await api("pending");
  const items = res.items.filter(i => !i.empty);
  const n = k => items.filter(i => i.kind === k).length;
  const close = () => { $("modal").hidden = true; };
  const allowDelete = h("input", {type: "checkbox"});
  const conflictBox = h("div", {}, h("div", {class: "note"}, "Сверяю с сервером…"));
  const keyBox = h("div", {});
  const list = h("div", {}, items.map(it => {
    const errs = Object.values(it.issues || {}).flat().filter(i => i.level === "error");
    return h("div", {class: "pend"},
      h("div", {class: "pend-head"}, h("span", {class: "tag " + it.kind}, {insert: "новая", update: "правка", delete: "удаление"}[it.kind]),
        h("strong", {}, it.persian_la || "(нет латиницы)"), h("span", {dir: "rtl"}, it.persian_fa || ""), it.id > 0 ? h("span", {class: "note"}, "id " + it.id) : null,
        errs.length ? h("span", {class: "issue error"}, "ошибки: " + errs.map(e => e.msg).join("; ")) : null, h("span", {class: "grow"}),
        h("button", {class: "small", onclick: async () => { afterChange(await api("revert", {id: it.id})); reload(true); openUpload(); }}, "Убрать из загрузки")),
      it.changes.map(c => h("div", {class: "diff"}, h("span", {class: "note"}, c.column + ": "), diffView(c))));
  }));
  const drawKey = state_ => {
    keyBox.replaceChildren();
    if (state_ !== "none") {
      keyBox.append(h("div", {class: "line"}, h("span", {class: "note"}, state_ === "keychain" ? "Ключ хранится в Связке ключей macOS." : "Ключ действует до закрытия программы."),
        h("button", {class: "small", onclick: async () => { const r = await api("key_forget"); drawKey(r.state); drawStart(r.state); }}, "Забыть ключ")));
      return;
    }
    const input = h("input", {type: "password", placeholder: "секретный ключ", style: "flex:1;min-width:240px", autocomplete: "off"});
    const remember = h("input", {type: "checkbox", checked: true});
    const err = h("div", {});
    keyBox.append(
      h("div", {class: "field"}, h("label", {}, "Для записи нужен секретный ключ: Supabase → Project Settings → API Keys, «secret» или «service_role». Он хранится только на этом компьютере и в браузер обратно не передаётся."),
        h("div", {class: "line"}, input, h("label", {}, remember, " запомнить в Связке ключей"),
          h("button", {onclick: async () => {
            const r = await api("key", {key: input.value.trim(), remember: remember.checked}); input.value = "";
            if (!r.ok) { err.replaceChildren(h("div", {class: "errbox"}, r.error)); return; }
            if (r.warning) toast(r.warning);
            drawKey(r.state); drawStart(r.state);
          }}, "Сохранить ключ"))), err);
  };
  const startBtn = h("button", {class: "primary"}, "");
  const progress = h("div", {});
  const drawStart = keyState => {
    const count = n("insert") + n("update");
    startBtn.textContent = `Загрузить: новых ${n("insert")}, правок ${n("update")}`;
    startBtn.disabled = keyState === "none" || !items.length;
  };
  startBtn.onclick = async () => {
    const errs = items.flatMap(i => Object.values(i.issues || {}).flat()).filter(i => i.level === "error");
    if (errs.length && !confirm(`Есть ошибки правописания: ${errs.length}. Загрузить всё равно?`)) return;
    if (!confirm(`Записать на сервер: новых ${n("insert")}, правок ${n("update")}${allowDelete.checked ? ", удалений " + n("delete") : ""}? Телефоны получат изменения при следующей синхронизации.`)) return;
    await api("upload", {allow_deletes: allowDelete.checked});
    startBtn.disabled = true;
    const tick = async () => {
      const s = await api("upload_status");
      setPending(s.pending);
      progress.replaceChildren(h("progress", {max: s.total || 1, value: s.done}), h("div", {class: "note"}, `${s.done} из ${s.total}. ${s.message}`),
        ...s.failed.map(f => h("div", {class: "errbox"}, `Строка ${f.id}: ${f.error}`)));
      if (s.running) { setTimeout(tick, 400); return; }
      if (s.verified) {
        const v = s.verified;
        progress.append(h("div", {class: v.different.length ? "errbox" : "okbox"},
          v.different.length ? `Прочитал с сервера: ${v.checked}, отличаются: ${v.different.join(", ")}` : `Готово. Прочитал ${v.checked} строк обратно с сервера: всё совпало.`));
      }
      if (s.failed.length) progress.append(h("div", {class: "note"}, "Незагруженное осталось в очереди, можно нажать «На сервер» ещё раз."));
      list.replaceChildren();
      reload(true);
      afterChange({undo: (await api("meta")).undo});
    };
    tick();
  };
  body.replaceChildren(...[
    h("div", {class: "line"}, h("h2", {style: "margin:0"}, "Что уйдёт на сервер"), h("span", {class: "grow"}), h("button", {onclick: close}, "Закрыть")),
    items.length ? h("div", {class: "note", style: "margin:6px 0"}, `Новых строк: ${n("insert")}. Правок: ${n("update")}. Удалений: ${n("delete")}.`) : h("div", {class: "okbox"}, "Нет изменений: база совпадает с сервером."),
    n("delete") ? h("div", {class: "warnbox"}, h("label", {}, allowDelete, ` Также удалить строк: ${n("delete")}.`),
      " Учтите: на телефонах удалённая строка останется до следующей версии приложения (синхронизация видит только изменённые строки), а у пользователей она пропадёт из избранного.") : null,
    conflictBox, keyBox,
    items.length ? h("div", {class: "line", style: "margin:8px 0"}, startBtn) : null, progress, list].filter(Boolean));
  drawKey(res.key); drawStart(res.key);
  $("modal").hidden = false;

  if (!items.some(i => i.kind !== "insert")) { conflictBox.replaceChildren(); return; }
  const c = await api("conflicts");
  if (c.error) { conflictBox.replaceChildren(h("div", {class: "warnbox"}, c.error)); return; }
  conflictBox.replaceChildren(...(c.conflicts.length ? [h("div", {class: "errbox"}, `На сервере изменились строки, которые вы правили: ${c.conflicts.length}. Решите по каждой:`),
    ...c.conflicts.map(x => h("div", {class: "pend-head"}, h("strong", {}, "id " + x.id),
      h("span", {class: "note"}, x.reason === "gone" ? "на сервере строки уже нет" : x.fields.map(f => `${f}: ${short(x.server[f])}`).join("; ")),
      h("button", {class: "small", onclick: async () => { await api("resolve", {id: x.id, choice: "mine"}); openUpload(); }}, "Оставить мою"),
      h("button", {class: "small", onclick: async () => { await api("resolve", {id: x.id, choice: "server"}); reload(true); setPending((await api("meta")).pending); openUpload(); }}, "Взять с сервера")))] : []));
}
$("btnUpload").onclick = openUpload;

document.addEventListener("keydown", e => {
  if (e.key !== "Escape") return;
  if (!$("modal").hidden) $("modal").hidden = true;
  closeMoveMenu();
});

// ── Старт ───────────────────────────────────────────────────────────────────
(async () => {
  META = await api("meta");
  setPending(META.pending); setUndo(META.undo);
  const s = META.stats;
  $("statusRight").textContent = "";
  state.visible = state.visible.filter(c => META.columns.includes(c));
  renderHead();
  setTotal(s.n);
  renderRows();
  document.title = "Frahang: словарь";
})();
