"use strict";
// Content half of the adapter. Runs in every top-level youtube.com page, talks to the app
// over a native port. All selectors and page-data paths that can break live in this file.

const page = window.wrappedJSObject;
const port = browser.runtime.connectNative("veneer");
// Every message goes through a JSON round trip: GeckoView 160 cannot convert NaN or
// Infinity (a video's duration during a stream switch, for example) and crashes the whole
// app on them (NullPointerException in WebExtension.Port.portMessage).
const clean = (value) => JSON.parse(JSON.stringify(value));
const send = (type, data = {}) => {
  try { port.postMessage(clean({ type, t: Date.now(), ...data })); } catch (e) { /* port closed */ }
};
// Serialise page-owned objects with the page's own JSON so nothing crosses compartments.
const pageJson = (value) => {
  try { return JSON.parse(page.JSON.stringify(value)); } catch (e) { return null; }
};

// Settings the app passes in the URL fragment, readable before any YouTube script runs:
// #veneer=codecs:noav1 (or codecs:h264), audio:original+de, quality:hd720, qualitymin:tiny.
// The fragment is
// removed again straight away.
const launch = (() => {
  const m = location.hash.match(/veneer=([^&]*)/);
  const opts = {};
  if (m) {
    for (const part of decodeURIComponent(m[1]).split(",")) {
      const [k, v] = part.split(":");
      opts[k] = v;
    }
    history.replaceState(history.state, "", location.href.replace(/#.*$/, ""));
  }
  return opts;
})();
const expectedVideoId = new URLSearchParams(location.search).get("v");

// Audio preselect (issue #50): YouTube's player remembers a chosen audio track in
// localStorage ("yt-player-user-settings", item 484 signed out, 483 signed in) and reads it
// before it starts loading media. Every Veneer page is a fresh private session, so that
// memory is empty and YouTube's default (often an automatic dub) wins. Writing the wanted
// track there as soon as the page's player data arrives, before the player is built, makes
// the first audio the wanted one: no switch, no reload. applyAudioPreference stays as the
// check and the fallback.
// The page may assign the player data more than once, the first time without any formats
// (owner's test of 0.29.1-local.1: nothing was preselected), so assignments without audio
// tracks are only counted and the first one that has them decides.
// --- machine: audiochoice (begin) -----------------------------------------------------------------
// Pure: no page access, so app/src/test/js can run it (issue #109).
// Preselect, per assignment of the player data: the first one that lists audio tracks decides
// (one track: nothing to choose; several: the wanted one, if any, is written). Up to 10
// assignments are counted for the log.
// Switch, per poll once playback has really started: no wanted track → done ("no matching
// track" / "single track"); the wanted one plays → done; else switch, wait 2 s and check again,
// at most 3 switches, then "gave up".
const AudioChoice = {
  preselectInitial: Object.freeze({ preselected: null, assignments: [] }),
  // ids: the audio track ids this assignment lists; resolve(): the wanted one among them or null.
  // write: the id to write into YouTube's memory, or null; log: whether this assignment decided.
  assigned(s, ids, resolve) {
    const assignments = s.assignments.length < 10 ? [...s.assignments, ids.length] : s.assignments;
    if (s.preselected !== null || ids.length === 0) return { state: { ...s, assignments }, write: null, log: false };
    if (ids.length === 1) return { state: { preselected: "", assignments }, write: null, log: false };
    const target = resolve() || "";
    return { state: { preselected: target, assignments }, write: target || null, log: true };
  },

  initial: Object.freeze({ phase: "idle", attempts: 0, target: null, waitUntil: 0 }),
  // Whether a check is due at t: not done, and not waiting for a switch to take.
  due(s, t) {
    return s.phase !== "done" && !(s.phase === "waiting" && t < s.waitUntil);
  },
  // Playback has started and current is a real track; ids: the tracks; resolve(): the wanted
  // id or null, asked once. result: what to log; switchTo: the id to switch to.
  check(s, t, current, ids, resolve) {
    if (!AudioChoice.due(s, t)) return { state: s, result: null, switchTo: null };
    s = { ...s, phase: "idle" };
    if (s.target === null) s = { ...s, target: resolve() };
    if (!s.target) return { state: { ...s, phase: "done" }, result: ids.length > 1 ? "no matching track" : "single track", switchTo: null };
    if (current === s.target) return { state: { ...s, phase: "done" }, result: "playing wanted track", switchTo: null };
    if (s.attempts >= 3) return { state: { ...s, phase: "done" }, result: "gave up", switchTo: null };
    return { state: { ...s, phase: "waiting", attempts: s.attempts + 1, waitUntil: t + 2000 }, result: "switching", switchTo: s.target };
  },
};
// --- machine: audiochoice (end) -------------------------------------------------------------------

let audioPre = AudioChoice.preselectInitial;
function preselectAudio(pr) {
  if (!launch.audio) return;
  const formats = audioFormatsOf(pr);
  const ids = [...new Set(formats.map((f) => f.audioTrack.id))];
  const r = AudioChoice.assigned(audioPre, ids, () => resolveAudioTarget(ids, formats));
  audioPre = r.state;
  if (!r.log) return;
  const target = r.write;
  const youtubeDefault = formats.find((f) => f.audioTrack.audioIsDefault)?.audioTrack?.id || null;
  let error = null;
  if (target) {
    try {
      const storage = page.localStorage;
      let items = {};
      try { items = JSON.parse(JSON.parse(storage.getItem("yt-player-user-settings")).data) || {}; } catch (e) { /* none yet */ }
      items["484"] = { stringValue: target };
      items["483"] = { stringValue: target };
      const now = Date.now();
      storage.setItem("yt-player-user-settings", JSON.stringify({ data: JSON.stringify(items), expiration: now + 30 * 86400000, creation: now }));
    } catch (e) { error = String(e); }
  }
  send("audio", { phase: "preselect", wanted: launch.audio, target, youtubeDefault, available: ids, assignments: audioPre.assignments, error });
}
function audioFormatsOf(pr) {
  return (pr?.streamingData?.adaptiveFormats || []).filter((f) => f.audioTrack && f.audioTrack.id);
}
if (launch.audio) {
  // The watch page assigns ytInitialPlayerResponse and builds the player in the same inline
  // script; a setter on the page's window sees the data first.
  try {
    let stored = page.ytInitialPlayerResponse;
    if (stored) preselectAudio(pageJson(stored));
    page.Object.defineProperty(page, "ytInitialPlayerResponse", cloneInto({
      configurable: true,
      enumerable: true,
      get() { return stored; },
      set(value) {
        stored = value;
        try { preselectAudio(pageJson(value)); } catch (e) { send("error", { where: "audio preselect", error: String(e) }); }
      },
    }, page, { cloneFunctions: true }));
  } catch (e) {
    send("error", { where: "audio preselect hook", error: String(e) });
  }
}

// Codec filter: hide codecs from YouTube's capability checks so its player never picks them
// (the same trick as the h264ify extension). Audio is never filtered.
function codecBlocked(type) {
  const t = String(type).toLowerCase();
  if (!t.startsWith("video/")) return false;
  if (launch.codecs === "noav1") return t.includes("av01");
  if (launch.codecs === "h264") return t.includes("av01") || t.includes("vp9") || t.includes("vp09") || t.includes("vp8");
  return false;
}
if (launch.codecs === "noav1" || launch.codecs === "h264") {
  try {
    const ms = page.MediaSource;
    const original = ms.isTypeSupported;
    exportFunction((type) => (codecBlocked(type) ? false : original.call(ms, type)), ms, { defineAs: "isTypeSupported" });
    const proto = page.HTMLMediaElement.prototype;
    const canPlay = proto.canPlayType;
    exportFunction(function (type) { return codecBlocked(type) ? "" : canPlay.call(this, type); }, proto, { defineAs: "canPlayType" });
  } catch (e) {
    send("error", { where: "codec filter", error: String(e) });
  }
}

// Quality preset (issue #90): the app used to ask for the chosen quality once the video
// played, and YouTube's switch from its own first stream flushed the buffer, which looked like
// a restart. Now the wanted quality is set before the first stream is picked, in two ways:
// YouTube's quality memory in localStorage ("yt-player-quality", read when the player picks
// its first stream; empty in Veneer's private sessions) and, as soon as the player API exists,
// setPlaybackQualityRange. setQuality, called by the app once the video plays, stays as the
// check and asks again only if YouTube plays something else.
// The app asks for a highest quality (quality) and, with its "Auto" on, a lowest one as well
// (qualitymin): YouTube then chooses by itself between the two. Without a lowest one the
// quality is fixed. The memory is only written for a fixed quality.
// --- machine: qualityrequest (begin) ---------------------------------------------------------
// Pure: no page access, so app/src/test/js can run it (issue #109).
// - preset: asked for once, before the first frame. The app's first request that wants the same
//   is skipped if YouTube plays it (asking again could switch streams for nothing); every
//   request uses the preset up.
// - request: asked for, then checked every 2.5 s; not reached: asked again, at most 3 checks.
// - A newer request replaces the one being checked: token names the request a check is for.
// - "auto" (apps before 0.36): no limit, reached at once.
// offered: the names of the steps the video has, [] while not known.
const QUALITY_HEIGHTS = { hd2160: 2160, hd1440: 1440, hd1080: 1080, hd720: 720, large: 480, medium: 360, small: 240, tiny: 144 };
const QualityRequest = {
  initial: Object.freeze({ preset: null, token: 0, lo: null, hi: null, attempt: 0, checking: false }),

  // The app's maximum may be more than the video has, and its minimum less: the nearest step
  // the video offers at or below the wanted one, or its lowest. Unchanged while not known.
  nearest(q, offered) {
    const steps = offered.filter((name) => QUALITY_HEIGHTS[name]).sort((a, b) => QUALITY_HEIGHTS[b] - QUALITY_HEIGHTS[a]);
    if (steps.length === 0 || steps.includes(q)) return q;
    return steps.find((name) => QUALITY_HEIGHTS[name] <= QUALITY_HEIGHTS[q]) || steps[steps.length - 1];
  },
  within(s, actual) {
    return s.hi === "auto" || (QUALITY_HEIGHTS[actual] >= QUALITY_HEIGHTS[s.lo] && QUALITY_HEIGHTS[actual] <= QUALITY_HEIGHTS[s.hi]);
  },

  preset(s, min, max, offered) {
    const lo = QualityRequest.nearest(min, offered);
    const hi = QualityRequest.nearest(max, offered);
    return { state: { ...s, preset: lo + "-" + hi }, lo, hi };
  },
  // min: left out or the same as q for a fixed quality; actual: what YouTube plays.
  // ask: whether to ask YouTube; false: the preset already did.
  request(s, q, min, offered, actual) {
    const auto = q === "auto";
    const hi = auto ? q : QualityRequest.nearest(q, offered);
    const lo = auto ? q : QualityRequest.nearest(QUALITY_HEIGHTS[min] && QUALITY_HEIGHTS[min] < QUALITY_HEIGHTS[q] ? min : q, offered);
    const state = { preset: s.preset === null ? null : "", token: s.token + 1, lo, hi, attempt: 1, checking: true };
    if (!auto && s.preset === lo + "-" + hi && QualityRequest.within(state, actual)) {
      return { state: { ...state, attempt: 0, checking: false }, ask: false };
    }
    return { state, ask: true };
  },
  // report: whether this check counts; again: ask once more, a check follows.
  check(s, token, actual) {
    if (token !== s.token || !s.checking) return { state: s, report: false, reached: false, again: false };
    const reached = QualityRequest.within(s, actual);
    const again = !reached && s.attempt < 3;
    return { state: again ? { ...s, attempt: s.attempt + 1 } : { ...s, checking: false }, report: true, reached, again };
  },
};
// --- machine: qualityrequest (end) -----------------------------------------------------------
const launchQuality = QUALITY_HEIGHTS[launch.quality]
  ? { max: launch.quality, min: QUALITY_HEIGHTS[launch.qualitymin] ? launch.qualitymin : launch.quality }
  : null;
let quality = QualityRequest.initial;
if (launchQuality && launchQuality.min === launchQuality.max) {
  let error = null;
  let before = null;
  try {
    const storage = page.localStorage;
    before = storage.getItem("yt-player-quality");
    const height = QUALITY_HEIGHTS[launch.quality];
    const now = Date.now();
    storage.setItem("yt-player-quality", JSON.stringify({
      data: JSON.stringify({ quality: height, previousQuality: height }),
      expiration: now + 30 * 86400000,
      creation: now,
    }));
  } catch (e) { error = String(e); }
  send("quality", { phase: "preset-storage", wanted: launch.quality, before, error });
}
const offeredQualities = () => pageJson(api("getAvailableQualityLevels")) || [];
// From the poll: once, as soon as YouTube's player offers its API (before the first frame).
function presetQualityByApi() {
  if (quality.preset !== null || !launchQuality) return;
  const p = player();
  if (!p || typeof p.setPlaybackQualityRange !== "function") return;
  const { state, lo: min, hi: max } = QualityRequest.preset(quality, launchQuality.min, launchQuality.max, offeredQualities());
  quality = state;
  const v = video();
  api("setPlaybackQualityRange", min, max);
  send("quality", {
    phase: "preset-api", wanted: max, min,
    youtube: api("getPlaybackQuality") || null,
    started: !!v && v.currentTime > 0,
  });
}

const ISOLATION_CSS = `
html, body { overflow: hidden !important; background: #000 !important; }
#masthead-container, #secondary, #below, #chat, ytd-popup-container,
tp-yt-iron-overlay-backdrop, ytd-consent-bump-v2-lightbox, #guide, ytd-mini-guide-renderer, ytd-miniplayer {
  display: none !important;
}
#movie_player {
  position: fixed !important; inset: 0 !important;
  width: 100vw !important; height: 100vh !important;
  z-index: 2147483647 !important; background: #000 !important;
}
/* The app has its own controls. Inside YouTube's player only the video, the buffering spinner
   and the caption area stay visible; everything else (controls, end screens, overlays, whatever
   YouTube adds or renames later) is hidden by this allow-list. */
#movie_player > :not(.html5-video-container):not(.ytp-spinner):not(.ytp-caption-window-container) {
  display: none !important;
}
#movie_player .html5-video-container, #movie_player video.html5-main-video {
  width: 100% !important; height: 100% !important;
  left: 0 !important; top: 0 !important; object-fit: contain !important;
}`;

let styleEl = null;
let sizeEl = null;
function setIsolation(on) {
  if (on && !styleEl) {
    styleEl = document.createElement("style");
    styleEl.id = "veneer-isolation";
    styleEl.textContent = ISOLATION_CSS;
    sizeEl = document.createElement("style");
    sizeEl.id = "veneer-size";
    (document.head || document.documentElement).append(styleEl, sizeEl);
    fitToView();
  } else if (!on && styleEl) {
    styleEl.remove();
    sizeEl.remove();
    styleEl = null;
    sizeEl = null;
  }
  send("isolation", { on: !!styleEl });
}

// While isolated, the page must never be scrolled: the player sits at the top left of the view.
// Something (YouTube's own code, or Gecko after the app was in the background) scrolled it once,
// leaving the video shifted down (owner's report, 2026-11-30). Every scroll is undone at once,
// and the app asks for a check when it comes back to the foreground. What was off is logged.
function viewportReport() {
  const vv = window.visualViewport;
  const r = document.getElementById("movie_player")?.getBoundingClientRect();
  const round = (n) => Math.round(n * 10) / 10;
  return {
    scroll: [round(window.scrollX), round(window.scrollY)],
    visual: vv ? [round(vv.pageLeft), round(vv.pageTop), round(vv.width), round(vv.height), round(vv.scale)] : null,
    window: [window.innerWidth, window.innerHeight],
    player: r ? [round(r.left), round(r.top), round(r.width), round(r.height)] : null,
  };
}
// The player takes the size of the visible area (the visual viewport), not of the page's window.
// Back from picture-in-picture, Gecko once kept the window at a taller size (980x1385) while only
// 980x551 was visible; the player filled the window and centred the video in it, so only the top
// of the video showed (owner's log, 2026-12-13; turning the phone fixed it).
function fitToView() {
  const vv = window.visualViewport;
  if (!sizeEl || !vv) return;
  const css = `#movie_player { width: ${vv.width}px !important; height: ${vv.height}px !important; }`;
  if (sizeEl.textContent !== css) sizeEl.textContent = css;
}
let viewportSentAt = 0;
function keepInPlace(reason, always = false) {
  if (!styleEl) return;
  const before = viewportReport();
  const shifted = before.scroll[0] !== 0 || before.scroll[1] !== 0
    || (before.visual && (before.visual[0] !== 0 || before.visual[1] !== 0))
    || (before.player && (Math.abs(before.player[0]) > 1 || Math.abs(before.player[1]) > 1));
  const misfit = !!(before.player && before.visual
    && (Math.abs(before.player[2] - before.visual[2]) > 1 || Math.abs(before.player[3] - before.visual[3]) > 1));
  fitToView();
  if (shifted) {
    window.scrollTo(0, 0);
    if (document.scrollingElement) { document.scrollingElement.scrollTop = 0; document.scrollingElement.scrollLeft = 0; }
  }
  if (always || ((shifted || misfit) && Date.now() - viewportSentAt > 1000)) {
    viewportSentAt = Date.now();
    send("viewport", { reason, shifted, misfit, before, after: shifted || misfit ? viewportReport() : undefined });
  }
}
window.addEventListener("scroll", () => keepInPlace("scroll"), { passive: true });
window.visualViewport?.addEventListener("scroll", () => keepInPlace("visual viewport scroll"));
window.visualViewport?.addEventListener("resize", () => keepInPlace("visual viewport resize"));
window.addEventListener("resize", () => keepInPlace("window resize"));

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

// xtags is a base64 protobuf; "acont" says whether an audio track is the original or a dub.
function audioContent(xtags) {
  if (!xtags) return undefined;
  try {
    const raw = atob(xtags.replace(/-/g, "+").replace(/_/g, "/"));
    const m = raw.match(/acont[^a-z]*([a-z-]+)/);
    return m ? m[1] : undefined;
  } catch (e) { return undefined; }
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
    meta.description = vd.shortDescription || "";
    meta.viewCount = Number(vd.viewCount || 0);
    meta.publishDate = pr.microformat?.playerMicroformatRenderer?.publishDate || null;
    // On air now. (isLiveContent is also true for a stream long after it ended.)
    meta.isLive = vd.isLive === true;
    liveStream = meta.isLive;
    meta.playability = pr.playabilityStatus?.status;
    meta.playabilityReason = pr.playabilityStatus?.reason
      || text(pr.playabilityStatus?.errorScreen?.playerErrorMessageRenderer?.subreason);
    const formats = pr.streamingData?.adaptiveFormats || [];
    meta.audioFormats = formats.filter((f) => (f.mimeType || "").startsWith("audio/"))
      .map((f) => ({
        itag: f.itag, mime: f.mimeType, bitrate: f.bitrate, quality: f.audioQuality,
        track: f.audioTrack ? { id: f.audioTrack.id, name: f.audioTrack.displayName, isDefault: f.audioTrack.audioIsDefault } : undefined,
        content: audioContent(f.xtags),
      }));
    meta.audioTracks = [...new Map(meta.audioFormats.filter((f) => f.track).map((f) => [f.track.id, { ...f.track, content: f.content }])).values()];
    meta.videoFormatCount = formats.filter((f) => (f.mimeType || "").startsWith("video/")).length;
    meta.adPlacements = (pr.adPlacements || []).length + (pr.adSlots || []).length;
    // Subtitles: the tracks YouTube offers (kind "asr" = generated automatically).
    meta.captions = (pr.captions?.playerCaptionsTracklistRenderer?.captionTracks || []).map((t) => ({
      languageCode: t.languageCode, name: text(t.name), kind: t.kind || null, vssId: t.vssId || null,
    }));
    // Seek-bar previews: YouTube's storyboard description (sprite sheets of small frames).
    meta.storyboard = pr.storyboards?.playerStoryboardSpecRenderer?.spec || null;
  }
  if (data) {
    const chapters = findAll(data, "macroMarkersListItemRenderer");
    const seen = new Set();
    meta.chapters = chapters
      .map((c) => ({ title: text(c.title), at: text(c.timeDescription), start: c.onTap?.watchEndpoint?.startTimeSeconds }))
      .filter((c) => !seen.has(c.at + c.title) && seen.add(c.at + c.title)).slice(0, 100);
    // Related videos are handed over as YouTube wrote them; the app reads them with the same
    // code as search and channel pages (PageParsers), so one fix covers all three.
    const secondary = data.contents?.twoColumnWatchNextResults?.secondaryResults;
    meta.related = [
      ...findAll(secondary, "compactVideoRenderer").map((r) => ({ compactVideoRenderer: r })),
      ...findAll(secondary, "lockupViewModel").map((r) => ({ lockupViewModel: r })),
    ].slice(0, 40);
    meta.comments = readComments(data);
    // The channel's picture next to its name; the last one listed is the largest.
    meta.channelAvatar = findAll(data, "videoOwnerRenderer")[0]?.thumbnail?.thumbnails?.at(-1)?.url || null;
  }
  meta.likes = readLikes(pr, data);
  try { meta.visitorData = page.ytcfg?.get("VISITOR_DATA") || null; } catch (e) { meta.visitorData = null; }
  // What the app's own "load more" requests need to look like this page's (client name, version, language).
  try {
    const client = pageJson(page.ytcfg?.get("INNERTUBE_CONTEXT"))?.client || {};
    meta.client = {
      name: client.clientName, version: client.clientVersion, hl: client.hl, gl: client.gl,
      visitorData: client.visitorData || meta.visitorData, nameId: String(page.ytcfg?.get("INNERTUBE_CONTEXT_CLIENT_NAME") ?? ""),
    };
  } catch (e) { meta.client = null; }
  meta.cookieNames = document.cookie.split(";").map((c) => c.split("=")[0].trim()).filter(Boolean);
  return meta;
}

// Comments (issue #3): the tokens the page's own comment section would load with, so opening
// the comments in the app costs no page load. "top" and "newest" are the two sort orders;
// "message" is the page's text when comments are turned off.
function readComments(data) {
  const panel = (data.engagementPanels || []).map((p) => p.engagementPanelSectionListRenderer)
    .find((p) => p?.targetId === "engagement-panel-comments-section");
  const header = panel?.header?.engagementPanelTitleHeaderRenderer;
  const sorts = header?.menu?.sortFilterSubMenuRenderer?.subMenuItems || [];
  const sortToken = (i) => sorts[i]?.serviceEndpoint?.continuationCommand?.token || null;
  const section = findAll(data.contents?.twoColumnWatchNextResults?.results, "itemSectionRenderer")
    .find((s) => s.sectionIdentifier === "comment-item-section");
  const first = findAll(section, "continuationCommand")[0]?.token || null;
  // Without its "Learn more" link: "Comments are turned off."
  const plain = (node) => (node?.runs ? node.runs.filter((r) => !r.navigationEndpoint).map((r) => r.text).join("") : text(node)).trim();
  const message = findAll(section, "messageRenderer").map((m) => plain(m.text) || plain(m.subtext))[0] || null;
  if (!section && !panel) return null;
  return { count: text(header?.contextualInfo) || null, top: sortToken(0) || first, newest: sortToken(1), message };
}

// A video's likes (issue #78). The exact number is in the page's own description of the video;
// the like button only carries the short one ("12K") and, for screen readers, a sentence with
// the number in it. "source" goes to the log, to see which of them YouTube still fills.
// Nothing when the uploader hides the count.
function readLikes(pr, data) {
  const exact = Number(pr?.microformat?.playerMicroformatRenderer?.likeCount);
  if (exact > 0) return { count: exact, text: null, source: "microformat" };
  const segmented = findAll(data?.contents?.twoColumnWatchNextResults?.results, "segmentedLikeDislikeButtonViewModel")[0];
  const button = findAll(segmented?.likeButtonViewModel, "buttonViewModel")[0];
  if (!button) return null;
  // "like this video along with 12,345 other people": one number, grouped as the language does.
  const spoken = String(button.accessibilityText || "").match(/\d[\d.,\u00a0\u202f ]*\d|\d/g) || [];
  const digits = spoken.length === 1 ? spoken[0].replace(/\D/g, "") : "";
  const short = /\d/.test(button.title || "") ? button.title : null;
  // The sentence may also carry the short form ("12K", "1.2K"): a number counts as exact only
  // when the button shows the same digits, or when it has four or more and no decimal ending.
  const sameAsShort = short !== null && /^\d+$/.test(short.trim()) && short.trim() === digits;
  const whole = sameAsShort || (digits.length >= 4 && !/[.,]\d{1,2}$/.test(spoken[0])) ? Number(digits) : 0;
  if (whole > 0) return { count: whole, text: short, source: "button label" };
  return short ? { count: null, text: short, source: "button" } : null;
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
  // getVideoStats: fmt = video itag, afmt = audio itag actually playing.
  const vs = stats.getVideoStats;
  const sfn = stats.getStatsForNerds;
  stats.summary = {
    videoItag: vs?.fmt, audioItag: vs?.afmt,
    codecs: sfn?.codecs, resolution: sfn?.resolution, quality: stats.getPlaybackQuality,
  };
  if (v) {
    stats.video = { w: v.videoWidth, h: v.videoHeight, rate: v.playbackRate, paused: v.paused, t: v.currentTime, d: v.duration };
  }
  return stats;
}

// Quality: asked for through YouTube's player API, then checked: what YouTube plays is read
// back and reported (the app shows it). If YouTube did not take the request, it is asked again
// with the older call as well. From YouTube's player code: setPlaybackQuality(q) is the same
// as setPlaybackQualityRange(q, q), "auto" hands the choice back to YouTube, and YouTube lowers
// the quality by itself when frames are dropped (its "performance cap").
function qualityReport() {
  const q = video()?.getVideoPlaybackQuality?.();
  return {
    actual: api("getPlaybackQuality"),
    label: api("getPlaybackQualityLabel") || null,
    available: pageJson(api("getAvailableQualityLevels")) || [],
    preference: api("getUserPlaybackQualityPreference") || null,
    dropped: q ? q.droppedVideoFrames : null,
    frames: q ? q.totalVideoFrames : null,
    // The picture on screen: "actual" is what YouTube loads, which can be a minute ahead.
    w: video()?.videoWidth || 0,
    h: video()?.videoHeight || 0,
  };
}
// q: the highest quality wanted, or "auto" (apps before 0.36: no limit at all). min: the
// lowest; left out or the same as q for a fixed quality.
function setQuality(q, min) {
  const p = player();
  if (!p) return send("quality", { ok: false, error: "no player" });
  const { state, ask } = QualityRequest.request(quality, q, min, offeredQualities(), api("getPlaybackQuality"));
  quality = state;
  const { token, lo, hi } = state;
  if (!ask) {
    send("quality", { requested: hi, min: lo, ...qualityReport(), attempt: 0, reached: true, preset: true });
    return;
  }
  const request = (both) => {
    try {
      // "auto" hands the choice back to YouTube's own adaptive logic.
      if (hi === "auto") {
        api("setPlaybackQualityRange", "auto");
        api("setPlaybackQuality", "auto");
      } else {
        api("setPlaybackQualityRange", lo, hi);
        if (lo === hi && (both || typeof p.setPlaybackQualityRange !== "function")) api("setPlaybackQuality", hi);
      }
    } catch (e) {
      send("quality", { ok: false, error: String(e) });
    }
  };
  const checkLater = () => setTimeout(() => {
    const report = qualityReport();
    const { attempt } = quality;
    const r = QualityRequest.check(quality, token, report.actual);
    quality = r.state;
    if (!r.report) return;
    send("quality", { requested: hi, min: lo, ...report, attempt, reached: r.reached });
    if (r.again) {
      request(true);
      checkLater();
    }
  }, 2500);
  request(false);
  checkLater();
}

// YouTube's player API where it exists: after the end of a video it ignores play() on the
// <video> element and only restarts through playVideo()/seekTo().
const ENDED = 0;
function api(name, ...args) {
  const p = player();
  if (!p || typeof p[name] !== "function") return undefined;
  try { return p[name](...args); } catch (e) { send("error", { where: name, error: String(e) }); return undefined; }
}
const isEnded = () => api("getPlayerState") === ENDED || !!video()?.ended;

function play() {
  if (isEnded()) api("seekTo", 0, true);
  if (api("playVideo") === undefined && !player()) {
    video()?.play().catch((e) => send("error", { where: "play", error: String(e) }));
  }
}

function jumpTo(to) {
  const ended = isEnded();
  if (player()) api("seekTo", Math.max(0, to), true);
  else if (video()) video().currentTime = Math.max(0, to);
  if (ended) play();
}

// Seek, pause and play without a tick: cutting the sound off mid-wave clicks (owner's reports:
// on seeks, and a crackle each time a notification paused the video and it went on), so the
// volume is faded out over a few milliseconds before the jump or pause, and in once sound
// comes again.
// --- machine: fade (begin) ------------------------------------------------------------------
// Pure: no page access, so app/src/test/js can run it (issue #109).
// Phases: idle; out (fading out, then jump and/or pause); silent (jumped or started, waiting
// for sound); in (fading in); settle (paused, waiting for the last sound to be played).
// Gecko's audio output multiplies by the volume without smoothing it, so a big change while
// anything still sounds is a pop: the volume only goes back in a fade or when nothing sounds.
// - Without a playing, audible video there is nothing to fade: seek, pause and play act at once.
// - base is the volume to return to, kept from the first fade until idle, so quick seeks in a
//   row cannot ratchet it down.
// - A newer request takes a running fade over. While fading out: a new seek replaces the old
//   one, a pause and a seek both count, and play cancels only the pause.
// - A pause cancelled by play fades in again.
// - After a pause the volume goes back 0.3 s later: sound already handed to the phone is still
//   played for a moment.
// - Silent for 3 s although the video plays: the volume is put back. Still loading or paused:
//   it waits on, so late sound fades in too.
// token names the running fade: answers (fadedOut, sound, fadedIn, settled, timeout) of an older
// one are ignored.
const Fade = {
  initial: Object.freeze({ phase: "idle", token: 0, base: null, jump: null, pause: false }),

  // video: { paused, ended, muted, volume }, or null without one.
  canFade(s, video) {
    return !!video && !video.muted && !(s.base === null && video.volume === 0);
  },
  // Where a relative seek starts: the jump still to come, else the current position.
  position(s, current) {
    return s.phase === "out" && s.jump !== null ? s.jump : current;
  },

  seek(s, to, video) {
    if (!Fade.canFade(s, video) || video.paused || video.ended) return { state: { ...s, jump: null }, effects: [{ do: "jump", to }] };
    return Fade.out(s, video, to, s.phase === "out" && s.pause);
  },
  pause(s, video) {
    if (!Fade.canFade(s, video) || video.paused) return { state: s, effects: [{ do: "pause" }] };
    return Fade.out(s, video, s.phase === "out" ? s.jump : null, true);
  },
  play(s, video) {
    if (!Fade.canFade(s, video) || !video.paused) return { state: { ...s, pause: false }, effects: [{ do: "play" }] };
    const jump = s.phase === "out" && s.jump !== null ? [{ do: "jump", to: s.jump }] : [];
    const state = { phase: "silent", token: s.token + 1, base: s.base ?? video.volume, jump: null, pause: false };
    return { state, effects: [...jump, { do: "silence" }, { do: "awaitSound" }, { do: "play" }] };
  },
  out(s, video, jump, pause) {
    return { state: { phase: "out", token: s.token + 1, base: s.base ?? video.volume, jump, pause }, effects: [{ do: "fadeOut" }] };
  },

  fadedOut(s, token) {
    if (token !== s.token || s.phase !== "out") return { state: s, effects: [] };
    const effects = [];
    if (s.pause) effects.push({ do: "pause" });
    if (s.jump !== null && !s.pause) effects.push({ do: "awaitSound" });
    if (s.jump !== null) effects.push({ do: "jump", to: s.jump });
    if (s.pause) return { state: { ...s, phase: "settle", jump: null, pause: false }, effects: [...effects, { do: "awaitQuiet" }] };
    if (s.jump !== null) return { state: { ...s, phase: "silent", jump: null }, effects };
    return { state: { ...s, phase: "in" }, effects: [{ do: "fadeIn" }] };
  },
  sound(s, token) {
    if (token !== s.token || s.phase !== "silent") return { state: s, effects: [] };
    return { state: { ...s, phase: "in" }, effects: [{ do: "fadeIn" }] };
  },
  fadedIn(s, token) {
    if (token !== s.token || s.phase !== "in") return { state: s, effects: [] };
    return Fade.idle(s);
  },
  settled(s, token) {
    if (token !== s.token || s.phase !== "settle") return { state: s, effects: [] };
    return Fade.idle(s);
  },
  // loading: the video is paused or has nothing to play yet.
  timeout(s, token, loading) {
    if (token !== s.token || s.phase !== "silent") return { state: s, effects: [] };
    if (loading) return { state: s, effects: [{ do: "awaitLonger" }] };
    return { state: s, effects: [{ do: "volume", to: s.base }] };
  },
  idle(s) {
    return { state: { ...Fade.initial, token: s.token }, effects: [{ do: "volume", to: s.base }] };
  },
};
// --- machine: fade (end) --------------------------------------------------------------------

const FADE_OUT_MS = 70;
const FADE_IN_MS = 100;
const FADE_STEP_MS = 5; // small steps: each one is a jump in the sound
const SETTLE_MS = 300;
let fade = Fade.initial;

// Runs the machine's step and then its effects; v: the video they are for.
function runFade(v, { state, effects }) {
  fade = state;
  const { token, base } = state;
  for (const e of effects) {
    switch (e.do) {
      case "jump": jumpTo(e.to); break;
      case "pause": if (player()) api("pauseVideo"); else video()?.pause(); break;
      case "play": play(); break;
      case "silence": v.volume = 0.001; break;
      case "volume": v.volume = e.to; break;
      case "fadeOut": rampVolume(v, v.volume, 0, FADE_OUT_MS, token, () => runFade(v, Fade.fadedOut(fade, token))); break;
      case "fadeIn": rampVolume(v, 0, base, FADE_IN_MS, token, () => runFade(v, Fade.fadedIn(fade, token))); break;
      case "awaitSound": {
        // Sound again: right after the jump if the new spot is buffered, else when the player
        // plays (again) after loading it.
        const sound = () => runFade(v, Fade.sound(fade, token));
        v.addEventListener("playing", sound, { once: true });
        v.addEventListener("seeked", () => { if (v.readyState >= 3 && !v.paused) sound(); }, { once: true });
        awaitTimeout(v, token);
        break;
      }
      case "awaitLonger": awaitTimeout(v, token); break;
      case "awaitQuiet": setTimeout(() => runFade(v, Fade.settled(fade, token)), SETTLE_MS); break;
    }
  }
}
function awaitTimeout(v, token) {
  setTimeout(() => runFade(v, Fade.timeout(fade, token, v.paused || v.readyState < 3)), 3000);
}
function rampVolume(v, from, to, ms, token, done) {
  const steps = ms / FADE_STEP_MS;
  let i = 0;
  const step = () => {
    if (token !== fade.token) return;
    i++;
    // Never quite 0: YouTube's player may take a 0 for "muted".
    v.volume = Math.max(0.001, from + (to - from) * (i / steps));
    if (i >= steps) return done();
    setTimeout(step, FADE_STEP_MS);
  };
  step();
}
const fadeFacts = (v) => (v ? { paused: v.paused, ended: isEnded(), muted: v.muted, volume: v.volume } : null);
function seek(to) {
  const v = video();
  runFade(v, Fade.seek(fade, to, fadeFacts(v)));
}
function pauseSoftly() {
  const v = video();
  runFade(v, Fade.pause(fade, fadeFacts(v)));
}
function playSoftly() {
  const v = video();
  runFade(v, Fade.play(fade, fadeFacts(v)));
}

port.onMessage.addListener((msg) => {
  const v = video();
  switch (msg.cmd) {
    case "play": playSoftly(); break;
    case "pause": pauseSoftly(); break;
    case "seek": seek(msg.to); break;
    case "seekBy": if (v) seek(Fade.position(fade, v.currentTime) + msg.by); break;
    // Live streams: back to the live edge (YouTube's own call, as its "Live" button).
    case "seekLive": api("seekToLiveHead"); break;
    case "speed": if (v) v.playbackRate = msg.rate; break;
    case "quality": setQuality(msg.q, msg.min); break;
    case "isolate": setIsolation(msg.on); break;
    case "viewport": keepInPlace(msg.reason || "app", true); break;
    case "stats": send("stats", { stats: readStats() }); break;
    case "meta": send("meta", { meta: readMeta() }); break;
    case "captions": wantCaptions(msg.lang || null, msg.kind || null); break;
  }
});

// Subtitles through YouTube's player: its captions module draws them inside the video (the
// caption area is on the isolation allow-list). The app says what it wants (a language and
// kind, or off); a check in the poll loop compares that with what YouTube shows and corrects
// it, and tells the app what is really shown. Learned from YouTube's player code:
// - the track list leaves out generated ("asr") tracks unless asked with {includeAsr: true};
// - setOption("captions", "track", {}) is what YouTube's own "Off" does;
// - unloadModule("captions") leaves the module without a track list, after which no track can
//   be set any more, so it is never used;
// - YouTube turns subtitles on by itself for some videos (audio language differs from the page
//   language, uploader settings), so the app's choice is applied at every start.
// --- machine: captions (begin) --------------------------------------------------------------
// Pure: no page access, so app/src/test/js can run it. One check() per poll returns the next
// state and the effects to run (issue #109).
// - A new choice (want) is applied, checked every 0.5 s until it shows ("ok"), or given up after
//   10 tries, or left when the video has no such language ("no such track").
// - Once settled it is checked every 2 s. When YouTube changes the track by itself, the choice is
//   applied again, at most 3 times per choice, then left alone so the two never fight.
// - "Off": YouTube's own empty track, and from the 3rd try also its subtitles button if still on.
// - What shows is reported once the choice is settled (the runner sends it only when it changed).
// - No track list yet: alternately load the captions module and switch subtitles on.
const Captions = {
  initial: Object.freeze({ wanted: undefined, tries: 0, settled: true, fixes: 0, lastCheck: 0 }),

  // lang null: off.
  want(lang, kind) {
    return { wanted: lang ? { lang, kind: kind || null } : null, tries: 0, settled: false, fixes: 0, lastCheck: 0 };
  },

  matches(wanted, now) {
    if (wanted === null) return now === null;
    return now !== null && now.lang === wanted.lang && (now.kind || null) === (wanted.kind || null);
  },

  // t: now (ms); now: the track showing or null; on: YouTube says subtitles are on; tracks: a
  // function returning the track list, called only when needed (it asks the page).
  check(s, t, now, on, tracks) {
    if (s.wanted === undefined || t - s.lastCheck < (s.settled ? 2000 : 500)) return { state: s, effects: [] };
    s = { ...s, lastCheck: t };
    const base = { wanted: s.wanted, showing: now, on };
    const names = (list) => list.map((x) => x.languageCode + (x.kind ? "/" + x.kind : ""));
    if (Captions.matches(s.wanted, now)) {
      const effects = s.settled ? [] : [{ log: { ...base, ok: true, tries: s.tries } }];
      return { state: { ...s, settled: true }, effects: [...effects, { report: now }] };
    }
    const effects = [];
    if (s.settled) {
      if (s.fixes >= 3) return { state: s, effects: [{ report: now }] };
      s = { ...s, fixes: s.fixes + 1, tries: 0, settled: false };
      effects.push({ log: { ...base, result: "changed by YouTube", fix: s.fixes } });
    }
    if (s.tries >= 10) {
      return { state: { ...s, settled: true }, effects: [...effects, { log: { ...base, ok: false, result: "gave up", available: names(tracks()) } }, { report: now }] };
    }
    s = { ...s, tries: s.tries + 1 };
    if (s.wanted === null) {
      effects.push({ api: "off" });
      // Asked again after "off": the empty track may already have switched them off.
      if (s.tries >= 3) effects.push({ api: "toggleSubtitlesIfOn" });
      return { state: s, effects };
    }
    const list = tracks();
    if (!list.length) {
      effects.push({ api: s.tries % 2 === 1 ? "loadModule" : "toggleSubtitlesOn" });
      return { state: s, effects };
    }
    const w = s.wanted;
    const track = list.find((x) => x.languageCode === w.lang && (x.kind || null) === w.kind)
      || list.find((x) => x.languageCode === w.lang);
    if (!track) {
      return { state: { ...s, settled: true }, effects: [...effects, { log: { ...base, ok: false, result: "no such track", available: names(list) } }, { report: now }] };
    }
    effects.push({ api: "setTrack", track });
    return { state: s, effects };
  },
};
// --- machine: captions (end) ----------------------------------------------------------------

let captions = Captions.initial;
let captionsReported = "";

function captionsTracks() {
  return pageJson(api("getOption", "captions", "tracklist", cloneInto({ includeAsr: true }, page))) || [];
}
function captionsShowing() {
  const t = pageJson(api("getOption", "captions", "track")) || {};
  return t.languageCode ? { lang: t.languageCode, kind: t.kind || null, name: t.displayName || null } : null;
}
function wantCaptions(lang, kind) {
  captions = Captions.want(lang, kind);
  checkCaptions();
}
function reportCaptions(now) {
  const key = JSON.stringify(now);
  if (key === captionsReported) return;
  captionsReported = key;
  send("captionsShowing", { lang: now?.lang || null, kind: now?.kind || null, name: now?.name || null });
}
function checkCaptions() {
  if (captions.wanted === undefined || !player()) return;
  let list = null;
  const tracks = () => (list ??= captionsTracks());
  const { state, effects } = Captions.check(captions, Date.now(), captionsShowing(), api("isSubtitlesOn") === true, tracks);
  captions = state;
  for (const e of effects) {
    if (e.log) send("captions", e.log);
    else if ("report" in e) reportCaptions(e.report);
    else if (e.api === "off") api("setOption", "captions", "track", cloneInto({}, page));
    else if (e.api === "setTrack") api("setOption", "captions", "track", cloneInto(e.track, page));
    else if (e.api === "toggleSubtitlesIfOn") { if (api("isSubtitlesOn") === true) api("toggleSubtitles"); }
    else if (e.api === "loadModule") api("loadModule", "captions");
    else api(e.api);
  }
}

// webauthn: whether the page can reach WebAuthn; the app switches it off (see GeckoHost).
send("hello", { url: location.href, ua: navigator.userAgent, w: window.innerWidth, h: window.innerHeight, launch, webauthn: typeof page.PublicKeyCredential !== "undefined" });
if (location.hostname.startsWith("consent.")) send("consent", { kind: "redirect", url: location.href });

let hookedVideo = null;
// Set from the page data: a live stream, whose time messages say whether it is at the live edge.
let liveStream = false;
let qualityReported = false;
let endReported = false;
function reportEnded(source) {
  if (endReported) return;
  endReported = true;
  const v = video();
  send("video", { ev: "ended", source, pos: v?.currentTime, dur: v?.duration, rate: v?.playbackRate, paused: true, ad: adShowing });
}
let adShowing = false;
let consentDialogSeen = false;
let lastTimeSent = 0;

function hookVideo(v) {
  if (hookedVideo === v) return;
  hookedVideo = v;
  const sendSize = () => send("resize", { w: v.videoWidth, h: v.videoHeight, pos: v.currentTime });
  v.addEventListener("resize", sendSize);
  // YouTube's own choice (Auto) changes the stream without asking: each new size is reported
  // with the quality now playing, so the app's label follows (it stayed on the quality read
  // 2.5 s after a change, owner's report). Wait a moment: YouTube's API names the new quality
  // a little after the picture changes.
  let resizeReport = null;
  v.addEventListener("resize", () => {
    clearTimeout(resizeReport);
    resizeReport = setTimeout(() => send("quality", { requested: null, ...qualityReport(), reason: "resize" }), 700);
  });
  // Already sized when found: the app needs the shape (vertical videos are full screen upright).
  if (v.videoWidth > 0) sendSize();
  v.addEventListener("ended", () => reportEnded("element"));
  v.addEventListener("playing", () => {
    endReported = false;
    // Once per page, what YouTube plays and offers, for the app's quality menu.
    if (!qualityReported) {
      qualityReported = true;
      setTimeout(() => send("quality", { requested: null, ...qualityReport(), preset: launch.quality || null }), 1500);
    }
  });
  for (const ev of ["playing", "pause", "waiting", "ratechange", "error", "loadedmetadata", "seeked"]) {
    v.addEventListener(ev, () => send("video", {
      ev, pos: v.currentTime, dur: v.duration, rate: v.playbackRate, paused: v.paused, ad: adShowing,
      // For the log: what the browser says went wrong (MediaError).
      ...(ev === "error" ? { code: v.error?.code, message: v.error?.message } : {}),
    }));
  }
  v.addEventListener("timeupdate", () => {
    const now = Date.now();
    if (now - lastTimeSent < 1000) return;
    lastTimeSent = now;
    send("time", { pos: v.currentTime, dur: v.duration, rate: v.playbackRate, paused: v.paused, ad: adShowing, head: liveStream ? api("isAtLiveHead") === true : undefined });
  });
}

// Audio language: launch.audio lists what to look for, in order, joined by "+": "original"
// and/or a language code such as "de" ("original+de"). The first that matches a track wins;
// none matching, or launch.audio absent, leaves YouTube's choice (which follows the browser
// language and may be an automatic dub).
// YouTube applies its own track choice once playback has started, overriding anything set
// earlier, so the switch waits for real playback and is checked and retried afterwards.
let audio = AudioChoice.initial;
function trackLangId(t) {
  try { return typeof t.getLanguageInfo === "function" ? pageJson(t.getLanguageInfo())?.id ?? null : null; } catch (e) { return null; }
}
function resolveOneAudioTarget(wanted, ids, formats) {
  if (wanted === "original") {
    const original = formats.find((f) => f.audioTrack && audioContent(f.xtags) === "original");
    const id = original?.audioTrack?.id || null;
    return id && ids.includes(id) ? id : null;
  }
  // A language code: exact id first ("de.4"), then the language part ("de" of "de-DE.3").
  return ids.find((id) => id === wanted)
    || ids.find((id) => id && id.split(/[.-]/)[0] === wanted) || null;
}
function resolveAudioTarget(ids, formats = audioFormatsOf(pageJson(page.ytInitialPlayerResponse))) {
  for (const wanted of (launch.audio || "").split("+").filter(Boolean)) {
    const id = resolveOneAudioTarget(wanted, ids, formats);
    if (id) return id;
  }
  return null;
}
function applyAudioPreference(v) {
  if (!launch.audio || !AudioChoice.due(audio, Date.now())) return;
  const p = player();
  if (!p || typeof p.getAvailableAudioTracks !== "function" || typeof p.setAudioTrack !== "function") return;
  // Wait for real playback: before that the player reports a placeholder track ("und").
  if (!v || v.paused || v.currentTime < 0.5) return;
  let tracks;
  try { tracks = Array.from(p.getAvailableAudioTracks() || []); } catch (e) { return; }
  const ids = tracks.map(trackLangId);
  const currentId = trackLangId(p.getAudioTrack());
  if (!currentId || currentId === "und") return;
  const before = audio;
  const r = AudioChoice.check(audio, Date.now(), currentId, ids, () => resolveAudioTarget(ids));
  audio = r.state;
  if (!r.result) return;
  const base = { wanted: launch.audio, target: audio.target, available: ids, current: currentId, attempt: before.attempts, preselected: audioPre.preselected, assignments: audioPre.assignments };
  let error = null;
  // The second argument switches at the current position instead of reloading the media
  // (YouTube's own call when it applies a remembered track).
  if (r.switchTo) {
    try { p.setAudioTrack(tracks[ids.indexOf(r.switchTo)], true); } catch (e) { error = String(e); }
  }
  send("audio", r.switchTo ? { ...base, result: r.result, error } : { ...base, result: r.result });
}

// --- machine: autoplayguard (begin) ----------------------------------------------------------
// Pure: no page access, so app/src/test/js can run it (issue #109).
// Autoplay belongs to the app's queue, so YouTube's own autoplay is switched off. If YouTube
// moves to another video anyway, playback is held and the app decides what happens next.
// - Autoplay on: its button is clicked, at most every 3 s (it takes a moment to react).
// - Another video in the address: paused at every check, reported once per video.
// - Off the watch page: reported once per page load.
// seen: { autoplayOn, wanted (null: any), showing (the address's video), path }.
const AutoplayGuard = {
  initial: Object.freeze({ clickedAt: 0, reported: null, left: false }),

  check(s, now, seen) {
    const effects = [];
    if (seen.autoplayOn && now - s.clickedAt > 3000) {
      s = { ...s, clickedAt: now };
      effects.push({ do: "switchOff" });
    }
    if (!seen.wanted) return { state: s, effects };
    if (seen.path !== "/watch") {
      if (s.left) return { state: s, effects };
      return { state: { ...s, left: true }, effects: [...effects, { do: "report", action: "left-watch-page", to: seen.path }] };
    }
    if (seen.showing && seen.showing !== seen.wanted) {
      if (s.reported !== seen.showing) {
        s = { ...s, reported: seen.showing };
        effects.push({ do: "report", action: "blocked", to: seen.showing });
      }
      effects.push({ do: "hold" });
    }
    return { state: s, effects };
  },
};
// --- machine: autoplayguard (end) ------------------------------------------------------------

let autoplay = AutoplayGuard.initial;
function guardAutoplay(v) {
  const toggle = document.querySelector(".ytp-autonav-toggle-button");
  const { state, effects } = AutoplayGuard.check(autoplay, Date.now(), {
    autoplayOn: toggle?.getAttribute("aria-checked") === "true",
    wanted: expectedVideoId,
    showing: new URLSearchParams(location.search).get("v"),
    path: location.pathname,
  });
  autoplay = state;
  for (const e of effects) {
    if (e.do === "switchOff") {
      toggle.click();
      send("autonav", { action: "switched-off" });
    } else if (e.do === "report") send("autonav", { action: e.action, to: e.to });
    else if (v && !v.paused) v.pause();
  }
}

// Set once the page data says the video cannot play (age restriction, bot check, removed):
// then the page is left alone, the app shows its own message.
let playable = true;

function poll() {
  if (!playable) return;
  const v = video();
  presetQualityByApi();
  if (v) hookVideo(v);
  guardAutoplay(v);
  applyAudioPreference(v);
  checkCaptions();
  // On some videos YouTube's player ends without the element firing "ended".
  if (api("getPlayerState") === ENDED) reportEnded("player");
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
  const meta = readMeta();
  if (meta.hasPlayerResponse && meta.playability && meta.playability !== "OK") playable = false;
  send("meta", { meta });
});
// YouTube is a single-page app; this fires after every in-page navigation.
document.addEventListener("yt-navigate-finish", () => send("navigate", { url: location.href }));
