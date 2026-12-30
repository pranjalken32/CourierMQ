"use strict";

const get = id => document.getElementById(id);
const notice = get("notice");
const STATUS_LABEL = {QUEUED: "Queued", DELIVERED: "Delivered", RETRYING: "Retrying", DLQ: "DLQ"};
const MAX_COPIES = 11;
let token = "";
let refreshVersion = 0;
let polling = false;
let filter = "";
let lastPublishResult = "";
const expanded = new Set();
const attemptCounts = new Map();

function report(message, error = false) {
  notice.textContent = message;
  notice.classList.toggle("error", error);
}

async function api(path, {method = "GET", body, key} = {}) {
  if (!token) throw new Error("Connect with your admin token first.");
  const headers = {Authorization: "Bearer " + token};
  if (key) headers["Idempotency-Key"] = key;
  if (body) headers["Content-Type"] = "application/json";
  const response = await fetch("/api/v1" + path, {
    method, headers, body: body ? JSON.stringify(body) : undefined, cache: "no-store"
  });
  if (!response.ok) {
    const result = await response.json().catch(() => null);
    throw new Error(response.status === 401 ? "Admin token rejected." : result?.error || "Request failed.");
  }
  return response.status === 204 ? null : response.json();
}

function element(tag, text, className) {
  const node = document.createElement(tag);
  if (text !== undefined) node.textContent = text;
  if (className) node.className = className;
  return node;
}

function action(text, handler, primary = false) {
  const button = element("button", text, "btn small " + (primary ? "primary" : "ghost"));
  button.type = "button";
  button.onclick = async () => {
    button.disabled = true;
    try {
      await handler();
      await refresh();
    } catch (error) {
      report(error.message, true);
    } finally {
      button.disabled = false;
    }
  };
  return button;
}

const clock = iso => new Date(iso).toLocaleTimeString("en-GB", {hour12: false});
const stamp = iso => new Date(iso).toLocaleString("en-GB", {hour12: false});

function shortUrl(url) {
  const marker = "/demo/receiver/";
  const at = url.indexOf(marker);
  return at >= 0 ? url.slice(at + 1) : url;
}

function lastResult(delivery) {
  const last = delivery.attempts[delivery.attempts.length - 1];
  if (!last) return "—";
  if (last.httpStatus) return "HTTP " + last.httpStatus + " · " + last.latencyMs + " ms";
  const error = last.error ? last.error.slice(0, 40) : "";
  return "no response" + (error ? " · " + error : "");
}

function drawEndpoints(endpoints) {
  get("endpoint-count").textContent = endpoints.length;
  const list = get("endpoints");
  list.replaceChildren();
  if (!endpoints.length) list.append(element("li", "No endpoints registered.", "empty"));
  for (const endpoint of endpoints) {
    const item = element("li");
    const label = element("div");
    const url = element("div", shortUrl(endpoint.url), "ep-url");
    url.title = endpoint.url;
    label.append(url,
      element("div", endpoint.eventTypes.join(", ") + " · " + endpoint.rateLimitRpm + " RPM · " +
        endpoint.maxRetries + " retries", "ep-meta"));
    const remove = action("Remove", async () => {
      if (!confirm("Remove this endpoint? New events will no longer reach it.")) return;
      await api("/endpoints/" + encodeURIComponent(endpoint.id), {method: "DELETE"});
      report("Endpoint removed.");
    });
    remove.classList.add("danger");
    item.append(label, remove);
    list.append(item);
  }
}

function drawCopies(delivery, cell) {
  const group = element("span", undefined, "copies");
  const attempts = delivery.attempts.slice(0, MAX_COPIES);
  let lastFailed = -1;
  attempts.forEach((a, i) => { if (!(a.httpStatus >= 200 && a.httpStatus < 300)) lastFailed = i; });
  const parts = [];
  attempts.forEach((attempt, i) => {
    const ok = attempt.httpStatus >= 200 && attempt.httpStatus < 300;
    const rect = element("span", undefined, "copy " + (ok ? "hit" : i === lastFailed ? "fail last" : "fail"));
    rect.title = "#" + attempt.number + " " +
      (attempt.httpStatus ? "HTTP " + attempt.httpStatus : "no response") +
      " · " + attempt.latencyMs + " ms";
    if (attempt.error) rect.title += " · " + attempt.error;
    parts.push(attempt.httpStatus ? String(attempt.httpStatus) : "no response");
    group.append(rect);
  });
  if ((delivery.status === "QUEUED" || delivery.status === "RETRYING") && attempts.length < MAX_COPIES) {
    const pending = element("span", undefined, "copy pending");
    pending.title = "Next attempt pending";
    group.append(pending);
  }
  group.setAttribute("role", "img");
  group.setAttribute("aria-label", delivery.attempts.length + " attempts" +
    (parts.length ? ": " + parts.join(", ") : ""));
  cell.append(group);
  return group;
}

