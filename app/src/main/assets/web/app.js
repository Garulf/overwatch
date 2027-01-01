"use strict";

/* ---------- state ---------- */

const S = {
  state: null,
  view: "library",
  scrollPositions: {},
  tvs: [],
  entries: new Map(),
  nodes: new Map(),
  dependents: new Map(),
  open: new Set(),
  drafts: {},
  notes: {},
  local: {},
  phones: [],
  events: null,
  eventsOpenedAt: 0,
  eventsRetryMs: 0,
  eventsTimer: null,
  offline: false,
  retrying: false,
  unlocking: false,
};

const AVATARS = [
  ["ORBIT", "Orbit", "#0A1430", "#1D4F9A"],
  ["SUN", "Sun", "#2A0F0A", "#A8401A"],
  ["MOUNTAINS", "Mountains", "#08201A", "#2F7A4A"],
  ["LANTERNS", "Lanterns", "#1E0A2A", "#6A2A8A"],
  ["WAVES", "Waves", "#06243A", "#0F6F86"],
  ["AURORA", "Aurora", "#04121C", "#0D4A4F"],
  ["CITY", "City", "#0A0F22", "#3A0F3D"],
  ["EMBER", "Ember", "#1D0B2E", "#6B1F4F"],
];

const LABELS = {
  "steam.apiKey": "Steam Web API key",
  "youtube.channels": "YouTube channels",
  "weather.location": "Weather location",
  "stream.resolution": "Stream resolution",
  "stream.frameRate": "Stream frame rate",
  "stream.bitrateKbps": "Stream bitrate",
  "stream.codec": "Stream video codec",
  "stream.hdr": "Stream in HDR",
  "stream.audio": "Stream audio",
  "stream.pacing": "Stream frame pacing",
};

const STREAM_CLIENT = "moonlight.streamClient";
const WIFI_NOTE = "Sent over your home Wi-Fi without encryption.";
const OPEN_KEY = "ow-open";
const MAX_BACKOFF_MS = 15000;
const EVENTS_RETRY_MIN_MS = 3000;
const EVENTS_RETRY_MAX_MS = 60000;
const EVENTS_STABLE_MS = 60000;

class Stop extends Error {}

const $ = (id) => document.getElementById(id);

function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [key, value] of Object.entries(props || {})) {
    if (value === null || value === undefined || value === false) continue;
    if (key === "class") el.className = value;
    else if (key.startsWith("on")) el.addEventListener(key.slice(2), value);
    else if (key.startsWith(".")) el[key.slice(1)] = value;
    else if (value === true) el.setAttribute(key, "");
    else el.setAttribute(key, value);
  }
  for (const kid of kids.flat(Infinity)) {
    if (kid === null || kid === undefined || kid === false) continue;
    el.append(kid.nodeType ? kid : document.createTextNode(String(kid)));
  }
  return el;
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function remember(key, value, storage = "sessionStorage") {
  try {
    window[storage].setItem(key, value);
  } catch (_) {
    /* storage can be blocked */
  }
}

function recall(key, storage = "sessionStorage") {
  try {
    return window[storage].getItem(key);
  } catch (_) {
    return null;
  }
}

/* ---------- network ---------- */

function tvName() {
  return S.state ? S.state.tv : "the TV";
}

function setOffline(on) {
  $("connecting").hidden = true;
  S.offline = on;
  if (on) {
    cancelPresses();
    renderTargets([]);
  }
  const banner = $("offline");
  banner.hidden = !on;
  banner.textContent = on ? "Lost connection to " + tvName() + ". Retrying..." : "";
}

function goOffline() {
  setOffline(true);
  reconnectLoop();
}

async function call(path, method = "GET", payload, opts = {}) {
  const init = { method, credentials: "same-origin" };
  if (method !== "GET") {
    init.headers = { "X-Overwatch": "1" };
    if (opts.raw) {
      init.body = payload;
      init.headers["Content-Type"] = "text/plain";
    } else {
      init.body = JSON.stringify(payload === undefined ? {} : payload);
      init.headers["Content-Type"] = "application/json";
    }
  }
  let res;
  try {
    res = await fetch(path, init);
  } catch (_) {
    goOffline();
    throw new Stop();
  }
  if (res.status === 401 && path !== "/api/pair") {
    showPairing();
    throw new Stop();
  }
  let data = null;
  if (opts.blob && res.ok) data = await res.blob();
  else {
    try {
      data = await res.json();
    } catch (_) {
      data = null;
    }
  }
  if (res.status === 403 && data && data.error === "locked") whenLocked();
  return { status: res.status, ok: res.ok, data, res };
}

async function quietly(work) {
  try {
    return await work();
  } catch (error) {
    if (error instanceof Stop) return undefined;
    throw error;
  }
}

function errorText(reply) {
  const error = reply.data && reply.data.error;
  if (error === "locked") return "Enter the owner PIN to change this.";
  return error || "Something went wrong.";
}

function stateUrl() {
  return "/api/state" + (S.person ? "?person=" + encodeURIComponent(S.person) : "");
}

async function reconnectLoop() {
  if (S.retrying) return;
  S.retrying = true;
  let wait = 1000;
  for (;;) {
    await sleep(wait);
    try {
      const res = await fetch(stateUrl(), { credentials: "same-origin" });
      if (res.status === 401) {
        S.retrying = false;
        showPairing();
        return;
      }
      if (res.status === 404) S.person = null;
      if (res.ok) {
        S.retrying = false;
        applyState(await res.json());
        connectEvents();
        setOffline(false);
        return;
      }
    } catch (_) {
      /* still offline */
    }
    wait = Math.min(wait * 2, MAX_BACKOFF_MS);
  }
}

async function loadState() {
  const reply = await call(stateUrl());
  if (reply.status === 404 && S.person) {
    S.person = null;
    return loadState();
  }
  if (!reply.ok) {
    goOffline();
    $("offline").textContent = errorText(reply) + " Retrying...";
    return;
  }
  applyState(reply.data);
  return reply.data;
}

async function refetchState() {
  const before = S.state && S.state.editingFor;
  const state = await quietly(loadState);
  if (state && state.editingFor !== before) connectEvents();
  if (state) await quietly(loadPhones);
}

function whenLocked() {
  if (S.unlocking || !S.state) return;
  S.unlocking = true;
  quietly(refetchState).finally(() => {
    S.unlocking = false;
    openPin();
  });
}

/* ---------- live updates ---------- */

function closeEvents() {
  if (S.events) S.events.close();
  S.events = null;
  clearTimeout(S.eventsTimer);
  S.eventsTimer = null;
}

function nextEventsRetry() {
  const stable = S.eventsOpenedAt && Date.now() - S.eventsOpenedAt >= EVENTS_STABLE_MS;
  const wait = stable || !S.eventsRetryMs ? EVENTS_RETRY_MIN_MS : S.eventsRetryMs;
  S.eventsRetryMs = Math.min(wait * 2, EVENTS_RETRY_MAX_MS);
  S.eventsOpenedAt = 0;
  return wait;
}

function connectEvents() {
  closeEvents();
  if (!S.state) return;
  const source = new EventSource("/api/events?person=" + encodeURIComponent(S.state.editingFor));
  S.events = source;
  source.addEventListener("state", (event) => {
    let data;
    try {
      data = JSON.parse(event.data);
    } catch (_) {
      return;
    }
    if (source !== S.events || !S.state) return;
    renderTargets(data.tvs || []);
    if (data.active && data.active !== S.state.active) {
      clearRemote();
      quietly(refetchState);
      return;
    }
    applyValues(data.values || {});
  });
  source.onopen = () => {
    S.eventsOpenedAt = Date.now();
    if (!S.offline) return;
    setOffline(false);
    quietly(refetchState);
  };
  source.onerror = () => {
    if (S.events !== source) return;
    closeEvents();
    setOffline(true);
    S.eventsTimer = setTimeout(() => {
      S.eventsTimer = null;
      reconnectLoop();
    }, nextEventsRetry());
  };
}

function applyValues(values) {
  for (const [id, value] of Object.entries(values)) {
    const entry = S.entries.get(id);
    if (!entry) continue;
    entry.value = value;
    refreshEntry(id);
  }
}

/* ---------- pairing ---------- */

function showPairing(message) {
  $("sheet").close();
  clearRemote();
  renderTargets([]);
  closeEvents();
  $("app").hidden = true;
  $("pairing").hidden = false;
  setOffline(false);
  S.state = null;
  document.title = "Pair your TV · Overwatch";
  $("pair-message").textContent = message || "";
  $("pair-message").className = "message error";
  const input = $("pair-code");
  input.value = "";
  input.removeAttribute("aria-invalid");
  input.focus();
}

function codeError(input, message, text) {
  message.className = "message error";
  message.textContent = text;
  input.setAttribute("aria-invalid", "true");
  input.focus();
  input.select();
}

async function submitPairing() {
  if ($("pair-submit").disabled) return;
  const input = $("pair-code");
  const message = $("pair-message");
  const code = input.value.trim();
  if (!/^\d{6}$/.test(code)) {
    return codeError(input, message, "Enter all six digits shown on the TV.");
  }
  $("pair-submit").disabled = true;
  message.className = "message";
  message.textContent = "Pairing...";
  const reply = await quietly(() => call("/api/pair", "POST", { code }));
  $("pair-submit").disabled = false;
  if (!reply) {
    message.textContent = "";
    return;
  }
  if (!reply.ok) return codeError(input, message, errorText(reply));
  input.value = "";
  if (hashCode()) history.replaceState(null, "", location.pathname);
  await start();
}

function hashCode() {
  const found = /^#(\d{6})$/.exec(location.hash);
  return found ? found[1] : null;
}

/* ---------- unlocking ---------- */

function openPin() {
  if (!S.state?.ownerHasPin || $("sheet").open) return;
  $("pin-input").value = "";
  $("pin-input").removeAttribute("aria-invalid");
  $("pin-message").textContent = "";
  $("sheet").showModal();
}

async function submitPin() {
  const input = $("pin-input");
  const message = $("pin-message");
  if ($("pin-submit").disabled) return;
  const pin = input.value.trim();
  if (!pin) return codeError(input, message, "Enter the owner PIN.");
  $("pin-submit").disabled = true;
  message.className = "message";
  message.textContent = "Unlocking...";
  const reply = await quietly(() => call("/api/unlock", "POST", { pin }));
  $("pin-submit").disabled = false;
  if (!reply || !reply.ok) {
    if ($("sheet").open) codeError(input, message, reply ? errorText(reply) : "Check your connection and try again.");
    return;
  }
  $("sheet").close();
  await refetchState();
}

async function toggleLock() {
  if (!S.state) return;
  if (!S.state.unlocked) return openPin();
  await quietly(() => call("/api/lock", "POST"));
  await refetchState();
}

function lockIcon(unlocked) {
  const icon = h("span", { "aria-hidden": "true" });
  icon.innerHTML = unlocked
    ? '<svg viewBox="0 0 24 24"><rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 7.5-2"/></svg>'
    : '<svg viewBox="0 0 24 24"><rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/></svg>';
  return icon;
}

/* ---------- page chrome ---------- */

function renderViewer() {
  const { active, people } = S.state;
  const profiles = S.entries.get("profiles.list")?.value;
  const isActive = (person) => person.id === active;
  const profile = profiles?.find(isActive) || people.find(isActive);
  $("app").dataset.accent = profile?.accent || "BLUE";
  $("watching").textContent = profile?.name || "";
  if (profile) $("viewer").replaceChildren(avatarCircle(profile), $("watching"));
  $("viewer").hidden = S.view === "settings" || !profile;
}

function renderHeader(state) {
  $("tv-name").textContent = state.tv;
  if ($("tv-target").options.length) $("tv-target").options[0].textContent = state.tv;
  const select = $("editing-for");
  select.replaceChildren(
    ...state.people.map((person) =>
      h("option", { value: person.id }, person.name + (person.id === state.active ? " (on the TV)" : "")),
    ),
  );
  select.value = state.editingFor;
  const lock = $("lock-button");
  renderView();
  lock.className = "lock" + (state.unlocked ? " open" : "");
  lock.replaceChildren(lockIcon(state.unlocked), state.unlocked ? "Unlocked" : "Locked");
  lock.setAttribute("aria-label", state.unlocked ? "Unlocked. Tap to lock." : "Locked. Tap to unlock.");
}

function openedFromHash() {
  const found = /open=([\w,]+)/.exec(location.hash);
  return found ? found[1].split(",") : [];
}

