// tikr-Server – Weboberfläche (nur Ansicht). Spricht dieselbe API wie alle anderen Clients,
// das Token bleibt im Browser (sessionStorage bzw. bei „Angemeldet bleiben“ localStorage).
"use strict";

const KEY = "tikr-token";
const NAME_KEY = "tikr-report-name";
const LANG_KEY = "tikr-lang";
const $ = (id) => document.getElementById(id);
const state = { token: null, from: null, to: null, range: "this-week" };

// ------------------------------------------------------------------ Sprache

const I18N = {
  de: {
    "title": "tikr-Server",
    "language": "Sprache",
    "logout": "Abmelden",
    "login.title": "Anmelden",
    "login.hint1": "Gib das Token ein, das du beim Einrichten des Servers als",
    "login.hint2": "festgelegt hast.",
    "login.token": "Token",
    "login.remember": "Angemeldet bleiben (in diesem Browser speichern)",
    "login.submit": "Anmelden",
    "login.wrong": "Das Token stimmt nicht.",
    "login.unreachable": "Server nicht erreichbar: {0}",
    "login.again": "Bitte erneut anmelden.",
    "tokenInvalid": "Token ungültig",
    "range": "Zeitraum",
    "range.this-week": "Diese Woche",
    "range.last-week": "Letzte Woche",
    "range.this-month": "Dieser Monat",
    "range.last-month": "Letzter Monat",
    "from": "von",
    "to": "bis",
    "refresh": "Aktualisieren",
    "csv": "CSV herunterladen",
    "client": "Kunde",
    "project": "Projekt",
    "all": "alle",
    "billableOnly": "nur abrechenbar",
    "report": "Bericht",
    "stat.total": "Arbeitszeit",
    "stat.count": "Einträge",
    "stat.amount": "Abrechenbar",
    "stat.last": "Zuletzt empfangen",
    "stat.nothing": "noch nichts",
    "totals": "Summen",
    "groupBy": "Gruppieren nach",
    "group.project": "nach Projekt",
    "group.client": "nach Kunde",
    "group.day": "nach Tag",
    "group.tag": "nach Schlagwort",
    "group.noProject": "(ohne Projekt)",
    "group.noClient": "(ohne Kunde)",
    "group.noTag": "(ohne Tag)",
    "group.empty": "Keine abgeschlossenen Einträge im Zeitraum.",
    "runningHint": "Laufende Timer zählen erst mit, wenn sie gestoppt sind.",
    "entries": "Einträge",
    "entries.empty": "Keine Einträge im Zeitraum.",
    "col.date": "Datum",
    "col.time": "Zeit",
    "col.break": "Pause",
    "col.duration": "Dauer",
    "col.project": "Projekt",
    "col.note": "Notiz",
    "col.tags": "Tags",
    "col.received": "Empfangen",
    "col.event": "Ereignis",
    "col.entry": "Eintrag",
    "col.device": "Gerät",
    "paused": " Pause",
    "running": " läuft",
    "noProject": "ohne Projekt",
    "total": "Summe",
    "events": "Zuletzt empfangene Ereignisse",
    "events.empty": "Noch keine Ereignisse empfangen. Richte in der App unter Optionen → Erweitert einen Webhook auf diesen Server ein und tippe auf „Test senden“.",
    "health.ok": "Server läuft",
    "health.bad": "Server antwortet nicht",
    "version.dev": "(Entwicklung)",
    "version.title": "Server-Version {0}",
    "error.load": "Fehler beim Laden: {0}",
    "error.report": "Bericht konnte nicht geladen werden: {0}",
    "error.csv": "CSV-Export fehlgeschlagen: {0}",
    "r.name": "Name auf dem Bericht",
    "r.namePlaceholder": "z. B. Max Mustermann",
    "r.days": "Tagesübersicht",
    "r.entries": "Einzelne Einträge",
    "r.sign": "Unterschriftszeilen",
    "r.back": "Zurück",
    "r.print": "Drucken / als PDF",
    "r.hint": "Zum Speichern als PDF im Druckdialog „Als PDF speichern“ wählen. Laufende Timer sind nicht enthalten.",
    "r.title": "Stundennachweis",
    "r.period": "Zeitraum",
    "r.personName": "Name",
    "r.selection": "Auswahl",
    "r.billableOnly": "nur abrechenbare Einträge",
    "r.empty": "Im gewählten Zeitraum gibt es keine abgeschlossenen Einträge für diese Auswahl.",
    "r.workTime": "Arbeitszeit",
    "r.decimal": "Dezimal",
    "r.workDays": "Arbeitstage",
    "r.entryCount": "Einträge",
    "r.amount": "Betrag",
    "r.projects": "Projekte",
    "r.hours": "Stunden",
    "r.rate": "Satz",
    "r.dailyOverview": "Tagesübersicht",
    "r.start": "Beginn",
    "r.end": "Ende",
    "r.entriesTitle": "Einträge",
    "r.signSelf": "Datum, Unterschrift",
    "r.signClient": "Datum, Unterschrift Auftraggeber/in",
    "r.footer": "Erstellt am {0} mit tikr",
    "footer": "Nur Ansicht – Einträge bearbeitest du in der tikr-App.",
  },
  en: {
    "title": "tikr server",
    "language": "Language",
    "logout": "Sign out",
    "login.title": "Sign in",
    "login.hint1": "Enter the token you set as",
    "login.hint2": "when setting up the server.",
    "login.token": "Token",
    "login.remember": "Stay signed in (save in this browser)",
    "login.submit": "Sign in",
    "login.wrong": "The token is not correct.",
    "login.unreachable": "Server not reachable: {0}",
    "login.again": "Please sign in again.",
    "tokenInvalid": "Invalid token",
    "range": "Period",
    "range.this-week": "This week",
    "range.last-week": "Last week",
    "range.this-month": "This month",
    "range.last-month": "Last month",
    "from": "from",
    "to": "to",
    "refresh": "Refresh",
    "csv": "Download CSV",
    "client": "Client",
    "project": "Project",
    "all": "all",
    "billableOnly": "billable only",
    "report": "Report",
    "stat.total": "Working time",
    "stat.count": "Entries",
    "stat.amount": "Billable",
    "stat.last": "Last received",
    "stat.nothing": "nothing yet",
    "totals": "Totals",
    "groupBy": "Group by",
    "group.project": "by project",
    "group.client": "by client",
    "group.day": "by day",
    "group.tag": "by tag",
    "group.noProject": "(no project)",
    "group.noClient": "(no client)",
    "group.noTag": "(no tag)",
    "group.empty": "No completed entries in this period.",
    "runningHint": "Running timers are only counted once they are stopped.",
    "entries": "Entries",
    "entries.empty": "No entries in this period.",
    "col.date": "Date",
    "col.time": "Time",
    "col.break": "Break",
    "col.duration": "Duration",
    "col.project": "Project",
    "col.note": "Note",
    "col.tags": "Tags",
    "col.received": "Received",
    "col.event": "Event",
    "col.entry": "Entry",
    "col.device": "Device",
    "paused": " paused",
    "running": " running",
    "noProject": "no project",
    "total": "Total",
    "events": "Recently received events",
    "events.empty": "No events received yet. In the app, set up a webhook to this server under Options → Advanced and tap “Send test”.",
    "health.ok": "Server running",
    "health.bad": "Server not responding",
    "version.dev": "(development)",
    "version.title": "Server version {0}",
    "error.load": "Error while loading: {0}",
    "error.report": "Could not load the report: {0}",
    "error.csv": "CSV export failed: {0}",
    "r.name": "Name on the report",
    "r.namePlaceholder": "e.g. Jane Doe",
    "r.days": "Daily overview",
    "r.entries": "Individual entries",
    "r.sign": "Signature lines",
    "r.back": "Back",
    "r.print": "Print / save as PDF",
    "r.hint": "To save as PDF, choose “Save as PDF” in the print dialog. Running timers are not included.",
    "r.title": "Timesheet",
    "r.period": "Period",
    "r.personName": "Name",
    "r.selection": "Selection",
    "r.billableOnly": "billable entries only",
    "r.empty": "There are no completed entries for this selection in the chosen period.",
    "r.workTime": "Working time",
    "r.decimal": "Decimal",
    "r.workDays": "Working days",
    "r.entryCount": "Entries",
    "r.amount": "Amount",
    "r.projects": "Projects",
    "r.hours": "Hours",
    "r.rate": "Rate",
    "r.dailyOverview": "Daily overview",
    "r.start": "Start",
    "r.end": "End",
    "r.entriesTitle": "Entries",
    "r.signSelf": "Date, signature",
    "r.signClient": "Date, client signature",
    "r.footer": "Created on {0} with tikr",
    "footer": "View only – you edit entries in the tikr app.",
  },
};
const LOCALES = { de: "de-DE", en: "en-GB" };
// Platzhalter-Schlüssel der Summen-API (bleiben deutsch) – übersetzt wird nur die Anzeige.
const GROUP_PLACEHOLDERS = { "(ohne Projekt)": "group.noProject", "(ohne Kunde)": "group.noClient", "(ohne Tag)": "group.noTag" };

