"use strict";
// Окно «Обзор базы»: строки, столбцы, ошибки, сервер, лимиты, предложения и радар ошибок.
// Обновляется само каждые 10 секунд, пока окно открыто. Сервер Supabase опрашивается не чаще раза в минуту.

// ── Тема: тёмная, светлая или как в системе ────────────────────────────────
function setTheme(t) {
  document.documentElement.dataset.theme = t;
  try { localStorage.setItem("theme", t); } catch (e) { /* только удобство */ }
  for (const b of $("themeSeg").querySelectorAll("button")) b.classList.toggle("on", b.dataset.theme === t);
}
for (const b of $("themeSeg").querySelectorAll("button")) b.onclick = () => setTheme(b.dataset.theme);
setTheme(document.documentElement.dataset.theme || "auto");

const fmt = n => (n ?? 0).toLocaleString("ru");
const pct = (a, b) => b ? Math.round(a * 1000 / b) / 10 : 0;
const bytes = b => b >= 1024 ** 3 ? (b / 1024 ** 3).toFixed(1) + " ГБ" : b >= 1024 ** 2 ? Math.round(b / 1024 ** 2) + " МБ" : Math.round(b / 1024) + " КБ";
const SVGNS = "http://www.w3.org/2000/svg";
function s(tag, attrs, ...kids) {
  const el = document.createElementNS(SVGNS, tag);
  for (const [k, v] of Object.entries(attrs || {})) if (v !== null && v !== undefined) el.setAttribute(k, v);
  for (const kid of kids.flat()) if (kid) el.append(kid);
  return el;
}

let statsTimer = null;
let statsData = null;
let statsText = "";
const clockText = () => "В реальном времени · " + new Date().toLocaleTimeString("ru");

// Действие кнопки предложения или точки радара
function runAction(a) {
  if (!a) return;
  if (a.kind === "tab") return switchTab(a.tab);
  if (a.kind === "upload") return openUpload();
  switchTab("dict");
  state.filter = a.kind === "filter" ? a.filter : {};
  state.conditions = [];
  if (a.kind === "ids") { state.q = a.ids.join(", "); state.mode = "id"; $("q").value = state.q; $("mode").value = "id"; }
  else { state.q = ""; $("q").value = ""; }
  applyFilter();          // значок фильтра и перезагрузка таблицы
}

