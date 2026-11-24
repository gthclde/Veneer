"use strict";
// Background half of the adapter: consent pre-seeding and cookie inspection.

// "Reject all" consent, sent with every YouTube request that carries no consent cookie yet,
// so the consent page is never served. Nothing is stored for it.
const CONSENT_COOKIE = "SOCS=CAI";
let presetConsent = true;

// JSON round trip before every message: GeckoView crashes the app on NaN or Infinity.
const clean = (value) => JSON.parse(JSON.stringify(value));
let lastStoreId = null;
let bgPort = null;
const report = (msg) => { try { bgPort?.postMessage(clean(msg)); } catch (e) { /* not connected */ } };

browser.webRequest.onBeforeSendHeaders.addListener(
  (details) => {
    const headers = details.requestHeaders;
    const cookie = headers.find((h) => h.name.toLowerCase() === "cookie");
    if (details.type === "main_frame") {
      // Cookies the very first request of a play carries: anything here survived from earlier.
      lastStoreId = details.cookieStoreId || lastStoreId;
      report({
        type: "firstRequestCookies",
        url: details.url,
        storeId: details.cookieStoreId,
        incognito: details.incognito,
        names: cookie ? cookie.value.split(";").map((c) => c.split("=")[0].trim()) : [],
        presetConsent,
      });
    }
    if (!presetConsent) return {};
    if (cookie) {
      if (/(^|;\s*)SOCS=/.test(cookie.value)) return {};
      cookie.value = `${cookie.value}; ${CONSENT_COOKIE}`;
    } else {
      headers.push({ name: "Cookie", value: CONSENT_COOKIE });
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

// The app may register its side of the port a moment after this script starts, in which
// case the first connection is dropped. Retry until it holds.
let attempts = 0;
function connect() {
  const port = browser.runtime.connectNative("veneerBg");
  bgPort = port;
  port.onMessage.addListener(async (msg) => {
    if (msg.cmd === "cookieCount") {
      port.postMessage(clean({ type: "cookieCount", tag: msg.tag, ...(await countCookies()) }));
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
