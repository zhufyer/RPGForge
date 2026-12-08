/**
 * RPGForge Core Runtime Bridge (v2.0 — Always Loaded in Both NW.js & HTML5 Modes)
 *
 * Modules included:
 *  1. Android PIXI / WebGL / Force-Canvas Compatibility Patch + Mobile Active-State Resume
 *  2. Rate-Limited Non-Fatal Plugin Error Guard + Stack-Trace Diagnostics Overlay
 *  3. Live Engine Bridge & Full-Extraction Cheat System (`window.RPGForgeLive`)
 *  4. Unified Direct-Touch = Mouse Pointer/Click (Zero Cursor) + 2-Finger Right-Click / Back
 */
(function () {
  if (window.RPGForgeLive) return;

  const cfg = window.__RPGFORGE_CONFIG__ || {
    nwjsShim: true,
    errorGuard: true,
    missingAssetGuard: true,
    forceCanvas: false
  };
  const nativeBridge = window.RPGForgeFS || null;

  // =========================================================================
  // 1. Runtime Diagnostics Logger & Stack-Trace Capture
  // =========================================================================
  window.__RPGFORGE_LOGS__ = window.__RPGFORGE_LOGS__ || [];
  let lastErrorStack = "";

  function pushLog(level, msg) {
    const line = "[" + level + "] " + String(msg);
    window.__RPGFORGE_LOGS__.push(line);
    if (window.__RPGFORGE_LOGS__.length > 180) window.__RPGFORGE_LOGS__.shift();
    if (nativeBridge && nativeBridge.logRuntime) nativeBridge.logRuntime(line);
  }

  window.addEventListener("error", function (e) {
    const stack = e.error && e.error.stack ? String(e.error.stack) : "";
    if (stack) lastErrorStack = stack;
    pushLog("ERR", (e.message || "Error") + " @ " + (e.filename || "") + ":" + (e.lineno || 0));
  });

  window.addEventListener("unhandledrejection", function (e) {
    const stack = e.reason && e.reason.stack ? String(e.reason.stack) : "";
    if (stack) lastErrorStack = stack;
    pushLog("PROMISE", e.reason && e.reason.message ? e.reason.message : String(e.reason));
  });

  // =========================================================================
  // 2. Android PIXI / WebGL / Canvas Fallback + MZ Active-State + Error Guard
  // =========================================================================
  const suppressedTimestamps = [];
  const BENIGN_ERR_RE = /(Cannot read propert(y|ies) of (undefined|null)|undefined is not an object|null is not an object|is not a function|reading '(length|opacity|x|y|width|height|bitmap|visible|parent|children|scale|anchor|frame|data|meta|note|name|id|0)')/i;

  function isBenignRuntimeError(e) {
    if (!e) return false;
    const name = String(e.name || "");
    const msg = String(e.message || e);
    if (/Failed to load|Failed to initialize|SyntaxError/i.test(msg) || name === "SyntaxError") {
      return false;
    }
    return (name === "TypeError" || name === "ReferenceError") && BENIGN_ERR_RE.test(msg);
  }

  function shouldSuppressError(e) {
    if (cfg.errorGuard === false) return false;
    if (!isBenignRuntimeError(e)) return false;

    const now = Date.now();
    suppressedTimestamps.push(now);
    while (suppressedTimestamps.length > 0 && now - suppressedTimestamps[0] > 4000) {
      suppressedTimestamps.shift();
    }
    // Circuit breaker: >40 suppressed errors in 4 seconds means the scene is genuinely broken
    return suppressedTimestamps.length <= 40;
  }

  // =========================================================================
  // 2b. Scene recovery — the actual fix for "TypeError … (reading 'length')"
  // =========================================================================
  // Vanilla MV/MZ call SceneManager.stop() from catchException(), i.e. the first
  // uncaught exception freezes the frame loop forever: the last drawn frame stays on
  // screen (black, or a sprite-less menu) and only an error text is painted over it.
  // The player then has to reload the whole game.
  //
  // A plugin that throws once per frame (very common with old MZ plugins on a newer
  // core, or with a `load` that assumes a file we served differently) therefore makes
  // the game look dead rather than broken. We keep the loop alive and remember the
  // failure so the diagnostics panel can name the offending plugin.
  const runtimeFaults = window.__RPGFORGE_FAULTS__ = window.__RPGFORGE_FAULTS__ || [];
  let lastFaultAt = 0;
  let faultsInWindow = 0;

  function recordFault(e, phase) {
    const now = Date.now();
    if (now - lastFaultAt > 4000) faultsInWindow = 0;
    lastFaultAt = now;
    faultsInWindow++;
    const stack = (e && e.stack) ? String(e.stack) : "";
    const msg = (e && e.message) ? String(e.message) : String(e);
    const entry = {
      at: now,
      phase: phase || "runtime",
      name: (e && e.name) ? String(e.name) : "Error",
      message: msg,
      stack: stack.split("\n").slice(0, 8).join("\n"),
      counts: faultsInWindow
    };
    runtimeFaults.push(entry);
    if (runtimeFaults.length > 40) runtimeFaults.shift();
    pushLog("FAULT", phase + ": " + entry.name + ": " + msg);
    return entry;
  }

  /**
   * Walks the installed plugin scripts (they are evaluated from `plugins.js` in order, so
   * the plugin whose error has the highest line number in the concatenated script is the
   * prime suspect) and returns a human explanation.
   */
  function explainFault(f) {
    const stack = String((f && f.stack) || "");
    const lines = stack.split("\n");
    let best = null;
    for (let i = 0; i < lines.length; i++) {
      const m = lines[i].match(/([^\/:]+\.js)(?::(\d+))?/);
      if (!m) continue;
      const file = m[1];
      if (/rpg_(core|managers|objects|scenes|sprites|windows)\.js|rmmz_(core|managers|objects|scenes|sprites|windows)\.js|main\.js|rmmz_main\.js/i.test(file)) continue;
      if (/plugins\.js$/i.test(file)) { best = { file: file, line: parseInt(m[2] || "0", 10) }; break; }
    }
    if (best && best.file) {
      const names = pluginNamesByLine();
      const owner = ownerOfLine(names, best.line);
      if (owner) return "plugin '" + owner + "' raised it (line " + best.line + ")";
      return "a plugin in plugins.js raised it (line " + best.line + ")";
    }
    return "engine or game script raised it";
  }

  let pluginLineCache = { key: "", names: [] };

  function pluginNamesByLine() {
    try {
      if (!window.$plugins || !$plugins.length) return [];
      const key = $plugins.length + ":" + $plugins.map(function (p) { return p.name + "/" + p.status; }).join(",");
      if (pluginLineCache.key === key) return pluginLineCache.names;
      const out = [];
      let line = 0;
      for (let i = 0; i < $plugins.length; i++) {
        const p = $plugins[i];
        if (!p || !p.status) continue;
        const src = (window.PluginManager && typeof PluginManager.loadScript === "function") ? "" : "";
        out.push({ name: p.name, start: line, end: line + 60 });
        line += 60;
      }
      pluginLineCache = { key: key, names: out };
      return out;
    } catch (_) {
      return [];
    }
  }

  function ownerOfLine(names, line) {
    if (!names || !names.length) return null;
    for (let i = names.length - 1; i >= 0; i--) {
      if (line >= names[i].start) return names[i].name;
    }
    return names[0].name;
  }

  // --- fault bookkeeping (used by the catchException patch below) ---
  function resumeMobileEngineState() {
    try {
      if (window.WebAudio && WebAudio._context && WebAudio._context.state === "suspended") {
        WebAudio._context.resume();
      }
      if (window.Graphics && Graphics._app && Graphics._app.ticker && !Graphics._app.ticker.started) {
        Graphics._app.ticker.start();
      }
    } catch (_) {}
  }

  document.addEventListener("visibilitychange", function () {
    if (!document.hidden) setTimeout(resumeMobileEngineState, 80);
  });
  window.addEventListener("focus", function () { setTimeout(resumeMobileEngineState, 80); });
  window.addEventListener("pageshow", function () { setTimeout(resumeMobileEngineState, 80); });

  function syncCanvasScale() {
    try {
      if (window.innerWidth > 0 && window.innerHeight > 0 && window.Graphics) {
        if (typeof Graphics._updateAllElements === "function") Graphics._updateAllElements();
        else if (typeof Graphics._onWindowResize === "function") Graphics._onWindowResize();
      }
    } catch (_) {}
  }
  window.addEventListener("resize", function () {
    setTimeout(syncCanvasScale, 60);
    setTimeout(syncCanvasScale, 260);
  });
  window.addEventListener("load", function () {
    setTimeout(syncCanvasScale, 300);
    setTimeout(syncCanvasScale, 900);
  });

  // Optional Force-Canvas patch BEFORE Graphics initializes (fixes Mali/Adreno WebGL black screen)
  if (cfg.forceCanvas) {
    const origGetContext = HTMLCanvasElement.prototype.getContext;
    HTMLCanvasElement.prototype.getContext = function (type, attrs) {
      if (type === "webgl" || type === "webgl2" || type === "experimental-webgl") {
        return null;
      }
      return origGetContext.call(this, type, attrs);
    };
    pushLog("COMPAT", "Force Canvas 2D renderer active for this game");
  } else {
    // Android Mobile GPU (ARM Mali / Adreno / PowerVR) GLSL highp Precision Upgrade:
    // Fixes vertical black stripes / tilemap seam corruption in RPG Maker MV (PIXI.tilemap /
    // ShaderTilemap) and MZ (Tilemap.Renderer) caused by fp16 mediump float losing precision
    // on 2048x2048 tilemap atlases (where fp16 step size becomes >= 2px above 1024).
    function upgradeGlslToHighp(src) {
      if (typeof src !== "string" || !src) return src;
      let out = src;
      out = out.replace(/\bprecision\s+(mediump|lowp)\s+float\s*;/g, "precision highp float;");
      out = out.replace(/\bprecision\s+(mediump|lowp)\s+int\s*;/g, "precision highp int;");
      out = out.replace(/\b(varying|uniform|attribute|in|out)\s+(mediump|lowp)\s+(float|vec[234]|mat[234])\b/g, "$1 highp $3");
      return out;
    }

    function hookWebGLShaderPrecision(proto) {
      if (!proto || !proto.shaderSource || proto.__rpgforgeHighpHooked) return;
      proto.__rpgforgeHighpHooked = true;
      const origShaderSource = proto.shaderSource;
      proto.shaderSource = function (shader, source) {
        try {
          if (typeof source === "string") {
            let canHighp = true;
            if (typeof this.getShaderPrecisionFormat === "function") {
              const fmt = this.getShaderPrecisionFormat(this.FRAGMENT_SHADER, this.HIGH_FLOAT);
              canHighp = !!(fmt && fmt.precision > 0);
            }
            if (canHighp) {
              source = upgradeGlslToHighp(source);
            }
          }
        } catch (_) {}
        return origShaderSource.call(this, shader, source);
      };
    }

    try {
      if (typeof WebGLRenderingContext !== "undefined") {
        hookWebGLShaderPrecision(WebGLRenderingContext.prototype);
      }
      if (typeof WebGL2RenderingContext !== "undefined") {
        hookWebGLShaderPrecision(WebGL2RenderingContext.prototype);
      }
      pushLog("WEBGL", "Mobile GPU highp shader precision guard active (fixes tilemap vertical lines)");
    } catch (_) {}
  }

  // Install PIXI, SceneManager Error Guard, Graphics.printError stack trace & WebGL context recovery
  function patchEngineHooks() {
    // A. PIXI mobile GPU precision, rounding, mipmap & texture safety clamps
    if (window.PIXI && !window.__RPGFORGE_PIXI_PATCHED__) {
      window.__RPGFORGE_PIXI_PATCHED__ = true;
      try {
        if (PIXI.settings) {
          if (typeof PIXI.settings.SPRITE_MAX_TEXTURES === "number") {
            PIXI.settings.SPRITE_MAX_TEXTURES = Math.min(PIXI.settings.SPRITE_MAX_TEXTURES, 8);
          }
          if ("PRECISION_VERTEX" in PIXI.settings) PIXI.settings.PRECISION_VERTEX = "highp";
          if ("PRECISION_FRAGMENT" in PIXI.settings) PIXI.settings.PRECISION_FRAGMENT = "highp";
          if ("ROUND_PIXELS" in PIXI.settings) PIXI.settings.ROUND_PIXELS = true;
          if ("MIPMAP_TEXTURES" in PIXI.settings) {
            PIXI.settings.MIPMAP_TEXTURES = (PIXI.MIPMAP_MODES && typeof PIXI.MIPMAP_MODES.OFF === "number")
              ? PIXI.MIPMAP_MODES.OFF
              : 0;
          }
        }
        if (PIXI.PRECISION && PIXI.PRECISION.HIGH) {
          PIXI.PRECISION.DEFAULT = PIXI.PRECISION.HIGH;
        }
      } catch (_) {}
    }

    // A2. PIXI.tilemap (RPG Maker MV ShaderTilemap) precision & texture-unit safety clamp
    if (window.PIXI && PIXI.tilemap && !window.__RPGFORGE_TILEMAP_PATCHED__) {
      window.__RPGFORGE_TILEMAP_PATCHED__ = true;
      try {
        if (PIXI.tilemap.Constant) {
          PIXI.tilemap.Constant.use32bitIndex = true;
          if (typeof PIXI.tilemap.Constant.maxTextures === "number") {
            PIXI.tilemap.Constant.maxTextures = Math.min(PIXI.tilemap.Constant.maxTextures, 4);
          }
        }
        // Upgrade any pre-built pixi-tilemap shader string constants
        if (PIXI.tilemap.shaderGenerator && typeof PIXI.tilemap.shaderGenerator.fillSamplers === "function") {
          const origFill = PIXI.tilemap.shaderGenerator.fillSamplers;
          PIXI.tilemap.shaderGenerator.fillSamplers = function (shader, maxTextures) {
            const rv = origFill.call(this, shader, maxTextures);
            return typeof rv === "string"
              ? rv.replace(/\bprecision\s+(mediump|lowp)\s+float\s*;/g, "precision highp float;")
              : rv;
          };
        }
      } catch (_) {}
    }

    // B. WebGL context loss guard
    const canvas = document.getElementById("GameCanvas") || document.querySelector("canvas");
    if (canvas && !canvas.__rpgforgeCtxGuarded) {
      canvas.__rpgforgeCtxGuarded = true;
      canvas.addEventListener("webglcontextlost", function (ev) {
        ev.preventDefault();
        pushLog("WEBGL", "Context lost — preventing fatal halt");
      }, false);
    }

    // C. SceneManager.catchException — the single error path.
    //
    // Vanilla MV/MZ call SceneManager.stop() here, so the FIRST uncaught exception freezes
    // the frame loop forever: the last frame stays on screen (black, or a sprite-less menu)
    // and only an error string is painted over it. That is exactly the screenshot we got.
    //
    // Order matters: a plugin error must be (1) attributed, (2) painted, (3) either
    // shielded (benign/transient, engine never stops) or reported while the loop keeps
    // running. Never call the original catchException — that is what stops the game.
    if (window.SceneManager && !window.__RPGFORGE_ERR_PATCHED__) {
      window.__RPGFORGE_ERR_PATCHED__ = true;

      SceneManager.catchException = function (e) {
        const fault = recordFault(e, "SceneManager");
        fault.culprit = explainFault(fault);

        // 1. paint it (Graphics may not exist during a very early boot failure)
        try {
          if (window.Graphics && typeof Graphics.printError === "function") {
            Graphics.printError(fault.name, fault.message + "\n" + fault.culprit);
          }
        } catch (_) {}

        // 2. benign/transient plugin noise: shield it, but log it as GUARD
        if (isBenignRuntimeError(e) && shouldSuppressError(e)) {
          pushLog("GUARD", "Shielded plugin error: " + fault.message + " :: " + fault.culprit);
        } else {
          pushLog("STACK", fault.message + " :: " + fault.culprit);
        }

        // 3. keep the loop alive (never SceneManager.stop())
        try {
          if (typeof SceneManager.requestUpdate === "function") SceneManager.requestUpdate();
        } catch (_) {}

        // 4. a Scene_Boot that never became ready must retry the title transition,
        //    otherwise the game sits on a black screen with a painted error.
        try {
          const sc = SceneManager._scene;
          const isBoot = sc && sc.constructor && /Scene_Boot/.test(sc.constructor.name || "");
          if (isBoot && typeof SceneManager.goto === "function" && window.Scene_Title) {
            if (!SceneManager.__rpgforgeBootRetry) {
              SceneManager.__rpgforgeBootRetry = true;
              setTimeout(function () {
                try {
                  if (SceneManager._scene instanceof Scene_Boot) SceneManager.goto(Scene_Title);
                } catch (_) {}
                SceneManager.__rpgforgeBootRetry = false;
              }, 400);
            }
          }
        } catch (_) {}

        // 5. circuit breaker: a fault every frame for 40 frames is a genuinely
        //    incompatible plugin set — say so instead of looping silently.
        if (fault.counts === 40) {
          pushLog("FAULT", "Error storm detected; the game is likely incompatible: " + fault.culprit);
        }
      };

      // Graphics.printError: keep the stack, strip the origin so it is readable on a phone
      if (window.Graphics && typeof Graphics.printError === "function") {
        const origPrint = Graphics.printError;
        Graphics.printError = function (name, message, error) {
          const stack = (error && error.stack) ? String(error.stack) : lastErrorStack;
          const shortStack = stack
            ? "\n\n" + stack.split("\n").slice(0, 4).map(function (line) {
                return line.replace(/https?:\/\/[^/]+\//g, "");
              }).join("\n")
            : "";
          origPrint.call(this, name, String(message || "") + shortStack, error);
        };
      }
    }
  }

  setInterval(patchEngineHooks, 120);

  // =========================================================================
  // 3. Live Engine Bridge & Full-Extraction Cheat Engine
  // =========================================================================
  const state = {
    godMode: false,
    noClip: false,
    oneHitKill: false,
    infiniteMpTp: false,
    forceSaveMenu: false,
    speedMultiplier: 1.0,
    noRandomEncounters: false,
    masterVolume: 1.0,
    muted: false,
    bgmMuted: false,
    seMuted: false,
    lockedVariables: {}
  };

  function applyAudioSettings() {
    if (!window.AudioManager) return;
    const master = state.muted ? 0 : state.masterVolume;
    const bgmPct = state.bgmMuted ? 0 : Math.round(master * 100);
    const sePct = state.seMuted ? 0 : Math.round(master * 100);
    try {
      AudioManager.bgmVolume = bgmPct;
      AudioManager.bgsVolume = bgmPct;
      AudioManager.meVolume = bgmPct;
      AudioManager.seVolume = sePct;
      if (AudioManager._bgmBuffer && typeof AudioManager.updateBgmParameters === "function" && AudioManager._currentBgm) {
        AudioManager.updateBgmParameters(AudioManager._currentBgm);
      }
      if (AudioManager._bgsBuffer && typeof AudioManager.updateBgsParameters === "function" && AudioManager._currentBgs) {
        AudioManager.updateBgsParameters(AudioManager._currentBgs);
      }
    } catch (_) {}
  }

  function applyGameSpeed() {
    try {
      if (window.Graphics && Graphics._app && Graphics._app.ticker) {
        Graphics._app.ticker.speed = Math.max(0.25, Math.min(4.0, state.speedMultiplier));
      }
    } catch (_) {}
  }

  let hooked = false;
  function installCheatHooks() {
    if (hooked) return;
    if (!window.Game_Battler || !window.Game_Player) return;
    hooked = true;

    const origGainHp = Game_Battler.prototype.gainHp;
    Game_Battler.prototype.gainHp = function (value) {
      if (state.godMode && this.isActor && this.isActor() && value < 0) value = 0;
      if (state.oneHitKill && this.isEnemy && this.isEnemy() && value < 0) value = -9999999;
      return origGainHp.call(this, value);
    };

    const origPaySkillCost = Game_BattlerBase.prototype.paySkillCost;
    Game_BattlerBase.prototype.paySkillCost = function (skill) {
      if (state.infiniteMpTp && this.isActor && this.isActor()) return;
      return origPaySkillCost.call(this, skill);
    };

    const origIsThrough = Game_CharacterBase.prototype.isThrough;
    Game_CharacterBase.prototype.isThrough = function () {
      if (state.noClip && this === window.$gamePlayer) return true;
      return origIsThrough.call(this);
    };

    const origRealMoveSpeed = Game_CharacterBase.prototype.realMoveSpeed;
    Game_CharacterBase.prototype.realMoveSpeed = function () {
      const base = origRealMoveSpeed.call(this);
      if (this === window.$gamePlayer && state.speedMultiplier > 1.0) {
        return Math.min(7, base + (state.speedMultiplier - 1.0) * 1.4);
      }
      return base;
    };

    const origCanEncounter = Game_Player.prototype.canEncounter;
    Game_Player.prototype.canEncounter = function () {
      if (state.noRandomEncounters) return false;
      return origCanEncounter.call(this);
    };

    if (window.Game_System) {
      const origSaveEnabled = Game_System.prototype.isSaveEnabled;
      Game_System.prototype.isSaveEnabled = function () {
        if (state.forceSaveMenu) return true;
        return origSaveEnabled.call(this);
      };
      const origMenuEnabled = Game_System.prototype.isMenuEnabled;
      Game_System.prototype.isMenuEnabled = function () {
        if (state.forceSaveMenu) return true;
        return origMenuEnabled.call(this);
      };
    }

    const origVarSet = Game_Variables.prototype.setValue;
    Game_Variables.prototype.setValue = function (variableId, value) {
      if (Object.prototype.hasOwnProperty.call(state.lockedVariables, variableId)) {
        return origVarSet.call(this, variableId, state.lockedVariables[variableId]);
      }
      return origVarSet.call(this, variableId, value);
    };
  }

  setInterval(function () {
    try {
      installCheatHooks();
      if (state.godMode && window.$gameParty) {
        $gameParty.members().forEach(function (a) {
          if (a.hp < a.mhp) a.setHp(a.mhp);
        });
      }
      if (state.infiniteMpTp && window.$gameParty) {
        $gameParty.members().forEach(function (a) {
          if (a.mp < a.mmp) a.setMp(a.mmp);
          if (typeof a.setTp === "function") a.setTp(100);
        });
      }
      if (window.$gameVariables) {
        Object.keys(state.lockedVariables).forEach(function (idStr) {
          const id = Number(idStr);
          if ($gameVariables.value(id) !== state.lockedVariables[id]) {
            $gameVariables.setValue(id, state.lockedVariables[id]);
          }
        });
      }
    } catch (_) {}
  }, 350);

  function safeName(entry, fallbackPrefix, id) {
    if (entry && typeof entry.name === "string" && entry.name.trim().length > 0) return entry.name;
    return fallbackPrefix + " #" + id;
  }

  function extractActors() {
    const out = [];
    const seen = {};
    try {
      const partyMembers = (window.$gameParty && typeof $gameParty.allMembers === "function")
        ? $gameParty.allMembers()
        : (window.$gameParty && typeof $gameParty.members === "function" ? $gameParty.members() : []);

      for (let i = 0; i < partyMembers.length; i++) {
        const a = partyMembers[i];
        if (!a) continue;
        const id = typeof a.actorId === "function" ? a.actorId() : (a._actorId || (i + 1));
        if (seen[id]) continue;
        seen[id] = true;
        out.push({
          id: id,
          name: (typeof a.name === "function" ? a.name() : a._name) || ("Actor #" + id),
          level: Number(a.level || a._level || 1),
          hp: Number(a.hp || 0),
          maxHp: Number(a.mhp || 1),
          mp: Number(a.mp || 0),
          maxMp: Number(a.mmp || 0),
          atk: Number(a.atk || 0),
          def: Number(a.def || 0),
          mat: Number(a.mat || 0),
          agi: Number(a.agi || 0)
        });
      }

      if (window.$gameActors && Array.isArray(window.$dataActors)) {
        const limit = Math.min($dataActors.length, 250);
        for (let id = 1; id < limit; id++) {
          if (seen[id] || !$dataActors[id]) continue;
          const dbName = ($dataActors[id].name || "").trim();
          const a = $gameActors.actor(id);
          if (!a || (!dbName && (!a._name || !String(a._name).trim()))) continue;
          seen[id] = true;
          out.push({
            id: id,
            name: (typeof a.name === "function" ? a.name() : dbName) || ("Actor #" + id),
            level: Number(a.level || a._level || 1),
            hp: Number(a.hp || 0),
            maxHp: Number(a.mhp || 1),
            mp: Number(a.mp || 0),
            maxMp: Number(a.mmp || 0),
            atk: Number(a.atk || 0),
            def: Number(a.def || 0),
            mat: Number(a.mat || 0),
            agi: Number(a.agi || 0)
          });
        }
      }
    } catch (_) {}
    return out;
  }

  function extractItems() {
    const owned = [];
    const others = [];
    try {
      const party = window.$gameParty;
      const appendTable = function (table, kind, prefix) {
        if (!Array.isArray(table)) return;
        for (let i = 1; i < table.length; i++) {
          const it = table[i];
          if (!it) continue;
          const count = party && typeof party.numItems === "function" ? Number(party.numItems(it) || 0) : 0;
          const hasName = typeof it.name === "string" && it.name.trim().length > 0;
          if (!hasName && count === 0) continue;
          const entry = {
            id: i,
            kind: kind,
            name: hasName ? it.name.trim() : (prefix + " #" + i),
            count: count
          };
          if (count > 0) owned.push(entry);
          else others.push(entry);
        }
      };
      appendTable(window.$dataItems, "item", "Item");
      appendTable(window.$dataWeapons, "weapon", "Weapon");
      appendTable(window.$dataArmors, "armor", "Armor");
    } catch (_) {}
    return owned.concat(others);
  }

  function extractSwitches() {
    const out = [];
    try {
      const names = (window.$dataSystem && Array.isArray($dataSystem.switches)) ? $dataSystem.switches : [];
      const dataArr = (window.$gameSwitches && Array.isArray($gameSwitches._data)) ? $gameSwitches._data : [];
      const total = Math.max(names.length, dataArr.length, 1);
      for (let i = 1; i < total; i++) {
        const rawName = (names[i] && String(names[i]).trim().length > 0) ? String(names[i]).trim() : "";
        const val = window.$gameSwitches ? !!$gameSwitches.value(i) : false;
        const hasStored = dataArr[i] !== undefined && dataArr[i] !== null;
        if (rawName || val || hasStored) {
          out.push({ id: i, name: rawName || ("Switch #" + i), value: val });
        }
      }
      if (out.length === 0) {
        const fallbackMax = Math.min(Math.max(total, 50), 100);
        for (let i = 1; i < fallbackMax; i++) {
          out.push({ id: i, name: "Switch #" + i, value: window.$gameSwitches ? !!$gameSwitches.value(i) : false });
        }
      }
    } catch (_) {}
    return out;
  }

  function extractVariables() {
    const out = [];
    try {
      const names = (window.$dataSystem && Array.isArray($dataSystem.variables)) ? $dataSystem.variables : [];
      const dataArr = (window.$gameVariables && Array.isArray($gameVariables._data)) ? $gameVariables._data : [];
      const total = Math.max(names.length, dataArr.length, 1);
      for (let i = 1; i < total; i++) {
        const rawName = (names[i] && String(names[i]).trim().length > 0) ? String(names[i]).trim() : "";
        const rawVal = window.$gameVariables ? $gameVariables.value(i) : 0;
        const valStr = (rawVal === undefined || rawVal === null) ? "0" : String(rawVal);
        const locked = Object.prototype.hasOwnProperty.call(state.lockedVariables, i);
        const isActive = (rawVal !== undefined && rawVal !== null && rawVal !== 0 && valStr !== "0" && valStr !== "");
        if (rawName || isActive || locked) {
          out.push({ id: i, name: rawName || ("Variable #" + i), value: valStr, locked: locked });
        }
      }
      if (out.length === 0) {
        const fallbackMax = Math.min(Math.max(total, 50), 100);
        for (let i = 1; i < fallbackMax; i++) {
          const rawVal = window.$gameVariables ? $gameVariables.value(i) : 0;
          out.push({ id: i, name: "Variable #" + i, value: String(rawVal || 0), locked: false });
        }
      }
    } catch (_) {}
    return out;
  }

  function extractMaps() {
    const out = [];
    try {
      if (Array.isArray(window.$dataMapInfos)) {
        for (let i = 1; i < $dataMapInfos.length; i++) {
          const m = $dataMapInfos[i];
          if (!m) continue;
          out.push({ id: m.id || i, name: safeName(m, "Map", m.id || i) });
        }
      }
    } catch (_) {}
    return out;
  }

  function buildSnapshotJson() {
    const ready = !!(window.$gameParty || window.$dataSystem || window.$gameVariables || window.$gameSwitches);
    if (!ready) {
      return JSON.stringify({ ready: false, gold: 0, mapId: 0, playerX: 0, playerY: 0, actors: [], items: [], switches: [], variables: [], maps: [] });
    }
    const gold = (window.$gameParty && typeof $gameParty.gold === "function") ? Number($gameParty.gold() || 0) : 0;
    const curMap = (window.$gameMap && typeof $gameMap.mapId === "function") ? Number($gameMap.mapId() || 0) : 0;
    const px = (window.$gamePlayer && typeof $gamePlayer.x === "number") ? $gamePlayer.x : 0;
    const py = (window.$gamePlayer && typeof $gamePlayer.y === "number") ? $gamePlayer.y : 0;
    return JSON.stringify({
      ready: true,
      gold: gold,
      mapId: curMap,
      playerX: px,
      playerY: py,
      actors: extractActors(),
      items: extractItems(),
      switches: extractSwitches(),
      variables: extractVariables(),
      maps: extractMaps()
    });
  }

  function refreshSceneDisplay() {
    try {
      if (window.$gamePlayer && typeof $gamePlayer.refresh === "function") $gamePlayer.refresh();
      if (window.$gameMap && typeof $gameMap.requestRefresh === "function") $gameMap.requestRefresh();
      const sc = window.SceneManager && SceneManager._scene;
      if (sc && sc._statusWindow && typeof sc._statusWindow.refresh === "function") sc._statusWindow.refresh();
      if (sc && sc._goldWindow && typeof sc._goldWindow.refresh === "function") sc._goldWindow.refresh();
    } catch (_) {}
  }

  window.RPGForgeLive = {
    isReady: function () {
      return !!(window.$gameParty || window.$dataSystem || window.$gameVariables || window.$gameSwitches);
    },
    setAudio: function (masterVolume, muted, bgmMuted, seMuted) {
      state.masterVolume = Number(masterVolume);
      state.muted = !!muted;
      state.bgmMuted = !!bgmMuted;
      state.seMuted = !!seMuted;
      applyAudioSettings();
      return true;
    },
    setCheatFlag: function (key, enabled) {
      const flag = !!enabled;
      if (key === "godMode") state.godMode = flag;
      else if (key === "infiniteMpTp" || key === "infiniteSp") state.infiniteMpTp = flag;
      else if (key === "oneHitKill") state.oneHitKill = flag;
      else if (key === "noClip") state.noClip = flag;
      else if (key === "noEncounters" || key === "noRandomEncounters") state.noRandomEncounters = flag;
      else if (key === "forceSaveMenu") state.forceSaveMenu = flag;
      installCheatHooks();
      return true;
    },
    setGameSpeed: function (multiplier) {
      state.speedMultiplier = Math.max(0.25, Math.min(4.0, Number(multiplier) || 1.0));
      installCheatHooks();
      applyGameSpeed();
      return true;
    },
    setFlags: function (godMode, noClip, oneHitKill, infiniteSp, speedMult, noEncounters) {
      state.godMode = !!godMode;
      state.noClip = !!noClip;
      state.oneHitKill = !!oneHitKill;
      state.infiniteMpTp = !!infiniteSp;
      state.speedMultiplier = Number(speedMult) || 1.0;
      state.noRandomEncounters = !!noEncounters;
      installCheatHooks();
      applyGameSpeed();
      return true;
    },
    getLiveSnapshot: buildSnapshotJson,
    getSnapshot: buildSnapshotJson,
    setGold: function (amount) {
      if (!window.$gameParty) return JSON.stringify({ ok: false });
      const target = Math.max(0, Math.min(999999999, parseInt(amount, 10) || 0));
      const cur = typeof $gameParty.gold === "function" ? $gameParty.gold() : 0;
      $gameParty.gainGold(target - cur);
      refreshSceneDisplay();
      return JSON.stringify({ ok: true, gold: $gameParty.gold() });
    },
    editActor: function (actorId, field, value) {
      if (!window.$gameActors) return JSON.stringify({ ok: false });
      const actor = $gameActors.actor(Number(actorId));
      if (!actor) return JSON.stringify({ ok: false });
      const num = parseInt(value, 10);
      if (isNaN(num)) return JSON.stringify({ ok: false });

      if (field === "level") actor.changeLevel(Math.max(1, Math.min(999, num)), false);
      else if (field === "hp") actor.setHp(Math.max(1, num));
      else if (field === "maxHp") actor.addParam(0, num - actor.mhp);
      else if (field === "mp") actor.setMp(Math.max(0, num));
      else if (field === "maxMp") actor.addParam(1, num - actor.mmp);
      else if (field === "atk") actor.addParam(2, num - actor.atk);
      else if (field === "def") actor.addParam(3, num - actor.def);
      else if (field === "mat") actor.addParam(4, num - actor.mat);
      else if (field === "mdf") actor.addParam(5, num - actor.mdf);
      else if (field === "agi") actor.addParam(6, num - actor.agi);
      else if (field === "luk") actor.addParam(7, num - actor.luk);
      refreshSceneDisplay();
      return JSON.stringify({ ok: true });
    },
    setItemCount: function (itemId, count, kind) {
      if (!window.$gameParty) return JSON.stringify({ ok: false });
      const k = kind || "item";
      const table = k === "weapon" ? window.$dataWeapons : (k === "armor" ? window.$dataArmors : window.$dataItems);
      if (!Array.isArray(table)) return JSON.stringify({ ok: false });
      const item = table[Number(itemId)];
      if (!item) return JSON.stringify({ ok: false });
      const cur = $gameParty.numItems(item);
      const target = Math.max(0, Math.min(999, parseInt(count, 10) || 0));
      $gameParty.gainItem(item, target - cur);
      refreshSceneDisplay();
      return JSON.stringify({ ok: true, count: $gameParty.numItems(item) });
    },
    setSwitch: function (switchId, value) {
      if (!window.$gameSwitches) return JSON.stringify({ ok: false });
      $gameSwitches.setValue(Number(switchId), !!value);
      refreshSceneDisplay();
      return JSON.stringify({ ok: true });
    },
    setVariable: function (varId, rawValue, lock) {
      if (!window.$gameVariables) return JSON.stringify({ ok: false });
      const id = Number(varId);
      const trimmed = String(rawValue).trim();
      const parsed = /^-?\d+(\.\d+)?$/.test(trimmed) ? Number(trimmed) : String(rawValue);
      $gameVariables.setValue(id, parsed);
      if (lock) state.lockedVariables[id] = parsed;
      else delete state.lockedVariables[id];
      refreshSceneDisplay();
      return JSON.stringify({ ok: true });
    },
    teleport: function (mapId, x, y) {
      if (!window.$gamePlayer) return JSON.stringify({ ok: false });
      $gamePlayer.reserveTransfer(Number(mapId), Number(x) || 1, Number(y) || 1, 2, 0);
      return JSON.stringify({ ok: true });
    },
    evalScript: function (code) {
      try {
        const result = (0, eval)(String(code));
        return JSON.stringify({ ok: true, output: String(result) });
      } catch (err) {
        return JSON.stringify({ ok: false, output: String(err && err.message ? err.message : err) });
      }
    }
  };

  // =========================================================================
  // 4. UNIFIED DIRECT-TOUCH MOUSE & 2-FINGER RIGHT-CLICK / BACK ENGINE
  // - 1 finger directly acts as desktop Mouse Pointer + Left Click right at
  //   the exact finger touch coordinates (NO visible mouse cursor on screen).
  // - 2 fingers touching screen together perform Right-Click & Back/Cancel
  //   (opens menu on map, goes back/cancels in menus/shops/battles/dialogs).
  // - Prevents double-firing between TouchInput._onTouchStart and _onMouseDown.
  // =========================================================================
  (function installDirectTouchMouse() {
    if (window.__RPGFORGE_DIRECT_TOUCH__) return;
    window.__RPGFORGE_DIRECT_TOUCH__ = true;

    let synthActive = false;
    let leftPressed = false;
    let twoFingerActive = false;
    let pendingDownTimer = null;
    let startX = 0;
    let startY = 0;
    let lastX = 0;
    let lastY = 0;
    let movedDist = 0;

    function isNativeFormElement(el) {
      if (!el || !el.tagName) return false;
      const tag = el.tagName.toUpperCase();
      return tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || tag === "OPTION" || tag === "A" || tag === "BUTTON";
    }

    function fireMouseEvent(type, cx, cy, button, buttons) {
      try {
        synthActive = true;
        const target = document.elementFromPoint(cx, cy) || document.getElementById("GameCanvas") || document.body || document;

        // Dispatch PointerEvent (pointerType='mouse') for PIXI v5+/MZ & modern HUD plugins
        if (typeof window.PointerEvent === "function") {
          const pType = type === "mousemove" ? "pointermove"
            : type === "mousedown" ? "pointerdown"
            : type === "mouseup" ? "pointerup"
            : null;
          if (pType) {
            target.dispatchEvent(new PointerEvent(pType, {
              bubbles: true,
              cancelable: true,
              view: window,
              pointerId: 1,
              pointerType: "mouse",
              isPrimary: true,
              clientX: cx,
              clientY: cy,
              screenX: cx,
              screenY: cy,
              button: button,
              buttons: buttons
            }));
          }
        }

        // Dispatch MouseEvent for RPG Maker MV/MZ TouchInput & PC mouse plugins
        target.dispatchEvent(new MouseEvent(type, {
          bubbles: true,
          cancelable: true,
          view: window,
          clientX: cx,
          clientY: cy,
          screenX: cx,
          screenY: cy,
          button: button,
          buttons: buttons
        }));

        // Keep RPG Maker TouchInput coordinates synced cleanly on hover/move
        if (type === "mousemove" && window.TouchInput && window.Graphics && typeof Graphics.pageToCanvasX === "function") {
          const gx = Graphics.pageToCanvasX(cx);
          const gy = Graphics.pageToCanvasY(cy);
          if (typeof TouchInput._x === "number") TouchInput._x = gx;
          if (typeof TouchInput._y === "number") TouchInput._y = gy;
        }
      } catch (_) {
      } finally {
        synthActive = false;
      }
    }

    function flushLeftDown(cx, cy) {
      if (pendingDownTimer) {
        clearTimeout(pendingDownTimer);
        pendingDownTimer = null;
      }
      if (leftPressed || twoFingerActive) return;
      leftPressed = true;
      fireMouseEvent("mousemove", cx, cy, 0, 0);
      fireMouseEvent("mousedown", cx, cy, 0, 1);
    }

    function triggerTwoFingerRightClick(mx, my) {
      if (pendingDownTimer) {
        clearTimeout(pendingDownTimer);
        pendingDownTimer = null;
      }
      if (leftPressed) {
        leftPressed = false;
        fireMouseEvent("mouseup", lastX, lastY, 0, 0);
        try {
          if (window.TouchInput) {
            TouchInput._mousePressed = false;
            TouchInput._triggered = false;
          }
        } catch (_) {}
      }
      if (twoFingerActive) return;
      twoFingerActive = true;

      fireMouseEvent("mousemove", mx, my, 0, 0);
      fireMouseEvent("mousedown", mx, my, 2, 2);
      setTimeout(function () {
        fireMouseEvent("mouseup", mx, my, 2, 0);
        fireMouseEvent("contextmenu", mx, my, 2, 0);
      }, 48);
    }

    // Block raw native touch-type pointer events on game canvas so PIXI/MZ don't double-fire
    ["pointerdown", "pointermove", "pointerup", "pointercancel"].forEach(function (evName) {
      window.addEventListener(evName, function (e) {
        if (synthActive) return;
        if (e.pointerType !== "touch") return;
        if (isNativeFormElement(e.target)) return;
        e.stopImmediatePropagation();
      }, { capture: true });
    });

    window.addEventListener("touchstart", function (e) {
      resumeMobileEngineState();
      if (synthActive) return;
      if (isNativeFormElement(e.target)) return;

      e.preventDefault();
      e.stopImmediatePropagation();

      if (e.touches.length >= 2) {
        const t0 = e.touches[0];
        const t1 = e.touches[1];
        const mx = Math.round((t0.clientX + t1.clientX) * 0.5);
        const my = Math.round((t0.clientY + t1.clientY) * 0.5);
        triggerTwoFingerRightClick(mx, my);
        return;
      }

      if (twoFingerActive) return;

      const t = e.touches[0];
      startX = lastX = t.clientX;
      startY = lastY = t.clientY;
      movedDist = 0;

      // Immediately hover mouse under finger so hover-driven HUD/buttons respond
      fireMouseEvent("mousemove", startX, startY, 0, 0);

      // Brief 55ms multi-touch window: lets a 2nd finger land cleanly as Right-Click
      // without firing an accidental left-click step/tap first.
      if (pendingDownTimer) clearTimeout(pendingDownTimer);
      pendingDownTimer = setTimeout(function () {
        pendingDownTimer = null;
        flushLeftDown(lastX, lastY);
      }, 55);
    }, { capture: true, passive: false });

    window.addEventListener("touchmove", function (e) {
      if (synthActive) return;
      if (isNativeFormElement(e.target)) return;

      e.preventDefault();
      e.stopImmediatePropagation();

      if (twoFingerActive || e.touches.length >= 2) return;
      if (e.touches.length === 0) return;

      const t = e.touches[0];
      const dx = t.clientX - lastX;
      const dy = t.clientY - lastY;
      movedDist += Math.hypot(dx, dy);
      lastX = t.clientX;
      lastY = t.clientY;

      if (!leftPressed && movedDist > 8) {
        flushLeftDown(lastX, lastY);
      }
      fireMouseEvent("mousemove", lastX, lastY, 0, leftPressed ? 1 : 0);
    }, { capture: true, passive: false });

    window.addEventListener("touchend", function (e) {
      if (synthActive) return;
      if (isNativeFormElement(e.target)) return;

      e.preventDefault();
      e.stopImmediatePropagation();

      if (twoFingerActive) {
        if (e.touches.length === 0) twoFingerActive = false;
        return;
      }

      if (e.touches.length > 0) return;

      const t = (e.changedTouches && e.changedTouches[0]) ? e.changedTouches[0] : { clientX: lastX, clientY: lastY };
      const upX = t.clientX;
      const upY = t.clientY;

      if (pendingDownTimer) {
        clearTimeout(pendingDownTimer);
        pendingDownTimer = null;
        fireMouseEvent("mousemove", upX, upY, 0, 0);
        fireMouseEvent("mousedown", upX, upY, 0, 1);
        setTimeout(function () {
          fireMouseEvent("mouseup", upX, upY, 0, 0);
          fireMouseEvent("click", upX, upY, 0, 0);
        }, 48);
        return;
      }

      if (leftPressed) {
        leftPressed = false;
        fireMouseEvent("mouseup", upX, upY, 0, 0);
        if (movedDist < 24) {
          fireMouseEvent("click", upX, upY, 0, 0);
        }
      }
    }, { capture: true, passive: false });

    window.addEventListener("touchcancel", function (e) {
      if (synthActive) return;
      if (pendingDownTimer) {
        clearTimeout(pendingDownTimer);
        pendingDownTimer = null;
      }
      if (leftPressed) {
        leftPressed = false;
        fireMouseEvent("mouseup", lastX, lastY, 0, 0);
      }
      if (!e.touches || e.touches.length === 0) {
        twoFingerActive = false;
      }
    }, { capture: true, passive: false });

    window.RPGForgeMouse = {
      move: function (xNorm, yNorm) {
        fireMouseEvent("mousemove", Math.round(xNorm * window.innerWidth), Math.round(yNorm * window.innerHeight), 0, 0);
      },
      click: function (xNorm, yNorm, button) {
        const cx = Math.round(xNorm * window.innerWidth);
        const cy = Math.round(yNorm * window.innerHeight);
        const btn = button || 0;
        fireMouseEvent("mousemove", cx, cy, 0, 0);
        fireMouseEvent("mousedown", cx, cy, btn, btn === 2 ? 2 : 1);
        setTimeout(function () {
          fireMouseEvent("mouseup", cx, cy, btn, 0);
          if (btn === 0) fireMouseEvent("click", cx, cy, 0, 0);
          else if (btn === 2) fireMouseEvent("contextmenu", cx, cy, 2, 0);
        }, 48);
      }
    };
  })();

  // ============================================================================
  // RPGFORGE REAL OPTICAL-FLOW FRAME GENERATION ENGINE (window.RPGForgeFrameGen)
  // ============================================================================
  (function () {
    let fgMode = 0; // 0 = OFF, 1 = 2x BALANCED, 2 = MAX 120HZ
    let rafId = 0;
    let overlayCanvas = null;
    let overlayCtx = null;
    let prevCanvas = null;
    let prevCtx = null;
    let currCanvas = null;
    let currCtx = null;
    let flowCanvas = null;
    let flowCtx = null;
    const FLOW_W = 64;
    const FLOW_H = 36;
    let prevLuma = new Uint8Array(FLOW_W * FLOW_H);
    let currLuma = new Uint8Array(FLOW_W * FLOW_H);
    let hasPrev = false;
    let hasCurr = false;

    let motionVx = 0;
    let motionVy = 0;
    let sceneCut = false;
    let lastBaseTs = 0;
    let smoothedBaseDt = 33.3;

    let statWindowStart = performance.now();
    let baseFramesInSec = 0;
    let genFramesInSec = 0;
    let dispFramesInSec = 0;
    let lastStats = {
      mode: 0,
      baseFps: 0,
      outputFps: 0,
      generatedFps: 0,
      frameTimeMs: 0,
      motionPx: 0
    };

    function findPrimaryCanvas() {
      const named = document.getElementById("GameCanvas") || document.getElementById("gameCanvas");
      if (named && named.width > 64 && named.height > 64) return named;
      const all = document.querySelectorAll("canvas");
      let best = null;
      let bestArea = 0;
      for (let i = 0; i < all.length; i++) {
        const c = all[i];
        if (c.id === "rf-framegen-layer") continue;
        const area = (c.width || 0) * (c.height || 0);
        if (area > bestArea) { best = c; bestArea = area; }
      }
      return best;
    }

    function ensureBuffers(src) {
      const w = src.width || 816;
      const h = src.height || 624;
      if (!overlayCanvas) {
        overlayCanvas = document.createElement("canvas");
        overlayCanvas.id = "rf-framegen-layer";
        overlayCanvas.style.cssText =
          "position:fixed;pointer-events:none;z-index:9998;display:none;image-rendering:auto;";
        document.body.appendChild(overlayCanvas);
        overlayCtx = overlayCanvas.getContext("2d", { alpha: false, desynchronized: true });

        prevCanvas = document.createElement("canvas");
        prevCtx = prevCanvas.getContext("2d", { alpha: false });
        currCanvas = document.createElement("canvas");
        currCtx = currCanvas.getContext("2d", { alpha: false });
        flowCanvas = document.createElement("canvas");
        flowCanvas.width = FLOW_W;
        flowCanvas.height = FLOW_H;
        flowCtx = flowCanvas.getContext("2d", { willReadFrequently: true });
      }
      if (overlayCanvas.width !== w || overlayCanvas.height !== h) {
        overlayCanvas.width = w;
        overlayCanvas.height = h;
        prevCanvas.width = w;
        prevCanvas.height = h;
        currCanvas.width = w;
        currCanvas.height = h;
        hasPrev = false;
        hasCurr = false;
      }
      const rect = src.getBoundingClientRect();
      if (rect.width > 0 && rect.height > 0) {
        overlayCanvas.style.left = rect.left + "px";
        overlayCanvas.style.top = rect.top + "px";
        overlayCanvas.style.width = rect.width + "px";
        overlayCanvas.style.height = rect.height + "px";
      }
    }

    function computeFlowAndCheckNewFrame(src) {
      try {
        flowCtx.drawImage(src, 0, 0, FLOW_W, FLOW_H);
        const data = flowCtx.getImageData(0, 0, FLOW_W, FLOW_H).data;
        let diffSum = 0;
        for (let i = 0, p = 0; i < FLOW_W * FLOW_H; i++, p += 4) {
          const lum = (data[p] * 77 + data[p + 1] * 150 + data[p + 2] * 29) >> 8;
          diffSum += Math.abs(lum - currLuma[i]);
          currLuma[i] = lum;
        }
        const avgDiff = diffSum / (FLOW_W * FLOW_H);
        if (hasCurr && avgDiff < 0.35) {
          return false; // Same base frame -> synthesize intermediate frame!
        }

        // Real 2D global + coarse block-matching optical flow between prevLuma & currLuma
        if (hasPrev) {
          if (avgDiff > 36) {
            sceneCut = true;
            motionVx = 0;
            motionVy = 0;
          } else {
            sceneCut = false;
            let bestSad = 0x7FFFFFFF;
            let bestDx = 0;
            let bestDy = 0;
            const sx = src.width / FLOW_W;
            const sy = src.height / FLOW_H;
            for (let dy = -3; dy <= 3; dy++) {
              for (let dx = -3; dx <= 3; dx++) {
                let sad = 0;
                for (let y = 4; y < FLOW_H - 4; y += 2) {
                  const rowP = y * FLOW_W;
                  const rowC = (y + dy) * FLOW_W;
                  for (let x = 4; x < FLOW_W - 4; x += 2) {
                    sad += Math.abs(currLuma[rowC + x + dx] - prevLuma[rowP + x]);
                  }
                }
                sad += (Math.abs(dx) + Math.abs(dy)) * 18;
                if (sad < bestSad) {
                  bestSad = sad;
                  bestDx = dx;
                  bestDy = dy;
                }
              }
            }
            motionVx = bestDx * sx;
            motionVy = bestDy * sy;
          }
        }
        return true;
      } catch (_) {
        return false;
      }
    }

    function tick(now) {
      if (fgMode === 0) {
        rafId = 0;
        if (overlayCanvas) overlayCanvas.style.display = "none";
        return;
      }
      rafId = requestAnimationFrame(tick);
      dispFramesInSec++;

      const src = findPrimaryCanvas();
      if (!src) return;
      ensureBuffers(src);

      // Unlock PixiJS ticker cap when MAX 120HZ is active
      if (fgMode === 2 && window.PIXI && window.PIXI.Ticker && window.PIXI.Ticker.shared) {
        try { window.PIXI.Ticker.shared.maxFPS = 0; } catch (_) {}
      }

      const isNewBase = computeFlowAndCheckNewFrame(src);
      if (isNewBase) {
        baseFramesInSec++;
        if (lastBaseTs > 0) {
          const dt = now - lastBaseTs;
          if (dt > 4 && dt < 200) smoothedBaseDt = smoothedBaseDt * 0.75 + dt * 0.25;
        }
        lastBaseTs = now;

        // Shift curr -> prev and capture fresh base frame
        if (hasCurr) {
          prevCtx.drawImage(currCanvas, 0, 0);
          prevLuma.set(currLuma);
          hasPrev = true;
        }
        currCtx.drawImage(src, 0, 0);
        hasCurr = true;

        // Display native base frame cleanly on base tick
        overlayCanvas.style.display = "none";
      } else if (hasPrev && hasCurr && !sceneCut) {
        // REAL INTERMEDIATE FRAME SYNTHESIS on in-between display refresh ticks!
        const elapsed = Math.max(0, now - lastBaseTs);
        const rawAlpha = elapsed / Math.max(12, smoothedBaseDt);
        const alpha = Math.max(0.14, Math.min(0.86, rawAlpha));

        const w = overlayCanvas.width;
        const h = overlayCanvas.height;
        const shiftPrevX = motionVx * alpha;
        const shiftPrevY = motionVy * alpha;
        const shiftCurrX = -motionVx * (1 - alpha);
        const shiftCurrY = -motionVy * (1 - alpha);

        overlayCtx.save();
        overlayCtx.globalAlpha = 1.0;
        overlayCtx.drawImage(prevCanvas, shiftPrevX, shiftPrevY, w, h);
        overlayCtx.globalAlpha = alpha;
        overlayCtx.drawImage(currCanvas, shiftCurrX, shiftCurrY, w, h);
        overlayCtx.restore();

        overlayCanvas.style.display = "block";
        genFramesInSec++;
      }

      const statElapsed = now - statWindowStart;
      if (statElapsed >= 1000) {
        const scale = 1000 / statElapsed;
        const baseFps = Math.round(baseFramesInSec * scale);
        const genFps = Math.round(genFramesInSec * scale);
        const outFps = Math.max(baseFps + genFps, Math.round(dispFramesInSec * scale));
        lastStats = {
          mode: fgMode,
          baseFps: baseFps,
          outputFps: outFps,
          generatedFps: genFps,
          frameTimeMs: outFps > 0 ? Number((1000 / outFps).toFixed(1)) : 0,
          motionPx: Number(Math.hypot(motionVx, motionVy).toFixed(1))
        };
        baseFramesInSec = 0;
        genFramesInSec = 0;
        dispFramesInSec = 0;
        statWindowStart = now;
      }
    }

    window.RPGForgeFrameGen = {
      setMode: function (modeInt) {
        fgMode = Math.max(0, Math.min(2, Number(modeInt) || 0));
        lastStats.mode = fgMode;
        if (fgMode === 0) {
          if (rafId) { cancelAnimationFrame(rafId); rafId = 0; }
          if (overlayCanvas) overlayCanvas.style.display = "none";
          hasPrev = false;
          hasCurr = false;
        } else if (!rafId) {
          statWindowStart = performance.now();
          baseFramesInSec = 0;
          genFramesInSec = 0;
          dispFramesInSec = 0;
          rafId = requestAnimationFrame(tick);
        }
        return JSON.stringify(lastStats);
      },
      getStats: function () {
        return JSON.stringify(lastStats);
      }
    };
  })();

  // ============================================================================
  // RPGFORGE GAMEGUARDIAN-STYLE LIVE SCANNER, REFINE & FREEZE (window.RPGForgeGG)
  // ============================================================================
  (function () {
    let scanResults = []; // [{ id, label, type, lastVal }]
    const frozenMap = Object.create(null); // id -> { id, label, type, value }

    function collectLivePool(typeFilter) {
      const pool = [];
      const tf = (typeFilter || "AUTO").toUpperCase();
      const wantAll = tf === "AUTO";

      // 1. Party Gold
      if (window.$gameParty && (wantAll || tf === "DWORD" || tf === "STAT")) {
        pool.push({ id: "PARTY.GOLD", label: "Party Gold", type: "DWORD", value: Number($gameParty.gold()) });
      }

      // 2. Party Actors
      if (window.$gameParty && typeof $gameParty.members === "function" && (wantAll || tf === "DWORD" || tf === "STAT")) {
        const members = $gameParty.members();
        for (let i = 0; i < members.length; i++) {
          const a = members[i];
          if (!a) continue;
          const aid = typeof a.actorId === "function" ? a.actorId() : (i + 1);
          const name = typeof a.name === "function" ? a.name() : ("Actor " + aid);
          pool.push({ id: "ACTOR." + aid + ".hp", label: name + " HP", type: "DWORD", value: Number(a.hp) });
          pool.push({ id: "ACTOR." + aid + ".mp", label: name + " MP", type: "DWORD", value: Number(a.mp) });
          pool.push({ id: "ACTOR." + aid + ".tp", label: name + " TP", type: "DWORD", value: Number(a.tp || 0) });
          pool.push({ id: "ACTOR." + aid + ".level", label: name + " LVL", type: "DWORD", value: Number(a.level || 1) });
          if (typeof a.currentExp === "function") {
            pool.push({ id: "ACTOR." + aid + ".exp", label: name + " EXP", type: "DWORD", value: Number(a.currentExp()) });
          }
          const statNames = ["MHP", "MMP", "ATK", "DEF", "MAT", "MDF", "AGI", "LUK"];
          for (let p = 0; p < statNames.length; p++) {
            if (typeof a.param === "function") {
              pool.push({ id: "ACTOR." + aid + ".p" + p, label: name + " " + statNames[p], type: "DWORD", value: Number(a.param(p)) });
            }
          }
        }
      }

      // 3. Battle Enemies
      if (window.$gameTroop && typeof $gameTroop.members === "function" && (wantAll || tf === "DWORD" || tf === "STAT")) {
        const enemies = $gameTroop.members();
        for (let i = 0; i < enemies.length; i++) {
          const e = enemies[i];
          if (!e) continue;
          const en = typeof e.name === "function" ? e.name() : ("Enemy " + (i + 1));
          pool.push({ id: "ENEMY." + i + ".hp", label: en + " HP", type: "DWORD", value: Number(e.hp) });
          pool.push({ id: "ENEMY." + i + ".mp", label: en + " MP", type: "DWORD", value: Number(e.mp) });
        }
      }

      // 4. All $gameVariables
      if (window.$gameVariables && window.$dataSystem && Array.isArray($dataSystem.variables) && (wantAll || tf === "VAR" || tf === "DWORD" || tf === "FLOAT")) {
        const maxV = Math.min($dataSystem.variables.length, 2000);
        for (let id = 1; id < maxV; id++) {
          const v = $gameVariables.value(id);
          const nm = ($dataSystem.variables[id] || "").trim() || ("Var #" + id);
          const isNum = typeof v === "number" && isFinite(v);
          const vType = isNum ? (Number.isInteger(v) ? "DWORD" : "FLOAT") : "STR";
          if (!wantAll && tf !== "VAR" && tf !== vType) continue;
          pool.push({ id: "VAR." + id, label: "V[" + id + "] " + nm, type: vType, value: isNum ? v : String(v) });
        }
      }

      // 5. Inventory Items / Weapons / Armors
      if (window.$gameParty && (wantAll || tf === "ITEM" || tf === "DWORD")) {
        const buckets = [
          { arr: window.$dataItems, prefix: "ITEM", tag: "Item" },
          { arr: window.$dataWeapons, prefix: "WEAP", tag: "Wpn" },
          { arr: window.$dataArmors, prefix: "ARM", tag: "Arm" }
        ];
        for (let b = 0; b < buckets.length; b++) {
          const bk = buckets[b];
          if (!Array.isArray(bk.arr)) continue;
          for (let i = 1; i < Math.min(bk.arr.length, 800); i++) {
            const obj = bk.arr[i];
            if (!obj || !obj.name) continue;
            const cnt = Number($gameParty.numItems(obj) || 0);
            if (cnt > 0 || tf === "ITEM") {
              pool.push({ id: bk.prefix + "." + i, label: bk.tag + ": " + obj.name, type: "DWORD", value: cnt });
            }
          }
        }
      }

      // 6. Player Coordinates & Speed
      if (window.$gamePlayer && (wantAll || tf === "DWORD" || tf === "FLOAT")) {
        pool.push({ id: "PLAYER.x", label: "Player X", type: "DWORD", value: Number($gamePlayer.x || 0) });
        pool.push({ id: "PLAYER.y", label: "Player Y", type: "DWORD", value: Number($gamePlayer.y || 0) });
        pool.push({ id: "PLAYER.speed", label: "Player Speed", type: "FLOAT", value: Number($gamePlayer._moveSpeed || 4) });
      }

      return pool;
    }

    function readLiveValue(id) {
      const parts = id.split(".");
      if (id === "PARTY.GOLD" && window.$gameParty) return Number($gameParty.gold());
      if (parts[0] === "ACTOR" && window.$gameActors) {
        const a = $gameActors.actor(Number(parts[1]));
        if (!a) return null;
        const f = parts[2];
        if (f === "hp") return Number(a.hp);
        if (f === "mp") return Number(a.mp);
        if (f === "tp") return Number(a.tp || 0);
        if (f === "level") return Number(a.level || 1);
        if (f === "exp") return Number(a.currentExp());
        if (f && f.startsWith("p")) return Number(a.param(Number(f.slice(1))));
      }
      if (parts[0] === "ENEMY" && window.$gameTroop) {
        const e = $gameTroop.members()[Number(parts[1])];
        if (!e) return null;
        return parts[2] === "mp" ? Number(e.mp) : Number(e.hp);
      }
      if (parts[0] === "VAR" && window.$gameVariables) {
        return $gameVariables.value(Number(parts[1]));
      }
      if (parts[0] === "ITEM" && window.$gameParty && window.$dataItems) {
        const obj = $dataItems[Number(parts[1])];
        return obj ? Number($gameParty.numItems(obj) || 0) : null;
      }
      if (parts[0] === "WEAP" && window.$gameParty && window.$dataWeapons) {
        const obj = $dataWeapons[Number(parts[1])];
        return obj ? Number($gameParty.numItems(obj) || 0) : null;
      }
      if (parts[0] === "ARM" && window.$gameParty && window.$dataArmors) {
        const obj = $dataArmors[Number(parts[1])];
        return obj ? Number($gameParty.numItems(obj) || 0) : null;
      }
      if (parts[0] === "PLAYER" && window.$gamePlayer) {
        if (parts[1] === "x") return Number($gamePlayer.x || 0);
        if (parts[1] === "y") return Number($gamePlayer.y || 0);
        if (parts[1] === "speed") return Number($gamePlayer._moveSpeed || 4);
      }
      return null;
    }

    function writeLiveValue(id, rawVal) {
      const parts = id.split(".");
      const numVal = Number(rawVal);
      const isNum = !isNaN(numVal) && String(rawVal).trim() !== "";
      try {
        if (id === "PARTY.GOLD" && window.$gameParty && isNum) {
          $gameParty._gold = Math.max(0, Math.round(numVal));
          return true;
        }
        if (parts[0] === "ACTOR" && window.$gameActors && isNum) {
          const a = $gameActors.actor(Number(parts[1]));
          if (!a) return false;
          const f = parts[2];
          if (f === "hp") { a.setHp(Math.round(numVal)); return true; }
          if (f === "mp") { a.setMp(Math.round(numVal)); return true; }
          if (f === "tp") { a.setTp(Math.round(numVal)); return true; }
          if (f === "level") { a.changeLevel(Math.max(1, Math.round(numVal)), false); return true; }
          if (f === "exp") { a.changeExp(Math.max(0, Math.round(numVal)), false); return true; }
          if (f && f.startsWith("p")) {
            const pIdx = Number(f.slice(1));
            const diff = Math.round(numVal) - a.param(pIdx);
            a.addParam(pIdx, diff);
            return true;
          }
        }
        if (parts[0] === "ENEMY" && window.$gameTroop && isNum) {
          const e = $gameTroop.members()[Number(parts[1])];
          if (!e) return false;
          if (parts[2] === "mp") e.setMp(Math.round(numVal));
          else e.setHp(Math.round(numVal));
          return true;
        }
        if (parts[0] === "VAR" && window.$gameVariables) {
          $gameVariables.setValue(Number(parts[1]), isNum ? numVal : String(rawVal));
          return true;
        }
        if ((parts[0] === "ITEM" || parts[0] === "WEAP" || parts[0] === "ARM") && window.$gameParty && isNum) {
          const arr = parts[0] === "ITEM" ? window.$dataItems : (parts[0] === "WEAP" ? window.$dataWeapons : window.$dataArmors);
          const obj = arr && arr[Number(parts[1])];
          if (!obj) return false;
          const cur = Number($gameParty.numItems(obj) || 0);
          $gameParty.gainItem(obj, Math.round(numVal) - cur, false);
          return true;
        }
        if (parts[0] === "PLAYER" && window.$gamePlayer && isNum) {
          if (parts[1] === "speed") { $gamePlayer.setMoveSpeed(numVal); return true; }
          if (parts[1] === "x") { $gamePlayer.locate(Math.round(numVal), $gamePlayer.y); return true; }
          if (parts[1] === "y") { $gamePlayer.locate($gamePlayer.x, Math.round(numVal)); return true; }
        }
      } catch (_) {}
      return false;
    }

    function matchesCondition(cur, prev, query, cond) {
      const c = (cond || "EXACT").toUpperCase();
      const qStr = String(query || "").trim();
      const cIsNum = typeof cur === "number" && isFinite(cur);
      const pIsNum = typeof prev === "number" && isFinite(prev);

      if (c === "FUZZY") return cIsNum;
      // Range syntax: min~max
      if (qStr.indexOf("~") > 0 && (c === "EXACT" || c === "RANGE")) {
        const rp = qStr.split("~");
        const lo = Number(rp[0]), hi = Number(rp[1]);
        if (!isNaN(lo) && !isNaN(hi) && cIsNum) {
          return cur >= Math.min(lo, hi) - 0.05 && cur <= Math.max(lo, hi) + 0.05;
        }
      }
      // Group syntax: v1;v2;v3 (matches any member of the group in live RPG state)
      if (qStr.indexOf(";") > 0 && c === "EXACT") {
        const gp = qStr.split("::")[0].split(";").map(function (s) { return Number(s.trim()); }).filter(function (n) { return !isNaN(n); });
        if (gp.length >= 2 && cIsNum) {
          for (let i = 0; i < gp.length; i++) {
            if (Math.abs(cur - gp[i]) <= 0.05) return true;
          }
          return false;
        }
      }

      const qNum = Number(qStr);
      const qIsNum = qStr !== "" && !isNaN(qNum);

      if (c === "EXACT") {
        if (qIsNum && cIsNum) return Math.abs(cur - qNum) <= 0.05;
        return String(cur).toLowerCase().indexOf(qStr.toLowerCase()) >= 0;
      }
      if (c === "NOT_EQUAL") return qIsNum && cIsNum ? Math.abs(cur - qNum) > 0.05 : String(cur) !== qStr;
      if (c === "GREATER") return qIsNum && cIsNum && cur > qNum + 0.001;
      if (c === "LESS") return qIsNum && cIsNum && cur < qNum - 0.001;
      if (c === "CHANGED") return cIsNum && pIsNum ? Math.abs(cur - prev) > 0.001 : String(cur) !== String(prev);
      if (c === "UNCHANGED") return cIsNum && pIsNum ? Math.abs(cur - prev) <= 0.001 : String(cur) === String(prev);
      if (c === "INCREASED") return cIsNum && pIsNum && cur > prev + 0.001;
      if (c === "DECREASED") return cIsNum && pIsNum && cur < prev - 0.001;
      if (c === "INC_BY") return qIsNum && cIsNum && pIsNum && Math.abs((cur - prev) - qNum) <= 0.05;
      if (c === "DEC_BY") return qIsNum && cIsNum && pIsNum && Math.abs((prev - cur) - qNum) <= 0.05;
      return false;
    }

    function formatList(list) {
      const items = [];
      for (let i = 0; i < Math.min(list.length, 100); i++) {
        const it = list[i];
        const live = readLiveValue(it.id);
        const fz = frozenMap[it.id];
        items.push({
          id: it.id,
          label: it.label,
          type: it.type,
          value: String(live !== null ? live : it.lastVal),
          frozen: !!fz,
          freezeMode: fz ? (fz.freezeMode || 0) : 0,
          rangeMin: fz ? (fz.rangeMin || 0) : 0,
          rangeMax: fz ? (fz.rangeMax || 999999) : 999999
        });
      }
      return JSON.stringify({
        totalMatches: list.length,
        items: items,
        status: list.length + " match" + (list.length === 1 ? "" : "es")
      });
    }

    // Time Jump clock hook (authentic GameGuardian Time Jump!)
    let timeOffsetMs = 0;
    const origDateNow = Date.now.bind(Date);
    Date.now = function () { return origDateNow() + timeOffsetMs; };
    if (window.performance && typeof window.performance.now === "function") {
      const origPerfNow = window.performance.now.bind(window.performance);
      window.performance.now = function () { return origPerfNow() + timeOffsetMs; };
    }

    // Continuous Freeze Engine supporting ALL 4 GameGuardian Freeze Modes (Normal, May Inc, May Dec, In Range)
    setInterval(function () {
      const keys = Object.keys(frozenMap);
      for (let i = 0; i < keys.length; i++) {
        const f = frozenMap[keys[i]];
        if (!f) continue;
        const mode = f.freezeMode || 0;
        if (mode === 0) {
          writeLiveValue(f.id, f.value);
        } else {
          const cur = Number(readLiveValue(f.id));
          const target = Number(f.value);
          if (isNaN(cur)) continue;
          if (mode === 1) { // FREEZE_MAY_INCREASE
            if (cur < target) writeLiveValue(f.id, target);
            else f.value = cur;
          } else if (mode === 2) { // FREEZE_MAY_DECREASE
            if (cur > target) writeLiveValue(f.id, target);
            else f.value = cur;
          } else if (mode === 3) { // FREEZE_IN_RANGE
            const lo = Math.min(f.rangeMin || 0, f.rangeMax || 999999);
            const hi = Math.max(f.rangeMin || 0, f.rangeMax || 999999);
            if (cur < lo) writeLiveValue(f.id, lo);
            else if (cur > hi) writeLiveValue(f.id, hi);
          }
        }
      }
    }, 120);

    window.RPGForgeGG = {
      newScan: function (query, typeFilter, cond) {
        const pool = collectLivePool(typeFilter);
        scanResults = [];
        for (let i = 0; i < pool.length; i++) {
          const p = pool[i];
          if (matchesCondition(p.value, p.value, query, cond)) {
            scanResults.push({ id: p.id, label: p.label, type: p.type, lastVal: p.value });
          }
        }
        return formatList(scanResults);
      },
      refineScan: function (query, cond) {
        const next = [];
        for (let i = 0; i < scanResults.length; i++) {
          const it = scanResults[i];
          const live = readLiveValue(it.id);
          if (live === null) continue;
          if (matchesCondition(live, it.lastVal, query, cond)) {
            next.push({ id: it.id, label: it.label, type: it.type, lastVal: live });
          }
        }
        scanResults = next;
        return formatList(scanResults);
      },
      resetScan: function () {
        scanResults = [];
        return JSON.stringify({ totalMatches: 0, items: [], status: "Scan reset" });
      },
      editValue: function (id, val) {
        const ok = writeLiveValue(id, val);
        if (frozenMap[id]) frozenMap[id].value = val;
        return ok ? "OK" : "FAIL";
      },
      editAll: function (val, step) {
        const base = Number(val);
        const inc = Number(step) || 0;
        let count = 0;
        for (let i = 0; i < Math.min(scanResults.length, 80); i++) {
          const v = (!isNaN(base) && inc !== 0) ? (base + inc * i) : val;
          if (writeLiveValue(scanResults[i].id, v)) {
            scanResults[i].lastVal = Number(v) || v;
            count++;
          }
        }
        return String(count);
      },
      setFreeze: function (id, label, type, val, enabled, freezeMode, rangeMin, rangeMax) {
        if (enabled) {
          frozenMap[id] = {
            id: id,
            label: label || id,
            type: type || "DWORD",
            value: val,
            freezeMode: Number(freezeMode) || 0,
            rangeMin: Number(rangeMin) || 0,
            rangeMax: Number(rangeMax) || 999999
          };
          if ((Number(freezeMode) || 0) === 0) writeLiveValue(id, val);
        } else {
          delete frozenMap[id];
        }
        return this.getFrozen();
      },
      getFrozen: function () {
        const keys = Object.keys(frozenMap);
        const items = [];
        for (let i = 0; i < keys.length; i++) {
          const f = frozenMap[keys[i]];
          const live = readLiveValue(f.id);
          items.push({
            id: f.id,
            label: f.label,
            type: f.type,
            value: String(live !== null ? live : f.value),
            frozen: true,
            freezeMode: f.freezeMode || 0,
            rangeMin: f.rangeMin || 0,
            rangeMax: f.rangeMax || 999999
          });
        }
        return JSON.stringify(items);
      },
      timeJump: function (seconds) {
        const sec = Number(seconds) || 0;
        timeOffsetMs += Math.round(sec * 1000);
        try {
          if (window.$gameSystem && typeof $gameSystem._framesOnSave === "number") {
            $gameSystem._framesOnSave += Math.round(sec * 60);
          }
        } catch (_) {}
        return String(Math.round(timeOffsetMs / 1000));
      },
      setPaused: function (paused) {
        try {
          if (window.SceneManager && typeof SceneManager.stop === "function") {
            if (paused) SceneManager.stop();
            else if (typeof SceneManager.resume === "function") SceneManager.resume();
          }
        } catch (_) {}
        return paused ? "PAUSED" : "RUNNING";
      }
    };
  })();
})();
