"use strict";
// Вкладки «Обращения», «Заявки на роль», «Роли», «Журнал». Всё читается и решается секретным ключом.
// Подтверждённая правка ложится в очередь «На сервер», как обычная правка; обращение уходит из очереди сразу.

const TOPIC_RU = {not_iranian: "не иранское", iranian: "иранское", translation: "другой перевод", spelling: "ошибка в написании",
  example: "неудачный пример", duplicate: "дубликат", other: "другое"};
const ROLE_RU = {user: "user", admin: "admin", superadmin: "superAdmin", owner: "владелец"};
const LEVEL_RU = {native: "родной", fluent: "свободно", intermediate: "средний", basic: "начальный"};
const ACTION_RU = {decide_report: "обращение", decide_edit: "правка", decide_new: "новое слово", decide_delete: "удаление",
  approve_role: "заявка одобрена", reject_role: "заявка отклонена", set_role: "роль", grant_admin: "назначил админа", revoke_admin: "снял админа", delete_account: "удалил свой аккаунт"};
const DECISION_RU = {approved: "подтверждено", fixed: "исправлено и подтверждено", rejected: "отказано"};

let currentTab = "dict";
const dateOf = s => {          // сервер отдаёт UTC, показываем местное время
  if (!s) return "";
  const d = new Date(s);
  return isNaN(d) ? s : d.toLocaleString("ru", {year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit"});
};
const valueText = v => Array.isArray(v) ? v.join(" · ") : (v === null || v === undefined || v === "" ? "∅" : String(v));
const who = it => h("div", {}, h("strong", {}, ROLE_RU[it.author_role] || it.author_role), " ",
  h("span", {class: "who"}, it.username || it.user_id.slice(0, 8)), h("div", {class: "who"}, dateOf(it.created_at)));

function switchTab(name) {
  currentTab = name;
  for (const b of $("tabs").querySelectorAll("button")) b.classList.toggle("on", b.dataset.tab === name);
  const dict = name === "dict";
  $("scroller").hidden = !dict;
  $("tabPane").hidden = dict;
  for (const id of ["btnAdd", "btnFilter", "btnAdvanced", "btnMove", "btnLoans", "btnNonPersian", "btnMerge", "btnDelete", "btnNewEmpty"]) $(id).hidden = !dict;
  document.querySelector(".search").hidden = !dict;
  if (!dict) ({stats: () => drawStats(), inbox: drawInbox, requests: drawRequests, roles: drawRoles, log: drawLog})[name]();
}
for (const b of $("tabs").querySelectorAll("button")) b.onclick = () => switchTab(b.dataset.tab);

// Ошибка чтения (нет ключа, нет таблиц): понятное сообщение и ввод ключа
function paneError(e) {
  $("tabPane").replaceChildren(h("div", {class: "warnbox"}, String(e.message || e)),
    h("div", {class: "line", style: "margin-top:8px"}, h("button", {onclick: openUpload}, "Ввести ключ"), h("button", {onclick: () => switchTab(currentTab)}, "Повторить")));
}

async function load(path, body) {
  const r = await fetch("/api/" + path, {method: "POST", headers: {"Content-Type": "application/json", "X-Frahang": "1"}, body: JSON.stringify(body || {})});
  const data = await r.json();
  if (data.error) throw new Error(data.error);
  return data;
}

function setBadge(id, n) { const b = $(id); b.hidden = !n; b.textContent = n; }

// ── Обращения ───────────────────────────────────────────────────────────────
function proposalView(it) {
  const out = [];
  if (it.kind === "report") out.push(h("div", {}, h("strong", {}, TOPIC_RU[it.topic] || it.topic)));
  if (it.kind === "edit") for (const [k, v] of Object.entries(it.fields || {}))
    out.push(h("div", {class: "kv"}, h("b", {}, k + ": "), h("del", {}, valueText((it.before || {})[k])), " → ", h("ins", {}, valueText(v))));
  if (it.kind === "new") for (const [k, v] of Object.entries(it.fields || {})) if (v !== null)
    out.push(h("div", {class: "kv"}, h("b", {}, k + ": "), h("ins", {}, valueText(v))));
  if (it.kind === "delete") out.push(h("div", {}, h("del", {}, "удалить строку целиком")));
  if (it.comment) out.push(h("div", {class: "note"}, "«" + it.comment + "»"));
  if (it.stale && it.stale.length) out.push(h("div", {class: "warnbox"}, "После отправки строка здесь изменилась: " + it.stale.join(", ")));
  const errs = Object.values(it.issues || {}).flat().filter(i => i.level === "error");
  if (errs.length) out.push(h("div", {class: "issue error"}, errs.map(e => e.msg).join("; ")));
  return out;
}

function wordView(it) {
  const r = it.row;
  if (!r && it.kind !== "new") return h("div", {class: "word"}, h("div", {class: "note"}, it.word_id ? `Строки ${it.word_id} нет в программе.` : "Слова нет."));
  const data = r || it.fields || {};
  const lines = Object.entries(data).filter(([k, v]) => META.fields.includes(k) && v !== null && v !== "" && !(Array.isArray(v) && !v.length));
  return h("div", {class: "word"},
    h("div", {}, h("strong", {}, data.persian_la || ""), " · ", h("span", {class: "fa", dir: "rtl"}, data.persian_fa || ""), data.persian_tg ? " · " + data.persian_tg : ""),
    h("div", {class: "note"}, r ? "id " + r.id : "новая строка, ещё не в словаре"),
    lines.filter(([k]) => !["persian_la", "persian_fa", "persian_tg"].includes(k)).map(([k, v]) => h("div", {class: "kv"}, h("b", {}, k + ": "), valueText(v))),
    r ? h("div", {class: "line", style: "margin-top:8px"}, h("button", {class: "small", onclick: () => openRow(r.id)}, "Открыть в окне строки")) : null);
}

async function decide(it, decision, fields) {
  let note = null;
  if (decision === "rejected") {
    note = prompt("Причина отказа (увидит автор обращения, можно оставить пустой):", "");
    if (note === null) return false;
  }
  try {
    const res = await load("inbox_decide", {id: it.id, decision, note, fields: fields || null});
    afterChange(res);
    reload(true);
    toast(`Обращение ${it.id}: ${DECISION_RU[decision]}` + (decision !== "rejected" && it.kind !== "report" ? ". Изменение ждёт в «На сервер»." : ""),
      decision !== "rejected" && it.kind !== "report" ? [["Отменить правку", () => $("btnUndo").click()]] : null);
    drawInbox();
    return true;
  } catch (e) { toast("Ошибка: " + e.message); return false; }
}

// «Исправить и подтвердить»: то же окно строки, в нём уже стоят предложенные значения
function fixAndApprove(it) {
  const base = it.row || {};
  const data = Object.assign({}, base, it.fields || {});
  const extra = ALL_EXTRA().filter(g => (data[g] && data[g].length) || (data[g + "_la"] && data[g + "_la"].length));
  for (const g of ["english", "russian", "synonyms_per"]) if (!extra.includes(g)) extra.push(g);
  const ed = makeEditor(data, {extra});
  const panel = $("rowPanel");
  panel.replaceChildren(
    h("div", {class: "panel-head"}, h("h2", {}, `Обращение ${it.id}: исправить и подтвердить`), h("span", {class: "grow"}),
      h("button", {onclick: () => panel.hidden = true}, "Закрыть"),
      h("button", {class: "primary", onclick: async () => {
        if (ed.errors().length && !confirm("Есть ошибки правописания:\n" + ed.errors().map(i => i.msg).join("\n") + "\n\nПодтвердить всё равно?")) return;
        if (await decide(it, "fixed", ed.getFields())) panel.hidden = true;
      }}, "Сохранить и подтвердить")),
    h("div", {class: "note", style: "margin-bottom:8px"}, it.comment ? "Комментарий: «" + it.comment + "»" : ""),
    ed.root);
  panel.hidden = false;
}

async function drawInbox() {
  const pane = $("tabPane");
  pane.replaceChildren(h("div", {class: "note"}, "Загружаю…"));
  let res;
  try { res = await load("inbox"); } catch (e) { return paneError(e); }
  setBadge("inboxBadge", res.items.length);
  if (!res.items.length) { pane.replaceChildren(h("div", {class: "okbox"}, "Обращений нет.")); return; }
  const side = h("div", {});
  let active = null;
  const rows = res.items.map(it => {
    const tr = h("tr", {onclick: e => { if (e.target.tagName === "BUTTON") return; select(it, tr); }},
      h("td", {}, who(it)),
      h("td", {}, it.kind_ru),
      h("td", {}, it.row ? `${it.row.persian_la || ""} · ${it.row.id}` : (it.kind === "new" ? (it.fields || {}).persian_la || "новая" : it.word_id || "")),
      h("td", {}, proposalView(it)),
      h("td", {}, it.kind === "report"
        ? [h("button", {class: "small", onclick: () => it.row && openRow(it.row.id), disabled: !it.row}, "Открыть слово"),
           h("button", {class: "small ok primary", onclick: () => decide(it, "approved")}, "Принять"),
           h("button", {class: "small", onclick: () => fixAndApprove(it), disabled: !it.row}, "Исправить и принять"),
           h("button", {class: "small", onclick: () => decide(it, "rejected")}, "Отказать")]
        : [h("button", {class: "small primary", onclick: () => decide(it, "approved")}, "Подтвердить"),
           it.kind !== "delete" ? h("button", {class: "small", onclick: () => fixAndApprove(it)}, "Исправить и подтвердить") : null,
           h("button", {class: "small", onclick: () => decide(it, "rejected")}, "Отказать")]));
    return tr;
  });
  function select(it, tr) {
    if (active) active.classList.remove("active");
    active = tr; tr.classList.add("active");
    side.replaceChildren(wordView(it));
  }
  pane.replaceChildren(
    h("div", {class: "note", style: "margin-bottom:8px"}, `В очереди: ${res.items.length}. Решённое уходит из очереди, в «Журнале» остаётся короткая запись. Подтверждённые правки попадают в «На сервер».`),
    h("div", {class: "split"},
      h("table", {}, h("thead", {}, h("tr", {}, ["Кто", "Вид", "Слово", "Что предлагает", "Решение"].map(t => h("th", {}, t)))), h("tbody", {}, rows)),
      side));
  select(res.items[0], rows[0]);
}

// ── Заявки на роль ──────────────────────────────────────────────────────────
async function drawRequests() {
  const pane = $("tabPane");
  pane.replaceChildren(h("div", {class: "note"}, "Загружаю…"));
  let res;
  try { res = await load("requests"); } catch (e) { return paneError(e); }
  setBadge("reqBadge", res.items.length);
  if (!res.items.length) { pane.replaceChildren(h("div", {class: "okbox"}, "Заявок нет.")); return; }
  const act = async (it, approve) => {
    const note = prompt(approve ? "Сообщение к одобрению (необязательно):" : "Причина отказа (увидит автор, можно оставить пустой):", "");
    if (note === null) return;
    try { await load("request_decide", {id: it.id, approve, note}); toast(approve ? "Роль назначена" : "Заявка отклонена"); drawRequests(); }
    catch (e) { toast("Ошибка: " + e.message); }
  };
  pane.replaceChildren(
    h("div", {class: "note", style: "margin-bottom:8px"}, "Контакты видите только вы. После решения заявка удаляется вместе с ними."),
    h("table", {}, h("thead", {}, h("tr", {}, ["Кто", "Роль", "Профессия, уровень", "Почему", "Контакт", "Решение"].map(t => h("th", {}, t)))),
      h("tbody", {}, res.items.map(it => h("tr", {},
        h("td", {}, h("strong", {}, it.full_name), h("div", {class: "who"}, (it.username || "") + " · " + it.user_id.slice(0, 8)), h("div", {class: "who"}, dateOf(it.created_at))),
        h("td", {}, ROLE_RU[it.wanted_role]),
        h("td", {}, it.profession, h("div", {class: "who"}, LEVEL_RU[it.persian_level] || it.persian_level)),
        h("td", {}, it.motivation),
        h("td", {}, it.contact || "—"),
        h("td", {}, h("button", {class: "small primary", onclick: () => act(it, true)}, "Одобрить"), h("button", {class: "small", onclick: () => act(it, false)}, "Отказать")))))));
}

// ── Роли ────────────────────────────────────────────────────────────────────
async function drawRoles(query) {
  const pane = $("tabPane");
  const input = h("input", {type: "search", placeholder: "имя, почта или user_id; пусто: сначала все с ролями", style: "flex:1;max-width:420px", value: query || ""});
  const find = () => drawRoles(input.value.trim());
  input.addEventListener("keydown", e => { if (e.key === "Enter") find(); });
  const head = h("div", {class: "line", style: "margin-bottom:8px"}, input, h("button", {onclick: find}, "Найти"));
  pane.replaceChildren(head, h("div", {class: "note"}, "Загружаю…"));
  let res;
  try { res = await load("users", {q: query || ""}); } catch (e) { return paneError(e); }
  const count = r => res.items.filter(u => u.role === r).length;
  const save = async (u, role) => {
    if (role === u.role) return;
    if (!confirm(`${u.username || u.email}: ${ROLE_RU[u.role]} → ${ROLE_RU[role]}?`)) { drawRoles(query); return; }
    try { await load("set_role", {user_id: u.user_id, role}); toast("Роль изменена"); }
    catch (e) { toast("Ошибка: " + e.message); }
    drawRoles(query);
  };
  pane.replaceChildren(head,
    !query ? h("div", {class: "note", style: "margin-bottom:8px"}, `Суперадминистраторов: ${count("superadmin")} из 1000. Роль admin убрана: отправлять в приложении могут только суперадмины, назначаете их только вы.`) : null,
    h("table", {}, h("thead", {}, h("tr", {}, ["Имя", "Почта", "Зарегистрирован", "Роль"].map(t => h("th", {}, t)))),
      h("tbody", {}, res.items.map(u => {
        const sel = h("select", {onchange: () => save(u, sel.value)}, ["user", "superadmin"].map(r => h("option", {value: r, selected: r === u.role}, ROLE_RU[r])));
        return h("tr", {}, h("td", {}, u.username || "—", h("div", {class: "who"}, u.user_id)), h("td", {}, u.email || ""), h("td", {}, dateOf(u.created_at).slice(0, 10)), h("td", {}, sel));
      }))));
}

// ── Журнал ──────────────────────────────────────────────────────────────────
async function drawLog() {
  const pane = $("tabPane");
  pane.replaceChildren(h("div", {class: "note"}, "Загружаю…"));
  let res;
  try { res = await load("log"); } catch (e) { return paneError(e); }
  if (!res.items.length) { pane.replaceChildren(h("div", {class: "okbox"}, "Журнал пуст.")); return; }
  pane.replaceChildren(h("table", {}, h("thead", {}, h("tr", {}, ["Когда", "Кто", "Действие", "Кого касается", "Слово", "Итог"].map(t => h("th", {}, t)))),
    h("tbody", {}, res.items.map(l => h("tr", {},
      h("td", {}, dateOf(l.at)), h("td", {}, ROLE_RU[l.actor_role] || l.actor_role, l.actor_name ? h("div", {class: "who"}, l.actor_name) : null),
      h("td", {}, ACTION_RU[l.action] || l.action), h("td", {}, l.subject_name || (l.subject_user || "").slice(0, 8)),
      h("td", {}, l.word_id || ""), h("td", {}, l.summary || ""))))));
}

// Счётчики на вкладках при запуске, если ключ уже есть
(async () => {
  try {
    const m = await load("meta");
    if (m.key === "none") return;
    setBadge("inboxBadge", (await load("inbox")).items.length);
    setBadge("reqBadge", (await load("requests")).items.length);
  } catch (e) { /* таблиц ещё нет или нет сети: вкладки покажут причину */ }
})();