function loadOpenSet(state) {
  const asked = openedFromHash();
  if (asked.includes("all")) return new Set(state.categories.map((cat) => cat.id));
  if (asked.length) return new Set(asked);
  const saved = recall(OPEN_KEY);
  if (saved !== null) return new Set(saved.split(",").filter(Boolean));
  return new Set(state.categories.slice(0, 1).map((cat) => cat.id));
}

function signature(state) {
  return state.categories.map((cat) => cat.id + ":" + cat.entries.map((entry) => entry.id + entry.kind).join(",")).join("|");
}

function applyState(state) {
  if (S.state && S.state.active !== state.active) clearRemote();

  const first = S.state === null;
  if (first) S.view = openedFromHash().length || location.hash === "#settings" ? "settings" :
    location.hash === "#remote" ? "remote" : "library";
  const previous = S.signature;
  S.state = state;
  if (first || S.open.size === 0) S.open = loadOpenSet(state);
  $("connecting").hidden = true;
  $("pairing").hidden = true;
  $("app").hidden = false;
  S.entries.clear();
  S.dependents.clear();
  for (const cat of state.categories) {
    for (const entry of cat.entries) {
      S.entries.set(entry.id, entry);
      const parent = entry.autoId || (isStreamOption(entry) ? STREAM_CLIENT : null);
      if (parent) S.dependents.set(parent, (S.dependents.get(parent) || []).concat(entry.id));
    }
  }
  renderHeader(state);
  S.signature = signature(state);
  if (S.signature !== previous || first) buildCategories(state);
  else refreshAll();
  updateChrome();
}

const categoryIcons = {
  profiles: "M15 20a7 7 0 0 0-14 0M12 8a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM16 4a4 4 0 0 1 0 8m1 2a7 7 0 0 1 6 6",
  home_rows: "M3 4h18v6H3ZM3 15h8v5H3Zm12 0h6v5h-6Z",
  integrations: "m10 13 4-4m-6 1-3 3a5 5 0 0 0 7 7l3-3m1-3 3-3a5 5 0 0 0-7-7L9 7",
  display: "M2 4h20v13H2ZM8 21h8m-4 0v-4",
  appearance: "M12 22a10 10 0 1 1 10-10c0 3-2 4-4 4h-3a2 2 0 0 0-2 3c1 2 0 3-1 3ZM7 10h.2M12 7h.2M17 10h.2",
  notifications: "M5 10a7 7 0 0 1 14 0c0 4 2 6 2 7H3c0-1 2-3 2-7Zm5 10q2 3 4 0",
  backup: "M3 11a9 9 0 1 1 2 7M3 5v6h6m3-4v6l3 2",
  device: "M6 2h12v20H6Zm5 16h2",
  system: "M3 7h4m5 0h9M3 17h9m5 0h4M12 7a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0Zm5 10a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0Z",
  about: "M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0ZM12 8h.1M11 12h1v5h1",
};

function buildCategories(state) {
  S.nodes.clear();
  $("category-nav").replaceChildren(...state.categories.map((cat) => {
    const icon = h("span", { "aria-hidden": "true" });
    const path = categoryIcons[cat.id] || categoryIcons.system;
    icon.innerHTML = `<svg viewBox="0 0 24 24"><path d="${path}"/></svg>`;
    return h("button", {
      type: "button", id: "nav-" + cat.id, "aria-controls": "cat-" + cat.id,
      onclick: () => openCategory(cat.id),
    }, icon, cat.label, lockIcon(false));
  }));
  $("category-panels").replaceChildren(...state.categories.map(buildCategory));
}

function buildCategory(cat) {
  const note = h(
    "div",
    { class: "lock-note", hidden: true },
    lockIcon(false),
    h("span", null, "Use the owner PIN to make changes."),
    h("button", { class: "btn small", type: "button", onclick: openPin }, "Unlock"),
  );
  const nodes = cat.entries.map((entry) => {
    const node = h("div", { class: "entry", "data-id": entry.id });
    S.nodes.set(entry.id, node);
    fill(node, S.entries.get(entry.id));
    return node;
  });
  const extra = cat.id === "device" ? h("div", { class: "entry", id: "phones" }) : null;
  return h("section", { class: "cat", id: "cat-" + cat.id, "aria-labelledby": "heading-" + cat.id },
    h("h3", { id: "heading-" + cat.id }, cat.label), note, nodes, extra);
}

function openCategory(id) {
  S.open = new Set([id]);
  remember(OPEN_KEY, id);
  $("settings-query").value = "";
  filterSettings();
  $("nav-" + id).scrollIntoView({ block: "nearest", inline: "nearest" });
  window.scrollTo(0, 0);
}

function filterSettings() {
  if (!S.state) return;
  const terms = $("settings-query").value.trim().toLowerCase().split(/\s+/).filter(Boolean);
  const { categories, ownerHasPin, unlocked } = S.state;
  const selected = categories.some((cat) => S.open.has(cat.id)) ? S.open : new Set([categories[0]?.id]);
  let count = 0;
  for (const cat of categories) {
    const section = $("cat-" + cat.id);
    const nav = $("nav-" + cat.id);
    const matches = (label) => {
      const text = (cat.label + " " + label).toLowerCase();
      return terms.every((term) => text.includes(term));
    };
    const results = new Set();
    for (const entry of cat.entries) {
      if (matches(labelOf(entry) + " " + (entry.subtitle || ""))) {
        results.add(entry.id);
        if (entry.autoId) results.add(entry.autoId);
      }
    }
    let found = 0;
    let locked = false;
    let visibleLock = false;
    for (const entry of cat.entries) {
      const node = S.nodes.get(entry.id);
      const match = results.has(entry.id);
      node.toggleAttribute("data-filtered", !match);
      const needsPin = ownerHasPin && !unlocked && entry.readOnly;
      if (needsPin) locked = true;
      if (match && !node.hidden) {
        found++;
        if (needsPin) visibleLock = true;
      }
    }
    if (cat.id === "device") {
      $("phones").hidden = !matches("Phones with access");
      if (!$("phones").hidden) found++;
    }
    section.hidden = terms.length ? !found : !selected.has(cat.id);
    nav.setAttribute("aria-pressed", String(!terms.length && !section.hidden));
    nav.lastElementChild.hidden = !locked || !section.hidden;
    section.querySelector(".lock-note").hidden = !visibleLock;
    count += found;
  }
  $("settings-matches").textContent = !terms.length ? "" : count === 0 ? "No matching settings. Try another search."
    : count === 1 ? "1 matching setting" : count + " matching settings";
}

function updateChrome() {
  filterSettings();
  renderPhones();
}

function refreshAll() {
  for (const id of S.entries.keys()) refreshEntry(id);
}

/* ---------- entries ---------- */

function isEditing(node) {
  const active = document.activeElement;
  return Boolean(active && node.contains(active) && active.matches("input, select"));
}

function refreshEntry(id) {
  const node = S.nodes.get(id);
  const entry = S.entries.get(id);
  if (!node || !entry) return;
  if (id === "profiles.list" && S.state) renderViewer();
  if (isEditing(node)) {
    node.dataset.stale = "1";
  } else {
    fill(node, entry);
  }
  for (const dependent of S.dependents.get(id) || []) {
    const other = S.nodes.get(dependent);
    if (other && !isEditing(other)) fill(other, S.entries.get(dependent));
  }
  if (id === STREAM_CLIENT && $("settings-query").value) filterSettings();
}

function settleStale(event) {
  const node = event.target.closest && event.target.closest(".entry");
  if (!node || !node.dataset.stale) return;
  if (node.contains(event.relatedTarget)) return;
  setTimeout(() => {
    if (isEditing(node) || !node.dataset.stale) return;
    delete node.dataset.stale;
    const entry = S.entries.get(node.dataset.id);
    if (entry) fill(node, entry);
  }, 300);
}

function replaceEntry(entry) {
  const old = S.entries.get(entry.id);
  if (!old) return;
  Object.assign(old, entry);
  refreshEntry(entry.id);
}

function isStreamOption(entry) {
  return entry.id.startsWith("stream.");
}

function overwatchStreams() {
  const client = S.entries.get(STREAM_CLIENT);
  return Boolean(client && client.value === "OVERWATCH");
}

function fill(node, entry) {
  node.hidden = isStreamOption(entry) && !overwatchStreams();
  node.className = "entry kind-" + entry.kind + (entry.readOnly ? " readonly" : "");
  const render = renderers[entry.kind];
  const parts = render ? render(entry) : head(entry);
  node.replaceChildren(...[parts, messageEl(entry.id)].flat(Infinity).filter(Boolean));
  tickExpiry();
}

function labelOf(entry) {
  return LABELS[entry.id] || entry.label;
}

function personName() {
  const state = S.state;
  const person = state.people.find((one) => one.id === state.editingFor);
  return person ? person.name : "";
}

function head(entry, control) {
  const labelLine = h("div", { class: "label" }, labelOf(entry));
  if (entry.readOnly && S.state.ownerHasPin) labelLine.append(" ", h("span", { class: "pill" }, "Locked"));
  if (entry.scope === "person") labelLine.append(" ", h("span", { class: "pill" }, "For " + personName()));
  return h(
    "div",
    { class: "entry-top" },
    h("div", { class: "entry-text" }, labelLine, entry.subtitle ? h("div", { class: "sub" }, entry.subtitle) : null),
    control ? h("div", { class: "entry-ctl" }, control) : null,
  );
}

function statusLine(...parts) {
  return h("div", { class: "status-line" }, parts);
}

/* ---------- messages ---------- */

function messageEl(id) {
  const note = S.notes[id];
  return h("p", { class: "message" + (note ? " " + note.kind : ""), role: "status", "data-message": id }, note ? note.text : "");
}

function setNote(id, text, kind) {
  if (text) S.notes[id] = { text, kind };
  else delete S.notes[id];
  const node = S.nodes.get(id);
  const el = node && node.querySelector("[data-message]");
  if (el) {
    el.className = "message" + (text ? " " + kind : "");
    el.textContent = text || "";
  }
  if (text && kind === "ok") {
    setTimeout(() => {
      if (S.notes[id] && S.notes[id].text === text) setNote(id, "");
    }, 5000);
  }
}

let toastTimer = null;
function toast(text) {
  const el = $("toast");
  el.textContent = text;
  el.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove("show"), 2500);
}

/* ---------- writing ---------- */

async function send(path, entry, extra) {
  const reply = await quietly(() => call(path, "POST", Object.assign({ id: entry.id, person: S.state.editingFor }, extra)));
  if (!reply) return { ok: false, quiet: true };
  if (reply.status === 200) return { ok: true, data: reply.data };
  if (reply.status === 409) {
    if (reply.data && reply.data.entry) {
      replaceEntry(reply.data.entry);
      setNote(entry.id, "That changed on the TV. Showing the latest.", "error");
    } else {
      S.person = null;
      await refetchState();
      connectEvents();
    }
    return { ok: false, stale: true };
  }
  return { ok: false, error: errorText(reply) };
}

async function write(entry, value, onSaved) {
  const result = await send("/api/set", entry, { value });
  if (result.ok) {
    if (onSaved) onSaved();
    const active = document.activeElement;
    const node = S.nodes.get(entry.id);
    if (active && node && node.contains(active)) active.blur();
    refreshEntry(entry.id);
    setNote(entry.id, "");
  } else {
    if (!result.quiet && !result.stale) setNote(entry.id, result.error, "error");
    refreshEntry(entry.id);
  }
  return result.ok;
}

async function act(entry, action, args) {
  const result = await send("/api/action", entry, { action, args: args || {} });
  if (!result.ok && !result.quiet && !result.stale) setNote(entry.id, result.error, "error");
  if (result.ok) setNote(entry.id, "");
  return result;
}

function resultOf(result) {
  return result.data ? result.data.result : null;
}

function button(label, onclick, opts = {}) {
  const el = h("button", {
    class: "btn" + (opts.primary ? " primary" : "") + (opts.danger ? " danger" : "") + (opts.small ? " small" : ""),
    type: "button",
    disabled: Boolean(opts.disabled),
    "aria-label": opts.aria,
  }, label);
  let armed = null;
  el.addEventListener("click", async () => {
    if (opts.confirm && !armed) {
      el.textContent = opts.confirm;
      el.classList.add("armed");
      armed = setTimeout(() => {
        armed = null;
        el.textContent = label;
        el.classList.remove("armed");
      }, 4000);
      return;
    }
    clearTimeout(armed);
    armed = null;
    el.disabled = true;
    try {
      await onclick(el);
    } finally {
      el.disabled = Boolean(opts.disabled);
      if (!armed) {
        el.textContent = label;
        el.classList.remove("armed");
      }
    }
  });
  return el;
}

