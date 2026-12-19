// tikr-Server – Weboberfläche (nur Ansicht). Spricht dieselbe API wie alle anderen Clients,
// das Token bleibt im Browser (sessionStorage bzw. bei „Angemeldet bleiben“ localStorage).
"use strict";

const KEY = "tikr-token";
const NAME_KEY = "tikr-report-name";
const $ = (id) => document.getElementById(id);
const state = { token: null, from: null, to: null, range: "this-week" };

// ------------------------------------------------------------------ Hilfen

function el(tag, cls, text) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text !== undefined && text !== null) e.textContent = String(text);
  return e;
}
const pad = (n) => String(n).padStart(2, "0");
const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
function hm(seconds) {
  const m = Math.round((seconds || 0) / 60);
  return `${Math.floor(m / 60)}:${pad(m % 60)} h`;
}
const money = (v) => (v || 0).toLocaleString("de-DE", { style: "currency", currency: "EUR" });
const time = (s) => new Date(s).toLocaleTimeString("de-DE", { hour: "2-digit", minute: "2-digit" });
const dayLabel = (s) => new Date(s + "T12:00:00").toLocaleDateString("de-DE", { weekday: "short", day: "2-digit", month: "2-digit" });
const stamp = (s) => new Date(s).toLocaleString("de-DE", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit" });
const COLOR = /^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$/;

function rangeDates(name) {
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const monday = new Date(today);
  monday.setDate(today.getDate() - ((today.getDay() + 6) % 7));
  const plus = (d, n) => { const x = new Date(d); x.setDate(x.getDate() + n); return x; };
  switch (name) {
    case "last-week": return [plus(monday, -7), plus(monday, -1)];
    case "this-month": return [new Date(today.getFullYear(), today.getMonth(), 1), new Date(today.getFullYear(), today.getMonth() + 1, 0)];
    case "last-month": return [new Date(today.getFullYear(), today.getMonth() - 1, 1), new Date(today.getFullYear(), today.getMonth(), 0)];
    default: return [monday, plus(monday, 6)];
  }
}

// ------------------------------------------------------------------ API

class AuthError extends Error {}

async function api(path, raw) {
  const res = await fetch(path, { headers: { Authorization: `Bearer ${state.token}` }, cache: "no-store" });
  if (res.status === 401) throw new AuthError("Token ungültig");
  if (!res.ok) throw new Error(`${path}: HTTP ${res.status}`);
  return raw ? res : res.json();
}
function q() {
  const p = new URLSearchParams({ from: state.from, to: state.to });
  if ($("f-project").value) p.set("project", $("f-project").value);
  if ($("f-client").value) p.set("client", $("f-client").value);
  if ($("f-billable").checked) p.set("billable", "true");
  return p.toString();
}

// ------------------------------------------------------------------ Anmeldung

function showLogin(message) {
  $("report").hidden = true;
  state.token = null;
  sessionStorage.removeItem(KEY);
  localStorage.removeItem(KEY);
  $("app").hidden = true;
  $("top-actions").hidden = true;
  $("login").hidden = false;
  $("login-error").hidden = !message;
  $("login-error").textContent = message || "";
  $("token").value = "";
  $("token").focus();
}

async function login(token, remember) {
  state.token = token;
  try {
    await api("/api/v1/events?limit=1");
  } catch (e) {
    showLogin(e instanceof AuthError ? "Das Token stimmt nicht." : `Server nicht erreichbar: ${e.message}`);
    return;
  }
  (remember ? localStorage : sessionStorage).setItem(KEY, token);
  $("login").hidden = true;
  $("app").hidden = false;
  $("top-actions").hidden = false;
  try { await loadMeta(); } catch (e) { return showLogin("Bitte erneut anmelden."); }
  load();
}

// ------------------------------------------------------------------ Filter

let meta = { projects: [], clients: [] };

function fillSelect(sel, items) {
  const keep = sel.value;
  sel.replaceChildren(el("option", null, "alle"));
  sel.firstChild.value = "";
  for (const [value, label] of items) { const o = el("option", null, label); o.value = value; sel.append(o); }
  sel.value = items.some(([v]) => v === keep) ? keep : "";
}

function fillProjects() {
  const c = $("f-client").value;
  const list = meta.projects.filter((p) => !c || p.client === c);
  fillSelect($("f-project"), list.map((p) => [p.id || p.name, p.client && !c ? `${p.name} (${p.client})` : p.name]));
}

async function loadMeta() {
  try { meta = await api("/api/v1/projects"); } catch (e) { if (e instanceof AuthError) throw e; meta = { projects: [], clients: [] }; }
  fillSelect($("f-client"), meta.clients.map((c) => [c, c]));
  fillProjects();
}

// ------------------------------------------------------------------ Laden & Anzeigen

async function load() {
  $("error").hidden = true;
  try {
    const [health, entries, summary, events] = await Promise.all([
      fetch("/health", { cache: "no-store" }).then((r) => r.json()).catch(() => null),
      api(`/api/v1/entries?${q()}`),
      api(`/api/v1/reports/summary?${q()}&group_by=${$("group").value}`),
      api("/api/v1/events?limit=25"),
    ]);
    renderHealth(health);
    renderStats(entries, summary, events);
    renderGroups(summary);
    renderEntries(entries);
    renderEvents(events);
  } catch (e) {
    if (e instanceof AuthError) return showLogin("Bitte erneut anmelden.");
    $("error").textContent = `Fehler beim Laden: ${e.message}`;
    $("error").hidden = false;
  }
}

function renderHealth(h) {
  const p = $("health");
  p.className = h && h.status === "ok" ? "pill" : "pill bad";
  p.textContent = h && h.status === "ok" ? "Server läuft" : "Server antwortet nicht";
  $("version").textContent = h && h.version ? (h.version === "dev" ? "(Entwicklung)" : h.version) : "";
  if (h && h.version) $("version").title = `Server-Version ${h.version}`;
}

function renderStats(entries, summary, events) {
  $("total").textContent = hm(summary.total_seconds);
  $("count").textContent = entries.length;
  $("amount").textContent = money(summary.total_amount);
  $("last").textContent = events.length ? `${stamp(events[0].received_at)} · ${events[0].event}` : "noch nichts";
}

function renderGroups(summary) {
  const box = $("groups");
  box.replaceChildren();
  if (!summary.groups.length) { box.append(el("p", "empty", "Keine abgeschlossenen Einträge im Zeitraum.")); return; }
  const max = Math.max(...summary.groups.map((g) => g.seconds), 1);
  const byDay = summary.group_by === "day";
  for (const g of summary.groups) {
    const row = el("div", "group");
    row.append(el("div", null, byDay ? dayLabel(g.key) : g.key));
    const bar = el("div", "bar"), fill = el("div");
    fill.style.width = `${(g.seconds / max) * 100}%`;
    bar.append(fill);
    row.append(bar);
    row.append(el("div", "num", g.amount ? `${hm(g.seconds)} · ${money(g.amount)}` : hm(g.seconds)));
    box.append(row);
  }
}

function renderEntries(entries) {
  const body = $("entries");
  body.replaceChildren();
  if (!entries.length) {
    const tr = el("tr"), td = el("td", "empty", "Keine Einträge im Zeitraum.");
    td.colSpan = 8; tr.append(td); body.append(tr); return;
  }
  let total = 0;
  for (const e of entries) {
    const tr = el("tr");
    tr.append(el("td", "nowrap", dayLabel(e.local_date || e.start.slice(0, 10))));
    const span = el("td", "nowrap");
    if (e.end) span.textContent = `${time(e.start)}–${time(e.end)}`;
    else { span.textContent = `${time(e.start)}–`; span.append(el("span", "running", e.paused ? " Pause" : " läuft")); }
    tr.append(span);
    tr.append(el("td", "num", e.break_seconds ? `${Math.round(e.break_seconds / 60)} min` : ""));
    tr.append(el("td", "num", e.duration_seconds != null ? hm(e.duration_seconds) : ""));
    total += e.duration_seconds || 0;
    const proj = el("td");
    if (e.project) {
      const dot = el("span", "dot");
      if (e.project.color && COLOR.test(e.project.color)) dot.style.background = e.project.color.slice(0, 7);
      proj.append(dot, document.createTextNode(e.project.name));
      if (e.project.client) { proj.append(el("br"), el("span", "client", e.project.client.name)); }
    } else proj.append(el("span", "muted", "ohne Projekt"));
    tr.append(proj);
    tr.append(el("td", null, e.note || ""));
    const tags = el("td");
    for (const t of e.tags || []) tags.append(el("span", "tag", t));
    tr.append(tags);
    tr.append(el("td", null, e.billable ? "✓" : ""));
    body.append(tr);
  }
  const tr = el("tr", "total");
  tr.append(el("td", null, "Summe"), el("td"), el("td"), el("td", "num", hm(total)));
  const rest = el("td"); rest.colSpan = 4; tr.append(rest);
  body.append(tr);
}

function renderEvents(events) {
  const body = $("events");
  body.replaceChildren();
  if (!events.length) {
    const tr = el("tr"), td = el("td", "empty", "Noch keine Ereignisse empfangen. Richte in der App unter Optionen → Erweitert einen Webhook auf diesen Server ein und tippe auf „Test senden“.");
    td.colSpan = 4; tr.append(td); body.append(tr); return;
  }
  for (const e of events) {
    const tr = el("tr");
    tr.append(el("td", "nowrap", stamp(e.received_at)), el("td", null, e.event),
      el("td", "muted small", e.entry_id ? e.entry_id.slice(0, 8) : "–"), el("td", "muted small", e.device_id ? e.device_id.slice(0, 8) : "–"));
    body.append(tr);
  }
}

// ------------------------------------------------------------------ Bericht

let reportEntries = [];
const longDate = (s) => new Date(s + "T12:00:00").toLocaleDateString("de-DE", { day: "2-digit", month: "2-digit", year: "numeric" });
const dayLong = (s) => new Date(s + "T12:00:00").toLocaleDateString("de-DE", { weekday: "short", day: "2-digit", month: "2-digit", year: "numeric" });
const hours = (sec) => (sec / 3600).toLocaleString("de-DE", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const amountOf = (e) => (e.billable && e.project && e.project.hourly_rate ? (e.duration_seconds / 3600) * e.project.hourly_rate : 0);

async function openReport() {
  $("error").hidden = true;
  try {
    reportEntries = (await api(`/api/v1/entries?${q()}`)).filter((e) => e.end && e.duration_seconds != null);
  } catch (e) {
    if (e instanceof AuthError) return showLogin("Bitte erneut anmelden.");
    $("error").textContent = `Bericht konnte nicht geladen werden: ${e.message}`; $("error").hidden = false; return;
  }
  $("app").hidden = true;
  $("report").hidden = false;
  renderReport();
  window.scrollTo(0, 0);
}

function closeReport() { $("report").hidden = true; $("app").hidden = false; }

function table(headers, rows, numeric, totalRow) {
  const t = el("table"), thead = el("thead"), hr = el("tr");
  headers.forEach((h, i) => hr.append(el("th", numeric.includes(i) ? "num" : null, h)));
  thead.append(hr); t.append(thead);
  const body = el("tbody");
  for (const r of rows) {
    const tr = el("tr");
    r.forEach((c, i) => { const td = el("td", numeric.includes(i) ? "num" : null); if (c instanceof Node) td.append(c); else td.textContent = c ?? ""; tr.append(td); });
    body.append(tr);
  }
  if (totalRow) { const tr = el("tr", "total"); totalRow.forEach((c, i) => tr.append(el("td", numeric.includes(i) ? "num" : null, c ?? ""))); body.append(tr); }
  t.append(body);
  return t;
}

function renderReport() {
  const paper = $("paper");
  paper.replaceChildren();
  const list = reportEntries;
  const total = list.reduce((a, e) => a + e.duration_seconds, 0);
  const amount = list.reduce((a, e) => a + amountOf(e), 0);
  const days = [...new Set(list.map((e) => e.local_date || e.start.slice(0, 10)))].sort();

  // Kopf
  const head = el("div", "r-head"), left = el("div");
  left.append(el("h1", null, "Stundennachweis"));
  const metaBox = el("div", "r-meta");
  const line = (label, value) => { if (!value) return; const d = el("div"); d.append(document.createTextNode(`${label}: `), el("strong", null, value)); metaBox.append(d); };
  line("Zeitraum", `${longDate(state.from)} – ${longDate(state.to)}`);
  line("Name", $("r-name").value.trim());
  line("Kunde", $("f-client").value);
  const proj = $("f-project");
  line("Projekt", proj.value ? proj.options[proj.selectedIndex].textContent : "");
  if ($("f-billable").checked) line("Auswahl", "nur abrechenbare Einträge");
  left.append(metaBox);
  const brand = el("div", "r-brand");
  brand.append(document.querySelector(".brand .mark").cloneNode(true), document.createTextNode("tikr"));
  head.append(left, brand);
  paper.append(head);

  if (!list.length) { paper.append(el("p", "empty", "Im gewählten Zeitraum gibt es keine abgeschlossenen Einträge für diese Auswahl.")); return; }

  // Kennzahlen
  const kpis = el("div", "r-kpis");
  const kpi = (label, value) => { const d = el("div", null, label); d.append(el("b", null, value)); kpis.append(d); };
  kpi("Arbeitszeit", hm(total)); kpi("Dezimal", `${hours(total)} h`); kpi("Arbeitstage", days.length); kpi("Einträge", list.length);
  if (amount > 0) kpi("Betrag", money(amount));
  paper.append(kpis);

  // Projekte
  const byProject = new Map();
  for (const e of list) {
    const k = e.project ? e.project.id || e.project.name : "";
    const g = byProject.get(k) || { name: e.project ? e.project.name : "ohne Projekt", client: e.project && e.project.client ? e.project.client.name : "",
                                     rate: e.project ? e.project.hourly_rate : null, n: 0, sec: 0, amount: 0 };
    g.n++; g.sec += e.duration_seconds; g.amount += amountOf(e); byProject.set(k, g);
  }
  const groups = [...byProject.values()].sort((a, b) => b.sec - a.sec);
  paper.append(el("h2", null, "Projekte"));
  if (amount > 0) {
    paper.append(table(["Projekt", "Kunde", "Einträge", "Zeit", "Stunden", "Satz", "Betrag"],
      groups.map((g) => [g.name, g.client, g.n, hm(g.sec), hours(g.sec), g.rate ? money(g.rate) : "", g.amount ? money(g.amount) : ""]),
      [2, 3, 4, 5, 6], ["Summe", "", list.length, hm(total), hours(total), "", money(amount)]));
  } else {
    paper.append(table(["Projekt", "Kunde", "Einträge", "Zeit", "Stunden"],
      groups.map((g) => [g.name, g.client, g.n, hm(g.sec), hours(g.sec)]), [2, 3, 4], ["Summe", "", list.length, hm(total), hours(total)]));
  }

  // Tage
  if ($("r-days").checked) {
    paper.append(el("h2", null, "Tagesübersicht"));
    const rows = days.map((d) => {
      const es = list.filter((e) => (e.local_date || e.start.slice(0, 10)) === d);
      const start = es.reduce((a, e) => (e.start < a ? e.start : a), es[0].start);
      const end = es.reduce((a, e) => (e.end > a ? e.end : a), es[0].end);
      const brk = es.reduce((a, e) => a + (e.break_seconds || 0), 0);
      const sec = es.reduce((a, e) => a + e.duration_seconds, 0);
      return [dayLong(d), time(start), time(end), brk ? `${Math.round(brk / 60)} min` : "", hm(sec)];
    });
    paper.append(table(["Datum", "Beginn", "Ende", "Pause", "Arbeitszeit"], rows, [3, 4], ["Summe", "", "", "", hm(total)]));
  }

  // Einträge
  if ($("r-entries").checked) {
    paper.append(el("h2", null, "Einträge"));
    const rows = list.map((e) => {
      const p = el("span");
      p.append(document.createTextNode(e.project ? e.project.name : "–"));
      if (e.project && e.project.client && !$("f-client").value) p.append(el("span", "client", ` · ${e.project.client.name}`));
      const note = el("span", "r-note", [e.note, (e.tags || []).map((t) => `#${t}`).join(" ")].filter(Boolean).join("  "));
      return [dayLabel(e.local_date || e.start.slice(0, 10)), `${time(e.start)}–${time(e.end)}`,
              e.break_seconds ? `${Math.round(e.break_seconds / 60)} min` : "", hm(e.duration_seconds), p, note];
    });
    paper.append(table(["Datum", "Zeit", "Pause", "Dauer", "Projekt", "Notiz"], rows, [2, 3], ["Summe", "", "", hm(total), "", ""]));
  }

  if ($("r-sign").checked) {
    const s = el("div", "r-sign");
    s.append(el("div", null, "Datum, Unterschrift"), el("div", null, "Datum, Unterschrift Auftraggeber/in"));
    paper.append(s);
  }
  paper.append(el("div", "r-foot", `Erstellt am ${new Date().toLocaleString("de-DE", { dateStyle: "medium", timeStyle: "short" })} mit tikr`));
}

// ------------------------------------------------------------------ Bedienung

function setRange(name) {
  state.range = name;
  const [a, b] = rangeDates(name);
  state.from = iso(a); state.to = iso(b);
  $("from").value = state.from; $("to").value = state.to;
  for (const btn of document.querySelectorAll("#ranges button")) btn.classList.toggle("active", btn.dataset.range === name);
}

function customRange() {
  if (!$("from").value || !$("to").value) return;
  state.from = $("from").value; state.to = $("to").value; state.range = null;
  for (const btn of document.querySelectorAll("#ranges button")) btn.classList.remove("active");
  load();
}

async function downloadCsv() {
  const btn = $("csv");
  btn.disabled = true;
  try {
    const res = await api(`/api/v1/export.csv?${q()}`, true);
    const url = URL.createObjectURL(await res.blob());
    const a = el("a");
    a.href = url; a.download = `tikr_${state.from}_${state.to}.csv`;
    document.body.append(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (e) {
    if (e instanceof AuthError) return showLogin("Bitte erneut anmelden.");
    $("error").textContent = `CSV-Export fehlgeschlagen: ${e.message}`; $("error").hidden = false;
  } finally { btn.disabled = false; }
}

document.addEventListener("DOMContentLoaded", () => {
  $("login-form").addEventListener("submit", (ev) => { ev.preventDefault(); login($("token").value.trim(), $("remember").checked); });
  $("logout").addEventListener("click", () => showLogin());
  $("ranges").addEventListener("click", (ev) => { const r = ev.target.dataset && ev.target.dataset.range; if (r) { setRange(r); load(); } });
  $("from").addEventListener("change", customRange);
  $("to").addEventListener("change", customRange);
  $("group").addEventListener("change", load);
  $("refresh").addEventListener("click", async () => { await loadMeta().catch(() => {}); load(); });
  $("csv").addEventListener("click", downloadCsv);
  $("f-client").addEventListener("change", () => { fillProjects(); load(); });
  $("f-project").addEventListener("change", load);
  $("f-billable").addEventListener("change", load);
  $("open-report").addEventListener("click", openReport);
  $("r-back").addEventListener("click", closeReport);
  $("r-print").addEventListener("click", () => window.print());
  $("r-name").value = localStorage.getItem(NAME_KEY) || "";
  $("r-name").addEventListener("input", () => { localStorage.setItem(NAME_KEY, $("r-name").value); renderReport(); });
  for (const id of ["r-days", "r-entries", "r-sign"]) $(id).addEventListener("change", renderReport);
  // Läuft die Seite offen, jede Minute neu laden (nur sichtbar und angemeldet).
  setInterval(() => { if (state.token && !document.hidden && !$("app").hidden) load(); }, 60_000);

  setRange("this-week");
  const saved = sessionStorage.getItem(KEY) || localStorage.getItem(KEY);
  if (saved) login(saved, !!localStorage.getItem(KEY)); else showLogin();
});