// ── Радар: сектор — группа столбцов, кольцо — место строки по id, размер — сколько находок ──
function radar(data, wrap) {
  const C = 250, R = 200, inner = 26, groups = data.groups, rings = data.rings;
  const pt = (deg, r) => [C + r * Math.sin(deg * Math.PI / 180), C - r * Math.cos(deg * Math.PI / 180)];
  const svg = s("svg", {viewBox: "0 0 500 500", role: "img", "aria-label": "Радар ошибок"});
  const defs = s("defs", {},
    s("radialGradient", {id: "rgBg"}, s("stop", {offset: "0", style: "stop-color:var(--radar);stop-opacity:.16"}), s("stop", {offset: "1", style: "stop-color:var(--radar);stop-opacity:0"})),
    s("linearGradient", {id: "rgSweep", x1: "0", y1: "0", x2: "1", y2: "0"}, s("stop", {offset: "0", style: "stop-color:var(--radar);stop-opacity:0"}), s("stop", {offset: "1", style: "stop-color:var(--radar);stop-opacity:.5"})));
  svg.append(defs, s("circle", {cx: C, cy: C, r: R, fill: "url(#rgBg)"}));
  for (let i = 1; i <= 4; i++) svg.append(s("circle", {cx: C, cy: C, r: R * i / 4, fill: "none", style: `stroke:var(--radar);stroke-opacity:${i === 4 ? .55 : .22}`, "stroke-dasharray": i === 3 ? "4 5" : null}));
  for (let d = 0; d < 360; d += 5) {
    const [x1, y1] = pt(d, R), [x2, y2] = pt(d, R - (d % 45 === 0 ? 9 : 4));
    svg.append(s("line", {x1, y1, x2, y2, style: "stroke:var(--radar);stroke-opacity:.45"}));
  }
  groups.forEach((g, i) => {
    const [x, y] = pt(i * 360 / groups.length, R);
    svg.append(s("line", {x1: C, y1: C, x2: x, y2: y, style: "stroke:var(--radar);stroke-opacity:.14"}));
    const [lx, ly] = pt((i + .5) * 360 / groups.length, R + 26);
    const t = s("text", {x: lx, y: ly, "text-anchor": "middle", "dominant-baseline": "middle", style: "fill:var(--radar-text);font-size:12px;font-weight:600"});
    t.textContent = g; svg.append(t);
  });
  [["первые строки", inner], ["последние и новые", R - 6]].forEach(([txt, r]) => {
    const t = s("text", {x: C + 5, y: C - r + 12, style: "fill:var(--muted);font-size:9.5px"}); t.textContent = txt; svg.append(t);
  });
  const sweepStart = pt(-40, R), sweepEnd = pt(0, R);
  svg.append(s("g", {class: "radar-sweep"}, s("path", {d: `M${C},${C} L${sweepStart[0]},${sweepStart[1]} A${R},${R} 0 0 1 ${sweepEnd[0]},${sweepEnd[1]} Z`, fill: "url(#rgSweep)", opacity: ".6"})));
  const tip = h("div", {class: "radar-tip", hidden: true});
  const maxN = Math.max(1, ...data.points.map(p => p.n));
  // Ошибки ближе к левому краю сектора, предупреждения к правому: так не накладываются
  for (const p of [...data.points].sort((a, b) => (a.level === "error") - (b.level === "error"))) {
    const gi = groups.indexOf(p.group), span = 360 / groups.length;
    const deg = gi * span + span * (p.level === "error" ? .32 : .68) + ((p.ring * 7) % 9 - 4);
    const r = inner + (p.ring + .5) / rings * (R - inner - 10);
    const [x, y] = pt(deg, r);
    const size = 3.5 + 11 * Math.sqrt(p.n / maxN);
    const color = p.level === "error" ? "var(--red)" : "var(--amber)";
    const g = s("g", {class: "dot", tabindex: "0", role: "button", "aria-label": `${p.group}: ${p.n} ${p.level === "error" ? "ошибок" : "предупреждений"}`});
    if (p.level === "error" && p.n >= Math.max(3, maxN / 3)) g.append(s("circle", {cx: x, cy: y, r: size + 9, class: "radar-pulse", style: `fill:${color};opacity:.25`}));
    g.append(s("circle", {cx: x, cy: y, r: size + 4, fill: "none", style: `stroke:${color};stroke-opacity:.6`}), s("circle", {cx: x, cy: y, r: size, style: `fill:${color}`}));
    const show = () => {
      const cols = Object.entries(p.columns).sort((a, b) => b[1] - a[1]).map(([c, n]) => `${c}: ${n}`).join(", ");
      tip.replaceChildren(h("strong", {style: `color:${color}`}, `${p.n} ${p.level === "error" ? "ошибок" : "предупреждений"}`), h("br"), cols, h("br"),
        h("span", {class: "note"}, `первая: строка ${p.first.id} ${p.first.word} — ${p.first.msg}`), h("br"), h("span", {class: "note"}, "нажмите, чтобы открыть строки"));
      const box = wrap.getBoundingClientRect(), sv = svg.getBoundingClientRect(), k = sv.width / 500;
      tip.style.left = Math.min(box.width - 270, sv.left - box.left + x * k + 14) + "px";
      tip.style.top = (sv.top - box.top + y * k + 10) + "px";
      tip.hidden = false;
    };
    g.addEventListener("mouseenter", show); g.addEventListener("focus", show);
    g.addEventListener("mouseleave", () => tip.hidden = true); g.addEventListener("blur", () => tip.hidden = true);
    const open = () => runAction({kind: "ids", ids: p.ids});
    g.addEventListener("click", open); g.addEventListener("keydown", e => { if (e.key === "Enter") open(); });
    svg.append(g);
  }
  svg.append(s("circle", {cx: C, cy: C, r: 4, style: "fill:var(--radar)"}));
  wrap.replaceChildren(svg, tip);
}

function gauge(share) {
  const r = 38, len = 2 * Math.PI * r, color = share > .9 ? "var(--red)" : share > .7 ? "var(--amber)" : "var(--accent)";
  const t = s("text", {x: 46, y: 51, "text-anchor": "middle", style: "fill:var(--text);font-size:18px;font-weight:600"});
  t.textContent = Math.round(share * 100) + "%";
  return s("svg", {width: 92, height: 92, viewBox: "0 0 92 92", role: "img", "aria-label": `База занята на ${Math.round(share * 100)}%`},
    s("circle", {cx: 46, cy: 46, r, fill: "none", "stroke-width": 9, style: "stroke:var(--line)"}),
    s("circle", {cx: 46, cy: 46, r, fill: "none", "stroke-width": 9, "stroke-linecap": "round", "stroke-dasharray": `${len * Math.min(1, share)} ${len}`,
      transform: "rotate(-90 46 46)", style: `stroke:${color}`}), t);
}