function actionButton(entry, label, action, args, opts = {}) {
  return button(
    label,
    async () => {
      const result = await act(entry, action, typeof args === "function" ? args() : args);
      if (result.ok && opts.after) opts.after(resultOf(result));
    },
    Object.assign({ disabled: entry.readOnly }, opts),
  );
}

function switchButton(on, label, disabled, onToggle) {
  const el = h("button", { class: "switch", type: "button", role: "switch", "aria-checked": String(on), "aria-label": label, disabled });
  el.addEventListener("click", () => {
    const next = el.getAttribute("aria-checked") !== "true";
    el.setAttribute("aria-checked", String(next));
    onToggle(next);
  });
  return el;
}

function draftInput(entry, key, props, onDraft) {
  const slot = entry.id + ":" + key;
  const input = h("input", Object.assign({ type: "text", autocomplete: "off", autocapitalize: "off", spellcheck: "false" }, props));
  if (S.drafts[slot] !== undefined) input.value = S.drafts[slot];
  input.addEventListener("input", () => {
    S.drafts[slot] = input.value;
    if (onDraft) onDraft(input);
  });
  input.dataset.slot = slot;
  return input;
}

function clearDraft(entry, key) {
  delete S.drafts[entry.id + ":" + key];
}

function form(onsubmit, ...kids) {
  return h("form", { class: "field-row", onsubmit: (event) => { event.preventDefault(); onsubmit(); } }, kids);
}

/* ---------- renderers ---------- */

const renderers = {};

renderers.toggle = function (entry) {
  const value = entry.value;
  const isObject = value !== null && typeof value === "object";
  const key = isObject && "value" in value ? "value" : "enabled";
  const unavailable = value === null || value === undefined;
  const on = unavailable ? false : isObject ? Boolean(value[key]) : Boolean(value);
  const unsupported = isObject && value.unsupported === true;
  const usable = !unsupported && (!isObject || key !== "value" || value.enabled !== false);
  const control = switchButton(on, labelOf(entry), entry.readOnly || unavailable || !usable, (next) =>
    write(entry, next, () => {
      if (isObject) entry.value = Object.assign({}, entry.value, { [key]: next });
      else entry.value = next;
    }),
  );
  const notes = [];
  if (unavailable) notes.push("The status bar is not available on this TV.");
  else if (unsupported) notes.push("This TV can't play 10-bit video with the chosen codec.");
  else if (!usable) notes.push("Turn on UI sounds first.");
  else if (isObject && value.needsStatusBar) notes.push("The status bar is off. Turn on Show over other apps in Display.");
  return [head(entry, control), notes.map((text) => h("div", { class: "sub" }, text))];
};

renderers.choice = function (entry) {
  const options = entry.options || [];
  const current = entry.value === null || entry.value === undefined ? "" : String(entry.value);
  const choose = (value) => write(entry, value, () => { entry.value = value; });
  let control;
  const roomy = options.length <= 3 && options.reduce((sum, option) => sum + option.label.length, 0) <= 24;
  if (roomy) {
    control = h(
      "div",
      { class: "seg", role: "radiogroup", "aria-label": labelOf(entry) },
      options.map((option) => {
        const el = h("button", {
          type: "button",
          role: "radio",
          "aria-checked": String(option.value === current),
          disabled: entry.readOnly,
        }, option.label);
        el.addEventListener("click", () => {
          if (option.value !== current) choose(option.value);
        });
        return el;
      }),
    );
  } else {
    control = h("select", { "aria-label": labelOf(entry), disabled: entry.readOnly, onchange: (event) => choose(event.target.value) },
      options.map((option) => h("option", { value: option.value, selected: option.value === current }, option.label)));
  }
  return [head(entry), control];
};

renderers.slider = function (entry) {
  const value = typeof entry.value === "number" ? entry.value : null;
  const auto = entry.autoId ? S.entries.get(entry.autoId) : null;
  const automatic = Boolean(auto && auto.value === true);
  const output = h("output", null, value === null ? "" : value + "%");
  const range = h("input", {
    type: "range",
    min: entry.min,
    max: entry.max,
    step: entry.step,
    "aria-label": labelOf(entry),
    disabled: entry.readOnly || automatic || value === null,
  });
  if (value !== null) range.value = value;
  range.addEventListener("input", () => { output.textContent = range.value + "%"; });
  range.addEventListener("change", () => {
    const next = Number(range.value);
    write(entry, next, () => { entry.value = next; });
  });
  return [
    head(entry),
    h("div", { class: "slider" }, range, output),
    automatic ? h("div", { class: "sub" }, "Set automatically. Turn off the automatic option above to choose a value.") : null,
    value === null ? h("div", { class: "sub" }, "The status bar is not available on this TV.") : null,
  ];
};

renderers.text = function (entry) {
  const saved = typeof entry.value === "string" ? entry.value : "";
  if (entry.readOnly) return [head(entry), statusLine(h("strong", null, saved || "Not set"))];
  const save = button("Save", async () => {
    const next = input.value.trim();
    const ok = await write(entry, next, () => { entry.value = next; });
    if (ok) {
      clearDraft(entry, "text");
      setNote(entry.id, "Saved.", "ok");
    }
  }, { primary: true });
  const input = draftInput(entry, "text", { placeholder: entry.placeholder || "", "aria-label": labelOf(entry) }, (el) => {
    save.disabled = el.value.trim() === saved;
  });
  if (S.drafts[entry.id + ":text"] === undefined) input.value = saved;
  save.disabled = input.value.trim() === saved;
  return [head(entry), form(() => !save.disabled && save.click(), input, save)];
};

const SECRET_FIELDS = {
  "homeAssistant.connection": [
    { name: "address", label: "Home Assistant server URL including protocol and port", secret: false },
    { name: "token", label: "Long-lived access token from your Home Assistant profile under Security", secret: true },
  ],
  "youtube.client": [
    { name: "clientId", label: "OAuth client ID", secret: false },
    { name: "clientSecret", label: "OAuth client secret", secret: true },
  ],
};

function secretStatus(entry) {
  const value = entry.value || {};
  if (!value.set) return "Not set";
  return value.rejected ? "Set, but the service rejected it" : "Set";
}

renderers.secret = function (entry) {
  const parts = [head(entry), statusLine("Status: ", h("strong", null, secretStatus(entry)))];
  if (entry.readOnly) return parts;
  const fields = SECRET_FIELDS[entry.id] || [{ name: "value", label: "Paste the new value", secret: true }];
  const inputs = fields.map((field) => {
    const input = draftInput(entry, field.name, {
      type: field.secret ? "password" : "text",
      autocomplete: field.secret ? "new-password" : "off",
      "aria-label": field.label,
      placeholder: field.label,
    });
    return h("label", { class: "field-stack" }, fields.length > 1 ? field.label : null, input);
  });
  const readAll = () => [...document.querySelectorAll('[data-id="' + entry.id + '"] input')].map((el) => el.value.trim());
  const save = button("Save", async () => {
    const values = readAll();
    if (values.some((text) => !text)) return setNote(entry.id, "Fill in every field.", "error");
    const wire = fields.length > 1 ? Object.fromEntries(fields.map((field, index) => [field.name, values[index]])) : values[0];
    const ok = await write(entry, wire, () => {
      fields.forEach((field) => clearDraft(entry, field.name));
      entry.value = Object.assign({}, entry.value, { set: true, rejected: false });
    });
    if (ok) setNote(entry.id, "Saved.", "ok");
  }, { primary: true });
  const buttons = [save];
  if (entry.actions.includes("clear") && entry.value && entry.value.set) {
    buttons.push(actionButton(entry, "Remove", "clear", {}, { danger: true, confirm: "Tap again to remove" }));
  }
  return [
    parts,
    h("div", { class: "field-stack" }, inputs),
    h("div", { class: "btn-row" }, buttons),
    h("div", { class: "note" }, WIFI_NOTE),
  ];
};

renderers.info = function (entry) {
  const text = typeof entry.value === "string" ? entry.value : "";
  return [head(entry), text ? statusLine(text) : null];
};

renderers.ontv = function (entry) {
  const value = entry.value || {};
  const state = typeof value.granted === "boolean" ? statusLine(value.granted ? "Allowed" : "Not allowed") : null;
  const open = actionButton(entry, "Open on TV", "open", {}, { disabled: entry.readOnly });
  return [head(entry, open), state];
};

/* list renderers */

const lists = {};

function rowsOrEmpty(items, empty, build) {
  return items.length ? h("div", { class: "rows" }, items.map(build)) : h("div", { class: "empty" }, empty);
}

lists["statusBar.visibility"] = function (entry) {
  const items = Array.isArray(entry.value) ? entry.value : [];
  return rowsOrEmpty(items, "The status bar is not available on this TV.", (item) => {
    const select = h("select", {
      "aria-label": item.label,
      disabled: entry.readOnly,
      onchange: async (event) => {
        const mode = event.target.value;
        const result = await act(entry, "set", { item: item.item, mode });
        if (result.ok) item.mode = mode;
        else refreshEntry(entry.id);
      },
    }, item.modes.map((mode) => h("option", { value: mode.value, selected: mode.value === item.mode }, mode.label)));
    select.className = "row-select";
    return h("div", { class: "row" }, h("div", { class: "row-text" }, item.label), select);
  });
};

function orderList(entry, emptyText) {
  const items = Array.isArray(entry.value) ? entry.value : [];
  return rowsOrEmpty(items, emptyText, (item, index) => {
    const move = async (to) => {
      const result = await act(entry, "move", { id: item.id, to });
      if (result.ok) {
        const next = items.slice();
        next.splice(to, 0, next.splice(index, 1)[0]);
        entry.value = next;
        refreshEntry(entry.id);
      }
    };
    return h(
      "div",
      { class: "row" },
      h("div", { class: "row-text" }, item.label),
      h(
        "div",
        { class: "arrows" },
        button("Up", () => move(index - 1), { disabled: entry.readOnly || index === 0, aria: "Move " + item.label + " up" }),
        button("Down", () => move(index + 1), { disabled: entry.readOnly || index === items.length - 1, aria: "Move " + item.label + " down" }),
      ),
    );
  });
}

lists["statusBar.systemOrder"] = (entry) => orderList(entry, "The status bar is not available on this TV.");
lists["statusBar.indicatorOrder"] = (entry) => orderList(entry, "No active indicators");

const INDICATOR_FIELDS = [
  ["hideOnMedia", "Hide during media and games"],
  ["showChanges", "Show changes"],
  ["showTitle", "Show title"],
];

lists["statusBar.indicators"] = function (entry) {
  const items = Array.isArray(entry.value) ? entry.value : [];
  return rowsOrEmpty(items, "No active indicators", (item) =>
    h(
      "div",
      { class: "row-wrap" },
      h("div", { class: "toggle-line" }, h("strong", null, item.title), actionButton(entry, "Reset", "reset", { id: item.id }, { small: true })),
      INDICATOR_FIELDS.map(([field, label]) =>
        h(
          "div",
          { class: "toggle-line" },
          h("span", null, label),
          switchButton(Boolean(item[field]), label + ", " + item.title, entry.readOnly, async (next) => {
            const result = await act(entry, "set", { id: item.id, field, value: next });
            if (result.ok) item[field] = next;
            else refreshEntry(entry.id);
          }),
        ),
      ),
    ),
  );
};

lists["statusBar.excluded"] = function (entry) {
  const items = Array.isArray(entry.value) ? entry.value : [];
  return rowsOrEmpty(items, "No apps to list yet.", (item) =>
    h(
      "div",
      { class: "row" },
      h("div", { class: "row-text" }, item.label),
      switchButton(Boolean(item.hidden), "Hide in " + item.label, entry.readOnly, async (next) => {
        const result = await act(entry, "set", { package: item.package, hidden: next });
        if (result.ok) item.hidden = next;
        else refreshEntry(entry.id);
      }),
    ),
  );
};

lists["homeRows.hidden"] = function (entry) {
  const items = Array.isArray(entry.value) ? entry.value : [];
  return rowsOrEmpty(items, "No hidden apps", (item) =>
    h(
      "div",
      { class: "row" },
      h("div", { class: "row-text" }, item.label, h("div", { class: "row-sub" }, item.package)),
      actionButton(entry, "Show again", "unhide", { package: item.package }, { small: true }),
    ),
  );
};

