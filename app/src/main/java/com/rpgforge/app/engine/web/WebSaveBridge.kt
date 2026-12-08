package com.rpgforge.app.engine.web

import android.util.Log
import org.json.JSONObject
import java.io.File

/**
 * Bridges RPG Maker MV/MZ `window.localStorage` saves to the on-disk folder
 * `RPGForge/Saves/<Game Name>/localStorage/`.
 *
 * MV/MZ serialise every save slot as `StorageManager` JSON **inside localStorage**
 * (`RPG File1`, `RPG File2`, …, plus `RPG Config`, `RPG Global`, `RPG Make Data`).
 * On Android that storage lives in the WebView's private profile and is invisible to the
 * player and lost on "Clear data". This bridge mirrors every write to a real file so the
 * saves live inside the game's own RPGForge folder, exactly like PC.
 *
 * JS side is installed by [mirrorScript]; nothing in the game's code is modified.
 */
class WebSaveBridge(private val savesDir: File) {

    private val lsDir: File = File(savesDir, "localStorage").apply { mkdirs() }
    private val prefsFile: File = File(lsDir, "localstorage.json")

    /** Called from JS on every localStorage.setItem / removeItem / clear. */
    @android.webkit.JavascriptInterface
    fun write(key: String?, value: String?) {
        runCatching {
            if (key == null) return
            val safe = sanitizeKey(key)
            if (value == null) {
                File(lsDir, safe).delete()
            } else {
                File(lsDir, safe).writeText(value)
            }
            rewriteIndex()
        }.onFailure { Log.w(TAG, "write($key) failed: ${it.message}") }
    }

    @android.webkit.JavascriptInterface
    fun remove(key: String?) {
        if (key == null) return
        runCatching { File(lsDir, sanitizeKey(key)).delete(); rewriteIndex() }
    }

    /** Full snapshot flushed by the JS side (boot + every save). */
    @android.webkit.JavascriptInterface
    fun snapshot(json: String?) {
        runCatching {
            if (json.isNullOrBlank()) return
            val obj = JSONObject(json)
            lsDir.listFiles()?.filter { it.isFile && it.name != "localstorage.json" }?.forEach { it.delete() }
            obj.keys().forEach { k ->
                val v = obj.optString(k, null) ?: return@forEach
                File(lsDir, sanitizeKey(k)).writeText(v)
            }
            prefsFile.writeText(json)
        }.onFailure { Log.w(TAG, "snapshot failed: ${it.message}") }
    }

    /** JSON of everything stored on disk — used to seed a fresh WebView profile. */
    @android.webkit.JavascriptInterface
    fun readAll(): String = runCatching { prefsFile.takeIf { it.exists() }?.readText() ?: "{}" }
        .getOrDefault("{}")

    private fun rewriteIndex() {
        val obj = JSONObject()
        lsDir.listFiles()?.filter { it.isFile && it.name != "localstorage.json" }?.forEach { f ->
            runCatching { obj.put(f.name, f.readText()) }
        }
        prefsFile.writeText(obj.toString())
    }

    companion object {
        private const val TAG = "RPGForgeWebSave"
        private const val INTERFACE_NAME = "RPGForgeSave"

        private fun sanitizeKey(key: String): String {
            val cleaned = key.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim()
            return (if (cleaned.isEmpty()) "key" else cleaned).take(120)
        }

        /** JS injected at page start: mirror + restore localStorage to the save folder. */
        fun mirrorScript(): String = """
            (function() {
              if (window.__rfSaveBridgeInstalled) return;
              window.__rfSaveBridgeInstalled = true;
              var bridge = window.$INTERFACE_NAME;
              if (!bridge) return;
              var LS;
              try { LS = window.localStorage; } catch (e) { return; }
              if (!LS) return;

              // 1) Restore anything we saved on disk into this WebView profile.
              try {
                var restored = JSON.parse(bridge.readAll() || '{}');
                var count = 0;
                for (var k in restored) {
                  if (Object.prototype.hasOwnProperty.call(restored, k)) {
                    if (LS.getItem(k) === null) { LS.setItem(k, restored[k]); count++; }
                  }
                }
                if (count > 0) console.log('[RPGForge] restored ' + count + ' save key(s) from RPGForge/Saves');
              } catch (e) { console.log('[RPGForge] restore failed: ' + e); }

              // 2) Mirror every write to disk.
              function flushAll() {
                try {
                  var all = {};
                  for (var i = 0; i < LS.length; i++) {
                    var key = LS.key(i);
                    all[key] = LS.getItem(key);
                  }
                  bridge.snapshot(JSON.stringify(all));
                } catch (e) { console.log('[RPGForge] snapshot failed: ' + e); }
              }
              var origSet = LS.setItem.bind(LS);
              LS.setItem = function(k, v) {
                var r = origSet(k, v);
                try { bridge.write(String(k), String(v)); } catch (e) {}
                return r;
              };
              var origRemove = LS.removeItem.bind(LS);
              LS.removeItem = function(k) {
                var r = origRemove(k);
                try { bridge.remove(String(k)); } catch (e) {}
                return r;
              };
              var origClear = LS.clear.bind(LS);
              LS.clear = function() {
                var r = origClear();
                try { bridge.snapshot('{}'); } catch (e) {}
                return r;
              };
              // 3) Final flush before the game is backgrounded/closed.
              window.addEventListener('pagehide', flushAll);
              window.addEventListener('beforeunload', flushAll);
              document.addEventListener('visibilitychange', function() {
                if (document.visibilityState === 'hidden') flushAll();
              });
              // Some MV/MZ builds save right before reload.
              window.__rfFlushSaves = flushAll;
            })();
        """.trimIndent()
    }
}