function detectLang() {
  let saved = null;
  try { saved = localStorage.getItem(LANG_KEY); } catch (e) { /* Speicher gesperrt */ }
  if (saved && I18N[saved]) return saved;
  const prefs = navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || ""];
  return String(prefs[0] || "").toLowerCase().startsWith("de") ? "de" : "en";
}
let lang = detectLang();
let locale = LOCALES[lang];

function t(key, ...args) {
  const s = (I18N[lang] && I18N[lang][key]) ?? I18N.de[key] ?? key;
  return s.replace(/\{(\d+)\}/g, (m, i) => (args[i] !== undefined ? String(args[i]) : m));
}
const groupKey = (k) => (GROUP_PLACEHOLDERS[k] ? t(GROUP_PLACEHOLDERS[k]) : k);

function applyStatic() {
  document.documentElement.lang = lang;
  document.title = t("title");
  for (const n of document.querySelectorAll("[data-i18n]")) n.textContent = t(n.dataset.i18n);
  for (const n of document.querySelectorAll("[data-i18n-placeholder]")) n.placeholder = t(n.dataset.i18nPlaceholder);
  for (const n of document.querySelectorAll("[data-i18n-aria-label]")) n.setAttribute("aria-label", t(n.dataset.i18nAriaLabel));
  for (const b of document.querySelectorAll("#lang button")) {
    b.classList.toggle("active", b.dataset.lang === lang);
    b.setAttribute("aria-pressed", String(b.dataset.lang === lang));
  }
  for (const id of ["f-client", "f-project"]) { const o = $(id).options[0]; if (o && o.value === "") o.textContent = t("all"); }
}