lists["youtube.channels"] = function (entry) {
  const items = Array.isArray(entry.value) ? entry.value : [];
  const rows = rowsOrEmpty(items, "No channels yet", (item) =>
    h(
      "div",
      { class: "row" },
      h("div", { class: "row-text" }, item.title, h("div", { class: "row-sub" }, item.id)),
      item.synced
        ? h("span", { class: "pill" }, "Subscribed on YouTube")
        : actionButton(entry, "Remove", "remove", { id: item.id }, { small: true, danger: true, confirm: "Tap again" }),
    ),
  );
  const parts = [rows];
  if (items.some((item) => item.synced)) {
    parts.push(h("div", { class: "note" }, "Subscribed channels come from the profile's YouTube subscriptions. Unsubscribe on YouTube and they leave the list at the next sync."));
  }
  if (!entry.readOnly) {
    const add = button("Add", async () => {
      const text = input.value.trim();
      if (!text) return;
      const result = await act(entry, "add", { text });
      if (result.ok) {
        clearDraft(entry, "add");
        input.value = "";
        setNote(entry.id, "Added.", "ok");
      }
    }, { primary: true });
    const input = draftInput(entry, "add", { placeholder: "Channel ID or link", "aria-label": "Channel ID or link" });
    parts.push(form(() => add.click(), input, add));
    parts.push(h("div", { class: "note" }, "Handles like @name can't be looked up on the TV. Use the channel ID instead."));
    parts.push(h("div", { class: "btn-row" }, actionButton(entry, "Refresh", "refresh")));
  }
  return parts;
};

/* people */

function avatarFor(art) {
  return AVATARS.find((one) => one[0] === art) || AVATARS[0];
}

function avatarCircle(person) {
  const art = avatarFor(person.avatar);
  const el = h("div", { class: "avatar", "aria-hidden": "true" }, (person.name || "?").slice(0, 1).toUpperCase());
  el.style.background = "linear-gradient(160deg, " + art[2] + ", " + art[3] + ")";
  return el;
}

function personSub(person) {
  const bits = [];
  if (person.active) bits.push("On the TV now");
  bits.push(person.hasPin ? "PIN set" : "No PIN");
  bits.push("Plex: " + (person.plexUser || "Not linked"));
  return bits.join(" · ");
}

function personTools(entry, person) {
  const local = S.local[entry.id];
  const tools = [];
  const readOnly = entry.readOnly;

  const nameSave = button("Save name", async () => {
    const result = await act(entry, "rename", { id: person.id, name: nameInput.value.trim() });
    if (result.ok) clearDraft(entry, "name-" + person.id);
  }, { disabled: readOnly });
  const nameInput = draftInput(entry, "name-" + person.id, { "aria-label": "Name", placeholder: "Name" });
  if (S.drafts[entry.id + ":name-" + person.id] === undefined) nameInput.value = person.name;
  tools.push(h("div", { class: "field-stack" }, h("div", { class: "note" }, "Name"), form(() => nameSave.click(), nameInput, nameSave)));

  tools.push(
    h(
      "div",
      { class: "field-stack" },
      h("div", { class: "note" }, "Avatar"),
      h(
        "div",
        { class: "avatar-pick", role: "radiogroup", "aria-label": "Avatar" },
        AVATARS.map(([art, label, top, bottom]) => {
          const el = h("button", { type: "button", role: "radio", "aria-checked": String(person.avatar === art), "aria-label": label, disabled: readOnly });
          el.style.background = "linear-gradient(160deg, " + top + ", " + bottom + ")";
          el.addEventListener("click", () => act(entry, "avatar", { id: person.id, art }));
          return el;
        }),
      ),
    ),
  );

  const accent = S.entries.get("appearance.accent");
  if (accent && accent.options) {
    tools.push(
      h(
        "div",
        { class: "field-stack" },
        h("div", { class: "note" }, "Accent color"),
        h("select", { "aria-label": "Accent color", disabled: readOnly, onchange: (event) => act(entry, "accent", { id: person.id, color: event.target.value }) },
          accent.options.map((option) => h("option", { value: option.value, selected: option.value === person.accent }, option.label))),
      ),
    );
  }

  const pinSave = button(person.hasPin ? "Change PIN" : "Set PIN", async () => {
    const result = await act(entry, "setPin", { id: person.id, pin: pinInput.value.trim() });
    if (result.ok) {
      clearDraft(entry, "pin-" + person.id);
      setNote(entry.id, "PIN saved.", "ok");
    }
  }, { disabled: readOnly });
  const pinInput = draftInput(entry, "pin-" + person.id, {
    type: "password",
    inputmode: "numeric",
    maxlength: "4",
    autocomplete: "new-password",
    placeholder: "Choose a 4-digit PIN",
    "aria-label": "New PIN",
  });
  const pinRow = [form(() => pinSave.click(), pinInput, pinSave), h("div", { class: "note" }, WIFI_NOTE)];
  if (person.hasPin) pinRow.push(h("div", { class: "btn-row" }, actionButton(entry, "Remove PIN", "removePin", { id: person.id }, { danger: true, confirm: "Tap again to remove" })));
  tools.push(h("div", { class: "field-stack" }, h("div", { class: "note" }, "PIN"), pinRow));

  tools.push(plexTools(entry, person, local));

  if (person.id !== "owner") {
    tools.push(h("div", { class: "btn-row" }, actionButton(entry, "Remove " + person.name, "remove", { id: person.id }, { danger: true, confirm: "Tap again to remove" })));
    tools.push(h("div", { class: "note" }, "Their shelf, pins and links on this TV are deleted. Their accounts in other apps are untouched."));
  }
  return h("div", { class: "person-tools" }, tools);
}

function plexTools(entry, person, local) {
  const parts = [h("div", { class: "note" }, "Plex user")];
  const users = local && local.plexFor === person.id ? local.plexUsers : null;
  const linked = person.plexUser && person.plexUser !== "Not linked";
  if (linked) parts.push(h("div", { class: "btn-row" }, actionButton(entry, "Unlink " + person.plexUser, "unlinkPlex", { id: person.id })));
  const find = actionButton(entry, linked ? "Choose another" : "Link a Plex user", "plexUsers", {}, {
    after: (list) => {
      S.local[entry.id] = Object.assign({}, S.local[entry.id], { plexFor: person.id, plexUsers: list || [] });
      refreshEntry(entry.id);
    },
  });
  parts.push(h("div", { class: "btn-row" }, find));
  if (users) {
    parts.push(users.length ? h("div", { class: "rows" }, users.map((user) => plexUserRow(entry, person, user))) : h("div", { class: "empty" }, "No Plex Home users on this account."));
  }
  return h("div", { class: "field-stack" }, parts);
}

function plexUserRow(entry, person, user) {
  const pin = user.protected ? h("input", { type: "password", inputmode: "numeric", autocomplete: "off", placeholder: "Plex PIN", "aria-label": "Plex PIN for " + user.title }) : null;
  const link = actionButton(entry, "Link", "linkPlex", () => ({ id: person.id, userId: user.id, pin: pin ? pin.value.trim() : undefined }), {
    small: true,
    primary: true,
    after: () => {
      S.local[entry.id] = Object.assign({}, S.local[entry.id], { plexUsers: null });
      refreshEntry(entry.id);
    },
  });
  return h("div", { class: "row" }, h("div", { class: "row-text" }, user.title, user.admin ? h("div", { class: "row-sub" }, "Account owner") : null), pin, link);
}

lists["profiles.list"] = function (entry) {
  const people = Array.isArray(entry.value) ? entry.value : [];
  const local = S.local[entry.id] || {};
  const rows = people.map((person) => {
    const open = local.open === person.id;
    const toggle = button(open ? "Done" : "Edit", () => {
      S.local[entry.id] = Object.assign({}, S.local[entry.id], { open: open ? null : person.id, plexUsers: null });
      refreshEntry(entry.id);
    }, { small: true, disabled: entry.readOnly });
    return h(
      "div",
      { class: "row-wrap" },
      h("div", { class: "toggle-line" }, avatarCircle(person), h("div", { class: "row-text" }, h("strong", null, person.name), h("div", { class: "row-sub" }, personSub(person))), toggle),
      open ? personTools(entry, person) : null,
    );
  });
  const parts = [h("div", { class: "rows" }, rows)];
  if (!entry.readOnly) {
    const add = button("Add a person", async () => {
      const result = await act(entry, "add", { name: input.value.trim() });
      if (result.ok) {
        clearDraft(entry, "add");
        setNote(entry.id, "Added.", "ok");
      }
    }, { primary: true });
    const input = draftInput(entry, "add", { placeholder: "Name", "aria-label": "Name of the new person" });
    parts.push(form(() => add.click(), input, add));
  }
  return parts;
};

/* backups */

function formatSize(bytes) {
  if (bytes < 1024) return bytes + " B";
  if (bytes < 1048576) return Math.round(bytes / 1024) + " KB";
  return (bytes / 1048576).toFixed(1) + " MB";
}

function formatDate(ms) {
  return new Date(ms).toLocaleDateString(undefined, { month: "short", day: "numeric", year: "numeric" });
}

function savedAt(text) {
  const when = Date.parse(text);
  return Number.isNaN(when) ? text : formatDate(when);
}

function restoreControls(entry, preview, submit) {
  const local = S.local[entry.id] || (S.local[entry.id] = {});
  const options = preview.categories;
  if (!local.restore || local.restore.previewId !== preview.previewId) {
    local.restore = {
      previewId: preview.previewId,
      full: preview.full,
      categories: new Set(options.filter((c) => c.selected).map((c) => c.id)),
    };
  }
  const choice = local.restore;
  const controls = h("div", { class: "restore" }, h("div", { class: "title" }, "Choose what to import"));
  const status = h("div", { class: "note", role: "status" });
  const confirm = h("div", { class: "btn-row" });
  const inputs = new Map();
  function update() {
    for (const [id, input] of inputs) input.checked = id === "full" ? choice.full : choice.categories.has(id);
    const selected = options.filter((c) => choice.categories.has(c.id));
    const ready = choice.full || selected.length > 0;
    status.textContent = choice.full ? "Full import" : ready
      ? "Import only " + selected.map((c) => c.label).join(", ")
      : "Choose at least one available category.";
    const payload = choice.full ? { full: true } : { categories: selected.map((c) => c.id) };
    payload.previewId = preview.previewId;
    confirm.replaceChildren(button("Import", () => submit(payload), {
      primary: true, disabled: !ready, confirm: "Tap again to import",
    }));
  }
  function row(id, title, detail, unavailable) {
    const input = h("input", { type: "checkbox", disabled: Boolean(unavailable) });
    inputs.set(id, input);
    input.addEventListener("change", () => {
      if (id === "full") {
        choice.full = input.checked;
        choice.categories.clear();
      } else {
        choice.full = false;
        if (input.checked) choice.categories.add(id);
        else choice.categories.delete(id);
      }
      update();
    });
    controls.append(h("label", { class: "toggle-line" },
      h("span", null, title, h("div", { class: "sub" }, unavailable || detail)), input));
  }
  row("full", "Full import", preview.fullDetail, preview.fullUnavailable);
  controls.append(h("div", { class: "note" }, preview.selectiveNote));
  for (const option of options) row(option.id, option.label, option.detail, option.unavailable);
  controls.append(status, h("div", { class: "note" }, "Overwatch saves a backup of your current settings before importing."), confirm);
  update();
  return controls;
}

function previewCard(entry, preview, submit) {
  if (!preview.ok) return h("div", { class: "preview" }, h("div", null, preview.message));
  const lines = [
    h("div", { class: "title" }, "From " + (preview.device || "another TV")),
    h("div", { class: "row-sub" }, "Saved " + savedAt(preview.exportedAt)),
    preview.people && preview.people.length ? h("div", null, "People: " + preview.people.join(", ")) : null,
    preview.pinnedCount ? h("div", null, "Pinned apps: " + preview.pinnedCount) : null,
    preview.hiddenCount ? h("div", null, "Hidden apps: " + preview.hiddenCount) : null,
    preview.location ? h("div", null, "Location: " + preview.location) : null,
    preview.plexServer ? h("div", null, "Plex server: " + preview.plexServer) : null,
    preview.gameHost ? h("div", null, "Gaming PC: " + preview.gameHost) : null,
    preview.steamIdCount ? h("div", null, "Steam IDs: " + preview.steamIdCount) : null,
    preview.youtubeChannelCount ? h("div", null, "YouTube channels: " + preview.youtubeChannelCount) : null,
    h("div", null, "Sign-ins and keys: " + (preview.includesSecrets ? "included" : "not included")),
    restoreControls(entry, preview, submit),
  ];
  return h("div", { class: "preview" }, lines);
}

