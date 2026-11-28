import fs from "fs";
import { createRequire } from "module";
const require = createRequire(import.meta.url);
const { chromium } = require("/home/user/.cache/pw/node_modules/playwright");

const SHIM_PATH = "/home/user/RPGForge/app/src/main/assets/runtime/rpgforge_shim.js";
const BRIDGE_PATH = "/home/user/RPGForge/app/src/main/assets/runtime/rpgforge_live_bridge.js";

const shimSource = fs.readFileSync(SHIM_PATH, "utf8");
const bridgeSource = fs.readFileSync(BRIDGE_PATH, "utf8");

function assert(cond, msg) {
  if (!cond) throw new Error("ASSERTION FAILED: " + msg);
}

async function runSuite() {
  const browser = await chromium.launch({ headless: true });
  const results = [];

  try {
    // =========================================================================
    // PAGE 1: Full MV/MZ Runtime Harness (NW.js Shim + Live Bridge + TouchMouse)
    // =========================================================================
    const context = await browser.newContext({
      viewport: { width: 816, height: 624 },
      hasTouch: true
    });
    const page = await context.newPage();

    const pageErrors = [];
    page.on("pageerror", (e) => pageErrors.push(e.message));

    await page.setContent(`<!DOCTYPE html>
<html>
<head><meta charset="utf-8"><title>RPGForge QA Harness</title></head>
<body style="margin:0;background:#000;">
  <canvas id="GameCanvas" width="816" height="624" style="width:816px;height:624px;display:block;"></canvas>
  <input id="NativeInput" type="text" style="position:fixed;top:0;left:0;width:10px;height:10px;opacity:0;" />
</body>
</html>`);

    // Inject mock Android Kotlin bridge (`window.RPGForgeFS`) & config
    await page.evaluate(() => {
      const memFiles = new Map();
      const memDirs = new Set(["/game", "/game/save", "/game/img", "/game/data"]);
      window.__QA_LOGS__ = [];
      window.__RPGFORGE_CONFIG__ = {
        nwjsShim: true,
        errorGuard: true,
        missingAssetGuard: true,
        forceCanvas: false,
        origin: "g-deadbeef.rpgforge.local"
      };
      window.RPGForgeFS = {
        getGameRoot: () => "/game",
        getProcessCwd: () => "/game",
        realpath: (p) => String(p),
        exists: (p) => memFiles.has(p) || memDirs.has(p),
        isDirectory: (p) => memDirs.has(p),
        isFile: (p) => memFiles.has(p),
        fileSize: (p) => (memFiles.has(p) ? memFiles.get(p).length : 0),
        lastModified: () => Date.now(),
        readText: (p) => {
          if (!memFiles.has(p)) return null;
          return new TextDecoder().decode(memFiles.get(p));
        },
        readBase64: (p) => {
          if (!memFiles.has(p)) return null;
          const bytes = memFiles.get(p);
          let bin = "";
          for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
          return btoa(bin);
        },
        writeText: (p, txt) => {
          memFiles.set(p, new TextEncoder().encode(String(txt)));
          return true;
        },
        writeBase64: (p, b64) => {
          const bin = atob(b64);
          const arr = new Uint8Array(bin.length);
          for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
          memFiles.set(p, arr);
          return true;
        },
        appendText: (p, txt) => {
          const prev = memFiles.has(p) ? new TextDecoder().decode(memFiles.get(p)) : "";
          memFiles.set(p, new TextEncoder().encode(prev + String(txt)));
          return true;
        },
        copyFile: (src, dst) => {
          if (!memFiles.has(src)) return false;
          memFiles.set(dst, new Uint8Array(memFiles.get(src)));
          return true;
        },
        deleteFile: (p) => memFiles.delete(p),
        mkdirs: (p) => { memDirs.add(p); return true; },
        listDir: (p) => {
          const out = new Set();
          const prefix = p.endsWith("/") ? p : p + "/";
          for (const k of memFiles.keys()) {
            if (k.startsWith(prefix)) out.add(k.slice(prefix.length).split("/")[0]);
          }
          for (const d of memDirs) {
            if (d !== p && d.startsWith(prefix)) out.add(d.slice(prefix.length).split("/")[0]);
          }
          return JSON.stringify(Array.from(out));
        },
        rename: (a, b) => {
          if (!memFiles.has(a)) return false;
          memFiles.set(b, memFiles.get(a));
          memFiles.delete(a);
          return true;
        },
        logRuntime: (msg) => window.__QA_LOGS__.push(msg),
        requestExit: () => {}
      };
    });

    // Inject our REAL runtime scripts in exact load order
    await page.addScriptTag({ content: shimSource });
    await page.addScriptTag({ content: bridgeSource });

    // Install realistic MV/MZ engine mock (TouchInput, Graphics, SceneManager, PIXI, $game*)
    await page.evaluate(() => {
      window.PIXI = { settings: { SPRITE_MAX_TEXTURES: 32 } };
      window.__QA_STATE__ = {
        origCatchCalls: 0,
        requestUpdateCalls: 0,
        lastPrintedError: "",
        nativeTouchStartSeenByEngine: 0,
        leftDowns: 0,
        leftUps: 0,
        leftClicks: 0,
        rightDowns: 0,
        rightUps: 0,
        contextMenus: 0,
        mouseMoves: [],
        pointerMoves: 0,
        lastClickPos: null
      };

      window.Graphics = {
        pageToCanvasX: (x) => x,
        pageToCanvasY: (y) => y,
        printError: (name, msg) => {
          window.__QA_STATE__.lastPrintedError = name + ": " + msg;
        },
        _updateAllElements: () => {}
      };

      window.SceneManager = {
        catchException: (e) => {
          window.__QA_STATE__.origCatchCalls++;
          window.Graphics.printError(e.name || "Error", e.message || String(e), e);
        },
        requestUpdate: () => {
          window.__QA_STATE__.requestUpdateCalls++;
        }
      };

      window.TouchInput = {
        _x: 0,
        _y: 0,
        _mousePressed: false,
        _triggered: false,
        _cancelled: false
      };

      // Simulate RPG Maker MV/MZ TouchInput listeners on document
      document.addEventListener("touchstart", () => {
        window.__QA_STATE__.nativeTouchStartSeenByEngine++;
      });
      document.addEventListener("mousedown", (e) => {
        if (e.button === 0) {
          window.__QA_STATE__.leftDowns++;
          window.TouchInput._mousePressed = true;
          window.TouchInput._triggered = true;
          window.TouchInput._x = e.pageX;
          window.TouchInput._y = e.pageY;
        } else if (e.button === 2) {
          window.__QA_STATE__.rightDowns++;
          window.TouchInput._cancelled = true;
        }
      });
      document.addEventListener("mouseup", (e) => {
        if (e.button === 0) {
          window.__QA_STATE__.leftUps++;
          window.TouchInput._mousePressed = false;
        } else if (e.button === 2) {
          window.__QA_STATE__.rightUps++;
        }
      });
      document.addEventListener("click", (e) => {
        window.__QA_STATE__.leftClicks++;
        window.__QA_STATE__.lastClickPos = { x: e.clientX, y: e.clientY };
      });
      document.addEventListener("contextmenu", () => {
        window.__QA_STATE__.contextMenus++;
      });
      document.addEventListener("mousemove", (e) => {
        window.__QA_STATE__.mouseMoves.push({ x: e.clientX, y: e.clientY, buttons: e.buttons });
      });
      document.addEventListener("pointermove", (e) => {
        if (e.pointerType === "mouse") window.__QA_STATE__.pointerMoves++;
      });

      // Mock RPG Maker live game state for Cheat Bridge testing
      let gold = 500;
      const inv = new Map();
      const switches = {};
      const vars = {};
      const actor1 = {
        _actorId: 1, _name: "Harold", level: 5, hp: 120, mhp: 200, mp: 40, mmp: 80,
        atk: 25, def: 20, mat: 15, mdf: 15, agi: 18, luk: 12,
        actorId() { return this._actorId; },
        name() { return this._name; },
        changeLevel(lv) { this.level = lv; },
        setHp(v) { this.hp = v; },
        setMp(v) { this.mp = v; },
        addParam(p, delta) {
          const keys = ["mhp", "mmp", "atk", "def", "mat", "mdf", "agi", "luk"];
          this[keys[p]] += delta;
        }
      };

      window.$dataActors = [null, { id: 1, name: "Harold" }];
      window.$dataItems = [null, { id: 1, name: "Potion" }];
      window.$dataWeapons = [null, { id: 1, name: "Forge Blade" }];
      window.$dataArmors = [null, { id: 1, name: "Obsidian Mail" }];
      window.$dataSystem = { switches: [null, "BossDefeated"], variables: [null, "QuestStep"] };
      window.$dataMapInfos = [null, { id: 1, name: "Start Village" }, { id: 2, name: "Dragon Forge" }];
      window.$gameActors = { actor: (id) => (id === 1 ? actor1 : null) };
      window.$gameParty = {
        gold: () => gold,
        gainGold: (d) => { gold += d; },
        allMembers: () => [actor1],
        members: () => [actor1],
        numItems: (item) => inv.get(item) || 0,
        gainItem: (item, delta) => { inv.set(item, Math.max(0, (inv.get(item) || 0) + delta)); }
      };
      window.$gameSwitches = {
        _data: [],
        value: (id) => !!switches[id],
        setValue: (id, v) => { switches[id] = !!v; }
      };
      window.$gameVariables = {
        _data: [],
        value: (id) => (vars[id] === undefined ? 0 : vars[id]),
        setValue: (id, v) => { vars[id] = v; }
      };
      window.$gameMap = { mapId: () => 1 };
      window.$gamePlayer = {
        x: 3, y: 4,
        reserveTransfer(mapId, x, y) { this.transferredTo = { mapId, x, y }; }
      };
    });

    // Wait briefly so setInterval(patchEngineHooks, 120) patches PIXI & SceneManager
    await page.waitForTimeout(260);

    // -------------------------------------------------------------------------
    // TEST 1: Buffer, Globals, Process, NW.Screen, Require modules
    // -------------------------------------------------------------------------
    const t1 = await page.evaluate(() => {
      const b1 = Buffer.from("Hello RPGForge!", "utf8");
      const b64 = b1.toString("base64");
      const b2 = Buffer.from(b64, "base64");
      const hex = Buffer.from("deadbeef", "hex").toString("hex");
      const cat = Buffer.concat([Buffer.from("RPG"), Buffer.from("Forge")]).toString("utf8");
      const rand = require("crypto").randomBytes(16);
      const EE = require("events").EventEmitter;
      const emitter = new EE();
      let emitted = 0;
      emitter.on("ping", (v) => { emitted = v; });
      emitter.emit("ping", 42);
      return {
        roundtrip: b2.toString("utf8"),
        isBuf: Buffer.isBuffer(b1),
        hex,
        cat,
        randLen: rand.length,
        emitted,
        argvLen: process.argv.length,
        screensLen: nw.Screen.screens.length,
        globalOk: window.global === window,
        dirname: window.__dirname,
        pathJoin: require("path").join("/game", "data", "..", "save", "file1.rpgsave")
      };
    });
    assert(t1.roundtrip === "Hello RPGForge!", "Buffer UTF8/Base64 roundtrip");
    assert(t1.isBuf === true, "Buffer.isBuffer");
    assert(t1.hex === "deadbeef", "Buffer hex");
    assert(t1.cat === "RPGForge", "Buffer.concat");
    assert(t1.randLen === 16, "crypto.randomBytes");
    assert(t1.emitted === 42, "EventEmitter.emit");
    assert(t1.argvLen >= 2, "process.argv.length");
    assert(t1.screensLen >= 1, "nw.Screen.screens.length");
    assert(t1.globalOk === true, "global === window");
    assert(t1.pathJoin === "/game/save/file1.rpgsave", "path.join normalization");
    results.push("PASS [1/8] Buffer, Globals, Process, NW.Screen & CommonJS require()");

    // -------------------------------------------------------------------------
    // TEST 2: fs & fs.promises (UTF-8 + Binary Buffer + Dirent)
    // -------------------------------------------------------------------------
    const t2 = await page.evaluate(async () => {
      const fsMod = require("fs");
      fsMod.writeFileSync("/game/save/test.txt", "Alpha");
      fsMod.appendFileSync("/game/save/test.txt", "-Beta");
      const text = fsMod.readFileSync("/game/save/test.txt", "utf8");

      const binIn = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x00, 0xff]);
      fsMod.writeFileSync("/game/save/bin.dat", binIn);
      const binOut = fsMod.readFileSync("/game/save/bin.dat");

      fsMod.copyFileSync("/game/save/test.txt", "/game/save/copy.txt");
      const entries = fsMod.readdirSync("/game/save", { withFileTypes: true });
      const pRead = await fsMod.promises.readFile("/game/save/copy.txt", "utf8");

      return {
        text,
        binMatches: binOut instanceof Uint8Array && binOut.equals(binIn),
        entryCount: entries.length,
        hasDirentFile: entries.some((e) => e.name === "test.txt" && e.isFile() && !e.isDirectory()),
        pRead
      };
    });
    assert(t2.text === "Alpha-Beta", "fs write/append/read text");
    assert(t2.binMatches === true, "fs binary Buffer write/read exact match");
    assert(t2.hasDirentFile === true, "fs.readdirSync({withFileTypes:true}) Dirent");
    assert(t2.pRead === "Alpha-Beta", "fs.promises.readFile");
    results.push("PASS [2/8] Node fs & fs.promises (Text + Binary Buffer + Dirent)");

    // -------------------------------------------------------------------------
    // TEST 3: PIXI Mobile Texture Clamp & Force-Canvas 2D Mode
    // -------------------------------------------------------------------------
    const clampedMaxTex = await page.evaluate(() => window.PIXI.settings.SPRITE_MAX_TEXTURES);
    assert(clampedMaxTex <= 8, "PIXI SPRITE_MAX_TEXTURES clamped <= 8 (got " + clampedMaxTex + ")");

    const canvasPage = await context.newPage();
    await canvasPage.setContent(`<!DOCTYPE html><html><body><canvas id="c"></canvas></body></html>`);
    await canvasPage.evaluate(() => { window.__RPGFORGE_CONFIG__ = { forceCanvas: true }; });
    await canvasPage.addScriptTag({ content: bridgeSource });
    const canvasCheck = await canvasPage.evaluate(() => {
      const c = document.getElementById("c");
      return { webgl: c.getContext("webgl"), c2d: !!c.getContext("2d") };
    });
    await canvasPage.close();
    assert(canvasCheck.webgl === null && canvasCheck.c2d === true, "Force Canvas 2D disables WebGL cleanly");
    results.push("PASS [3/8] PIXI Mobile GPU Texture Clamp & Force-Canvas 2D Mode");

    // -------------------------------------------------------------------------
    // TEST 4: Error Guard + Circuit Breaker + Stack Trace Print
    // -------------------------------------------------------------------------
    const t4 = await page.evaluate(() => {
      // 1. Single benign TypeError -> should be shielded!
      const benign = new TypeError("Cannot read properties of undefined (reading 'length')");
      SceneManager.catchException(benign);
      const afterSingle = {
        origCalls: window.__QA_STATE__.origCatchCalls,
        reqUpdates: window.__QA_STATE__.requestUpdateCalls
      };

      // 2. Fatal asset load error -> NEVER suppressed!
      SceneManager.catchException(new Error("Failed to load: img/system/Window.png"));
      const afterFatal = {
        origCalls: window.__QA_STATE__.origCatchCalls,
        printed: window.__QA_STATE__.lastPrintedError
      };

      // 3. Flood of 45 benign errors -> circuit breaker MUST trip past 40!
      for (let i = 0; i < 45; i++) {
        SceneManager.catchException(new TypeError("Cannot read properties of undefined (reading 'opacity')"));
      }
      const afterFlood = {
        origCalls: window.__QA_STATE__.origCatchCalls
      };
      return { afterSingle, afterFatal, afterFlood };
    });
    assert(t4.afterSingle.origCalls === 0 && t4.afterSingle.reqUpdates === 1, "Benign TypeError shielded & loop continued");
    assert(t4.afterFatal.origCalls === 1 && t4.afterFatal.printed.includes("Failed to load"), "Fatal load error surfaced");
    assert(t4.afterFlood.origCalls > 1, "Error flood circuit-breaker tripped safely");
    results.push("PASS [4/8] Plugin Error Guard + 40/4s Circuit Breaker + Stack Trace");

    // -------------------------------------------------------------------------
    // TEST 5: Direct-Touch 1-Finger Fast Tap & Drag (Zero Double-Fire!)
    // -------------------------------------------------------------------------
    const t5 = await page.evaluate(async () => {
      const canvas = document.getElementById("GameCanvas");
      function makeTouch(id, x, y) {
        return new Touch({ identifier: id, target: canvas, clientX: x, clientY: y, pageX: x, pageY: y, screenX: x, screenY: y });
      }
      function fireTouch(type, touches, changed) {
        canvas.dispatchEvent(new TouchEvent(type, { bubbles: true, cancelable: true, touches, targetTouches: touches, changedTouches: changed }));
      }

      // Fast 20ms tap at (320, 180)
      const f1 = makeTouch(1, 320, 180);
      fireTouch("touchstart", [f1], [f1]);
      await new Promise((r) => setTimeout(r, 20));
      fireTouch("touchend", [], [f1]);
      await new Promise((r) => setTimeout(r, 90));

      const afterTap = {
        nativeSeen: window.__QA_STATE__.nativeTouchStartSeenByEngine,
        leftDowns: window.__QA_STATE__.leftDowns,
        leftUps: window.__QA_STATE__.leftUps,
        leftClicks: window.__QA_STATE__.leftClicks,
        tx: window.TouchInput._x,
        ty: window.TouchInput._y,
        lastClickPos: window.__QA_STATE__.lastClickPos,
        pointerMoves: window.__QA_STATE__.pointerMoves
      };

      // Drag from (100,100) -> (180,150)
      const dStart = makeTouch(2, 100, 100);
      const dMid = makeTouch(2, 140, 125);
      const dEnd = makeTouch(2, 180, 150);
      fireTouch("touchstart", [dStart], [dStart]);
      await new Promise((r) => setTimeout(r, 25));
      fireTouch("touchmove", [dMid], [dMid]);
      await new Promise((r) => setTimeout(r, 25));
      fireTouch("touchmove", [dEnd], [dEnd]);
      await new Promise((r) => setTimeout(r, 25));
      fireTouch("touchend", [], [dEnd]);
      await new Promise((r) => setTimeout(r, 70));

      return {
        afterTap,
        afterDrag: {
          leftDowns: window.__QA_STATE__.leftDowns,
          leftUps: window.__QA_STATE__.leftUps,
          leftClicks: window.__QA_STATE__.leftClicks,
          tx: window.TouchInput._x,
          ty: window.TouchInput._y
        }
      };
    });
    assert(t5.afterTap.nativeSeen === 0, "Native touchstart suppressed (zero double-click!)");
    assert(t5.afterTap.leftDowns === 1 && t5.afterTap.leftUps === 1 && t5.afterTap.leftClicks === 1, "Single fast tap fires exactly 1 left click");
    assert(t5.afterTap.tx === 320 && t5.afterTap.ty === 180, "Mouse & TouchInput exact coordinates match finger");
    assert(t5.afterTap.pointerMoves > 0, "PIXI mouse PointerEvents dispatched");
    assert(t5.afterDrag.leftDowns === 2 && t5.afterDrag.leftUps === 2, "Drag triggers clean press + release");
    assert(t5.afterDrag.leftClicks === 1, "Long drag does not emit stray click");
    assert(t5.afterDrag.tx === 180 && t5.afterDrag.ty === 150, "Drag tracks final finger coordinates");
    results.push("PASS [5/8] Direct-Touch 1-Finger Mouse (Fast Tap + Drag + Exact Coords, Zero Double-Fire)");

    // -------------------------------------------------------------------------
    // TEST 6: 2-Finger Staggered Tap (30ms apart) -> Right-Click / Back ONLY!
    // -------------------------------------------------------------------------
    const t6 = await page.evaluate(async () => {
      const canvas = document.getElementById("GameCanvas");
      const beforeLeft = window.__QA_STATE__.leftDowns;
      function makeTouch(id, x, y) {
        return new Touch({ identifier: id, target: canvas, clientX: x, clientY: y, pageX: x, pageY: y, screenX: x, screenY: y });
      }
      function fireTouch(type, touches, changed) {
        canvas.dispatchEvent(new TouchEvent(type, { bubbles: true, cancelable: true, touches, targetTouches: touches, changedTouches: changed }));
      }

      const f1 = makeTouch(10, 200, 300);
      const f2 = makeTouch(11, 500, 300);
      // Finger 1 lands, then Finger 2 lands 30ms later (real human timing!)
      fireTouch("touchstart", [f1], [f1]);
      await new Promise((r) => setTimeout(r, 30));
      fireTouch("touchstart", [f1, f2], [f2]);
      await new Promise((r) => setTimeout(r, 35));
      // Lift finger 2, then lift finger 1 25ms later
      fireTouch("touchend", [f1], [f2]);
      await new Promise((r) => setTimeout(r, 25));
      fireTouch("touchend", [], [f1]);
      await new Promise((r) => setTimeout(r, 80));

      return {
        accidentalLeftDowns: window.__QA_STATE__.leftDowns - beforeLeft,
        rightDowns: window.__QA_STATE__.rightDowns,
        rightUps: window.__QA_STATE__.rightUps,
        contextMenus: window.__QA_STATE__.contextMenus,
        cancelled: window.TouchInput._cancelled
      };
    });
    assert(t6.accidentalLeftDowns === 0, "2-finger tap caused ZERO accidental left clicks!");
    assert(t6.rightDowns === 1 && t6.rightUps === 1 && t6.contextMenus === 1, "2-finger tap fires exactly 1 Right-Click + contextmenu");
    assert(t6.cancelled === true, "RPG Maker TouchInput registered Cancel/Back");
    results.push("PASS [6/8] 2-Finger Tap (30ms staggered) -> Right-Click & Back with ZERO Stray Left-Click");

    // -------------------------------------------------------------------------
    // TEST 7: Full Live Cheat Bridge Extraction & Real-Time Mutation
    // -------------------------------------------------------------------------
    const t7 = await page.evaluate(() => {
      const snap1 = JSON.parse(window.RPGForgeLive.getSnapshot());
      window.RPGForgeLive.setGold(777777);
      window.RPGForgeLive.editActor(1, "level", 99);
      window.RPGForgeLive.editActor(1, "atk", 500);
      window.RPGForgeLive.setItemCount(1, 25, "item");
      window.RPGForgeLive.setItemCount(1, 3, "weapon");
      window.RPGForgeLive.setItemCount(1, 2, "armor");
      window.RPGForgeLive.setSwitch(1, true);
      window.RPGForgeLive.setVariable(1, "42", true);
      window.RPGForgeLive.teleport(2, 10, 12);
      const evalRes = JSON.parse(window.RPGForgeLive.evalScript("6 * 7"));
      const snap2 = JSON.parse(window.RPGForgeLive.getSnapshot());
      return {
        snap1Ready: snap1.ready,
        itemKinds: snap1.items.map((i) => i.kind).sort().join(","),
        goldAfter: snap2.gold,
        actorAfter: snap2.actors[0],
        itemsAfter: snap2.items,
        sw1: snap2.switches.find((s) => s.id === 1),
        var1: snap2.variables.find((v) => v.id === 1),
        teleport: window.$gamePlayer.transferredTo,
        evalOut: evalRes.output
      };
    });
    assert(t7.snap1Ready === true, "Cheat bridge ready");
    assert(t7.itemKinds === "armor,item,weapon", "Extracts items + weapons + armors");
    assert(t7.goldAfter === 777777, "Gold mutated live");
    assert(t7.actorAfter.level === 99 && t7.actorAfter.atk === 500, "Actor stats mutated live");
    assert(t7.itemsAfter.find((i) => i.kind === "weapon").count === 3, "Weapon count mutated live");
    assert(t7.sw1.value === true, "Switch toggled live");
    assert(t7.var1.value === "42" && t7.var1.locked === true, "Variable mutated & locked");
    assert(t7.teleport.mapId === 2 && t7.teleport.x === 10 && t7.teleport.y === 12, "Teleport executed");
    assert(t7.evalOut === "42", "Console eval works");
    results.push("PASS [7/8] Live Cheat Bridge (Full Extraction + Real-Time Mutations + Console Eval)");

    // -------------------------------------------------------------------------
    // TEST 8: DKTools.IO + DKTools.Localization.loadData Regression Test
    //         (Verifies exact Node.js path.posix trailing-slash & parse semantics)
    // -------------------------------------------------------------------------
    const t8 = await page.evaluate(() => {
      const path = require("path");
      const fs = require("fs");

      // Exact Node.js path.posix checks that previously crashed DKTools_Localization.js:3195:33
      const normTrailing = path.normalize("locales/");
      const joinTrailing = path.join(path.dirname(process.mainModule.filename), "/");
      const dataPath = path.normalize("locales" + "/");
      const dirPath = dataPath + "en"; // MUST be "locales/en", NEVER "localesen"!
      const parsedEmpty = path.parse("");
      const parsedBare = path.parse("locales");
      const parsedTrailing = path.parse("locales/");
      const parsedNested = path.parse("locales/en.json");

      // Simulate exact DKTools.IO.Directory + DKTools.Localization._loadData flow
      fs.mkdirSync(path.join(joinTrailing, "locales/en"));
      fs.writeFileSync(
        path.join(joinTrailing, "locales/en/common.json"),
        JSON.stringify({ greeting: "Welcome to RPGForge" }),
        "utf8"
      );
      fs.writeFileSync(
        path.join(joinTrailing, "locales/ru.json"),
        JSON.stringify({ greeting: "Добро пожаловать" }),
        "utf8"
      );

      const enAbs = path.normalize(path.join(joinTrailing, dirPath));
      const enExists = fs.existsSync(enAbs) && fs.lstatSync(enAbs).isDirectory();
      const enFiles = fs.readdirSync(enAbs).filter((f) => f.endsWith(".json"));
      const enJson = JSON.parse(fs.readFileSync(path.join(enAbs, enFiles[0]), "utf8"));

      const ruFileAbs = path.normalize(path.join(joinTrailing, dataPath + "ru.json"));
      const ruExists = fs.existsSync(ruFileAbs) && fs.lstatSync(ruFileAbs).isFile();
      const ruJson = JSON.parse(fs.readFileSync(ruFileAbs, "utf8"));

      return {
        normTrailing,
        joinTrailing,
        dirPath,
        parsedEmpty,
        parsedBare,
        parsedTrailing,
        parsedNested,
        enExists,
        enFiles,
        enGreeting: enJson.greeting,
        ruExists,
        ruGreeting: ruJson.greeting
      };
    });
    assert(t8.normTrailing === "locales/", "path.normalize('locales/') preserves trailing slash");
    assert(t8.joinTrailing === "/game/", "path.join('/game', '/') preserves trailing slash");
    assert(t8.dirPath === "locales/en", "DKTools _dataPath + locale === 'locales/en' (fixes DKTools_Localization:3195:33)");
    assert(t8.parsedEmpty.dir === "" && t8.parsedEmpty.base === "", "path.parse('') returns empty fields");
    assert(t8.parsedBare.dir === "" && t8.parsedBare.name === "locales", "path.parse('locales').dir === ''");
    assert(t8.parsedTrailing.dir === "" && t8.parsedTrailing.name === "locales", "path.parse('locales/').name === 'locales'");
    assert(t8.parsedNested.dir === "locales" && t8.parsedNested.ext === ".json", "path.parse('locales/en.json') exact");
    assert(t8.enExists && t8.enFiles.includes("common.json") && t8.enGreeting === "Welcome to RPGForge", "DKTools directory localization loaded");
    assert(t8.ruExists && t8.ruGreeting === "Добро пожаловать", "DKTools single-file localization loaded");
    results.push("PASS [8/8] DKTools_Localization.loadData Regression (Node path.posix trailing slashes + locales/en + locales/ru.json)");

    assert(pageErrors.length === 0, "Zero uncaught page errors: " + pageErrors.join("; "));
    console.log("\n=== RPGForge Chromium QA Suite ===");
    for (const r of results) console.log("  " + r);
    console.log("ALL 8/8 AUTOMATED CHROMIUM TESTS PASSED (0 ERRORS)!\n");
  } finally {
    await browser.close();
  }
}

runSuite().catch((err) => {
  console.error("QA SUITE FAILED:", err);
  process.exit(1);
});
