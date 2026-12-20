// Captions machine of the adapter (content.js). Run: node --test app/src/test/js/
import { test } from "node:test";
import assert from "node:assert/strict";
import { machine } from "./machines.mjs";

const Captions = machine("Captions");
const de = { languageCode: "de", kind: null };
const deAuto = { languageCode: "de", kind: "asr" };
const en = { languageCode: "en", kind: null };
const showing = (lang, kind = null) => ({ lang, kind, name: lang });
const noTracks = () => { throw new Error("track list not needed"); };

// Runs check at t, returning [state, effects].
const check = (s, t, now, { on = false, tracks = noTracks } = {}) => {
  const r = Captions.check(s, t, now, on, tracks);
  return [r.state, r.effects];
};

test("nothing happens before the app has made a choice", () => {
  const [s, e] = check(Captions.initial, 10_000, showing("de"));
  assert.equal(s, Captions.initial);
  assert.deepEqual(e, []);
});

test("a choice that already shows settles at once and is reported", () => {
  const [s, e] = check(Captions.want("de"), 1000, showing("de"));
  assert.equal(s.settled, true);
  assert.deepEqual(e, [{ log: { wanted: { lang: "de", kind: null }, showing: showing("de"), on: false, ok: true, tries: 0 } }, { report: showing("de") }]);
});

test("a choice is applied with the matching track, falling back to the same language", () => {
  let [s, e] = check(Captions.want("de", "asr"), 1000, null, { tracks: () => [en, deAuto] });
  assert.deepEqual(e, [{ api: "setTrack", track: deAuto }]);
  [s, e] = check(Captions.want("de", "asr"), 1000, null, { tracks: () => [en, de] });
  assert.deepEqual(e, [{ api: "setTrack", track: de }]);
  assert.equal(s.tries, 1);
  assert.equal(s.settled, false);
});

test("while not settled it checks every 0.5 s, once settled every 2 s", () => {
  const [trying] = check(Captions.want("de"), 1000, null, { tracks: () => [de] });
  assert.deepEqual(check(trying, 1499, null)[1], []);
  assert.equal(check(trying, 1500, null, { tracks: () => [de] })[0].tries, 2);
  const [settled] = check(trying, 1500, showing("de"));
  assert.deepEqual(check(settled, 3499, null)[1], []);
  assert.notDeepEqual(check(settled, 3500, null, { tracks: () => [de] })[1], []);
});

test("no track list yet: load the module and switch subtitles on, by turns", () => {
  let [s, e] = check(Captions.want("de"), 1000, null, { tracks: () => [] });
  assert.deepEqual(e, [{ api: "loadModule" }]);
  [s, e] = check(s, 1500, null, { tracks: () => [] });
  assert.deepEqual(e, [{ api: "toggleSubtitlesOn" }]);
  [s, e] = check(s, 2000, null, { tracks: () => [] });
  assert.deepEqual(e, [{ api: "loadModule" }]);
});

test("a language the video does not have is left, with what it has", () => {
  const [s, e] = check(Captions.want("fr"), 1000, null, { tracks: () => [de, deAuto] });
  assert.equal(s.settled, true);
  assert.equal(e[0].log.result, "no such track");
  assert.deepEqual(e[0].log.available, ["de", "de/asr"]);
  assert.deepEqual(e[1], { report: null });
});

test("it gives up after 10 tries", () => {
  let s = Captions.want("de");
  for (let i = 0; i < 10; i++) s = check(s, 1000 + i * 500, null, { tracks: () => [de] })[0];
  assert.equal(s.tries, 10);
  const [given, e] = check(s, 6000, null, { tracks: () => [de] });
  assert.equal(given.settled, true);
  assert.equal(e[0].log.result, "gave up");
  assert.deepEqual(e[1], { report: null });
});

test("off: the empty track, and from the 3rd try YouTube's button if still on", () => {
  let [s, e] = check(Captions.want(null), 1000, showing("de"));
  assert.deepEqual(e, [{ api: "off" }]);
  [s, e] = check(s, 1500, showing("de"));
  assert.deepEqual(e, [{ api: "off" }]);
  [s, e] = check(s, 2000, showing("de"));
  assert.deepEqual(e, [{ api: "off" }, { api: "toggleSubtitlesIfOn" }]);
  [s, e] = check(s, 2500, null);
  assert.equal(s.settled, true);
  assert.equal(e[0].log.ok, true);
});

test("a change by YouTube is corrected 3 times per choice, then left alone", () => {
  let t = 1000;
  let [s] = check(Captions.want("de"), t, showing("de"));
  for (let fix = 1; fix <= 3; fix++) {
    t += 2000;
    const [changed, e] = check(s, t, showing("en"), { tracks: () => [de, en] });
    assert.equal(e[0].log.result, "changed by YouTube");
    assert.equal(e[0].log.fix, fix);
    assert.deepEqual(e[1], { api: "setTrack", track: de });
    t += 500;
    [s] = check(changed, t, showing("de"));
    assert.equal(s.settled, true);
  }
  t += 2000;
  const [left, e] = check(s, t, showing("en"));
  assert.equal(left.settled, true);
  assert.deepEqual(e, [{ report: showing("en") }]);
});

test("a new choice starts over, also the corrections", () => {
  const s = { ...Captions.want("de"), fixes: 3, tries: 7, settled: true, lastCheck: 5000 };
  assert.deepEqual(Captions.want("en"), { wanted: { lang: "en", kind: null }, tries: 0, settled: false, fixes: 0, lastCheck: 0 });
  assert.equal(check(Captions.want("en"), s.lastCheck, null, { tracks: () => [en] })[1][0].track, en);
});