function saveBlob(blob, name) {
  const url = URL.createObjectURL(blob);
  const link = h("a", { href: url, download: name });
  document.body.append(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function fileNameOf(res) {
  const found = /filename="([^"]+)"/.exec(res.headers.get("Content-Disposition") || "");
  return found ? found[1] : "overwatch-backup.json";
}

async function downloadBackup(entry, secrets) {
  const reply = await quietly(() => call("/api/backup?secrets=" + (secrets ? 1 : 0), "GET", undefined, { blob: true }));
  if (!reply) return;
  if (!reply.ok) return setNote(entry.id, errorText(reply), "error");
  saveBlob(reply.data, fileNameOf(reply.res));
  setNote(entry.id, "Backup downloaded.", "ok");
}

async function uploadBackup(entry, file) {
  const text = await file.text();
  const reply = await quietly(() => call("/api/backup", "POST", text, { raw: true }));
  if (!reply) return;
  if (!reply.ok) return setNote(entry.id, errorText(reply), "error");
  S.local[entry.id] = Object.assign({}, S.local[entry.id], { preview: reply.data, source: { upload: true }, restore: null });
  refreshEntry(entry.id);
}

async function confirmUpload(entry, selection) {
  const reply = await quietly(() => call("/api/backup/confirm", "POST", selection));
  if (!reply) return;
  if (!reply.ok) return setNote(entry.id, errorText(reply), "error");
  S.local[entry.id] = Object.assign({}, S.local[entry.id], { preview: null, source: null });
  refreshEntry(entry.id);
  setNote(entry.id, reply.data.message, "ok");
  await refetchState();
}

lists["backup.files"] = function (entry) {
  const value = entry.value || { files: [] };
  const files = value.files || [];
  const local = S.local[entry.id] || {};
  const parts = [];
  if (entry.readOnly) {
    parts.push(h("div", { class: "empty" }, "Unlock with the owner PIN to download, upload or import backups."));
  } else {
    const needsOwner = !S.state.unlocked;
    const secrets = h("input", { type: "checkbox", id: "backup-secrets", checked: Boolean(local.secrets) });
    secrets.addEventListener("change", () => { S.local[entry.id] = Object.assign({}, S.local[entry.id], { secrets: secrets.checked }); });
    const chooser = h("input", { type: "file", accept: ".json,application/json", hidden: true });
    chooser.addEventListener("change", () => chooser.files[0] && uploadBackup(entry, chooser.files[0]));
    parts.push(
      h(
        "label",
        { class: "toggle-line" },
        h("span", null, "Include sign-ins and keys", h("div", { class: "sub" }, "Adds saved sign-ins and API keys to exported files")),
        secrets,
      ),
      h(
        "div",
        { class: "btn-row" },
        button("Download to this phone", () => downloadBackup(entry, secrets.checked), { primary: true, disabled: needsOwner }),
        actionButton(entry, "Save on the TV", "export", () => ({ secrets: secrets.checked }), { after: (r) => toast("Saved " + (r && r.name ? r.name : "the backup")) }),
        button("Upload a file", () => chooser.click(), { disabled: needsOwner }),
        chooser,
      ),
      needsOwner ? h("div", { class: "note" }, "Unlock with the owner PIN to download or upload. You can import unlocked categories from files on the TV.") : null,
      h("div", { class: "note" }, WIFI_NOTE),
    );
  }
  if (local.preview && !entry.readOnly) {
    const source = local.source || {};
    parts.push(previewCard(entry, local.preview, async (selection) => {
      if (source.upload) return confirmUpload(entry, selection);
      const result = await act(entry, "import", { name: source.name, ...selection });
      if (!result.ok) return;
      S.local[entry.id].preview = null;
      refreshEntry(entry.id);
      setNote(entry.id, resultOf(result).message, "ok");
    }));
    parts.push(button("Close preview", () => { S.local[entry.id].preview = null; refreshEntry(entry.id); }, { small: true }));
  }
  parts.push(h("div", { class: "label" }, "Files in the backup folder"));
  parts.push(
    rowsOrEmpty(files, "No backup files yet", (file) =>
      h(
        "div",
        { class: "row" },
        h("div", { class: "row-text" }, file.name, h("div", { class: "row-sub" }, formatDate(file.modifiedAt) + " · " + formatSize(file.size))),
        actionButton(entry, "Preview", "preview", { name: file.name }, {
          small: true,
          after: (preview) => {
            S.local[entry.id] = Object.assign({}, S.local[entry.id], { preview, source: { name: file.name }, restore: null });
            refreshEntry(entry.id);
          },
        }),
      ),
    ),
  );
  return parts;
};

/* generic list */

renderers.list = function (entry) {
  const render = lists[entry.id];
  const body = render ? render(entry) : h("div", { class: "empty" }, "Use the TV for this one.");
  return entry.id === "profiles.list" ? body : [head(entry), body];
};

/* flows */

const flows = {};

async function copyText(text) {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text);
      return toast("Copied");
    }
  } catch (_) {
    /* fall through to the old way */
  }
  const area = h("textarea", { readonly: true }, text);
  area.style.position = "fixed";
  area.style.opacity = "0";
  document.body.append(area);
  area.select();
  let copied = false;
  try {
    copied = document.execCommand("copy");
  } catch (_) {
    copied = false;
  }
  area.remove();
  toast(copied ? "Copied" : "Select the code and copy it");
}

function linkLabel(link) {
  try {
    const url = new URL(link);
    return url.host + url.pathname.replace(/\/$/, "");
  } catch (_) {
    return "the link";
  }
}

function safeLink(link) {
  try {
    return new URL(link).protocol === "https:" ? link : null;
  } catch (_) {
    return null;
  }
}

function codeBox(code, link, prompt, expiresAt) {
  const href = safeLink(link);
  return h(
    "div",
    { class: "code-box" },
    h("div", { class: "code-hint" }, prompt),
    h("div", { class: "code-big", "aria-label": "Code " + code.split("").join(" ") }, code),
    href ? h("a", { class: "code-link", href, target: "_blank", rel: "noopener noreferrer" }, "Open " + linkLabel(link)) : null,
    button("Copy code", () => copyText(code)),
    expiresAt ? h("div", { class: "code-hint", "data-expires": expiresAt }) : null,
  );
}

function tickExpiry() {
  for (const el of document.querySelectorAll("[data-expires]")) {
    const left = Number(el.dataset.expires) - Date.now();
    el.textContent = left > 0 && left <= 20 * 60000 ? "Code expires in " + Math.ceil(left / 60000) + " min" : "";
  }
}

function cancelButton(entry) {
  return actionButton(entry, "Cancel", "cancel");
}

function flowShell(entry, ...kids) {
  return [head(entry), kids];
}

flows["plex.account"] = function (entry) {
  const value = entry.value || {};
  const state = value.state || { step: "idle" };
  switch (state.step) {
    case "requesting":
      return flowShell(entry, statusLine("Getting a code..."), cancelButton(entry));
    case "code":
      return flowShell(entry, codeBox(state.code, state.link, "Go to " + linkLabel(state.link) + " on your phone or computer and enter this code", state.expiresAt), cancelButton(entry));
    case "finding":
      return flowShell(entry, statusLine("Finding your server..."), cancelButton(entry));
    case "choose":
      return flowShell(
        entry,
        statusLine("Choose a server"),
        h("div", { class: "rows" }, state.servers.map((server) => h("div", { class: "row" }, h("div", { class: "row-text" }, server.name), actionButton(entry, "Use", "choose", { id: server.id }, { small: true, primary: true })))),
      );
    case "failed":
      return flowShell(entry, statusLine(state.message), actionButton(entry, "Try again", "start", {}, { primary: true }));
    default:
  }
  const status = {
    signedOut: "Not signed in",
    needsSignIn: "Signed out by Plex. Sign in again.",
    unreachable: "Server unreachable",
    loading: "Checking Plex...",
    notLinked: "Not linked",
    ready: value.server ? "Connected to " + value.server : "Connected",
  }[value.status] || "Not signed in";
  const signedOut = value.status === "signedOut" || value.status === "needsSignIn";
  return flowShell(
    entry,
    statusLine(state.step === "connected" ? "Connected to " + state.server : status),
    signedOut
      ? actionButton(entry, "Sign in to Plex", "start", {}, { primary: true })
      : actionButton(entry, "Sign out", "signOut", {}, { danger: true, confirm: "Tap again to sign out" }),
    signedOut ? null : h("div", { class: "note" }, "This TV forgets the Plex account and clears the Plex lists it saved. You can sign in again later."),
  );
};

flows["moonlight.pairing"] = function (entry) {
  const value = entry.value || {};
  const state = value.state || { step: "idle" };
  if (!value.installed) return flowShell(entry, statusLine("Moonlight isn't installed on this TV."));
  switch (state.step) {
    case "connecting":
      return flowShell(entry, statusLine("Connecting..."), cancelButton(entry));
    case "pin":
      return flowShell(
        entry,
        h("div", { class: "code-box" }, h("div", { class: "code-big" }, state.pin), h("div", { class: "code-hint" }, "Enter this PIN on " + state.host + ", on Moonshine's Clients page or in its pairing notification.")),
        cancelButton(entry),
      );
    case "failed":
      return flowShell(entry, statusLine(state.message), actionButton(entry, "Try again", "start", {}, { primary: true }));
    default:
  }
  if (value.paired || state.step === "paired") {
    return flowShell(
      entry,
      statusLine(state.step === "paired" ? "Paired with " + state.host : "Paired"),
      actionButton(entry, "Forget pairing", "forget", {}, { danger: true, confirm: "Tap again to forget" }),
      h("div", { class: "note" }, "Also remove Overwatch from Moonshine's Clients page."),
    );
  }
  return flowShell(entry, statusLine("Not set up"), actionButton(entry, "Pair", "start", {}, { primary: true }));
};

flows["youtube.account"] = function (entry) {
  const value = entry.value || {};
  const state = value.state || { step: "idle" };
  if (!value.clientSet && state.step === "idle") {
    return flowShell(entry, statusLine("Add the Google Cloud client first."));
  }
  switch (state.step) {
    case "requesting":
      return flowShell(entry, statusLine("Getting a code..."), cancelButton(entry));
    case "code":
      return flowShell(entry, codeBox(state.code, state.link, "Go to " + linkLabel(state.link) + " on your phone or computer, sign in to this profile's Google account and enter this code", state.expiresAt), cancelButton(entry));
    case "finishing":
      return flowShell(entry, statusLine("Finishing sign-in..."));
    case "failed":
      return flowShell(entry, statusLine(state.message), actionButton(entry, "Try again", "start", {}, { primary: true }));
    default:
  }
  if (value.signedIn) {
    const count = value.syncedCount || 0;
    return flowShell(
      entry,
      statusLine("Signed in as " + (value.account || "your account")),
      statusLine(count + (count === 1 ? " channel" : " channels") + " synced"),
      h(
        "div",
        { class: "btn-row" },
        actionButton(entry, "Sync now", "syncNow", {}, { after: (r) => setNote(entry.id, (r && r.message) || "Synced.", "ok") }),
        actionButton(entry, "Sign out", "signOut", {}, { danger: true, confirm: "Tap again to sign out" }),
      ),
      h("div", { class: "note" }, "This profile forgets the Google account and the channels synced from it. Channels added by hand stay."),
    );
  }
  return flowShell(
    entry,
    statusLine(value.needsSignIn ? "Signed out by Google. Sign in again." : "Not signed in"),
    actionButton(entry, "Sign in with Google", "start", {}, { primary: true }),
  );
};

const FRIGATE_FIELDS = [
  { name: "address", label: "Frigate address including protocol and port", type: "url", autocomplete: "off" },
  { name: "user", label: "Username", type: "text", autocomplete: "username" },
  { name: "password", label: "Password", type: "password", autocomplete: "current-password" },
];

function setLocal(entry, change) {
  S.local[entry.id] = Object.assign({}, S.local[entry.id], change);
  refreshEntry(entry.id);
}

async function connectFrigate(entry, login) {
  const result = await act(entry, "connect", login);
  if (!result.ok) return;
  const answer = resultOf(result);
  if (document.activeElement) document.activeElement.blur();
  if (answer && answer.fingerprint) {
    setLocal(entry, { login, fingerprint: answer.fingerprint });
    return;
  }
  FRIGATE_FIELDS.forEach((field) => clearDraft(entry, field.name));
  entry.value = Object.assign({}, entry.value, { connected: true });
  setLocal(entry, { login: null, fingerprint: null, cameras: null });
  setNote(entry.id, "Connected.", "ok");
}

