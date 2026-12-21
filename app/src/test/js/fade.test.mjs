// Sound fade machine of the adapter (content.js). Run: node --test app/src/test/js/*.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { machine } from "./machines.mjs";

const Fade = machine("Fade");
const playing = { paused: false, ended: false, muted: false, volume: 0.8 };
const paused = { ...playing, paused: true };
const quiet = { ...playing, volume: 0.3 }; // in the middle of a fade
const names = (r) => r.effects.map((e) => e.do);

test("a seek fades out, jumps, waits for sound, fades in and ends at the old volume", () => {
  let r = Fade.seek(Fade.initial, 60, playing);
  assert.deepEqual(names(r), ["fadeOut"]);
  r = Fade.fadedOut(r.state, r.state.token);
  assert.deepEqual(r.effects, [{ do: "awaitSound" }, { do: "jump", to: 60 }]);
  r = Fade.sound(r.state, r.state.token);
  assert.deepEqual(names(r), ["fadeIn"]);
  assert.deepEqual(Fade.sound(r.state, r.state.token).effects, [], "sound counts once");
  r = Fade.fadedIn(r.state, r.state.token);
  assert.deepEqual(r.effects, [{ do: "volume", to: 0.8 }]);
  assert.deepEqual(r.state, { ...Fade.initial, token: r.state.token });
});

test("a pause fades out, pauses and puts the volume back once the last sound is played", () => {
  let r = Fade.pause(Fade.initial, playing);
  assert.deepEqual(names(r), ["fadeOut"]);
  r = Fade.fadedOut(r.state, r.state.token);
  assert.deepEqual(names(r), ["pause", "awaitQuiet"]);
  const again = Fade.play(r.state, { ...paused, volume: 0.001 });
  assert.deepEqual(names(again), ["silence", "awaitSound", "play"], "play before that starts silent");
  assert.equal(again.state.base, 0.8);
  assert.deepEqual(Fade.settled(again.state, r.state.token).effects, []);
  r = Fade.settled(r.state, r.state.token);
  assert.deepEqual(r.effects, [{ do: "volume", to: 0.8 }]);
  assert.equal(r.state.phase, "idle");
});

test("play from a pause starts silent and fades in", () => {
  const r = Fade.play(Fade.initial, paused);
  assert.deepEqual(names(r), ["silence", "awaitSound", "play"]);
  assert.equal(r.state.base, 0.8);
  assert.deepEqual(names(Fade.sound(r.state, r.state.token)), ["fadeIn"]);
});

test("without an audible video everything acts at once", () => {
  for (const video of [null, { ...playing, muted: true }, { ...playing, volume: 0 }]) {
    assert.deepEqual(Fade.seek(Fade.initial, 5, video).effects, [{ do: "jump", to: 5 }]);
    assert.deepEqual(names(Fade.pause(Fade.initial, video)), ["pause"]);
    assert.deepEqual(names(Fade.play(Fade.initial, video)), ["play"]);
  }
  assert.deepEqual(names(Fade.seek(Fade.initial, 5, paused)), ["jump"]);
  assert.deepEqual(names(Fade.seek(Fade.initial, 5, { ...playing, ended: true })), ["jump"]);
  assert.deepEqual(names(Fade.pause(Fade.initial, paused)), ["pause"]);
  assert.deepEqual(names(Fade.play(Fade.initial, playing)), ["play"]);
});

test("a seek and a pause during its fade both count, in either order", () => {
  const seekFirst = Fade.pause(Fade.seek(Fade.initial, 60, playing).state, quiet).state;
  const pauseFirst = Fade.seek(Fade.pause(Fade.initial, playing).state, 60, quiet).state;
  for (const s of [seekFirst, pauseFirst]) {
    assert.deepEqual(Fade.fadedOut(s, s.token).effects, [{ do: "pause" }, { do: "jump", to: 60 }, { do: "awaitQuiet" }]);
  }
});

test("play during the fade cancels the pause (fading in again), not the seek", () => {
  const onlyPause = Fade.play(Fade.pause(Fade.initial, playing).state, quiet).state;
  assert.deepEqual(names(Fade.fadedOut(onlyPause, onlyPause.token)), ["fadeIn"]);
  const both = Fade.play(Fade.pause(Fade.seek(Fade.initial, 60, playing).state, quiet).state, quiet).state;
  assert.deepEqual(names(Fade.fadedOut(both, both.token)), ["awaitSound", "jump"]);
});

test("quick seeks: the last one counts, relative ones add up, the volume does not ratchet down", () => {
  const first = Fade.seek(Fade.initial, 60, playing).state;
  assert.equal(Fade.position(first, 50), 60);
  assert.equal(Fade.position(Fade.initial, 50), 50);
  const second = Fade.seek(first, 70, quiet).state;
  assert.equal(second.base, 0.8);
  assert.deepEqual(Fade.fadedOut(second, first.token).effects, [], "the older fade is ignored");
  assert.deepEqual(Fade.fadedOut(second, second.token).effects[1], { do: "jump", to: 70 });
});

test("a seek that jumps at once replaces one still to come", () => {
  const s = Fade.seek(Fade.seek(Fade.initial, 60, playing).state, 70, paused).state;
  assert.deepEqual(names(Fade.fadedOut(s, s.token)), ["fadeIn"]);
});

test("silent for 3 s: the volume goes back if the video plays, else it waits on", () => {
  const { state } = Fade.play(Fade.initial, paused);
  const loading = Fade.timeout(state, state.token, true);
  assert.deepEqual(names(loading), ["awaitLonger"]);
  assert.deepEqual(names(Fade.sound(loading.state, state.token)), ["fadeIn"]);
  const r = Fade.timeout(state, state.token, false);
  assert.deepEqual(r.effects, [{ do: "volume", to: 0.8 }]);
  assert.deepEqual(names(Fade.sound(r.state, state.token)), ["fadeIn"]);
  const fadingIn = Fade.sound(state, state.token).state;
  assert.deepEqual(Fade.timeout(fadingIn, fadingIn.token).effects, []);
});

test("answers of an older fade are ignored", () => {
  const old = Fade.play(Fade.initial, paused).state;
  const now = Fade.pause(old, quiet).state;
  for (const answer of ["fadedOut", "sound", "fadedIn", "settled", "timeout"]) {
    assert.deepEqual(Fade[answer](now, old.token), { state: now, effects: [] });
  }
});