function setLang(next) {
  if (!I18N[next] || next === lang) return;
  lang = next; locale = LOCALES[lang];
  try { localStorage.setItem(LANG_KEY, lang); } catch (e) { /* Speicher gesperrt */ }
  applyStatic();
  if (!state.token) return;
  if (!$("report").hidden) renderReport();
  load();
}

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
const money = (v) => (v || 0).toLocaleString(locale, { style: "currency", currency: "EUR" });
const time = (s) => new Date(s).toLocaleTimeString(locale, { hour: "2-digit", minute: "2-digit" });
const dayLabel = (s) => new Date(s + "T12:00:00").toLocaleDateString(locale, { weekday: "short", day: "2-digit", month: "2-digit" });
const stamp = (s) => new Date(s).toLocaleString(locale, { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit" });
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
  if (res.status === 401) throw new AuthError(t("tokenInvalid"));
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
    showLogin(e instanceof AuthError ? t("login.wrong") : t("login.unreachable", e.message));
    return;
  }
  (remember ? localStorage : sessionStorage).setItem(KEY, token);
  $("login").hidden = true;
  $("app").hidden = false;
  $("top-actions").hidden = false;
  try { await loadMeta(); } catch (e) { return showLogin(t("login.again")); }
  load();
}

// ------------------------------------------------------------------ Filter

let meta = { projects: [], clients: [] };

function fillSelect(sel, items) {
  const keep = sel.value;
  sel.replaceChildren(el("option", null, t("all")));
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
    if (e instanceof AuthError) return showLogin(t("login.again"));
    $("error").textContent = t("error.load", e.message);
    $("error").hidden = false;
  }
}

function renderHealth(h) {
  const p = $("health");
  p.className = h && h.status === "ok" ? "pill" : "pill bad";
  p.textContent = h && h.status === "ok" ? t("health.ok") : t("health.bad");
  $("version").textContent = h && h.version ? (h.version === "dev" ? t("version.dev") : h.version) : "";
  if (h && h.version) $("version").title = t("version.title", h.version);
}

function renderStats(entries, summary, events) {
  $("total").textContent = hm(summary.total_seconds);
  $("count").textContent = entries.length;
  $("amount").textContent = money(summary.total_amount);
  $("last").textContent = events.length ? `${stamp(events[0].received_at)} · ${events[0].event}` : t("stat.nothing");
}