function frigateTrust(entry, local) {
  return h(
    "div",
    { class: "field-stack" },
    statusLine(h("strong", null, "Trust this Frigate server?")),
    h("div", { class: "note" }, "It uses a certificate this TV doesn't know, which is normal for Frigate. The TV will only connect while the certificate stays the same."),
    h("div", { class: "note fingerprint" }, "SHA-256: " + local.fingerprint),
    h(
      "div",
      { class: "btn-row" },
      button("Trust", () => connectFrigate(entry, Object.assign({}, local.login, { trusted: local.fingerprint })), { primary: true }),
      button("Cancel", () => setLocal(entry, { login: null, fingerprint: null })),
    ),
  );
}

function frigateForm(entry, connected) {
  const inputs = FRIGATE_FIELDS.map((field) =>
    draftInput(entry, field.name, { type: field.type, name: field.name, autocomplete: field.autocomplete }));
  const connect = button(connected ? "Change connection" : "Connect", () => {
    const login = Object.fromEntries(FRIGATE_FIELDS.map((field, index) => [field.name, inputs[index].value]));
    if (Object.values(login).some((text) => !text.trim())) return setNote(entry.id, "Fill in every field.", "error");
    connect.textContent = "Connecting...";
    return connectFrigate(entry, login);
  }, { primary: true });
  return h(
    "form",
    { class: "field-stack", novalidate: true, onsubmit: (event) => { event.preventDefault(); if (!connect.disabled) connect.click(); } },
    FRIGATE_FIELDS.map((field, index) => h("label", { class: "field-stack" }, field.label, inputs[index])),
    h("div", { class: "btn-row" }, connect),
    h("div", { class: "note" }, WIFI_NOTE),
    h("button", { type: "submit", hidden: true, tabindex: "-1" }),
  );
}

function frigateStreams(entry, cameras) {
  if (!cameras) {
    return h("div", { class: "btn-row" }, actionButton(entry, "Choose overview streams", "streams", {}, {
      after: (found) => setLocal(entry, { cameras: found || [] }),
    }));
  }
  return [
    h("div", { class: "note" }, "Stream for the small picture. Full screen uses the other one."),
    rowsOrEmpty(cameras, "No camera has more than one stream.", (camera) => {
      const select = h("select", {
        class: "row-select",
        "aria-label": camera.name + " overview",
        onchange: async (event) => {
          const stream = event.target.value;
          const result = await act(entry, "setStream", { camera: camera.id, stream });
          if (result.ok) camera.stream = stream;
          event.target.blur();
          refreshEntry(entry.id);
        },
      }, camera.options.map((option) => h("option", { value: option.value, selected: option.value === camera.stream }, option.label)));
      return h("div", { class: "row" }, h("div", { class: "row-text" }, camera.name), select);
    }),
  ];
}

flows["frigate.connection"] = function (entry) {
  const value = entry.value || {};
  const local = S.local[entry.id] || {};
  const status = statusLine("Status: ", h("strong", null, value.connected ? "Connected" : "Not connected"));
  const parts = [status];
  if (value.blocked) parts.push(h("div", { class: "note" }, value.blocked));
  if (entry.readOnly) return flowShell(entry, parts);
  if (value.warning) parts.push(h("div", { class: "note" }, value.warning));
  if (!value.blocked) parts.push(local.fingerprint ? frigateTrust(entry, local) : frigateForm(entry, value.connected));
  if (value.connected) {
    if (!value.blocked) parts.push(frigateStreams(entry, local.cameras));
    parts.push(
      h("div", { class: "btn-row" }, actionButton(entry, "Disconnect", "disconnect", {}, {
        danger: true,
        confirm: "Tap again to disconnect",
        after: () => {
          entry.value = Object.assign({}, entry.value, { connected: false, warning: null });
          setLocal(entry, { cameras: null });
        },
      })),
      h("div", { class: "note" }, "Disconnecting removes the saved login from this TV and hides Cameras for everyone."),
    );
  }
  return flowShell(entry, parts);
};

const MUSIC_FIELDS = [
  { name: "address", label: "Music Assistant address including protocol and port", type: "url", autocomplete: "off" },
  { name: "user", label: "Username, or empty to use a token", type: "text", autocomplete: "username" },
  { name: "password", label: "Password or long-lived token", type: "password", autocomplete: "current-password" },
];

function musicForm(entry, connected) {
  const inputs = MUSIC_FIELDS.map((field) =>
    draftInput(entry, field.name, { type: field.type, name: field.name, autocomplete: field.autocomplete }));
  const connect = button(connected ? "Change connection" : "Connect", async () => {
    const login = Object.fromEntries(MUSIC_FIELDS.map((field, index) => [field.name, inputs[index].value]));
    if (!login.address.trim() || !login.password) return setNote(entry.id, "Enter the address and password.", "error");
    connect.textContent = "Connecting...";
    const result = await act(entry, "connect", login);
    if (!result.ok) return;
    if (document.activeElement) document.activeElement.blur();
    MUSIC_FIELDS.forEach((field) => clearDraft(entry, field.name));
    entry.value = Object.assign({}, entry.value, { connected: true });
    refreshEntry(entry.id);
    setNote(entry.id, "Connected.", "ok");
  }, { primary: true });
  return h(
    "form",
    { class: "field-stack", novalidate: true, onsubmit: (event) => { event.preventDefault(); if (!connect.disabled) connect.click(); } },
    MUSIC_FIELDS.map((field, index) => h("label", { class: "field-stack" }, field.label, inputs[index])),
    h("div", { class: "btn-row" }, connect),
    h("div", { class: "note" }, WIFI_NOTE),
    h("button", { type: "submit", hidden: true, tabindex: "-1" }),
  );
}

flows["music.connection"] = function (entry) {
  const value = entry.value || {};
  const parts = [statusLine("Status: ", h("strong", null, value.connected ? "Connected" : "Not connected"))];
  if (entry.readOnly) return flowShell(entry, parts);
  parts.push(musicForm(entry, value.connected));
  if (value.connected) {
    parts.push(
      h("div", { class: "btn-row" }, actionButton(entry, "Disconnect", "disconnect", {}, {
        danger: true,
        confirm: "Tap again to disconnect",
        after: () => {
          entry.value = Object.assign({}, entry.value, { connected: false });
          refreshEntry(entry.id);
        },
      })),
      h("div", { class: "note" }, "Disconnecting removes the login from this TV and hides Music."),
    );
  }
  return flowShell(entry, parts);
};

flows["weather.location"] = function (entry) {
  const value = entry.value || {};
  const local = S.local[entry.id] || {};
  const parts = [statusLine(value.label ? [h("strong", null, value.label)] : "Not set")];
  if (entry.readOnly) return flowShell(entry, parts);
  const search = button("Search", async () => {
    const result = await act(entry, "search", { query: input.value.trim() });
    if (result.ok) {
      S.local[entry.id] = Object.assign({}, S.local[entry.id], { places: resultOf(result) || [], searched: true });
      refreshEntry(entry.id);
    }
  }, { primary: true });
  const input = draftInput(entry, "query", { type: "search", placeholder: "Search for a city", "aria-label": "Search for a city" });
  parts.push(form(() => search.click(), input, search));
  if (local.searched) {
    parts.push(
      rowsOrEmpty(local.places || [], "No places found", (place) =>
        h("div", { class: "row" }, h("div", { class: "row-text" }, place.label), actionButton(entry, "Use", "set", { index: place.index }, {
          small: true,
          primary: true,
          after: () => {
            S.local[entry.id] = { places: [], searched: false };
            clearDraft(entry, "query");
            setNote(entry.id, "Saved.", "ok");
          },
        })),
      ),
    );
  }
  if (value.label) parts.push(h("div", { class: "btn-row" }, actionButton(entry, "Clear location", "clear")));
  return flowShell(entry, parts);
};

flows["backup.copyFromTv"] = function (entry) {
  const value = entry.value || {};
  const local = S.local[entry.id] || {};
  if (entry.readOnly) return flowShell(entry, h("div", { class: "empty" }, "Unlock with the owner PIN to copy from another TV."));
  const tvs = value.tvs || [];
  const parts = [];
  const find = button(value.searching || local.finding ? "Looking for TVs..." : "Find TVs", async () => {
    S.local[entry.id] = Object.assign({}, S.local[entry.id], { finding: true, picked: null, downloaded: null, restore: null });
    refreshEntry(entry.id);
    await act(entry, "find", {});
    S.local[entry.id].finding = false;
    S.local[entry.id].found = true;
    refreshEntry(entry.id);
  }, { primary: true, disabled: Boolean(value.searching || local.finding) });
  parts.push(h("div", { class: "btn-row" }, find));
  if (tvs.length) {
    parts.push(
      h("div", { class: "rows" }, tvs.map((tv) => {
        const picked = local.picked === tv.id;
        return h("div", { class: "row" }, h("div", { class: "row-text" }, tv.name), button(picked ? "Selected" : "Choose", () => {
          S.local[entry.id] = Object.assign({}, S.local[entry.id], { picked: tv.id });
          refreshEntry(entry.id);
        }, { small: true, disabled: picked }));
      })),
    );
  } else if (!value.searching && !local.finding && local.found) {
    parts.push(h("div", { class: "empty" }, "No other TVs found. Open Share over network on the other TV and try again."));
  }
  if (local.picked) {
    const download = button("Download", async () => {
      const result = await act(entry, "download", { tvId: local.picked, code: input.value.trim() });
      if (result.ok) {
        clearDraft(entry, "code");
        S.local[entry.id] = Object.assign({}, S.local[entry.id], { downloaded: resultOf(result), restore: null });
        refreshEntry(entry.id);
      }
    }, { primary: true });
    const input = draftInput(entry, "code", { inputmode: "numeric", maxlength: "6", placeholder: "6-digit code shown on the other TV", "aria-label": "Code shown on the other TV" });
    parts.push(form(() => download.click(), input, download));
  }
  const preview = value.preview || local.downloaded;
  if (preview) {
    parts.push(previewCard(entry, preview, async (selection) => {
      const result = await act(entry, "import", selection);
      if (!result.ok) return;
      S.local[entry.id] = Object.assign({}, S.local[entry.id], { downloaded: null });
      setNote(entry.id, resultOf(result).message, "ok");
      await refetchState();
    }));
  }
  return flowShell(entry, parts);
};

renderers.flow = function (entry) {
  const render = flows[entry.id];
  return render ? render(entry) : flowShell(entry, h("div", { class: "empty" }, "Use the TV for this one."));
};

/* ---------- phones ---------- */

function ago(ms) {
  const gap = Date.now() - ms;
  if (gap < 60000) return "just now";
  if (gap < 3600000) return Math.round(gap / 60000) + " min ago";
  if (gap < 86400000) return Math.round(gap / 3600000) + " h ago";
  return formatDate(ms);
}

async function loadPhones() {
  const reply = await call("/api/phones");
  if (reply.ok) {
    S.phones = reply.data;
    renderPhones();
  }
}

async function forgetPhone(phone) {
  if (S.state.ownerHasPin && !S.state.unlocked) return openPin();
  const reply = await quietly(() => call("/api/forget", "POST", { id: phone.id }));
  if (!reply) return;
  if (!reply.ok) return setPhonesNote(errorText(reply));
  if (phone.current) return showPairing();
  await quietly(loadPhones);
}

function setPhonesNote(text) {
  const el = document.querySelector("#phones [data-message]");
  if (el) {
    el.className = "message error";
    el.textContent = text;
  }
}

function renderPhones() {
  const box = $("phones");
  if (!box) return;
  box.replaceChildren(
    h("div", { class: "entry-top" }, h("div", { class: "entry-text" }, h("div", { class: "label" }, "Phones with access"), h("div", { class: "sub" }, "Each phone you paired. Forget one and it needs a new code."))),
    rowsOrEmpty(S.phones, "No phones paired.", (phone) =>
      h(
        "div",
        { class: "row" },
        h(
          "div",
          { class: "row-text" },
          phone.name,
          phone.current ? [" ", h("span", { class: "pill accent" }, "This phone")] : null,
          h("div", { class: "row-sub" }, "Paired " + formatDate(phone.pairedAt) + " · Used " + ago(phone.lastSeen)),
        ),
        button("Forget", () => forgetPhone(phone), { small: true, danger: true, confirm: phone.current ? "Tap again. This phone loses access." : "Tap again to forget" }),
      ),
    ),
    h("p", { class: "message", role: "status", "data-message": "phones" }),
  );
}

/* ---------- library ---------- */