function drawDeliveries(view, all) {
  for (const tab of document.querySelectorAll(".tab")) {
    const status = tab.dataset.status;
    const count = status ? all.filter(d => d.status === status).length : all.length;
    tab.querySelector("em").textContent = count;
  }
  const guide = get("guide");
  if (view.length) {
    guide.hidden = false;
    guide.textContent = clock(view[0].createdAt) + " — " + clock(view[view.length - 1].createdAt);
  } else {
    guide.hidden = true;
  }

  const table = get("deliveries-table");
  for (const body of table.querySelectorAll("tbody")) body.remove();
  if (!view.length) {
    const body = element("tbody");
    const row = element("tr");
    const cell = element("td", "No deliveries match this view.", "empty-cell");
    cell.colSpan = 6;
    row.append(cell);
    body.append(row);
    table.append(body);
    return;
  }
  for (const delivery of view) {
    const wasOpen = expanded.has(delivery.id);
    const prev = attemptCounts.get(delivery.id) || 0;
    attemptCounts.set(delivery.id, delivery.attempts.length);

    const body = element("tbody", undefined, wasOpen ? "expanded" : undefined);
    const row = element("tr");

    const statusCell = element("td");
    statusCell.append(element("span", STATUS_LABEL[delivery.status] || delivery.status,
      "st " + delivery.status.toLowerCase()));
    row.append(statusCell);

    const eventCell = element("td");
    const toggle = element("button", delivery.eventType, "event-toggle");
    toggle.type = "button";
    toggle.setAttribute("aria-expanded", String(wasOpen));
    toggle.onclick = () => {
      const open = !expanded.has(delivery.id);
      if (open) expanded.add(delivery.id); else expanded.delete(delivery.id);
      body.classList.toggle("expanded", open);
      toggle.setAttribute("aria-expanded", String(open));
      detail.hidden = !open;
    };
    eventCell.append(toggle);
    row.append(eventCell);

    const copiesCell = element("td");
    const copies = drawCopies(delivery, copiesCell);
    const rects = copies.querySelectorAll(".copy:not(.pending)");
    if (delivery.attempts.length > prev && prev > 0 && rects.length) {
      rects[rects.length - 1].classList.add("print");
    }
    row.append(copiesCell);

    row.append(element("td", lastResult(delivery), "lastevent"));

    const created = element("td", clock(delivery.createdAt), "created");
    created.title = stamp(delivery.createdAt);
    row.append(created);

    const actionCell = element("td");
    if (delivery.replayable) {
      actionCell.append(action("Replay", async () => {
        await api("/deliveries/" + encodeURIComponent(delivery.id) + "/replay", {method: "POST"});
        report("Delivery queued for replay.");
      }, true));
    }
    row.append(actionCell);
    body.append(row);

    const detail = element("tr", undefined, "detail-row");
    detail.hidden = !wasOpen;
    const detailCell = element("td");
    detailCell.colSpan = 6;

    const ids = element("dl", undefined, "detail-grid");
    for (const [label, value] of [["Delivery ID", delivery.id], ["Event ID", delivery.eventId],
        ["Endpoint ID", delivery.endpointId]]) {
      const pair = element("div");
      pair.append(element("dt", label), element("dd", value));
      ids.append(pair);
    }
    detailCell.append(ids);

    const attemptsList = element("ul", undefined, "attempt-list");
    if (!delivery.attempts.length) {
      attemptsList.append(element("li", "No attempt recorded yet."));
    }
    for (const attempt of delivery.attempts) {
      const ok = attempt.httpStatus >= 200 && attempt.httpStatus < 300;
      const item = element("li");
      item.append(element("span", undefined, "mark " + (ok ? "hit" : "fail")),
        element("span", "#" + attempt.number + " · " +
          (attempt.httpStatus ? "HTTP " + attempt.httpStatus : "no HTTP response") + " · " +
          attempt.latencyMs + " ms" + (attempt.error ? " · " + attempt.error : "")));
      attemptsList.append(item);
    }
    detailCell.append(attemptsList);
    detail.append(detailCell);
    body.append(detail);
    table.append(body);
  }
}

function setStep(id, done, subtext) {
  const step = get(id);
  step.classList.toggle("done", done);
  step.querySelector(".sub").textContent = subtext;
  let hidden = step.querySelector(".step-state");
  if (done && !hidden) {
    hidden = element("span", "(done)", "vh step-state");
    step.querySelector("b").after(hidden);
  } else if (!done && hidden) {
    hidden.remove();
  }
}

