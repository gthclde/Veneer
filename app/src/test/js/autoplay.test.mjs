// Autoplay guard machine of the adapter (content.js). Run: node --test app/src/test/js/*.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { machine } from "./machines.mjs";

const G = machine("AutoplayGuard");
const fine = { autoplayOn: false, wanted: "a", showing: "a", path: "/watch" };
const T = 1_000_000;

test("the wanted video with autoplay off: nothing to do", () => {
  assert.deepEqual(G.check(G.initial, T, fine), { state: G.initial, effects: [] });
});

test("autoplay on is switched off, at most every 3 s", () => {
  const on = { ...fine, autoplayOn: true };
  const first = G.check(G.initial, T, on);
  assert.deepEqual(first.effects, [{ do: "switchOff" }]);
  assert.deepEqual(G.check(first.state, T + 3000, on).effects, []);
  assert.deepEqual(G.check(first.state, T + 3001, on).effects, [{ do: "switchOff" }]);
});

test("another video is held at every check and reported once", () => {
  const first = G.check(G.initial, T, { ...fine, showing: "b" });
  assert.deepEqual(first.effects, [{ do: "report", action: "blocked", to: "b" }, { do: "hold" }]);
  const again = G.check(first.state, T + 250, { ...fine, showing: "b" });
  assert.deepEqual(again.effects, [{ do: "hold" }]);
  assert.deepEqual(G.check(again.state, T + 500, { ...fine, showing: "c" }).effects[0], { do: "report", action: "blocked", to: "c" });
});

test("leaving the watch page is reported once and holds nothing", () => {
  const away = { ...fine, showing: null, path: "/" };
  const first = G.check(G.initial, T, away);
  assert.deepEqual(first.effects, [{ do: "report", action: "left-watch-page", to: "/" }]);
  assert.deepEqual(G.check(first.state, T + 250, away).effects, []);
});

test("without a wanted video only autoplay is watched", () => {
  const r = G.check(G.initial, T, { autoplayOn: true, wanted: null, showing: "b", path: "/" });
  assert.deepEqual(r.effects, [{ do: "switchOff" }]);
});
