// Audio track machine of the adapter (content.js). Run: node --test app/src/test/js/*.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { machine } from "./machines.mjs";

const A = machine("AudioChoice");
const never = () => { throw new Error("resolve not needed"); };

test("preselect: assignments without tracks are only counted", () => {
  const r = A.assigned(A.preselectInitial, [], never);
  assert.deepEqual(r.state, { preselected: null, assignments: [0] });
  assert.equal(r.write, null);
  assert.equal(r.log, false);
});

test("preselect: one track leaves nothing to choose", () => {
  const r = A.assigned(A.preselectInitial, ["en.4"], never);
  assert.equal(r.state.preselected, "");
  assert.equal(r.write, null);
});

test("preselect: the first assignment with several tracks writes the wanted one, later ones are only counted", () => {
  const first = A.assigned(A.preselectInitial, ["en.4", "de.3"], () => "de.3");
  assert.deepEqual(first, { state: { preselected: "de.3", assignments: [2] }, write: "de.3", log: true });
  const later = A.assigned(first.state, ["en.4", "de.3", "fr.3"], never);
  assert.deepEqual(later.state, { preselected: "de.3", assignments: [2, 3] });
  assert.equal(later.write, null);
  assert.equal(later.log, false);
});

test("preselect: no wanted track among several is logged but nothing is written", () => {
  const r = A.assigned(A.preselectInitial, ["en.4", "fr.3"], () => null);
  assert.deepEqual(r, { state: { preselected: "", assignments: [2] }, write: null, log: true });
});

test("preselect: at most 10 assignments are counted", () => {
  let s = A.preselectInitial;
  for (let i = 0; i < 12; i++) s = A.assigned(s, [], never).state;
  assert.equal(s.assignments.length, 10);
});

test("switch: no wanted track ends at once", () => {
  assert.equal(A.check(A.initial, 0, "en.4", ["en.4", "fr.3"], () => null).result, "no matching track");
  const single = A.check(A.initial, 0, "en.4", ["en.4"], () => null);
  assert.equal(single.result, "single track");
  assert.equal(single.state.phase, "done");
  assert.equal(A.due(single.state, 99_999), false);
});

test("switch: the wanted track already playing ends at once", () => {
  const r = A.check(A.initial, 0, "de.3", ["en.4", "de.3"], () => "de.3");
  assert.equal(r.result, "playing wanted track");
  assert.equal(r.switchTo, null);
  assert.equal(r.state.phase, "done");
});

test("switch: switches, waits 2 s, then checks again; the target is resolved once", () => {
  const r = A.check(A.initial, 1000, "en.4", ["en.4", "de.3"], () => "de.3");
  assert.equal(r.switchTo, "de.3");
  assert.equal(r.result, "switching");
  assert.equal(r.state.attempts, 1);
  assert.equal(A.due(r.state, 2999), false);
  assert.deepEqual(A.check(r.state, 2999, "en.4", [], never), { state: r.state, result: null, switchTo: null });
  assert.equal(A.due(r.state, 3000), true);
  const done = A.check(r.state, 3000, "de.3", ["en.4", "de.3"], never);
  assert.equal(done.result, "playing wanted track");
});

test("switch: gives up after 3 switches", () => {
  let s = A.initial;
  let t = 0;
  for (let i = 1; i <= 3; i++) {
    const r = A.check(s, t, "en.4", ["en.4", "de.3"], () => "de.3");
    assert.equal(r.switchTo, "de.3");
    s = r.state;
    t += 2000;
  }
  const last = A.check(s, t, "en.4", ["en.4", "de.3"], never);
  assert.equal(last.result, "gave up");
  assert.equal(last.switchTo, null);
  assert.equal(last.state.phase, "done");
});
