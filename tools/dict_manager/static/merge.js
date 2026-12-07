"use strict";
// Окно «Объединить»: выбранные строки, выбор главного слова, итог до сохранения.

async function openMerge() {
  const body = $("modalBody");
  let ids = [...state.selected], main = null;
  const close = () => { $("modal").hidden = true; };
  const rowsBox = h("div", {class: "merge-rows"});
  const hits = h("div", {class: "line"});
  const preview = h("div", {});
  const go = h("button", {class: "primary", disabled: true}, "Объединить");
  const find = h("input", {type: "search", placeholder: "id или слово", spellcheck: "false", style: "flex:1;min-width:200px"});

  async function addBy(text) {
    const t = text.trim();
    if (!t) return;
    const numeric = /^-?\d+$/.test(t);
    const res = await api("query", {q: t, mode: numeric ? "id" : "word", limit: 6});
    const list = res.rows.filter(r => !ids.includes(r.id));
    hits.replaceChildren();
    if (!res.rows.length) { hits.append(h("span", {class: "note"}, "Не найдено")); return; }
    if (list.length === 1) { ids.push(list[0].id); find.value = ""; refresh(); return; }
    if (!list.length) { hits.append(h("span", {class: "note"}, "Эта строка уже выбрана")); return; }
    hits.append(...list.map(r => h("button", {class: "small", onclick: () => { ids.push(r.id); find.value = ""; hits.replaceChildren(); refresh(); }},
      `${r.persian_la || ""} ${r.persian_fa || ""} · ${r.english || r.russian || "без перевода"} · ${r.id}`)));
  }
  find.addEventListener("keydown", e => { if (e.key === "Enter") addBy(find.value); });

  async function refresh() {
    if (main !== null && !ids.includes(main)) main = null;
    const pv = await api("merge_preview", {ids, main});
    // Слова одинаковые: выбирать нечего, остаётся первая строка (при желании можно выбрать другую)
    if (main === null && pv.all_same) { main = pv.rows[0].id; return refresh(); }
    rowsBox.replaceChildren(...pv.rows.map(r => h("label", {class: "merge-row" + (main === r.id ? " on" : "")},
      h("input", {type: "radio", name: "mergeMain", checked: main === r.id, onchange: () => { main = r.id; refresh(); }}),
      h("span", {class: "w"}, h("strong", {}, r.la || "(нет латиницы)"), r.fa ? h("span", {class: "fa-text", dir: "rtl"}, r.fa) : null, r.tg ? h("span", {class: "note"}, r.tg) : null),
      h("span", {class: "note grow"}, [r.english, r.russian, r.german].filter(Boolean).join(" · ") || "без перевода"),
      h("span", {class: "note"}, "id " + r.id),
      pv.rows.length > 2 ? h("button", {class: "small", type: "button", title: "Убрать из объединения", onclick: e => { e.preventDefault(); ids = ids.filter(i => i !== r.id); refresh(); }}, "✕") : null)));
    go.disabled = !(pv.rows.length >= 2 && main !== null && pv.keep !== undefined);
    if (pv.rows.length < 2) { preview.replaceChildren(h("div", {class: "warnbox"}, "Добавьте ещё хотя бы одну строку: введите её id или слово выше.")); return; }
    if (pv.keep === undefined) { preview.replaceChildren(h("div", {class: "note"}, "Выберите главное слово: оно останется в persian_la, persian_fa и persian_tg.")); return; }
    preview.replaceChildren(...[
      pv.warnings.length ? h("div", {class: "warnbox"}, pv.warnings.map(w => h("div", {}, w))) : null,
      h("h3", {class: "merge-h"}, `Итог в строке ${pv.keep}`),
      pv.notes.length ? h("div", {class: "note", style: "margin-bottom:6px"}, pv.notes.map(n => h("div", {}, n))) : null,
      pv.changes.length ? pv.changes.map(c => h("div", {class: "diff"}, h("span", {class: "note"}, c.column + ": "), diffView(c))) : h("div", {class: "note"}, "В этой строке ничего не изменится: всё уже есть."),
      pv.skipped.length ? h("div", {class: "note", style: "margin-top:8px"}, "Уже есть, не добавлено: " + pv.skipped.join(", ")) : null,
      h("div", {class: "errbox", style: "margin-top:10px"}, `Будет удалена: ${pv.delete.join(", ")}`)].flat().filter(Boolean));
  }

  go.onclick = async () => {
    const res = await api("merge", {ids, main});
    close();
    afterChange(res);
    state.selected = new Set([res.row.id]);
    updateSelection();
    reload(true);
    toast(`Объединено в строку ${res.row.id}. На сервере удаление пройдёт, только если отметить его в окне «На сервер».`, [["Отменить", () => $("btnUndo").click()]]);
  };

  body.replaceChildren(
    h("div", {class: "line"}, h("h2", {style: "margin:0"}, "Объединить строки"), h("span", {class: "grow"}), h("button", {onclick: close}, "Закрыть")),
    h("div", {class: "note", style: "margin:6px 0 10px"}, "Отметьте главное слово. Остальные основные слова уйдут в синонимы, повторы не добавятся."),
    rowsBox,
    h("div", {class: "line", style: "margin:10px 0 4px"}, find, h("button", {onclick: () => addBy(find.value)}, "+ Добавить строку")),
    hits, preview,
    h("div", {class: "line", style: "margin-top:12px"}, h("span", {class: "grow"}), h("button", {onclick: close}, "Отмена"), go));
  $("modal").hidden = false;
  await refresh();
  if (ids.length < 2) find.focus();
}
$("btnMerge").onclick = openMerge;
