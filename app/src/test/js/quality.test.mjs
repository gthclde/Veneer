// Quality request machine of the adapter (content.js). Run: node --test app/src/test/js/*.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { machine } from "./machines.mjs";

const Q = machine("QualityRequest");
const upTo720 = ["hd720", "large", "medium", "small", "tiny", "auto"];

test("the nearest step the video has: at or below the wanted one, else its lowest", () => {
  assert.equal(Q.nearest("hd1080", upTo720), "hd720");
  assert.equal(Q.nearest("large", upTo720), "large");
  assert.equal(Q.nearest("tiny", ["hd720", "large"]), "large");
  assert.equal(Q.nearest("hd1080", []), "hd1080", "unchanged while the steps are not known");
});

test("the first request the preset already covers is not asked again", () => {
  const { state, lo, hi } = Q.preset(Q.initial, "tiny", "hd1080", upTo720);
  assert.deepEqual([lo, hi], ["tiny", "hd720"]);
  const r = Q.request(state, "hd1080", "tiny", upTo720, "large");
  assert.equal(r.ask, false);
  assert.equal(r.state.checking, false);
  assert.equal(Q.request(r.state, "hd1080", "tiny", upTo720, "large").ask, true, "only the first one");
});

test("a preset YouTube does not play, or another wish, is asked for and uses the preset up", () => {
  const { state } = Q.preset(Q.initial, "hd720", "hd720", upTo720);
  assert.equal(Q.request(state, "hd720", undefined, upTo720, "medium").ask, true);
  const other = Q.request(state, "large", undefined, upTo720, "hd720");
  assert.equal(other.ask, true);
  assert.equal(other.state.preset, "");
});

test("without a preset the request leaves room for none", () => {
  assert.equal(Q.request(Q.initial, "hd720", undefined, upTo720, "hd720").state.preset, null);
});

test("a fixed quality or a span; a minimum above the maximum counts as fixed", () => {
  const range = (q, min) => { const { state } = Q.request(Q.initial, q, min, upTo720, "tiny"); return [state.lo, state.hi]; };
  assert.deepEqual(range("hd720"), ["hd720", "hd720"]);
  assert.deepEqual(range("hd720", "tiny"), ["tiny", "hd720"]);
  assert.deepEqual(range("large", "hd720"), ["large", "large"]);
});

test("a reached quality ends the checks", () => {
  const { state } = Q.request(Q.initial, "hd720", "small", upTo720, "tiny");
  const r = Q.check(state, state.token, "large");
  assert.deepEqual([r.report, r.reached, r.again, r.state.checking], [true, true, false, false]);
  assert.equal(Q.check(r.state, state.token, "tiny").report, false);
});

test("not reached: asked again, at most 3 checks", () => {
  let { state } = Q.request(Q.initial, "hd720", undefined, upTo720, "tiny");
  const again = [];
  for (let i = 0; i < 3; i++) {
    const r = Q.check(state, state.token, "tiny");
    again.push(r.again);
    state = r.state;
  }
  assert.deepEqual(again, [true, true, false]);
  assert.equal(state.checking, false);
});

test("a newer request replaces the one being checked", () => {
  const old = Q.request(Q.initial, "hd720", undefined, upTo720, "tiny").state;
  const now = Q.request(old, "large", undefined, upTo720, "tiny").state;
  assert.deepEqual(Q.check(now, old.token, "tiny"), { state: now, report: false, reached: false, again: false });
  assert.equal(Q.check(now, now.token, "large").reached, true);
});

test("auto is reached whatever plays", () => {
  const { state } = Q.request(Q.initial, "auto", undefined, upTo720, "tiny");
  assert.deepEqual([state.lo, state.hi], ["auto", "auto"]);
  assert.equal(Q.check(state, state.token, "tiny").reached, true);
});
