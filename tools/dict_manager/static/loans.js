"use strict";
// Окно «Иранские замены»: арабизмы из списка автора в основном слове, в синонимах и строки без иранского слова.
// Записывается только отмеченное.

const LOAN_KIND = {exact: "латиница из словаря", composed: "латиница собрана, проверьте", guess: "латиница — догадка, проверьте", move: "иранское, лежит в non_persian: вернуть"};
const LOAN_SCOPE = [["all", "Все"], ["main", "Арабизм в основном слове"], ["per", "Арабизм в синонимах"], ["empty", "Нет иранского слова"]];

async function openLoans() {
  const body = $("modalBody");
  const close = () => { $("modal").hidden = true; };
  const list = h("div", {class: "np-list", style: "max-height:60vh"});
  const info = h("span", {class: "note"});
  const scopeBox = h("div", {class: "seg"});
  const go = h("button", {class: "primary", disabled: true}, "Записать");
  const PAGE = 30;
  let offset = 0, total = 0, cards = [], scope = "all", counts = null;

  const count = () => {
    const n = cards.filter(c => c.payload().sources.length).length;
    go.textContent = `Записать отмеченное (${n} строк)`; go.disabled = !n;
  };
  const drawScope = () => scopeBox.replaceChildren(...LOAN_SCOPE.map(([k, label]) =>
    h("button", {class: scope === k ? "on" : null, onclick: () => { scope = k; offset = 0; page(); }}, label + (counts && k !== "all" ? ` (${counts[k]})` : ""))));

  // Замены одного места: основное слово, синоним или неиранские синонимы строки
  function sourceBlock(x, s) {
    const lines = s.alts.map((a, i) => {
      const box = h("input", {type: "checkbox", checked: a.kind === "move" || (i === 0 && !a.phrase), onchange: count});
      const la = h("input", {value: a.la || "", spellcheck: "false", style: "width:220px", title: "Латиница: можно поправить"});
      return {a, box, la, el: h("label", {class: "np-row"}, box,
        h("span", {class: "fa-text", dir: "rtl", style: "min-width:150px;text-align:right"}, a.fa), la,
        h("span", {class: "tag " + (a.kind === "exact" || a.kind === "move" ? "insert" : "update")}, LOAN_KIND[a.kind] || a.kind),
        a.phrase ? h("span", {class: "tag update", title: "Заменено одно слово во фразе: проверьте смысл"}, "во фразе") : null,
        a.for ? h("span", {class: "note"}, "вместо " + a.for) : null)};
    });
    const opt = s.where === "main" ? h("input", {type: "checkbox", checked: true, onchange: count})
      : s.where === "per" ? h("input", {type: "checkbox", checked: true, onchange: count})
      : (!x.empty_main ? h("input", {type: "checkbox", onchange: count}) : null);
    const title = s.where === "main" ? `Основное слово: ${s.la || ""} ${s.fa}` : s.where === "per" ? `Синоним: ${s.la || ""} ${s.fa}`
      : "Неиранские синонимы: " + x.non.map((w, i) => `${w} ${x.non_fa[i] || ""}`).join(" · ");
    const optLabel = s.where === "main" ? " первое отмеченное становится основным, прежнее уходит в non_persian"
      : s.where === "per" ? " арабский синоним убрать в non_persian" : " первое отмеченное сделать основным (прежнее уйдёт в non_persian)";
    return {s, lines, opt, el: h("div", {class: "loan-src"}, h("div", {class: "note", style: "margin:6px 0 4px"}, title), lines.map(l => l.el),
      opt ? h("label", {class: "note", style: "display:block;margin-top:3px"}, opt, optLabel)
        : h("div", {class: "note", style: "margin-top:3px"}, "Основного слова нет: первое отмеченное станет основным.")),
      payload() {
        const picks = lines.filter(l => l.box.checked && l.la.value.trim()).map(l => ({fa: l.a.fa, la: l.la.value.trim(), move: l.a.kind === "move"}));
        if (!picks.length) return null;
        return {where: s.where, index: s.index, fa: s.fa, picks, make_main: s.where === "main" ? opt.checked : !!(opt && opt.checked), move_out: s.where === "per" ? opt.checked : undefined};
      }};
  }

  function card(x) {
    const blocks = x.sources.map(s => sourceBlock(x, s));
    const el = h("div", {class: "card"},
      h("div", {class: "line"}, h("strong", {}, x.la || "основного слова нет"), x.fa ? h("span", {class: "fa-text", dir: "rtl"}, x.fa) : null,
        h("span", {class: "note grow"}, [x.english, x.russian].filter(Boolean).join(" · ")),
        h("button", {class: "small", type: "button", onclick: () => openRow(x.id)}, "id " + x.id)),
      blocks.map(b => b.el));
    return {el, x, blocks, payload: () => ({id: x.id, sources: blocks.map(b => b.payload()).filter(Boolean)})};
  }

  async function page() {
    drawScope();
    list.replaceChildren(h("div", {class: "note"}, "Подбираю…"));
    const res = await load("loans_suggest", {offset, limit: PAGE, scope});
    total = res.total;
    if (res.counts) counts = res.counts;
    drawScope();
    if (!total) { list.replaceChildren(h("div", {class: "okbox"}, "Здесь подсказок больше нет.")); info.textContent = ""; cards = []; count(); return; }
    if (offset >= total) { offset = Math.max(0, total - PAGE); return page(); }
    cards = res.items.map(card);
    list.replaceChildren(...cards.map(c => c.el));
    list.scrollTop = 0;
    info.textContent = `Строки ${offset + 1}–${Math.min(offset + PAGE, total)} из ${total}`;
    count();
  }

  const setAll = fn => { cards.forEach(c => c.blocks.forEach(b => b.lines.forEach((l, i) => { l.box.checked = fn(l, i); }))); count(); };
  go.onclick = async () => {
    const items = cards.map(c => c.payload()).filter(i => i.sources.length);
    const res = await api("loans_apply", {items});
    afterChange(res);
    reload(true);
    toast(`Записано в ${res.rows} строк. Изменения ждут в «На сервер».`, [["Отменить", () => $("btnUndo").click()]]);
    counts = null;
    page();
  };

  body.replaceChildren(
    h("div", {class: "line"}, h("h2", {style: "margin:0"}, "Иранские замены из списка арабизмов"), h("span", {class: "grow"}), h("button", {onclick: close}, "Закрыть")),
    h("div", {class: "note", style: "margin:6px 0 10px"}, "Слова из вашего списка arabic_loanwords.tsv в основном слове и иранских синонимах (в том числе внутри фраз), и строки без иранского слова. Отметьте подходящие замены и при необходимости поправьте латиницу; кириллица появится сама. Замены внутри фраз не отмечены: проверьте смысл."),
    h("div", {class: "line", style: "margin-bottom:8px"}, scopeBox),
    h("div", {class: "line", style: "margin-bottom:8px"},
      h("button", {class: "small", onclick: () => setAll((l, i) => l.a.kind === "move" || (i === 0 && !l.a.phrase))}, "Отметить первые"),
      h("button", {class: "small", onclick: () => setAll((l, i) => l.a.kind === "move" || i === 0)}, "Первые, и во фразах тоже"),
      h("button", {class: "small", onclick: () => setAll(() => false)}, "Снять все"),
      h("span", {class: "grow"}), info,
      h("button", {class: "small", onclick: () => { offset = Math.max(0, offset - PAGE); page(); }}, "← Назад"),
      h("button", {class: "small", onclick: () => { if (offset + PAGE < total) { offset += PAGE; page(); } }}, "Дальше →")),
    list,
    h("div", {class: "line", style: "margin-top:12px"}, h("span", {class: "grow"}), h("button", {onclick: close}, "Отмена"), go));
  $("modal").hidden = false;
  page();
}
$("btnLoans").onclick = openLoans;
