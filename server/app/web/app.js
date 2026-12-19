// tikr-Server – Weboberfläche (nur Ansicht). Spricht dieselbe API wie alle anderen Clients,
// das Token bleibt im Browser (sessionStorage bzw. bei „Angemeldet bleiben“ localStorage).
"use strict";

const KEY = "tikr-token";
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
const q = () => `from=${state.from}&to=${state.to}`;

// ------------------------------------------------------------------ Anmeldung

function showLogin(message) {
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
  load();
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
  $("refresh").addEventListener("click", load);
  $("csv").addEventListener("click", downloadCsv);
  // Läuft die Seite offen, jede Minute neu laden (nur sichtbar und angemeldet).
  setInterval(() => { if (state.token && !document.hidden && !$("app").hidden) load(); }, 60_000);

  setRange("this-week");
  const saved = sessionStorage.getItem(KEY) || localStorage.getItem(KEY);
  if (saved) login(saved, !!localStorage.getItem(KEY)); else showLogin();
});