function renderGroups(summary) {
  const box = $("groups");
  box.replaceChildren();
  if (!summary.groups.length) { box.append(el("p", "empty", t("group.empty"))); return; }
  const max = Math.max(...summary.groups.map((g) => g.seconds), 1);
  const byDay = summary.group_by === "day";
  for (const g of summary.groups) {
    const row = el("div", "group");
    row.append(el("div", null, byDay ? dayLabel(g.key) : groupKey(g.key)));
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
    const tr = el("tr"), td = el("td", "empty", t("entries.empty"));
    td.colSpan = 8; tr.append(td); body.append(tr); return;
  }
  let total = 0;
  for (const e of entries) {
    const tr = el("tr");
    tr.append(el("td", "nowrap", dayLabel(e.local_date || e.start.slice(0, 10))));
    const span = el("td", "nowrap");
    if (e.end) span.textContent = `${time(e.start)}–${time(e.end)}`;
    else { span.textContent = `${time(e.start)}–`; span.append(el("span", "running", e.paused ? t("paused") : t("running"))); }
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
    } else proj.append(el("span", "muted", t("noProject")));
    tr.append(proj);
    tr.append(el("td", null, e.note || ""));
    const tags = el("td");
    for (const t of e.tags || []) tags.append(el("span", "tag", t));
    tr.append(tags);
    tr.append(el("td", null, e.billable ? "✓" : ""));
    body.append(tr);
  }
  const tr = el("tr", "total");
  tr.append(el("td", null, t("total")), el("td"), el("td"), el("td", "num", hm(total)));
  const rest = el("td"); rest.colSpan = 4; tr.append(rest);
  body.append(tr);
}