const libraries = {
  APP: "Apps", MOVIE: "Movies", SHOW: "TV shows", GAME: "Games", VIDEO: "YouTube",
};
let libraryPage;
let loadingArt = 0;
const artQueue = [];
const visibleArt = new IntersectionObserver((entries) => {
  for (const entry of entries) {
    if (!entry.isIntersecting) continue;
    visibleArt.unobserve(entry.target);
    artQueue.push(entry.target);
  }
  loadCovers();
});

async function loadCovers() {
  while (artQueue.length && loadingArt < 2) {
    const cover = artQueue.shift();
    if (!cover.isConnected || !S.state || S.offline) continue;
    loadingArt++;
    const person = S.state.active;
    const response = await quietly(() => call("/api/remote", "POST", { action: "art", person, key: cover.dataset.key }));
    loadingArt--;
    if (response?.ok && cover.isConnected && person === S.state?.active) {
      const image = h("img", { alt: "", src: "data:image/jpeg;base64," + response.data.jpeg });
      cover.replaceChildren(image);
      const detail = $("details").querySelector(".cover");
      if (detail?.dataset.key === cover.dataset.key) detail.replaceChildren(image.cloneNode());
    }
  }
}

function resetLibrary() {
  libraryPage = null;
  railSizes.disconnect();
  visibleArt.disconnect();
  artQueue.length = 0;
  $("collections").replaceChildren();
  $("crumbs").replaceChildren();
  $("library-status").textContent = "";
  $("filter").value = "";
  $("details").close();
  $("details").replaceChildren();
}

function bindLibrary() {
  for (const [shelf, name] of Object.entries({ "": "All", ...libraries })) {
    $("shelves").append(h("button", { "data-shelf": shelf, onclick: () => browse(shelf) }, name));
  }
  $("filter-form").addEventListener("submit", (event) => {
    event.preventDefault();
    browse(libraryPage?.shelf, libraryPage?.parents);
  });
  $("filter").addEventListener("input", () => {
    if (!$("filter").value && libraryPage?.text) browse(libraryPage.shelf, libraryPage.parents);
  });
}

function browse(shelf = "", parents = [], offset = 0) {
  const page = { shelf, parents, offset, person: S.state.active, text: $("filter").value.trim() };
  libraryPage = page;
  railSizes.disconnect();
  visibleArt.disconnect();
  artQueue.length = 0;
  if ($("collections").contains(document.activeElement) || $("crumbs").contains(document.activeElement)) {
    $("collections").focus({ preventScroll: true });
  }
  $("collections").replaceChildren();
  $("library-status").textContent = "";
  $("crumbs").replaceChildren(...parents.map((parent, index) =>
    h("button", { onclick: () => {
      $("filter").value = parent.text;
      browse(parent.shelf, parents.slice(0, index), parent.offset);
    } }, "‹ ", parent.title)));
  for (const button of $("shelves").children) {
    const current = button.dataset.shelf === (parents.length ? "SHOW" : shelf);
    button.setAttribute("aria-pressed", String(current));
    if (current) button.scrollIntoView({ block: "nearest", inline: "nearest" });
  }
  const shelves = shelf ? [shelf] : Object.keys(libraries);
  const jobs = shelves.map((kind) => {
    const name = libraries[kind] || (kind === "SEASON" ? "Seasons" : "Episodes");
    const group = h("section", { class: "collection", "aria-label": name, "data-kind": kind });
    $("collections").append(group);
    return () => loadShelf(page, group, kind, name);
  });
  async function nextShelf() {
    while (jobs.length && libraryPage === page) await jobs.shift()();
  }
  nextShelf();
  nextShelf();
  window.scrollTo(0, 0);
}

const railSizes = new ResizeObserver((entries) => {
  for (const entry of entries) updateRail(entry.target);
});

function updateRail(grid) {
  const controls = grid.parentElement?.querySelector(".rail-controls");
  if (!controls) return;
  const end = grid.scrollWidth - grid.clientWidth;
  controls.hidden = end <= 1;
  controls.firstElementChild.disabled = grid.scrollLeft <= 1;
  controls.lastElementChild.disabled = grid.scrollLeft >= end - 1;
}

function addRailControls(heading, grid, name) {
  const arrow = (direction, label) => h("button", {
    "aria-label": label + " " + name,
    onclick: () => grid.scrollBy({ left: direction * grid.clientWidth }),
  });
  heading.append(h("div", { class: "rail-controls", hidden: true }, arrow(-1, "Previous"), arrow(1, "More")));
  grid.addEventListener("scroll", () => updateRail(grid));
  railSizes.observe(grid);
}

async function loadShelf(page, group, kind, name) {
  const { parents, person, text, shelf, offset } = page;
  const path = { show: parents[0]?.key, season: parents[1]?.key };
  const count = h("span", { role: "status" }, "Loading...");
  const heading = h("div", { class: "collection-head" }, h("h3", {}, name, count));
  const portraits = ["MOVIE", "SHOW", "GAME", "SEASON"].includes(kind);
  const grid = h("div", { class: "tiles" + (portraits ? " portraits" : "") + (shelf ? "" : " strip") });
  group.replaceChildren(heading);
  const response = await quietly(() => call("/api/remote", "POST", {
    action: "browse", person, shelf: kind, ...path, text, offset, limit: shelf ? 36 : 10,
  }));
  if (page !== libraryPage) return;
  if (!response?.ok) {
    count.remove();
    group.append(h("div", { class: "collection-error" },
      h("p", { role: "status" }, "Open Overwatch and select a profile to load " + name + "."),
      h("button", { class: "btn", onclick: () => loadShelf(page, group, kind, name) }, "Retry")));
    return;
  }
  const { items, total } = response.data;
  if (!total && !shelf) {
    group.remove();
    if (!$("collections").childElementCount) {
      $("library-status").textContent = text ? "No matches for “" + text + "”." : "No titles available for this profile.";
    }
    return;
  }
  count.textContent = total;
  if (!shelf) heading.append(h("button", { "aria-label": "View all " + name, onclick: () => browse(kind) }, "View all ›"));
  if (!items.length) {
    group.append(h("p", { class: "muted", role: "status" }, offset ? "This page is no longer available."
      : text ? "No matches for “" + text + "”." : "No titles available for this profile."));
    if (offset) group.append(h("button", { class: "btn", onclick: () => browse(kind, parents) }, "First page"));
    return;
  }
  group.append(grid);
  for (const item of items) {
    const cover = h("span", { class: "cover", "data-key": item.key, "aria-hidden": "true" }, Array.from(item.title)[0]);
    const open = () => {
      if (kind === "SHOW" || kind === "SEASON") {
        $("filter").value = "";
        const parent = { title: item.title, key: item.key, shelf, text, offset };
        browse(kind === "SHOW" ? "SEASON" : "EPISODE", [...parents, parent]);
      } else showTitle({ ...item, ...path }, cover);
    };
    grid.append(h("button", { class: "tile", onclick: open, title: item.title },
      cover, item.resume && h("span", { class: "resume" }, "Resume"),
      h("strong", {}, item.title), item.subtitle && h("small", {}, item.subtitle)));
    visibleArt.observe(cover);
  }
  if (!shelf) addRailControls(heading, grid, name);
  if (shelf && (offset || offset + items.length < total)) {
    function jump(to) {
      $("filter").value = text;
      browse(kind, parents, to);
    }
    group.append(h("nav", { class: "paging", "aria-label": name + " pages" },
      h("button", { class: "btn", disabled: !offset, onclick: () => jump(offset - 36) }, "Previous"),
      h("span", { role: "status" }, (offset + 1) + "–" + (offset + items.length) + " of " + total),
      h("button", { class: "btn", disabled: offset + items.length >= total, onclick: () => jump(offset + 36) }, "Next")));
  }
}

function showTitle(item, cover) {
  const dialog = $("details");
  const note = h("p", { role: "status" });
  const label = item.kind === "APP" ? "Open" : item.resume ? "Resume" : "Play";
  const play = h("button", { class: "btn primary", onclick: async () => {
    play.disabled = true;
    if (await playTitle(item, note) && dialog.contains(play)) dialog.close();
    play.disabled = false;
  } }, label + " on " + tvName());
  const queue = h("button", { class: "btn", onclick: () => {
    dialog.close();
    addToQueue(item);
  } }, "Add to queue");
  const portrait = cover.closest(".portraits");
  dialog.replaceChildren(
    h("div", { class: portrait ? "detail-art portraits" : "detail-art" }, cover.cloneNode(true)),
    h("div", { class: "detail-info" },
      h("p", { class: "muted" }, [resultKinds[item.kind], item.subtitle].filter(Boolean).join(" · ")),
      h("h2", { id: "detail-title" }, item.title)),
    h("div", { class: "detail-actions" }, play, ["MOVIE", "VIDEO", "EPISODE"].includes(item.kind) && queue),
    note,
    item.description ? h("p", { class: "description" }, item.description) : "",
    h("button", { class: "detail-close", "aria-label": "Close", onclick: () => dialog.close() }, "×"),
  );
  dialog.showModal();
  dialog.scrollTop = 0;
}

async function playTitle(item, note) {
  const person = S.state.active;
  const remote = note === $("send-note");
  const generation = remote ? ++sendGeneration : null;
  note.classList.remove("error");
  note.textContent = "Sending to " + tvName() + "...";
  const reply = await quietly(() => call("/api/remote", "POST", {
    action: "play", person, shelf: item.kind, key: item.key, show: item.show, season: item.season,
  }));
  if (person !== S.state?.active) return false;
  const started = !!reply?.data?.sent;
  if (remote && generation !== sendGeneration) return started;
  note.classList.toggle("error", !started);
  note.textContent = started ? "Sent to " + tvName() : !reply?.ok
    ? "Open Overwatch on the TV, close any dialogs and try again."
    : item.kind === "GAME" ? "Check the gaming PC and streaming settings." : "This TV couldn’t start that title.";
  if (started) toast(note.textContent);
  return started;
}

/* ---------- remote ---------- */

function renderTargets(tvs) {
  if (JSON.stringify(tvs) === JSON.stringify(S.tvs)) return;
  S.tvs = tvs;
  const select = $("tv-target");
  select.replaceChildren(
    h("option", { value: "" }, tvName()),
    ...tvs.map(({ name, url }) => h("option", { value: url || "", disabled: !url },
      name + (url ? " · " + new URL(url).hostname : " · Unavailable"))),
  );
  select.hidden = !tvs.length;
  $("tv-name").hidden = !!tvs.length;
}

function renderView() {
  const { ownerHasPin } = S.state;
  for (const view of ["library", "remote", "settings"]) {
    $("show-" + view).setAttribute("aria-pressed", String(S.view === view));
  }
  document.title = $("show-" + S.view).textContent.trim() + " · " + tvName() + " · Overwatch";
  renderViewer();
  $("lock-button").hidden = S.view !== "settings" || !ownerHasPin;
  $("editing").hidden = S.view !== "settings";
  $("categories").hidden = S.view !== "settings";
  $("remote").hidden = S.view !== "remote";
  $("library").hidden = S.view !== "library";
  if (S.view === "library" && !libraryPage) browse();
}

function switchView(view) {
  cancelPresses();
  S.scrollPositions[S.view] = view === S.view ? 0 : window.scrollY;
  S.view = view;
  renderView();
  window.scrollTo(0, view === "remote" ? 0 : S.scrollPositions[view] || 0);
  if (view === "remote") $("remote").focus({ preventScroll: true });
  quietly(refetchState);
}

const shortcuts = new Map([
  ["ArrowLeft", "LEFT"], ["ArrowRight", "RIGHT"], ["ArrowUp", "UP"], ["ArrowDown", "DOWN"],
  ["Enter", "OK"], ["Escape", "BACK"], [" ", "PLAY_PAUSE"],
]);

let pendingPress;
let pressGeneration = 0;
let hold;

function canPress() {
  return S.state && S.view === "remote" && !S.offline && !document.hidden && !$("sheet").open && !$("details").open;
}

function stopHold() {
  clearTimeout(hold?.timer);
  hold = null;
}

function cancelPresses() {
  stopHold();
  pressGeneration++;
}

