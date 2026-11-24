"use strict";
// Content half of the adapter. Runs in every top-level youtube.com page, talks to the app
// over a native port. All selectors and page-data paths that can break live in this file.

const page = window.wrappedJSObject;
const port = browser.runtime.connectNative("veneer");
const send = (type, data = {}) => {
  try { port.postMessage({ type, t: Date.now(), ...data }); } catch (e) { /* port closed */ }
};
// Serialise page-owned objects with the page's own JSON so nothing crosses compartments.
const pageJson = (value) => {
  try { return JSON.parse(page.JSON.stringify(value)); } catch (e) { return null; }
};

const ISOLATION_CSS = `
html, body { overflow: hidden !important; background: #000 !important; }
#masthead-container, #secondary, #below, #chat, ytd-popup-container,
tp-yt-iron-overlay-backdrop, ytd-consent-bump-v2-lightbox, #guide, ytd-mini-guide-renderer {
  display: none !important;
}
#movie_player {
  position: fixed !important; inset: 0 !important;
  width: 100vw !important; height: 100vh !important;
  z-index: 2147483647 !important; background: #000 !important;
}
#movie_player .html5-video-container, #movie_player video.html5-main-video {
  width: 100% !important; height: 100% !important;
  left: 0 !important; top: 0 !important; object-fit: contain !important;
}`;

let styleEl = null;
function setIsolation(on) {
  if (on && !styleEl) {
    styleEl = document.createElement("style");
    styleEl.id = "veneer-isolation";
    styleEl.textContent = ISOLATION_CSS;
    (document.head || document.documentElement).appendChild(styleEl);
  } else if (!on && styleEl) {
    styleEl.remove();
    styleEl = null;
  }
  send("isolation", { on: !!styleEl });
}

const video = () => document.querySelector("video.html5-main-video") || document.querySelector("video");
const player = () => {
  const el = document.getElementById("movie_player");
  return el ? el.wrappedJSObject : null;
};

function findAll(root, key, out = [], depth = 0) {
  if (!root || typeof root !== "object" || depth > 40) return out;
  if (Array.isArray(root)) {
    for (const item of root) findAll(item, key, out, depth + 1);
    return out;
  }
  for (const k of Object.keys(root)) {
    if (k === key) out.push(root[k]);
    else findAll(root[k], key, out, depth + 1);
  }
  return out;
}

const text = (node) => node?.simpleText ?? node?.runs?.map((r) => r.text).join("") ?? node?.content ?? "";

function readMeta() {
  const pr = pageJson(page.ytInitialPlayerResponse);
  const data = pageJson(page.ytInitialData);
  const meta = { hasPlayerResponse: !!pr, hasInitialData: !!data };
  if (pr) {
    const vd = pr.videoDetails || {};
    meta.videoId = vd.videoId;
    meta.title = vd.title;
    meta.channel = vd.author;
    meta.channelId = vd.channelId;
    meta.lengthSeconds = Number(vd.lengthSeconds || 0);
    meta.descriptionLength = (vd.shortDescription || "").length;
    meta.isLive = !!vd.isLiveContent;
    meta.playability = pr.playabilityStatus?.status;
    meta.playabilityReason = pr.playabilityStatus?.reason
      || text(pr.playabilityStatus?.errorScreen?.playerErrorMessageRenderer?.subreason);
    const formats = pr.streamingData?.adaptiveFormats || [];
    meta.audioFormats = formats.filter((f) => (f.mimeType || "").startsWith("audio/"))
      .map((f) => ({ itag: f.itag, mime: f.mimeType, bitrate: f.bitrate, quality: f.audioQuality }));
    meta.videoFormatCount = formats.filter((f) => (f.mimeType || "").startsWith("video/")).length;
    meta.adPlacements = (pr.adPlacements || []).length + (pr.adSlots || []).length;
  }
  if (data) {
    const chapters = findAll(data, "macroMarkersListItemRenderer");
    meta.chapters = chapters.slice(0, 50).map((c) => ({ title: text(c.title), at: text(c.timeDescription) }));
    const related = [
      ...findAll(data.contents?.twoColumnWatchNextResults?.secondaryResults, "compactVideoRenderer")
        .map((r) => ({ id: r.videoId, title: text(r.title) })),
      ...findAll(data.contents?.twoColumnWatchNextResults?.secondaryResults, "lockupViewModel")
        .map((r) => ({ id: r.contentId, title: text(r.metadata?.lockupMetadataViewModel?.title) })),
    ];
    meta.relatedCount = related.length;
    meta.relatedSample = related.slice(0, 3);
  }
  try { meta.visitorData = page.ytcfg?.get("VISITOR_DATA") || null; } catch (e) { meta.visitorData = null; }
  meta.cookieNames = document.cookie.split(";").map((c) => c.split("=")[0].trim()).filter(Boolean);
  return meta;
}