function renderEvents(events) {
  const body = $("events");
  body.replaceChildren();
  if (!events.length) {
    const tr = el("tr"), td = el("td", "empty", t("events.empty"));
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
const longDate = (s) => new Date(s + "T12:00:00").toLocaleDateString(locale, { day: "2-digit", month: "2-digit", year: "numeric" });
const dayLong = (s) => new Date(s + "T12:00:00").toLocaleDateString(locale, { weekday: "short", day: "2-digit", month: "2-digit", year: "numeric" });
const hours = (sec) => (sec / 3600).toLocaleString(locale, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const amountOf = (e) => (e.billable && e.project && e.project.hourly_rate ? (e.duration_seconds / 3600) * e.project.hourly_rate : 0);

async function openReport() {
  $("error").hidden = true;
  try {
    reportEntries = (await api(`/api/v1/entries?${q()}`)).filter((e) => e.end && e.duration_seconds != null);
  } catch (e) {
    if (e instanceof AuthError) return showLogin(t("login.again"));
    $("error").textContent = t("error.report", e.message); $("error").hidden = false; return;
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
  left.append(el("h1", null, t("r.title")));
  const metaBox = el("div", "r-meta");
  const line = (label, value) => { if (!value) return; const d = el("div"); d.append(document.createTextNode(`${label}: `), el("strong", null, value)); metaBox.append(d); };
  line(t("r.period"), `${longDate(state.from)} – ${longDate(state.to)}`);
  line(t("r.personName"), $("r-name").value.trim());
  line(t("client"), $("f-client").value);
  const proj = $("f-project");
  line(t("project"), proj.value ? proj.options[proj.selectedIndex].textContent : "");
  if ($("f-billable").checked) line(t("r.selection"), t("r.billableOnly"));
  left.append(metaBox);
  const brand = el("div", "r-brand");
  brand.append(document.querySelector(".brand .mark").cloneNode(true), document.createTextNode("tikr"));
  head.append(left, brand);
  paper.append(head);

  if (!list.length) { paper.append(el("p", "empty", t("r.empty"))); return; }

  // Kennzahlen
  const kpis = el("div", "r-kpis");
  const kpi = (label, value) => { const d = el("div", null, label); d.append(el("b", null, value)); kpis.append(d); };
  kpi(t("r.workTime"), hm(total)); kpi(t("r.decimal"), `${hours(total)} h`); kpi(t("r.workDays"), days.length); kpi(t("r.entryCount"), list.length);
  if (amount > 0) kpi(t("r.amount"), money(amount));
  paper.append(kpis);

  // Projekte
  const byProject = new Map();
  for (const e of list) {
    const k = e.project ? e.project.id || e.project.name : "";
    const g = byProject.get(k) || { name: e.project ? e.project.name : t("noProject"), client: e.project && e.project.client ? e.project.client.name : "",
                                     rate: e.project ? e.project.hourly_rate : null, n: 0, sec: 0, amount: 0 };
    g.n++; g.sec += e.duration_seconds; g.amount += amountOf(e); byProject.set(k, g);
  }
  const groups = [...byProject.values()].sort((a, b) => b.sec - a.sec);
  paper.append(el("h2", null, t("r.projects")));
  if (amount > 0) {
    paper.append(table([t("project"), t("client"), t("r.entryCount"), t("col.time"), t("r.hours"), t("r.rate"), t("r.amount")],
      groups.map((g) => [g.name, g.client, g.n, hm(g.sec), hours(g.sec), g.rate ? money(g.rate) : "", g.amount ? money(g.amount) : ""]),
      [2, 3, 4, 5, 6], [t("total"), "", list.length, hm(total), hours(total), "", money(amount)]));
  } else {
    paper.append(table([t("project"), t("client"), t("r.entryCount"), t("col.time"), t("r.hours")],
      groups.map((g) => [g.name, g.client, g.n, hm(g.sec), hours(g.sec)]), [2, 3, 4], [t("total"), "", list.length, hm(total), hours(total)]));
  }

  // Tage
  if ($("r-days").checked) {
    paper.append(el("h2", null, t("r.dailyOverview")));
    const rows = days.map((d) => {
      const es = list.filter((e) => (e.local_date || e.start.slice(0, 10)) === d);
      const start = es.reduce((a, e) => (e.start < a ? e.start : a), es[0].start);
      const end = es.reduce((a, e) => (e.end > a ? e.end : a), es[0].end);
      const brk = es.reduce((a, e) => a + (e.break_seconds || 0), 0);
      const sec = es.reduce((a, e) => a + e.duration_seconds, 0);
      return [dayLong(d), time(start), time(end), brk ? `${Math.round(brk / 60)} min` : "", hm(sec)];
    });
    paper.append(table([t("col.date"), t("r.start"), t("r.end"), t("col.break"), t("r.workTime")], rows, [3, 4], [t("total"), "", "", "", hm(total)]));
  }

  // Einträge
  if ($("r-entries").checked) {
    paper.append(el("h2", null, t("r.entriesTitle")));
    const rows = list.map((e) => {
      const p = el("span");
      p.append(document.createTextNode(e.project ? e.project.name : "–"));
      if (e.project && e.project.client && !$("f-client").value) p.append(el("span", "client", ` · ${e.project.client.name}`));
      const note = el("span", "r-note", [e.note, (e.tags || []).map((t) => `#${t}`).join(" ")].filter(Boolean).join("  "));
      return [dayLabel(e.local_date || e.start.slice(0, 10)), `${time(e.start)}–${time(e.end)}`,
              e.break_seconds ? `${Math.round(e.break_seconds / 60)} min` : "", hm(e.duration_seconds), p, note];
    });
    paper.append(table([t("col.date"), t("col.time"), t("col.break"), t("col.duration"), t("project"), t("col.note")], rows, [2, 3], [t("total"), "", "", hm(total), "", ""]));
  }

  if ($("r-sign").checked) {
    const s = el("div", "r-sign");
    s.append(el("div", null, t("r.signSelf")), el("div", null, t("r.signClient")));
    paper.append(s);
  }
  paper.append(el("div", "r-foot", t("r.footer", new Date().toLocaleString(locale, { dateStyle: "medium", timeStyle: "short" }))));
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
    const res = await api(`/api/v1/export.csv?${q()}&lang=${lang}`, true);
    const url = URL.createObjectURL(await res.blob());
    const a = el("a");
    a.href = url; a.download = `tikr_${state.from}_${state.to}.csv`;
    document.body.append(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (e) {
    if (e instanceof AuthError) return showLogin(t("login.again"));
    $("error").textContent = t("error.csv", e.message); $("error").hidden = false;
  } finally { btn.disabled = false; }
}

document.addEventListener("DOMContentLoaded", () => {
  applyStatic();
  $("lang").addEventListener("click", (ev) => { const l = ev.target.dataset && ev.target.dataset.lang; if (l) setLang(l); });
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
