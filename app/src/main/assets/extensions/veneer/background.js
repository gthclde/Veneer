"use strict";
// Background half of the adapter: consent pre-seeding and cookie inspection.

// "Reject all" consent, sent with every YouTube request that carries no consent cookie yet,
// so the consent page is never served. Nothing is stored for it.
const CONSENT_COOKIE = "SOCS=CAI";
let presetConsent = true;

// A saved light theme ("PREF" flag 174, f6=80000), set before the first page of a fresh cookie
// store loads. Without a saved theme the page compares its theme with the browser's
// prefers-color-scheme at start and, if they differ, reloads itself ("&themeRefresh=1"),
// restarting the first video after every app start (owner's logs, 2026-12-12). The store is
// the private session's, discarded with it.
const THEME_COOKIE = { name: "PREF", value: "f6=80000" };

// JSON round trip before every message: GeckoView crashes the app on NaN or Infinity.
const clean = (value) => JSON.parse(JSON.stringify(value));
let lastStoreId = null;
let bgPort = null;
const report = (msg) => { try { bgPort?.postMessage(clean(msg)); } catch (e) { /* not connected */ } };

browser.webRequest.onBeforeSendHeaders.addListener(
  (details) => {
    const headers = details.requestHeaders;
    const cookie = headers.find((h) => h.name.toLowerCase() === "cookie");
    let presetTheme = false;
    if (details.type === "main_frame") {
      // Cookies the very first request of a play carries: anything here survived from earlier.
      lastStoreId = details.cookieStoreId || lastStoreId;
      if (!cookie || !/(^|;\s*)PREF=/.test(cookie.value)) {
        presetTheme = true;
        // For the page's own script, which reads document.cookie; the header below is for
        // this request, which the cookie would be too late for.
        browser.cookies.set({
          url: "https://www.youtube.com/",
          domain: ".youtube.com",
          path: "/",
          secure: true,
          name: THEME_COOKIE.name,
          value: THEME_COOKIE.value,
          storeId: details.cookieStoreId,
        }).catch((e) => report({ type: "themePresetFailed", error: String(e) }));
      }
      report({
        type: "firstRequestCookies",
        url: details.url,
        storeId: details.cookieStoreId,
        incognito: details.incognito,
        names: cookie ? cookie.value.split(";").map((c) => c.split("=")[0].trim()) : [],
        presetConsent,
        presetTheme,
      });
    }
    const add = [];
    if (presetConsent && !(cookie && /(^|;\s*)SOCS=/.test(cookie.value))) add.push(CONSENT_COOKIE);
    if (presetTheme) add.push(`${THEME_COOKIE.name}=${THEME_COOKIE.value}`);
    if (add.length === 0) return {};
    if (cookie) {
      cookie.value = [cookie.value, ...add].join("; ");
    } else {
      headers.push({ name: "Cookie", value: add.join("; ") });
    }
    return { requestHeaders: headers };
  },
  { urls: ["*://*.youtube.com/*"] },
  ["blocking", "requestHeaders"],
);

async function countCookies() {
  const result = { stores: {}, total: 0, errors: [] };
  let storeIds = ["firefox-default", "firefox-private", ...(lastStoreId ? [lastStoreId] : [])];
  try {
    const stores = await browser.cookies.getAllCookieStores();
    storeIds = [...new Set([...storeIds, ...stores.map((s) => s.id)])];
  } catch (e) {
    result.errors.push(`getAllCookieStores: ${e}`);
  }
  for (const storeId of storeIds) {
    try {
      const cookies = await browser.cookies.getAll({ storeId, firstPartyDomain: null, partitionKey: {} });
      result.stores[storeId] = cookies.length;
      result.total += cookies.length;
    } catch (e) {
      result.errors.push(`${storeId}: ${e}`);
    }
  }
  return result;
}

// The page script (content.js, everything that knows YouTube's pages) is registered here, not
// in the manifest, so the app can choose it: the built-in file, or a downloaded and verified
// adapter update (its text). A new registration applies to pages opened afterwards; every
// video is a new page. If the app does not answer soon, or registering its choice fails, the
// built-in file is used, so a page never runs without the adapter.
let registered = null;
let registering = Promise.resolve();
function useAdapter(code, label) {
  registering = registering.then(async () => {
    const options = (js) => ({ matches: ["*://*.youtube.com/*"], js, runAt: "document_start", allFrames: false });
    try { if (registered) await registered.unregister(); } catch (e) { /* already gone */ }
    registered = null;
    try {
      registered = await browser.contentScripts.register(options(code ? [{ code }] : [{ file: "content.js" }]));
      return { label, ok: true };
    } catch (e) {
      try {
        registered = await browser.contentScripts.register(options([{ file: "content.js" }]));
        return { label, ok: false, error: String(e), used: "built in" };
      } catch (e2) {
        return { label, ok: false, error: String(e), fallbackError: String(e2) };
      }
    }
  });
  return registering;
}
setTimeout(() => { if (!registered) useAdapter(null, "built in (the app did not choose)"); }, 5000);

// The app may register its side of the port a moment after this script starts, in which
// case the first connection is dropped. Retry until it holds.
let attempts = 0;
function connect() {
  const port = browser.runtime.connectNative("veneerBg");
  bgPort = port;
  port.onMessage.addListener(async (msg) => {
    if (msg.cmd === "cookieCount") {
      port.postMessage(clean({ type: "cookieCount", tag: msg.tag, ...(await countCookies()) }));
    } else if (msg.cmd === "useAdapter") {
      port.postMessage(clean({ type: "adapterRegistered", ...(await useAdapter(msg.code || null, msg.label)) }));
    } else if (msg.cmd === "presetConsent") {
      presetConsent = !!msg.on;
      port.postMessage(clean({ type: "presetConsent", on: presetConsent }));
    }
  });
  port.onDisconnect.addListener(() => {
    if (bgPort === port) bgPort = null;
    if (++attempts < 40) setTimeout(connect, 500);
  });
  port.postMessage(clean({ type: "bgReady", attempt: attempts }));
}
connect();