function readStats() {
  const p = player();
  const v = video();
  const stats = { hasPlayer: !!p, hasVideo: !!v };
  if (p) {
    for (const fn of ["getPlaybackQuality", "getAvailableQualityLevels", "getStatsForNerds", "getVideoStats", "getPlaybackRate"]) {
      try { stats[fn] = typeof p[fn] === "function" ? pageJson(p[fn]()) : "missing"; } catch (e) { stats[fn] = `error: ${e}`; }
    }
  }
  if (v) {
    stats.video = { w: v.videoWidth, h: v.videoHeight, rate: v.playbackRate, paused: v.paused, t: v.currentTime, d: v.duration };
  }
  return stats;
}

function setQuality(q) {
  const p = player();
  if (!p) return send("quality", { ok: false, error: "no player" });
  try {
    if (typeof p.setPlaybackQualityRange === "function") p.setPlaybackQualityRange(q, q);
    else p.setPlaybackQuality(q);
    send("quality", { ok: true, requested: q });
  } catch (e) {
    send("quality", { ok: false, error: String(e) });
  }
}

port.onMessage.addListener((msg) => {
  const v = video();
  switch (msg.cmd) {
    case "play": v?.play().catch((e) => send("error", { where: "play", error: String(e) })); break;
    case "pause": v?.pause(); break;
    case "seek": if (v) v.currentTime = msg.to; break;
    case "seekBy": if (v) v.currentTime = Math.max(0, v.currentTime + msg.by); break;
    case "speed": if (v) v.playbackRate = msg.rate; break;
    case "quality": setQuality(msg.q); break;
    case "isolate": setIsolation(msg.on); break;
    case "stats": send("stats", { stats: readStats() }); break;
    case "meta": send("meta", { meta: readMeta() }); break;
  }
});

send("hello", { url: location.href, ua: navigator.userAgent, w: window.innerWidth, h: window.innerHeight });
if (location.hostname.startsWith("consent.")) send("consent", { kind: "redirect", url: location.href });

let hookedVideo = null;
let adShowing = false;
let consentDialogSeen = false;
let lastTimeSent = 0;

function hookVideo(v) {
  if (hookedVideo === v) return;
  hookedVideo = v;
  for (const ev of ["playing", "pause", "ended", "waiting", "ratechange", "error", "loadedmetadata", "seeked"]) {
    v.addEventListener(ev, () => send("video", {
      ev, pos: v.currentTime, dur: v.duration, rate: v.playbackRate, paused: v.paused, ad: adShowing,
    }));
  }
  v.addEventListener("timeupdate", () => {
    const now = Date.now();
    if (now - lastTimeSent < 1000) return;
    lastTimeSent = now;
    send("time", { pos: v.currentTime, dur: v.duration, rate: v.playbackRate, paused: v.paused, ad: adShowing });
  });
}

function poll() {
  const v = video();
  if (v) hookVideo(v);
  const mp = document.getElementById("movie_player");
  const ad = !!mp && (mp.classList.contains("ad-showing") || mp.classList.contains("ad-interrupting"));
  if (ad !== adShowing) {
    adShowing = ad;
    send("ad", { showing: ad });
  }
  if (!consentDialogSeen && document.querySelector("ytd-consent-bump-v2-lightbox, form[action*='consent.youtube.com']")) {
    consentDialogSeen = true;
    send("consent", { kind: "dialog" });
  }
}
setInterval(poll, 250);

document.addEventListener("DOMContentLoaded", () => {
  send("meta", { meta: readMeta() });
});
// YouTube is a single-page app; this fires after every in-page navigation.
document.addEventListener("yt-navigate-finish", () => send("navigate", { url: location.href }));