function drawSteps(endpoints, deliveries) {
  const demo = endpoints.filter(e => e.url.includes("/demo/receiver/"));
  const recent = demo[demo.length - 1];
  setStep("step-register", demo.length > 0, recent
    ? shortUrl(recent.url).replace("demo/receiver/", "") + " · " +
      recent.eventTypes.join(", ") + " · " + recent.maxRetries + " retries"
    : "Use OK, Flaky, or Fail in Register endpoint.");
  setStep("step-publish", deliveries.length > 0,
    lastPublishResult || "Publish order.created from the Publish panel.");
  const replayable = deliveries.filter(d => d.replayable).length;
  setStep("step-replay", deliveries.some(d => d.status === "DELIVERED" && d.attempts.length > 1),
    replayable ? replayable + " in DLQ ready to replay" : "Retries appear as pale copies in Deliveries.");
}

async function refresh() {
  const version = ++refreshVersion;
  const calls = [api("/endpoints"), api("/deliveries")];
  if (filter) calls.push(api("/deliveries?status=" + encodeURIComponent(filter)));
  const [endpoints, all, view] = await Promise.all(calls);
  if (version === refreshVersion) {
    drawEndpoints(endpoints);
    drawDeliveries(view || all, all);
    drawSteps(endpoints, all);
  }
}

function submit(id, onSubmit) {
  get(id).addEventListener("submit", async event => {
    event.preventDefault();
    try {
      await onSubmit(new FormData(event.currentTarget));
      await refresh();
      polling = true;
    } catch (error) {
      report(error.message, true);
    }
  });
}

submit("access", async () => {
  polling = false;
  token = get("token").value.trim();
  try {
    await refresh();
  } catch (error) {
    token = "";
    throw error;
  }
  get("access").hidden = true;
  get("connected").hidden = false;
  report("Connected. The console refreshes every three seconds.");
});

submit("register", async fields => {
  await api("/endpoints", {method: "POST", body: {
    url: fields.get("url"), secret: fields.get("secret"), eventTypes: fields.get("eventTypes").split(",").map(t => t.trim()),
    rateLimitRpm: Number(fields.get("rateLimitRpm")), maxRetries: Number(fields.get("maxRetries"))
  }});
  get("secret").value = "";
  report("Endpoint registered.");
});

submit("publish", async fields => {
  let payload;
  try { payload = JSON.parse(fields.get("payload")); }
  catch (_) { throw new Error("Enter a valid JSON payload."); }
  const result = await api("/events", {
    method: "POST", key: fields.get("key").trim(), body: {type: fields.get("type").trim(), payload}
  });
  lastPublishResult = (result.deduplicated ? "Duplicate event" : "Event accepted") +
    " · " + result.endpointCount + " endpoints.";
  report(lastPublishResult);
});

function newSecret() {
  get("secret").value = Array.from(crypto.getRandomValues(new Uint8Array(24)),
    byte => byte.toString(16).padStart(2, "0")).join("");
}

get("generate").onclick = newSecret;
for (const button of document.querySelectorAll("[data-demo]")) {
  button.onclick = () => {
    get("endpoint-url").value = "http://127.0.0.1:8080/demo/receiver/" + button.dataset.demo;
    if (!get("secret").value) newSecret();
  };
}

for (const tab of document.querySelectorAll(".tab")) {
  tab.onclick = () => {
    filter = tab.dataset.status;
    for (const other of document.querySelectorAll(".tab")) {
      const on = other === tab;
      other.classList.toggle("on", on);
      other.setAttribute("aria-pressed", String(on));
    }
    refresh().catch(error => report(error.message, true));
  };
}

get("disconnect").onclick = () => {
  token = "";
  polling = false;
  refreshVersion++;
  filter = "";
  lastPublishResult = "";
  expanded.clear();
  attemptCounts.clear();
  get("token").value = "";
  get("access").hidden = false;
  get("connected").hidden = true;
  const table = get("deliveries-table");
  for (const body of table.querySelectorAll("tbody")) body.remove();
  const body = element("tbody");
  const row = element("tr");
  const cell = element("td", "Connect with your admin token to see the latest 100 deliveries.", "empty-cell");
  cell.colSpan = 6;
  row.append(cell);
  body.append(row);
  table.append(body);
  get("guide").hidden = true;
  for (const tab of document.querySelectorAll(".tab")) {
    const on = tab.dataset.status === "";
    tab.classList.toggle("on", on);
    tab.setAttribute("aria-pressed", String(on));
    tab.querySelector("em").textContent = "";
  }
  const list = get("endpoints");
  list.replaceChildren(element("li", "Connect to list endpoints.", "empty"));
  get("endpoint-count").textContent = "";
  drawSteps([], []);
  report("Disconnected. Enter your admin token to load endpoints and deliveries.");
};

setInterval(() => {
  if (polling) refresh().catch(error => {
    polling = false;
    report(error.message + " Reconnect to resume.", true);
  });
}, 3000);
