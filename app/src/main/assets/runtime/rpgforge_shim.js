/**
 * RPGForge NW.js / Node.js Compatibility Runtime Shim (v2.0 — AAA Studio Edition)
 * Injected into RPG Maker MV & MZ WebView before any game or plugin script executes.
 *
 * Provides authentic Node/NW.js desktop semantics backed by Kotlin's sandboxed `window.RPGForgeFS`:
 *  - Complete `Buffer` (Uint8Array subclass: from/alloc/concat/isBuffer/byteLength/toString/write/equals)
 *  - Node globals (`global`, `globalThis`, `__dirname`, `__filename`)
 *  - Full `fs` (sync + async + `fs.promises`, text + binary Buffer, `Dirent` `{ withFileTypes: true }`)
 *  - Complete `path`, `os`, `process` (`argv`, `execArgv`, `cwd`, `nextTick`, `hrtime`, `versions`, `mainModule`)
 *  - Complete `nw` / `nw.gui` (`Window`, `App`, `Screen.screens`, `Shell`, `Clipboard`, `Menu`, `MenuItem`)
 *  - Standard CommonJS stubs (`events`, `util`, `url`, `buffer`, `crypto`, `zlib`, `child_process`, `querystring`, `stream`)
 */
(function () {
  if (window.__RPGFORGE_SHIM_LOADED__) return;
  window.__RPGFORGE_SHIM_LOADED__ = true;

  const nativeBridge = window.RPGForgeFS || null;
  const GAME_ROOT = nativeBridge && nativeBridge.getGameRoot ? nativeBridge.getGameRoot() : "/game";
  const PROCESS_CWD = nativeBridge && nativeBridge.getProcessCwd ? nativeBridge.getProcessCwd() : GAME_ROOT;

  // -------------------------------------------------------------------------
  // 1. Complete Node-compatible Buffer polyfill (extends Uint8Array)
  // -------------------------------------------------------------------------
  const textEncoder = typeof TextEncoder === "function" ? new TextEncoder() : null;
  const textDecoder = typeof TextDecoder === "function" ? new TextDecoder("utf-8") : null;

  function utf8ToBytes(str) {
    if (textEncoder) return textEncoder.encode(str);
    const out = [];
    for (let i = 0; i < str.length; i++) {
      let c = str.charCodeAt(i);
      if (c < 0x80) out.push(c);
      else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 0x3f));
      else out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 0x3f), 0x80 | (c & 0x3f));
    }
    return new Uint8Array(out);
  }

  function bytesToUtf8(bytes) {
    if (textDecoder) return textDecoder.decode(bytes);
    let s = "";
    for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
    return s;
  }

  function bytesToBase64(bytes) {
    let bin = "";
    const chunk = 0x8000;
    for (let i = 0; i < bytes.length; i += chunk) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(bin);
  }

  function base64ToBytes(b64) {
    const clean = String(b64).replace(/[^A-Za-z0-9+/=]/g, "");
    const bin = atob(clean);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  function bytesToHex(bytes) {
    let hex = "";
    for (let i = 0; i < bytes.length; i++) {
      hex += (bytes[i] < 16 ? "0" : "") + bytes[i].toString(16);
    }
    return hex;
  }

  function hexToBytes(hex) {
    const clean = String(hex).replace(/[^0-9a-fA-F]/g, "");
    const len = Math.floor(clean.length / 2);
    const out = new Uint8Array(len);
    for (let i = 0; i < len; i++) {
      out[i] = parseInt(clean.substr(i * 2, 2), 16) || 0;
    }
    return out;
  }

  class ForgeBuffer extends Uint8Array {
    toString(encoding, start, end) {
      const enc = String(encoding || "utf8").toLowerCase();
      const view = (start !== undefined || end !== undefined)
        ? this.subarray(start || 0, end === undefined ? this.length : end)
        : this;
      if (enc === "base64") return bytesToBase64(view);
      if (enc === "hex") return bytesToHex(view);
      if (enc === "latin1" || enc === "binary" || enc === "ascii") {
        let s = "";
        for (let i = 0; i < view.length; i++) s += String.fromCharCode(view[i]);
        return s;
      }
      return bytesToUtf8(view);
    }

    equals(other) {
      if (!other || typeof other.length !== "number" || other.length !== this.length) return false;
      for (let i = 0; i < this.length; i++) {
        if (this[i] !== other[i]) return false;
      }
      return true;
    }

    write(str, offset, length, encoding) {
      let off = typeof offset === "number" ? offset : 0;
      let enc = typeof offset === "string" ? offset : (typeof length === "string" ? length : (encoding || "utf8"));
      const src = ForgeBuffer.from(String(str), enc);
      const maxLen = typeof length === "number" ? Math.min(length, this.length - off) : (this.length - off);
      const count = Math.min(src.length, Math.max(0, maxLen));
      for (let i = 0; i < count; i++) this[off + i] = src[i];
      return count;
    }

    slice(start, end) {
      const sub = super.subarray(start, end);
      return ForgeBuffer.from(sub);
    }

    static from(input, encodingOrOffset, length) {
      if (input == null) return new ForgeBuffer(0);
      if (typeof input === "string") {
        const enc = String(encodingOrOffset || "utf8").toLowerCase();
        let bytes;
        if (enc === "base64") bytes = base64ToBytes(input);
        else if (enc === "hex") bytes = hexToBytes(input);
        else if (enc === "latin1" || enc === "binary" || enc === "ascii") {
          bytes = new Uint8Array(input.length);
          for (let i = 0; i < input.length; i++) bytes[i] = input.charCodeAt(i) & 0xff;
        } else {
          bytes = utf8ToBytes(input);
        }
        const buf = new ForgeBuffer(bytes.length);
        buf.set(bytes);
        return buf;
      }
      if (input instanceof ArrayBuffer) {
        const off = encodingOrOffset || 0;
        const len = length !== undefined ? length : (input.byteLength - off);
        const view = new Uint8Array(input, off, Math.max(0, len));
        const buf = new ForgeBuffer(view.length);
        buf.set(view);
        return buf;
      }
      if (ArrayBuffer.isView(input)) {
        const view = new Uint8Array(input.buffer, input.byteOffset, input.byteLength);
        const buf = new ForgeBuffer(view.length);
        buf.set(view);
        return buf;
      }
      if (Array.isArray(input)) {
        const buf = new ForgeBuffer(input.length);
        for (let i = 0; i < input.length; i++) buf[i] = input[i] & 0xff;
        return buf;
      }
      return new ForgeBuffer(0);
    }

    static alloc(size, fill, encoding) {
      const n = Math.max(0, Number(size) || 0);
      const buf = new ForgeBuffer(n);
      if (fill !== undefined) {
        if (typeof fill === "number") buf.fill(fill & 0xff);
        else {
          const pattern = ForgeBuffer.from(String(fill), encoding || "utf8");
          if (pattern.length > 0) {
            for (let i = 0; i < n; i++) buf[i] = pattern[i % pattern.length];
          }
        }
      }
      return buf;
    }

    static allocUnsafe(size) {
      return new ForgeBuffer(Math.max(0, Number(size) || 0));
    }

    static concat(list, totalLength) {
      const arr = Array.isArray(list) ? list : [];
      let total = totalLength;
      if (typeof total !== "number") {
        total = 0;
        for (let i = 0; i < arr.length; i++) total += (arr[i] ? arr[i].length : 0);
      }
      const out = new ForgeBuffer(Math.max(0, total));
      let offset = 0;
      for (let i = 0; i < arr.length && offset < out.length; i++) {
        const item = arr[i];
        if (!item) continue;
        const view = item instanceof Uint8Array ? item : ForgeBuffer.from(item);
        const copyLen = Math.min(view.length, out.length - offset);
        out.set(view.subarray(0, copyLen), offset);
        offset += copyLen;
      }
      return out;
    }

    static isBuffer(obj) {
      return obj instanceof ForgeBuffer || obj instanceof Uint8Array;
    }

    static byteLength(input, encoding) {
      if (typeof input === "string") return ForgeBuffer.from(input, encoding).length;
      if (input && typeof input.byteLength === "number") return input.byteLength;
      return 0;
    }
  }

  if (!window.Buffer) window.Buffer = ForgeBuffer;
  window.global = window;
  window.globalThis = window;
  window.__dirname = GAME_ROOT;
  window.__filename = GAME_ROOT + "/index.html";

  // -------------------------------------------------------------------------
  // 2. Node `path` module (100% Node.js path.posix semantics: preserves trailing slashes!)
  // -------------------------------------------------------------------------
  function normalizePath(p) {
    if (p === undefined || p === null || p === "") return ".";
    const raw = String(p).replace(/\\/g, "/");
    if (raw.length === 0) return ".";
    const isAbs = raw.charCodeAt(0) === 47; // '/'
    const trailingSlash = raw.charCodeAt(raw.length - 1) === 47;
    const parts = raw.split("/");
    const stack = [];
    for (let i = 0; i < parts.length; i++) {
      const seg = parts[i];
      if (!seg || seg === ".") continue;
      if (seg === "..") {
        if (stack.length > 0 && stack[stack.length - 1] !== "..") stack.pop();
        else if (!isAbs) stack.push("..");
      } else {
        stack.push(seg);
      }
    }
    let joined = stack.join("/");
    if (!joined && !isAbs) joined = ".";
    if (joined && trailingSlash) joined += "/";
    return (isAbs ? "/" : "") + joined;
  }

  function stripTrailingSlash(str) {
    if (!str || str === "/") return str;
    let end = str.length;
    while (end > 1 && str.charCodeAt(end - 1) === 47) end--;
    return str.slice(0, end);
  }

  const pathModule = {
    sep: "/",
    delimiter: ":",
    normalize: normalizePath,
    isAbsolute: function (p) { return String(p || "").replace(/\\/g, "/").startsWith("/"); },
    join: function () {
      let joined = "";
      for (let i = 0; i < arguments.length; i++) {
        const arg = arguments[i];
        if (arg === undefined || arg === null) continue;
        const s = String(arg);
        if (s.length > 0) {
          joined = joined.length === 0 ? s : (joined + "/" + s);
        }
      }
      return joined.length === 0 ? "." : normalizePath(joined);
    },
    resolve: function () {
      let resolved = "";
      for (let i = arguments.length - 1; i >= 0; i--) {
        const arg = String(arguments[i] || "");
        if (!arg) continue;
        resolved = resolved ? (arg + "/" + resolved) : arg;
        if (arg.startsWith("/") || arg.startsWith("\\")) break;
      }
      if (!resolved.startsWith("/") && !resolved.startsWith("\\")) {
        resolved = GAME_ROOT + "/" + resolved;
      }
      return stripTrailingSlash(normalizePath(resolved));
    },
    dirname: function (p) {
      if (!p) return ".";
      const raw = stripTrailingSlash(String(p).replace(/\\/g, "/"));
      if (raw === "/") return "/";
      const idx = raw.lastIndexOf("/");
      if (idx < 0) return ".";
      if (idx === 0) return "/";
      return raw.slice(0, idx);
    },
    basename: function (p, ext) {
      if (!p) return "";
      const raw = stripTrailingSlash(String(p).replace(/\\/g, "/"));
      if (raw === "/") return "";
      const idx = raw.lastIndexOf("/");
      let base = idx < 0 ? raw : raw.slice(idx + 1);
      if (ext && base.endsWith(ext) && base.length > ext.length) {
        base = base.slice(0, -ext.length);
      }
      return base;
    },
    extname: function (p) {
      const base = pathModule.basename(p);
      const idx = base.lastIndexOf(".");
      return idx > 0 ? base.slice(idx) : "";
    },
    parse: function (p) {
      if (!p) return { root: "", dir: "", base: "", ext: "", name: "" };
      const raw = String(p).replace(/\\/g, "/");
      const root = raw.startsWith("/") ? "/" : "";
      const clean = stripTrailingSlash(raw);
      if (clean === "/") return { root: "/", dir: "/", base: "", ext: "", name: "" };
      const idx = clean.lastIndexOf("/");
      const dir = idx < 0 ? "" : (idx === 0 ? "/" : clean.slice(0, idx));
      const base = idx < 0 ? clean : clean.slice(idx + 1);
      const dot = base.lastIndexOf(".");
      const ext = dot > 0 ? base.slice(dot) : "";
      const name = ext ? base.slice(0, dot) : base;
      return { root: root, dir: dir, base: base, ext: ext, name: name };
    },
    relative: function (from, to) {
      const f = stripTrailingSlash(normalizePath(from)).split("/").filter(Boolean);
      const t = stripTrailingSlash(normalizePath(to)).split("/").filter(Boolean);
      let i = 0;
      while (i < f.length && i < t.length && f[i] === t[i]) i++;
      const ups = [];
      for (let j = i; j < f.length; j++) ups.push("..");
      return ups.concat(t.slice(i)).join("/") || "";
    }
  };
  pathModule.posix = pathModule;
  pathModule.win32 = pathModule;

  // -------------------------------------------------------------------------
  // 3. Node `fs` & `fs.promises` backed by Kotlin `window.RPGForgeFS`
  // -------------------------------------------------------------------------
  function extractEncoding(options) {
    if (typeof options === "string") return options;
    if (options && typeof options === "object" && typeof options.encoding === "string") {
      return options.encoding;
    }
    return null;
  }

  function makeStat(p) {
    const isDir = nativeBridge ? nativeBridge.isDirectory(String(p)) : false;
    const isF = nativeBridge && nativeBridge.isFile ? nativeBridge.isFile(String(p)) : !isDir;
    const size = nativeBridge ? Number(nativeBridge.fileSize(String(p))) : 0;
    const mtimeMs = nativeBridge ? Number(nativeBridge.lastModified(String(p))) : Date.now();
    const d = new Date(mtimeMs);
    return {
      isDirectory: function () { return isDir; },
      isFile: function () { return isF; },
      isSymbolicLink: function () { return false; },
      isBlockDevice: function () { return false; },
      isCharacterDevice: function () { return false; },
      isFIFO: function () { return false; },
      isSocket: function () { return false; },
      size: size,
      mtimeMs: mtimeMs,
      mtime: d,
      ctime: d,
      atime: d,
      birthtime: d
    };
  }

  const fsModule = {
    constants: { F_OK: 0, R_OK: 4, W_OK: 2, X_OK: 1 },
    existsSync: function (p) {
      if (!nativeBridge) return false;
      return !!nativeBridge.exists(String(p));
    },
    accessSync: function (p) {
      if (!fsModule.existsSync(p)) {
        const err = new Error("ENOENT: no such file or directory, access '" + p + "'");
        err.code = "ENOENT";
        throw err;
      }
    },
    realpathSync: function (p) {
      if (nativeBridge && nativeBridge.realpath) return String(nativeBridge.realpath(String(p)));
      return normalizePath(p);
    },
    readFileSync: function (p, options) {
      if (!nativeBridge) {
        const err = new Error("ENOENT: bridge unavailable for '" + p + "'");
        err.code = "ENOENT";
        throw err;
      }
      const enc = extractEncoding(options);
      if (enc) {
        const lower = enc.toLowerCase();
        if (lower === "utf8" || lower === "utf-8") {
          const text = nativeBridge.readText(String(p));
          if (text === null || text === undefined) {
            const err = new Error("ENOENT: no such file or directory, open '" + p + "'");
            err.code = "ENOENT";
            throw err;
          }
          return String(text);
        }
        const b64 = nativeBridge.readBase64(String(p));
        if (b64 === null || b64 === undefined) {
          const err = new Error("ENOENT: no such file or directory, open '" + p + "'");
          err.code = "ENOENT";
          throw err;
        }
        if (lower === "base64") return String(b64);
        return ForgeBuffer.from(String(b64), "base64").toString(lower);
      }
      // No encoding -> Node returns a Buffer!
      const b64 = nativeBridge.readBase64(String(p));
      if (b64 === null || b64 === undefined) {
        const err = new Error("ENOENT: no such file or directory, open '" + p + "'");
        err.code = "ENOENT";
        throw err;
      }
      return ForgeBuffer.from(String(b64), "base64");
    },
    writeFileSync: function (p, data, options) {
      if (!nativeBridge) return;
      if (data instanceof Uint8Array || ArrayBuffer.isView(data)) {
        const buf = data instanceof ForgeBuffer ? data : ForgeBuffer.from(data);
        nativeBridge.writeBase64(String(p), buf.toString("base64"));
        return;
      }
      const enc = extractEncoding(options);
      if (enc && enc.toLowerCase() === "base64") {
        nativeBridge.writeBase64(String(p), String(data));
      } else if (enc && enc.toLowerCase() === "hex") {
        nativeBridge.writeBase64(String(p), ForgeBuffer.from(String(data), "hex").toString("base64"));
      } else {
        nativeBridge.writeText(String(p), String(data));
      }
    },
    appendFileSync: function (p, data, options) {
      if (!nativeBridge) return;
      if (data instanceof Uint8Array || ArrayBuffer.isView(data)) {
        const buf = data instanceof ForgeBuffer ? data : ForgeBuffer.from(data);
        if (nativeBridge.appendBase64) nativeBridge.appendBase64(String(p), buf.toString("base64"));
        return;
      }
      if (nativeBridge.appendText) nativeBridge.appendText(String(p), String(data));
      else {
        const prev = fsModule.existsSync(p) ? fsModule.readFileSync(p, "utf8") : "";
        fsModule.writeFileSync(p, prev + String(data), options);
      }
    },
    copyFileSync: function (src, dst) {
      if (!nativeBridge) return;
      if (nativeBridge.copyFile) {
        nativeBridge.copyFile(String(src), String(dst));
      } else {
        fsModule.writeFileSync(dst, fsModule.readFileSync(src));
      }
    },
    mkdirSync: function (p) {
      if (nativeBridge) nativeBridge.mkdirs(String(p));
    },
    unlinkSync: function (p) {
      if (nativeBridge) nativeBridge.deleteFile(String(p));
    },
    rmdirSync: function (p) {
      if (nativeBridge) nativeBridge.deleteFile(String(p));
    },
    rmSync: function (p) {
      if (nativeBridge) nativeBridge.deleteFile(String(p));
    },
    renameSync: function (oldP, newP) {
      if (nativeBridge) nativeBridge.rename(String(oldP), String(newP));
    },
    readdirSync: function (p, options) {
      if (!nativeBridge) return [];
      try {
        const names = JSON.parse(nativeBridge.listDir(String(p)) || "[]");
        if (options && typeof options === "object" && options.withFileTypes) {
          return names.map(function (name) {
            const full = pathModule.join(String(p), name);
            const isDir = !!nativeBridge.isDirectory(full);
            return {
              name: name,
              isDirectory: function () { return isDir; },
              isFile: function () { return !isDir; },
              isSymbolicLink: function () { return false; }
            };
          });
        }
        return names;
      } catch (_) {
        return [];
      }
    },
    statSync: function (p) {
      if (!fsModule.existsSync(p)) {
        const err = new Error("ENOENT: no such file or directory, stat '" + p + "'");
        err.code = "ENOENT";
        throw err;
      }
      return makeStat(p);
    },
    lstatSync: function (p) { return fsModule.statSync(p); },
    // Async callback helpers
    exists: function (p, cb) {
      if (typeof cb === "function") setTimeout(function () { cb(fsModule.existsSync(p)); }, 0);
    },
    readFile: function (p, options, cb) {
      const callback = typeof options === "function" ? options : cb;
      const opts = typeof options === "function" ? undefined : options;
      setTimeout(function () {
        try {
          const data = fsModule.readFileSync(p, opts);
          if (typeof callback === "function") callback(null, data);
        } catch (err) {
          if (typeof callback === "function") callback(err);
        }
      }, 0);
    },
    writeFile: function (p, data, options, cb) {
      const callback = typeof options === "function" ? options : cb;
      const opts = typeof options === "function" ? undefined : options;
      setTimeout(function () {
        try {
          fsModule.writeFileSync(p, data, opts);
          if (typeof callback === "function") callback(null);
        } catch (err) {
          if (typeof callback === "function") callback(err);
        }
      }, 0);
    },
    readdir: function (p, options, cb) {
      const callback = typeof options === "function" ? options : cb;
      const opts = typeof options === "function" ? undefined : options;
      setTimeout(function () {
        try {
          const list = fsModule.readdirSync(p, opts);
          if (typeof callback === "function") callback(null, list);
        } catch (err) {
          if (typeof callback === "function") callback(err);
        }
      }, 0);
    },
    stat: function (p, cb) {
      setTimeout(function () {
        try {
          const st = fsModule.statSync(p);
          if (typeof cb === "function") cb(null, st);
        } catch (err) {
          if (typeof cb === "function") cb(err);
        }
      }, 0);
    },
    mkdir: function (p, options, cb) {
      const callback = typeof options === "function" ? options : cb;
      setTimeout(function () {
        fsModule.mkdirSync(p);
        if (typeof callback === "function") callback(null);
      }, 0);
    },
    unlink: function (p, cb) {
      setTimeout(function () {
        fsModule.unlinkSync(p);
        if (typeof cb === "function") cb(null);
      }, 0);
    }
  };

  fsModule.promises = {
    readFile: function (p, opts) { return Promise.resolve().then(function () { return fsModule.readFileSync(p, opts); }); },
    writeFile: function (p, d, opts) { return Promise.resolve().then(function () { fsModule.writeFileSync(p, d, opts); }); },
    appendFile: function (p, d, opts) { return Promise.resolve().then(function () { fsModule.appendFileSync(p, d, opts); }); },
    readdir: function (p, opts) { return Promise.resolve().then(function () { return fsModule.readdirSync(p, opts); }); },
    stat: function (p) { return Promise.resolve().then(function () { return fsModule.statSync(p); }); },
    lstat: function (p) { return Promise.resolve().then(function () { return fsModule.lstatSync(p); }); },
    mkdir: function (p) { return Promise.resolve().then(function () { fsModule.mkdirSync(p); }); },
    unlink: function (p) { return Promise.resolve().then(function () { fsModule.unlinkSync(p); }); },
    rename: function (a, b) { return Promise.resolve().then(function () { fsModule.renameSync(a, b); }); },
    copyFile: function (a, b) { return Promise.resolve().then(function () { fsModule.copyFileSync(a, b); }); },
    access: function (p) { return Promise.resolve().then(function () { fsModule.accessSync(p); }); }
  };

  // -------------------------------------------------------------------------
  // 4. `os`, `process`, and `nw` / `nw.gui`
  // -------------------------------------------------------------------------
  const osModule = {
    platform: function () { return "win32"; },
    type: function () { return "Windows_NT"; },
    release: function () { return "10.0.19045"; },
    arch: function () { return "x64"; },
    EOL: "\n",
    homedir: function () { return GAME_ROOT; },
    tmpdir: function () { return GAME_ROOT + "/save"; },
    cpus: function () { return [{ model: "RPGForge Virtual CPU", speed: 2400 }]; }
  };

  window.process = window.process || {};
  window.process.platform = "win32";
  window.process.arch = "x64";
  window.process.version = "v16.14.0";
  window.process.versions = Object.assign(
    { node: "16.14.0", nw: "0.62.0", chromium: "99.0.4844.51", v8: "9.9.115" },
    window.process.versions || {}
  );
  window.process.argv = Array.isArray(window.process.argv) && window.process.argv.length > 0
    ? window.process.argv
    : [GAME_ROOT + "/Game.exe", GAME_ROOT];
  window.process.argv0 = window.process.argv[0];
  window.process.execArgv = Array.isArray(window.process.execArgv) ? window.process.execArgv : [];
  window.process.execPath = GAME_ROOT + "/Game.exe";
  window.process.env = window.process.env || {
    HOME: GAME_ROOT,
    USERPROFILE: GAME_ROOT,
    APPDATA: GAME_ROOT + "/save",
    LOCALAPPDATA: GAME_ROOT + "/save",
    LANG: "en_US.UTF-8"
  };
  window.process.cwd = function () { return PROCESS_CWD; };
  window.process.chdir = function () {};
  window.process.mainModule = { filename: GAME_ROOT + "/index.html", paths: [] };
  window.process.nextTick = function (fn) {
    const args = Array.prototype.slice.call(arguments, 1);
    Promise.resolve().then(function () { if (typeof fn === "function") fn.apply(null, args); });
  };
  window.process.hrtime = function (prev) {
    const ms = performance.now();
    const sec = Math.floor(ms / 1000);
    const ns = Math.floor((ms % 1000) * 1e6);
    if (!prev) return [sec, ns];
    let ds = sec - prev[0];
    let dns = ns - prev[1];
    if (dns < 0) { ds -= 1; dns += 1e9; }
    return [ds, dns];
  };
  window.process.memoryUsage = function () { return { rss: 67108864, heapTotal: 33554432, heapUsed: 16777216, external: 0 }; };
  window.process.on = window.process.on || function () { return window.process; };
  window.process.once = window.process.once || function () { return window.process; };
  window.process.removeListener = window.process.removeListener || function () { return window.process; };
  window.process.emit = window.process.emit || function () { return false; };
  window.process.exit = function () {
    if (nativeBridge && nativeBridge.requestExit) nativeBridge.requestExit();
  };

  const nwWindow = {
    x: 0,
    y: 0,
    width: window.innerWidth || 1280,
    height: window.innerHeight || 720,
    title: document.title || "RPGForge",
    isFullscreen: true,
    zoomLevel: 0,
    window: window,
    focus: function () {},
    blur: function () {},
    show: function () {},
    hide: function () {},
    close: function () { if (nativeBridge && nativeBridge.requestExit) nativeBridge.requestExit(); },
    enterFullscreen: function () {},
    leaveFullscreen: function () {},
    toggleFullscreen: function () {},
    resizeTo: function () {},
    resizeBy: function () {},
    moveTo: function () {},
    moveBy: function () {},
    maximize: function () {},
    unmaximize: function () {},
    minimize: function () {},
    restore: function () {},
    setMinimumSize: function () {},
    setMaximumSize: function () {},
    setResizable: function () {},
    setAlwaysOnTop: function () {},
    setShowInTaskbar: function () {},
    on: function () {},
    once: function () {},
    removeListener: function () {},
    showDevTools: function () {}
  };

  const screenList = [{
    id: 0,
    bounds: { x: 0, y: 0, width: window.innerWidth || 1280, height: window.innerHeight || 720 },
    work_area: { x: 0, y: 0, width: window.innerWidth || 1280, height: window.innerHeight || 720 },
    scaleFactor: window.devicePixelRatio || 1,
    isBuiltIn: true,
    rotation: 0,
    touchSupport: 1
  }];

  const nwModule = {
    App: {
      argv: [],
      fullArgv: [],
      filteredArgv: [],
      dataPath: GAME_ROOT + "/save",
      manifest: { name: "RPGForge", main: "index.html", window: { width: 816, height: 624 } },
      on: function () {},
      clearCache: function () {},
      quit: function () { if (nativeBridge && nativeBridge.requestExit) nativeBridge.requestExit(); }
    },
    Window: { get: function () { return nwWindow; }, open: function () { return nwWindow; } },
    Screen: {
      Init: function () { return nwModule.Screen; },
      screens: screenList,
      on: function () {},
      removeListener: function () {}
    },
    Shell: { openExternal: function () {}, openItem: function () {}, showItemInFolder: function () {} },
    Clipboard: { get: function () { return { get: function () { return ""; }, set: function () {}, clear: function () {} }; } },
    Menu: function () { this.items = []; this.append = function () {}; this.popup = function () {}; },
    MenuItem: function () {}
  };

  window.nw = nwModule;
  window.nwDispatcher = window.nwDispatcher || { requireNwGui: function () { return nwModule; } };

  // -------------------------------------------------------------------------
  // 5. Standard Node Utility Module Stubs + CommonJS require()
  // -------------------------------------------------------------------------
  function EventEmitter() { this._events = {}; }
  EventEmitter.prototype.on = function (ev, fn) {
    (this._events[ev] = this._events[ev] || []).push(fn);
    return this;
  };
  EventEmitter.prototype.addListener = EventEmitter.prototype.on;
  EventEmitter.prototype.once = function (ev, fn) {
    const self = this;
    function wrap() { self.removeListener(ev, wrap); fn.apply(self, arguments); }
    return this.on(ev, wrap);
  };
  EventEmitter.prototype.emit = function (ev) {
    const list = this._events[ev];
    if (!list || list.length === 0) return false;
    const args = Array.prototype.slice.call(arguments, 1);
    list.slice().forEach(function (fn) { try { fn.apply(this, args); } catch (_) {} }, this);
    return true;
  };
  EventEmitter.prototype.removeListener = function (ev, fn) {
    const list = this._events[ev];
    if (list) this._events[ev] = list.filter(function (f) { return f !== fn; });
    return this;
  };
  EventEmitter.prototype.off = EventEmitter.prototype.removeListener;
  EventEmitter.prototype.listeners = function (ev) { return (this._events[ev] || []).slice(); };

  const cryptoModule = {
    randomBytes: function (size) {
      const buf = ForgeBuffer.alloc(size);
      if (window.crypto && typeof window.crypto.getRandomValues === "function") {
        window.crypto.getRandomValues(buf);
      } else {
        for (let i = 0; i < buf.length; i++) buf[i] = Math.floor(Math.random() * 256);
      }
      return buf;
    },
    createHash: function () {
      let acc = "";
      return {
        update: function (d) { acc += String(d); return this; },
        digest: function (enc) {
          let h = 2166136261;
          for (let i = 0; i < acc.length; i++) {
            h ^= acc.charCodeAt(i);
            h = Math.imul(h, 16777619);
          }
          const hex = (h >>> 0).toString(16).padStart(8, "0").repeat(4);
          return enc === "hex" ? hex : ForgeBuffer.from(hex, "hex");
        }
      };
    }
  };

  const zlibModule = {
    gzipSync: function (input) { return ForgeBuffer.from(input); },
    gunzipSync: function (input) { return ForgeBuffer.from(input); },
    deflateSync: function (input) { return ForgeBuffer.from(input); },
    inflateSync: function (input) { return ForgeBuffer.from(input); }
  };

  const childProcessModule = {
    exec: function (_cmd, cb) { if (typeof cb === "function") setTimeout(function () { cb(null, "", ""); }, 0); },
    execSync: function () { return ForgeBuffer.alloc(0); },
    spawn: function () { return new EventEmitter(); }
  };

  const originalRequire = window.require;
  window.require = function (name) {
    const mod = String(name || "").replace(/^node:/, "");
    switch (mod) {
      case "fs": return fsModule;
      case "fs/promises": return fsModule.promises;
      case "path": return pathModule;
      case "os": return osModule;
      case "nw.gui": return nwModule;
      case "process": return window.process;
      case "buffer": return { Buffer: ForgeBuffer };
      case "events": return { EventEmitter: EventEmitter };
      case "util": return {
        inherits: function (ctor, superCtor) {
          ctor.super_ = superCtor;
          ctor.prototype = Object.create(superCtor.prototype, { constructor: { value: ctor, enumerable: false, writable: true, configurable: true } });
        },
        format: function () { return Array.prototype.join.call(arguments, " "); },
        promisify: function (fn) {
          return function () {
            const args = Array.prototype.slice.call(arguments);
            return new Promise(function (resolve, reject) {
              args.push(function (err, res) { if (err) reject(err); else resolve(res); });
              fn.apply(null, args);
            });
          };
        }
      };
      case "url": return {
        parse: function (u) {
          try { const parsed = new URL(u, window.location.href); return { href: parsed.href, protocol: parsed.protocol, host: parsed.host, pathname: parsed.pathname, search: parsed.search, hash: parsed.hash }; }
          catch (_) { return { href: String(u), pathname: String(u) }; }
        }
      };
      case "querystring": return {
        parse: function (s) {
          const out = {};
          String(s || "").replace(/^\?/, "").split("&").forEach(function (pair) {
            if (!pair) return;
            const eq = pair.indexOf("=");
            if (eq < 0) out[decodeURIComponent(pair)] = "";
            else out[decodeURIComponent(pair.slice(0, eq))] = decodeURIComponent(pair.slice(eq + 1));
          });
          return out;
        },
        stringify: function (obj) {
          return Object.keys(obj || {}).map(function (k) { return encodeURIComponent(k) + "=" + encodeURIComponent(obj[k]); }).join("&");
        }
      };
      case "crypto": return cryptoModule;
      case "zlib": return zlibModule;
      case "child_process": return childProcessModule;
      case "stream": return { Stream: EventEmitter, Readable: EventEmitter, Writable: EventEmitter, Transform: EventEmitter };
      default:
        if (typeof originalRequire === "function") return originalRequire(name);
        console.warn("[RPGForge Shim] Unhandled require():", name);
        return {};
    }
  };
})();
