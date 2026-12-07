"use strict";
// Окно «В non_persian»: найти неиранское слово по всему словарю и перенести его в synonyms_non_persian.

async function openNonPersian(preset) {
  const body = $("modalBody");
  const close = () => { $("modal").hidden = true; };
  const word = h("input", {type: "search", placeholder: "слово арабицей или латиницей, например غیر", spellcheck: "false", dir: "auto", style: "flex:1;min-width:260px", value: preset || ""});
  const dropMain = h("input", {type: "checkbox"});
  const list = h("div", {class: "np-list"});
  const go = h("button", {class: "primary", disabled: true}, "Перенести");
  let found = [], checks = [], searched = "";

  const count = () => { const n = checks.filter(c => c.checked).length; go.textContent = `Перенести (${n})`; go.disabled = !n; };
  const setAll = test => { checks.forEach((c, i) => { c.checked = test(found[i]); }); count(); };

  async function search() {
    const w = word.value.trim();
    if (!w) return;
    list.replaceChildren(h("div", {class: "note"}, "Ищу…"));
    let res;
    try { res = await load("nonpersian_find", {word: w}); } catch (e) { list.replaceChildren(h("div", {class: "warnbox"}, e.message)); return; }
    found = res.items; searched = w;
    checks = found.map(x => h("input", {type: "checkbox", checked: !x.marked, onchange: count}));
    const line = (x, i) => h("label", {class: "np-row"}, checks[i],
      h("span", {class: "w"}, h("strong", {}, x.la || "(нет латиницы)"), x.fa ? h("span", {class: "fa-text", dir: "rtl"}, x.fa) : null),
      x.kind === "joined" ? h("span", {class: "tag update", title: "Слово стоит в начале слитного: проверьте, что это то же слово"}, "слитно") : null,
      h("span", {class: "note grow"}, x.where === "main"
        ? (x.marked ? "уже отмечено в non_persian" : x.promote ? `основным станет ${x.promote.la} ${x.promote.fa}` : "иранского синонима нет: останется основным и отметится в non_persian")
        : `синоним у ${x.main}`),
      h("span", {class: "note"}, x.english), h("button", {class: "small", type: "button", onclick: e => { e.preventDefault(); openRow(x.id); }}, "id " + x.id));
    const mains = found.map((x, i) => [x, i]).filter(([x]) => x.where === "main"), syns = found.map((x, i) => [x, i]).filter(([x]) => x.where !== "main");
    list.replaceChildren(...[
      found.length ? null : h("div", {class: "okbox"}, "Не найдено: в основных словах и иранских синонимах этого слова нет."),
      mains.length ? h("h3", {class: "merge-h"}, `Основное слово: ${mains.length}`) : null, ...mains.map(([x, i]) => line(x, i)),
      syns.length ? h("h3", {class: "merge-h"}, `Иранские синонимы: ${syns.length}`) : null, ...syns.map(([x, i]) => line(x, i))].filter(Boolean));
    count();
  }
  word.addEventListener("keydown", e => { if (e.key === "Enter") search(); });

  go.onclick = async () => {
    const picks = found.filter((x, i) => checks[i].checked).map(x => ({id: x.id, where: x.where, index: x.index}));
    if (!confirm(`Перенести «${searched}» в synonyms_non_persian: ${picks.length} мест в ${new Set(picks.map(p => p.id)).size} строках? Это можно отменить кнопкой «Отмена».`)) return;
    const res = await api("nonpersian_move", {word: searched, picks, drop_main: dropMain.checked});
    afterChange(res);
    reload(true);
    toast(`Перенесено в non_persian: ${res.rows} строк. Изменения ждут в «На сервер».`, [["Отменить", () => $("btnUndo").click()]]);
    search();
  };

  body.replaceChildren(
    h("div", {class: "line"}, h("h2", {style: "margin:0"}, "Перенести в non_persian"), h("span", {class: "grow"}), h("button", {onclick: close}, "Закрыть")),
    h("div", {class: "note", style: "margin:6px 0 10px"}, "Ищет слово в persian и synonyms_per: отдельным словом во фразе и в начале слитного слова. Найденное переезжает в synonyms_non_persian вместе с арабицей и кириллицей."),
    h("div", {class: "line"}, word, h("button", {class: "primary", onclick: search}, "Найти")),
    h("div", {class: "line", style: "margin:10px 0"},
      h("button", {class: "small", onclick: () => setAll(x => !x.marked)}, "Выбрать все"),
      h("button", {class: "small", onclick: () => setAll(x => x.kind === "word" && !x.marked)}, "Только отдельным словом"),
      h("button", {class: "small", onclick: () => setAll(() => false)}, "Снять все"),
      h("span", {class: "grow"}),
      h("label", {class: "note"}, dropMain, " если иранского синонима нет, всё равно убрать из основного (строка останется без заголовка)")),
    list,
    h("div", {class: "line", style: "margin-top:12px"}, h("span", {class: "grow"}), h("button", {onclick: close}, "Отмена"), go));
  $("modal").hidden = false;
  word.focus();
  if (preset) search();
}
$("btnNonPersian").onclick = () => openNonPersian(/[؀-ۿ]/.test(state.q) || state.q.length >= 2 ? state.q.trim() : "");