function pressButton(button, repeat = false) {
  if (!canPress() || (repeat && pendingPress)) return;
  const person = S.state.active;
  const generation = pressGeneration;
  const expires = performance.now() + 750;
  button.classList.add("pressed");
  setTimeout(() => button.classList.remove("pressed"), 130);
  const press = Promise.resolve(pendingPress).then(async () => {
    if (generation !== pressGeneration || !canPress() || performance.now() > expires) return;
    const response = await quietly(() => call("/api/remote", "POST", { action: "press", key: button.dataset.key, person }));
    if (generation !== pressGeneration || !response) return;
    const note = $("remote-note");
    const sent = response.ok && response.data.sent;
    note.classList.toggle("error", !sent);
    if (sent) {
      if (note.textContent) note.textContent = "";
    } else {
      note.textContent = response.data?.help || "Wake the TV and close any dialogs, then try again.";
      cancelPresses();
      await quietly(refetchState);
    }
  }).finally(() => {
    if (pendingPress === press) pendingPress = null;
  });
  pendingPress = press;
}

function repeatWhileHeld(button) {
  hold.timer = setTimeout(function repeat() {
    if (!canPress()) return stopHold();
    hold.repeated = true;
    pressButton(button, true);
    hold.timer = setTimeout(repeat, 150);
  }, 400);
}

function bindControl(button) {
  const repeatable = ["UP", "DOWN", "LEFT", "RIGHT", "VOLUME_UP", "VOLUME_DOWN"].includes(button.dataset.key);
  let tap = true;
  button.addEventListener("click", (event) => {
    if (event.detail) {
      button.blur();
      if (!tap) return;
    }
    pressButton(button);
  });
  if (!repeatable) return;
  button.addEventListener("pointerdown", (event) => {
    if (event.button !== 0 || !event.isPrimary) return;
    tap = false;
    stopHold();
    if (!canPress()) return;
    button.setPointerCapture(event.pointerId);
    hold = { pointer: event.pointerId };
    repeatWhileHeld(button);
  });
  button.addEventListener("pointermove", (event) => {
    if (hold?.pointer !== event.pointerId) return;
    if (!button.contains(document.elementFromPoint(event.clientX, event.clientY))) stopHold();
  });
  for (const type of ["pointerup", "pointercancel", "lostpointercapture"]) {
    button.addEventListener(type, (event) => {
      if (hold?.pointer !== event.pointerId) return;
      tap = type === "pointerup" && !hold.repeated;
      stopHold();
    });
  }
  button.addEventListener("contextmenu", (event) => {
    if (hold) event.preventDefault();
  });
}

const SWIPE_DISTANCE = 36;
const TAP_DISTANCE = 12;
const REST_DISTANCE = 4;
const touchScreen = window.matchMedia("(any-pointer: coarse)");

function renderPad() {
  const swipe = touchScreen.matches && recall("pad", "localStorage") === "swipe";
  $("pad-mode").hidden = !touchScreen.matches;
  for (const option of $("pad-mode").children) {
    option.setAttribute("aria-checked", String((option.dataset.mode === "swipe") === swipe));
  }
  $("dpad").hidden = swipe;
  $("swipe-pad").hidden = !swipe;
  $("hold-hint").textContent = swipe
    ? "Keep your finger down after a swipe to repeat."
    : "Hold a direction or volume button to repeat.";
}

function remoteButton(key) {
  return $("controls").querySelector('[data-key="' + key + '"]');
}

function swipeDirection(dx, dy) {
  if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? "RIGHT" : "LEFT";
  return dy > 0 ? "DOWN" : "UP";
}

function followSwipe(event) {
  if (hold?.pointer !== event.pointerId) return;
  const dx = event.clientX - hold.x;
  const dy = event.clientY - hold.y;
  const distance = Math.max(Math.abs(dx), Math.abs(dy));
  if (distance > TAP_DISTANCE) hold.moved = true;
  const direction = swipeDirection(dx, dy);
  const turned = direction !== hold.direction;
  if (distance < (turned ? SWIPE_DISTANCE : REST_DISTANCE)) return;
  hold.x = event.clientX;
  hold.y = event.clientY;
  if (!turned && hold.repeated) return;
  clearTimeout(hold.timer);
  hold.repeated = false;
  if (turned) {
    hold.direction = direction;
    navigator.vibrate?.(10);
    pressButton(remoteButton(direction));
  }
  repeatWhileHeld(remoteButton(direction));
}

function bindSwipePad() {
  const pad = $("swipe-pad");
  pad.addEventListener("pointerdown", (event) => {
    if (event.button !== 0 || !event.isPrimary) return;
    stopHold();
    if (!canPress()) return;
    pad.setPointerCapture(event.pointerId);
    hold = { pointer: event.pointerId, x: event.clientX, y: event.clientY };
  });
  pad.addEventListener("pointermove", followSwipe);
  for (const type of ["pointerup", "pointercancel", "lostpointercapture"]) {
    pad.addEventListener(type, (event) => {
      if (hold?.pointer !== event.pointerId) return;
      const tapped = type === "pointerup" && !hold.moved;
      stopHold();
      if (tapped) pressButton(remoteButton("OK"));
    });
  }
  pad.addEventListener("contextmenu", (event) => event.preventDefault());
  for (const option of $("pad-mode").children) {
    option.addEventListener("click", () => {
      cancelPresses();
      remember("pad", option.dataset.mode, "localStorage");
      renderPad();
    });
  }
  touchScreen.addEventListener("change", renderPad);
  renderPad();
}

function remoteShortcut(event) {
  if (!canPress() || event.defaultPrevented || event.isComposing ||
      event.altKey || event.ctrlKey || event.metaKey || event.shiftKey ||
      event.target.closest("input, textarea, select, [contenteditable], #send-form, #send-results, #send-queue")) return;
  const key = shortcuts.get(event.key);
  if (!key || (event.target.closest("button") && ["Enter", " "].includes(event.key))) return;
  event.preventDefault();
  if (!event.repeat || event.key.startsWith("Arrow")) {
    pressButton(remoteButton(key), event.repeat);
  }
}

const resultKinds = {
  APP: "App", MOVIE: "Movie", SHOW: "TV show", EPISODE: "Episode", GAME: "Game", VIDEO: "YouTube",
};
const queuedKeys = new Set();
let sendGeneration = 0;

function resetResults() {
  sendGeneration++;
  $("send-results").replaceChildren();
  $("send-note").textContent = "";
  $("send-note").classList.remove("error");
}

function clearRemote() {
  S.scrollPositions = {};
  cancelPresses();
  resetLibrary();
  resetResults();
  queuedKeys.clear();
  $("send-queue").replaceChildren();
  $("send-text").value = "";
  $("remote-note").textContent = "";
  $("remote-note").classList.remove("error");
}

async function sendToTv(action, text, key) {
  if (!canPress()) return;
  const note = $("send-note");
  note.classList.remove("error");
  if (action === "search") {
    resetResults();
    if (!text.trim()) {
      note.textContent = "Enter a title to search.";
      $("send-text").focus();
      return;
    }
  }
  const generation = ++sendGeneration;
  const person = S.state.active;
  note.textContent = action === "search" ? "Searching..." : "Sending to " + tvName() + "...";
  const response = await quietly(() => call("/api/remote", "POST", { action, text, key, person }));
  if (generation !== sendGeneration || person !== S.state?.active) return;
  if (!response) {
    note.textContent = "";
    return;
  }
  if (!response.ok) {
    note.classList.add("error");
    note.textContent = action === "type"
      ? "Select an ordinary text field in Overwatch settings first."
      : "Open Overwatch, close any dialogs and try again.";
    return;
  }
  if (action !== "search") {
    note.textContent = "Sent to " + tvName();
    return;
  }
  const results = response.data.results;
  note.textContent = results.length ? results.length + (results.length === 1 ? " result" : " results") : "No matching titles.";
  $("send-results").replaceChildren(...results.map((item) =>
    h("div", { class: "send-row" },
      h("button", { class: "btn", onclick: (event) => startTitle(event.currentTarget, item, text) },
        item.title, h("span", { class: "result-kind" }, resultKinds[item.kind] || item.kind)),
      ["VIDEO", "MOVIE", "EPISODE"].includes(item.kind) &&
        h("button", { class: "btn", "aria-label": "Queue " + item.title, onclick: () => addToQueue(item) }, "+ Queue"),
    ),
  ));
}

async function startTitle(button, item, text) {
  if (!canPress() || button.getAttribute("aria-disabled") === "true") return;
  button.setAttribute("aria-disabled", "true");
  try {
    if (item.kind === "SHOW") await sendToTv("open", text, item.key);
    else return await playTitle(item, $("send-note"));
  } finally {
    button.removeAttribute("aria-disabled");
  }
}

function addToQueue(item) {
  if (queuedKeys.has(item.key)) return toast("Already in Up next");
  const queue = $("send-queue");
  if (!queuedKeys.size) queue.append(h("h3", {}, "Up next"));
  queuedKeys.add(item.key);
  const row = h("div", { class: "send-row" },
    h("button", { class: "btn primary", "aria-label": "Play " + item.title, onclick: async (event) => {
      if (await startTitle(event.currentTarget, item)) remove();
    } }, item.title),
    h("button", { class: "btn", "aria-label": "Remove " + item.title + " from Up next", onclick: () => {
      remove();
      toast("Removed from Up next");
    } }, "Remove"),
  );
  queue.append(row);
  toast("Added to Up next in Remote");

  function remove() {
    if (row.parentElement !== queue) return;
    const action = Array.from(row.children).indexOf(document.activeElement);
    const next = row.nextElementSibling || row.previousElementSibling;
    queuedKeys.delete(item.key);
    row.remove();
    if (!queuedKeys.size) queue.replaceChildren();
    if (action >= 0) (next?.children[action] || $("send-text")).focus();
  }
}

function bindRemote() {
  $("tv-target").addEventListener("change", (event) => {
    const url = event.target.value;
    event.target.selectedIndex = 0;
    if (!url || !S.tvs.some((tv) => tv.url === url)) return;
    clearRemote();
    location.assign(url + "#" + S.view);
  });
  for (const view of ["library", "remote", "settings"]) {
    $("show-" + view).addEventListener("click", () => switchView(view));
  }
  for (const button of $("controls").querySelectorAll("[data-key]")) {
    bindControl(button);
  }
  bindSwipePad();
  window.addEventListener("blur", cancelPresses);
  document.addEventListener("visibilitychange", () => {
    if (document.hidden) cancelPresses();
  });
  document.addEventListener("keydown", remoteShortcut);
  $("send-text").addEventListener("input", resetResults);
  $("send-form").addEventListener("submit", (event) => {
    event.preventDefault();
    sendToTv("search", $("send-text").value);
  });
  $("send-type").addEventListener("click", () => sendToTv("type", $("send-text").value));
}

async function start() {
  const state = await quietly(loadState);
  if (!state) return;
  connectEvents();
  await quietly(loadPhones);
}

async function boot() {
  bindLibrary();
  bindRemote();
  $("pair-form").addEventListener("submit", (event) => {
    event.preventDefault();
    submitPairing();
  });
  for (const name of ["pair", "pin"]) {
    const input = name === "pair" ? $("pair-code") : $("pin-input");
    input.addEventListener("input", () => {
      input.value = input.value.replace(/\D/g, "");
      if (input.hasAttribute("aria-invalid")) {
        input.removeAttribute("aria-invalid");
        $(name + "-message").textContent = "";
      }
    });
  }
  $("pin-form").addEventListener("submit", (event) => {
    event.preventDefault();
    submitPin();
  });
  const sheet = $("sheet");
  $("pin-cancel").addEventListener("click", () => sheet.close());
  sheet.addEventListener("click", (event) => {
    if (event.target === sheet) sheet.close();
  });
  sheet.addEventListener("close", () => { $("pin-input").value = ""; });
  $("lock-button").addEventListener("click", toggleLock);
  $("editing-for").addEventListener("change", async (event) => {
    S.person = event.target.value === S.state.active ? null : event.target.value;
    await refetchState();
    connectEvents();
  });
  $("settings-query").addEventListener("input", () => {
    filterSettings();
    window.scrollTo(0, 0);
  });
  $("categories").addEventListener("focusout", settleStale);
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden && S.state) quietly(refetchState);
  });
  setInterval(tickExpiry, 5000);

  const code = hashCode();
  const state = await quietly(loadState);
  if (state) {
    if (code) history.replaceState(null, "", location.pathname);
    connectEvents();
    await quietly(loadPhones);
    return;
  }
  if (code && !$("pairing").hidden) {
    $("pair-code").value = code;
    submitPairing();
  }
}

document.addEventListener("DOMContentLoaded", boot);
window.addEventListener("pagehide", () => {
  if (!S.state || !S.state.ownerHasPin || !S.state.unlocked) return;
  fetch("/api/lock", {
    method: "POST",
    keepalive: true,
    headers: { "X-Overwatch": "1" },
    credentials: "same-origin",
  }).catch(() => {});
});