function limitRow(label, used, max) {
  return h("div", {style: "margin:6px 0"}, h("div", {class: "line"}, h("span", {class: "note grow"}, label), h("span", {class: "note"}, `${fmt(used)} из ${fmt(max)}`)),
    h("div", {class: "bar6"}, h("i", {style: `width:${Math.min(100, pct(used, max))}%`, class: used / max > .8 ? "low" : null})));
}

function drawStats(force) {
  const pane = $("tabPane");
  if (!statsData) pane.replaceChildren(h("div", {class: "note"}, "Собираю данные…"));
  load("overview", {force: !!force}).then(res => {
    if (currentTab !== "stats") return;
    // Ничего не изменилось: только часы. Иначе радар и подсказки сбрасывались бы каждые 10 секунд
    const text = JSON.stringify(res), same = text === statsText && $("statsClock");
    statsData = res; statsText = text;
    if (same) $("statsClock").textContent = clockText(); else renderStats(res);
  }).catch(e => paneError(e));
  clearTimeout(statsTimer);
  statsTimer = setTimeout(() => { if (currentTab === "stats" && !document.hidden) drawStats(); }, 10000);
}

function renderStats(res) {
  const L = res.local, S = res.server, fill = Object.fromEntries(L.fill.map(f => [f.column, f.n]));
  const keep = $("tabPane").scrollTop;
  const kpi = (label, num, note, cls) => h("div", {class: "glass"}, h("p", {class: "lbl"}, label), h("div", {class: "num " + (cls || "")}, num), h("div", {class: "note"}, note));
  const serverOk = S && !S.error;
  const head = h("div", {class: "line"},
    h("div", {class: "grow"}, h("h1", {}, "Обзор базы"), h("div", {class: "note", style: "font-size:13px;margin-top:3px"}, "Строки, столбцы, ошибки, сервер и лимиты. Нажатие на столбец, точку радара или кнопку открывает нужные строки.")),
    h("span", {class: "live"}, h("i"), h("span", {id: "statsClock"}, clockText())),
    h("button", {onclick: () => drawStats(true)}, "Обновить"));
  const kpis = h("div", {class: "kpis"},
    kpi("Строк", fmt(L.rows), (serverOk ? `на сервере ${fmt(S.rows)} · за сутки +${fmt(S.changed_24h)}` : "") + (L.pending ? ` · ждут загрузки ${fmt(L.pending)}` : "")),
    kpi("Слова", fmt(L.rows - L.phrases), `и фраз ${fmt(L.phrases)} (${pct(L.phrases, L.rows)}%) · с арабицей ${fmt(L.with_fa)}`),
    kpi("Переводы", fmt(fill.english), `EN · RU ${fmt(fill.russian)} · DE ${fmt(fill.german)}`),
    kpi("Ошибки", fmt(L.err), `в ${fmt(L.err_rows)} строках`, L.err ? "err-num" : ""),
    kpi("Предупреждения", fmt(L.warn), `в ${fmt(L.warn_rows)} строках`, L.warn ? "warn-num" : ""));
  kpis.children[3].style.borderColor = L.err ? "color-mix(in srgb, var(--red) 45%, transparent)" : "";
  kpis.children[3].querySelector(".num").style.color = L.err ? "var(--red)" : "";
  kpis.children[4].querySelector(".num").style.color = L.warn ? "var(--amber)" : "";

  const fillBox = h("section", {class: "glass", "aria-label": "Заполненность столбцов"}, h("p", {class: "lbl"}, "Заполненность столбцов"),
    L.fill.map(f => h("div", {class: "fillrow", title: `Открыть строки, где ${f.column} пусто`, onclick: () => runAction({kind: "filter", filter: {empty: [f.column]}})},
      h("span", {class: "c"}, f.column), h("div", {class: "bar6"}, h("i", {style: `width:${pct(f.n, L.rows)}%`, class: f.n / L.rows < .35 ? "low" : null})), h("span", {class: "n"}, fmt(f.n)))),
    h("div", {class: "note", style: "margin-top:8px"}, `Без перевода: ${fmt(L.no_translation)} строк.`));

  const radarWrap = h("div", {class: "radar-wrap"});
  const radarBox = h("section", {class: "glass", "aria-label": "Радар ошибок"},
    h("div", {class: "line"}, h("p", {class: "lbl grow", style: "margin:0"}, "Радар ошибок"),
      h("span", {class: "note"}, h("span", {style: "display:inline-block;width:8px;height:8px;border-radius:50%;background:var(--red);margin-right:5px"}), "ошибка"),
      h("span", {class: "note"}, h("span", {style: "display:inline-block;width:8px;height:8px;border-radius:50%;background:var(--amber);margin-right:5px"}), "предупреждение")),
    h("div", {class: "note", style: "margin:4px 0 6px"}, "Сектор — столбец, расстояние от центра — номер строки, размер точки — сколько находок рядом"),
    radarWrap,
    L.radar.points.length ? null : h("div", {class: "okbox"}, "Ошибок и предупреждений нет."));

  let serverBox;
  if (serverOk) {
    const lim = S.limits, backups = S.backups.reduce((a, b) => a + b.bytes, 0);
    serverBox = h("section", {class: "glass", "aria-label": "Сервер и лимиты"},
      h("div", {class: "line"}, h("p", {class: "lbl grow", style: "margin:0"}, "Сервер Supabase"), h("span", {class: "note"}, "бесплатный тариф")),
      h("div", {class: "line", style: "gap:16px;margin:10px 0"}, gauge(S.db_bytes / lim.db_bytes),
        h("div", {}, h("div", {style: "font-size:20px;font-weight:600"}, bytes(S.db_bytes), h("span", {class: "note", style: "font-size:13px"}, " из " + bytes(lim.db_bytes))),
          h("div", {class: "note"}, `словарь ${bytes(S.dictionary_bytes)} · копии ${bytes(backups)}`),
          h("div", {class: "note"}, `файлы (аватары) ${bytes(S.storage_bytes)} из ${bytes(lim.storage_bytes)}`))),
      limitRow("Суперадминистраторы", S.superadmins, lim.superadmins),
      h("div", {class: "line", style: "margin-top:8px"}, h("span", {class: "note grow"}, "Пользователи · за 7 дней"), h("span", {}, `${fmt(S.users)} · +${fmt(S.users_7d)}`)),
      h("div", {class: "line"}, h("span", {class: "note grow"}, "Обращения · заявки"), h("span", {}, `${fmt(S.contributions)} · ${fmt(S.role_requests)}`)),
      h("div", {class: "line"}, h("span", {class: "note grow"}, "Действий в приложении сегодня"), h("span", {}, fmt(S.actions_today))),
      h("div", {class: "line"}, h("span", {class: "note grow"}, "В избранном у пользователей"), h("span", {}, fmt(S.favorites))));
  } else {
    serverBox = h("section", {class: "glass"}, h("p", {class: "lbl"}, "Сервер Supabase"), h("div", {class: "warnbox"}, S.error),
      res.key === "none" ? h("button", {onclick: openUpload}, "Ввести ключ") : null);
  }
  const events = h("section", {class: "glass", "aria-label": "События"}, h("p", {class: "lbl"}, "Последние действия в программе"),
    L.recent.length ? L.recent.map(r => h("div", {class: "ev"}, h("time", {}, (r.ts || "").slice(11, 16)), h("span", {style: r.undone ? "text-decoration:line-through;opacity:.6" : null}, r.label)))
      : h("div", {class: "note"}, "Пока ничего."));

  const sugg = h("section", {class: "glass", "aria-label": "Предупреждения и предложения"}, h("p", {class: "lbl"}, "Предупреждения и предложения"),
    res.suggestions.length ? h("div", {class: "sugg"}, res.suggestions.map(x => h("div", {class: "sg"},
      h("span", {class: "sev", style: `background:${x.level === "error" ? "var(--red)" : x.level === "warn" ? "var(--amber)" : "var(--accent)"}`}),
      h("div", {class: "grow"}, h("strong", {}, x.title), h("div", {class: "note"}, x.text),
        x.action ? h("button", {class: "small", style: "margin-top:8px", onclick: () => runAction(x.action)}, x.action.label) : null))))
      : h("div", {class: "okbox"}, "Всё в порядке."));

  const extra = chartsSections(L);
  $("tabPane").replaceChildren(h("div", {class: "ov"}, head, kpis, extra.shareBox,
    h("div", {class: "grid3"}, fillBox, radarBox, h("div", {style: "display:flex;flex-direction:column;gap:14px;min-width:0"}, serverBox, events)),
    h("div", {class: "grid2"}, extra.mapBox, extra.charts), sugg));
  radar(L.radar, radarWrap);
  $("tabPane").scrollTop = keep;
  $("statsBadge").hidden = !L.err;
}

document.addEventListener("visibilitychange", () => { if (!document.hidden && currentTab === "stats") drawStats(); });
