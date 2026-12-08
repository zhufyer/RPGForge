/**
 * Behavioural test for the scene-recovery patch inside rpgforge_live_bridge.js.
 *
 * Reproduces the exact failure from the user's screenshot:
 *     TypeError: Cannot read properties of undefined (reading 'length')
 * thrown inside a plugin, every frame.
 *
 * Vanilla engine behaviour: SceneManager.catchException() -> Graphics.printError() ->
 * SceneManager.stop()  => the loop dies and the player sees a black frame forever.
 *
 * We load the real bridge file into jsdom with engine stubs and assert:
 *   1. the frame loop keeps ticking after the error (requestUpdate called),
 *   2. the fault is recorded with a culprit attributed to the throwing plugin,
 *   3. the error is still painted (Graphics.printError), not silently swallowed,
 *   4. a Scene_Boot failure retries Scene_Title instead of hanging,
 *   5. 40 consecutive faults raise the "incompatible" warning instead of looping forever.
 */
const fs = require("fs");
const path = require("path");
const { JSDOM } = require("jsdom");

const BRIDGE = path.resolve(
  __dirname,
  "../../RPGForge/app/src/main/assets/runtime/rpgforge_live_bridge.js"
);

function makeHarness() {
  const dom = new JSDOM("<!DOCTYPE html><html><body><canvas id='GameCanvas'></canvas></body></html>", {
    runScripts: "outside-only",
    pretendToBeVisual: true,
    url: "https://game.rpgforge.local/index.html",
  });
  const w = dom.window;

  const calls = { requestUpdate: 0, stop: 0, printError: 0, goto: [] };

  // ---- engine stubs: only what the bridge touches ----
  w.__RPGFORGE_CONFIG__ = { errorGuard: true, nwjsShim: true };
  w.performance = w.performance || { now: () => Date.now() };

  function Graphics() {}
  Graphics.printError = function () { calls.printError++; };
  Graphics._app = null;
  w.Graphics = Graphics;

  function Scene_Boot() {}
  function Scene_Title() {}
  w.Scene_Boot = Scene_Boot;
  w.Scene_Title = Scene_Title;

  const SceneManager = {};
  SceneManager._scene = new Scene_Boot();
  SceneManager.requestUpdate = function () { calls.requestUpdate++; };
  SceneManager.stop = function () { calls.stop++; };
  SceneManager.goto = function (sc) { calls.goto.push(sc && sc.name); SceneManager._scene = new sc(); };
  SceneManager.catchException = function () {
    // vanilla: print then stop
    Graphics.printError("Error", "vanilla");
    SceneManager.stop();
  };
  w.SceneManager = SceneManager;

  // a plugin that throws exactly like the screenshot, once per frame
  w.$plugins = [
    { name: "Community_Basic", status: true, parameters: {} },
    { name: "SomeSuspiciousPlugin", status: true, parameters: {} },
  ];

  // touch/audio bits the bridge probes
  w.TouchInput = { _events: {}, isTriggered: () => false, _setupEventHandlers: () => {} };
  w.WebAudio = { _context: null };
  w.AudioManager = {};
  w.document.addEventListener = w.document.addEventListener.bind(w.document);

  const code = fs.readFileSync(BRIDGE, "utf8");
  w.eval(code);
  return { dom, w, calls };
}

function tick(ms) {
  return new Promise((r) => setTimeout(r, ms));
}

const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond, detail });
  console.log(`[${cond ? "PASS" : "FAIL"}] ${name}${detail ? "  — " + detail : ""}`);
}

(async function main() {
  const { w, calls } = makeHarness();

  // let patchEngineHooks run (setInterval 120ms)
  await tick(300);

  check("bridge installed", !!w.RPGForgeLive, "window.RPGForgeLive present");
  check("recovery patch installed", w.__RPGFORGE_ERR_PATCHED__ === true);

  // ---- the user's exact error, thrown from a plugin in the frame loop ----
  const err = new TypeError("Cannot read properties of undefined (reading 'length')");
  err.stack = [
    "TypeError: Cannot read properties of undefined (reading 'length')",
    "    at DataManager.mapEventId (https://game.rpgforge.local/js/plugins.js:812:24)",
    "    at Scene_Map.update (https://game.rpgforge.local/js/plugins.js:830:11)",
    "    at SceneManager.update (https://game.rpgforge.local/js/rmmz_scenes.js:120:9)",
  ].join("\n");

  const before = calls.requestUpdate;
  try {
    w.SceneManager.catchException(err);
  } catch (e) {
    check("catchException did not rethrow", false, String(e));
  }

  check("frame loop kept alive", calls.requestUpdate > before,
    `requestUpdate called ${calls.requestUpdate - before}x (vanilla would call stop())`);
  check("engine was NOT stopped", calls.stop === 0, `stop() calls: ${calls.stop}`);
  check("error still painted on canvas", calls.printError > 0, `printError calls: ${calls.printError}`);

  const faults = w.__RPGFORGE_FAULTS__ || [];
  check("fault recorded", faults.length === 1);
  const f = faults[0] || {};
  check("fault message preserved", /reading 'length'/.test(f.message || ""), f.message);
  check("culprit attributed to a plugin", /plugin/i.test(f.culprit || ""), f.culprit);

  // ---- 40 storm ----
  for (let i = 0; i < 45; i++) w.SceneManager.catchException(err);
  const logs = (w.__RPGFORGE_LOGS__ || []).join("\n");
  check("error storm flagged as incompatible", /Error storm detected/.test(logs),
    "40-frame circuit breaker fired");
  check("fault ring buffer capped at 40", (w.__RPGFORGE_FAULTS__ || []).length <= 40,
    `size=${(w.__RPGFORGE_FAULTS__ || []).length}`);

  // ---- Scene_Boot recovery ----
  const h2 = makeHarness();
  await tick(300);
  h2.w.SceneManager._scene = new h2.w.Scene_Boot();
  h2.w.SceneManager.catchException(new TypeError("Cannot read properties of undefined (reading 'advanced')"));
  await tick(700);
  check("Scene_Boot failure retries Scene_Title", h2.calls.goto.includes("Scene_Title"),
    `goto: [${h2.calls.goto.join(", ")}]`);

  const failed = results.filter((r) => !r.ok);
  console.log("\n" + (failed.length ? `${failed.length} FAILED` : `ALL ${results.length} CHECKS PASS`));
  process.exit(failed.length ? 1 : 0);
})();
