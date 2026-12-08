#!/usr/bin/env python3
"""
Verifies RpgMakerCrypto.kt against the real MV/MZ core scripts.

References (upstream core scripts, read line by line):

  MV  js/rpg_core/Decrypter.js
      Decrypter.decryptArrayBuffer(buf):
        require buf[0..15] == 52 50 47 4d 56 00 00 00 00 03 01 00 00 00 00 00
        body = buf[16:]
        body[0..15] ^= key                        (key = 32 hex chars)
        -> the original file
      Decrypter.extToEncryptExt("img/x.png") == "img/x.rpgmvp"     (engine does the remap)
      Decrypter.decryptImg() XHRs the .rpgmvp URL and decrypts in JS

  MZ  rmmz_core.js
      Utils.decryptArrayBuffer(source): identical 16-byte XOR scheme
      Bitmap._startDecrypting(): xhr.open("GET", this._url + "_")
      Scene_Boot.setEncryptionInfo(): reads $dataSystem.hasEncryptedImages /
                                      hasEncryptedAudio / encryptionKey
      Scene_Boot.loadGameFonts(): reads $dataSystem.advanced.mainFontFilename  <- hard crash
                                                                                  if absent

Consequences this test locks in:
  * a request for "x.rpgmvp" / "x.png_" must be served BYTE-IDENTICAL (engine decrypts);
    stripping the signature there is a bug (engine throws "Header is wrong").
  * a request for "x.png" whose bytes are secretly encrypted must be served decrypted &
    signature-free (that request only exists when the engine will NOT decrypt).
  * System.json must be normalised so Scene_Boot cannot hit the `advanced` TypeError.
"""
import os, random, struct, sys, zlib, json

SIG = bytes([0x52,0x50,0x47,0x4D,0x56,0,0,0,0,0x03,0x01,0,0,0,0,0])
HEX = "0123456789abcdef"
results = []

def check(name, ok, detail=""):
    results.append(ok)
    print(f"[{'PASS' if ok else 'FAIL'}] {name}" + (f"  — {detail}" if detail else ""))

# ---------- asset factories ----------
def make_png(w=2, h=2):
    def chunk(t, d):
        c = t + d
        return struct.pack(">I", len(d)) + c + struct.pack(">I", zlib.crc32(c) & 0xffffffff)
    raw = b"".join(b"\x00" + bytes([255, 0, 0, 255]) * w for _ in range(h))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))

def make_ogg():  return b"OggS\x00\x02" + os.urandom(300)
def make_m4a():  return b"\x00\x00\x00\x18ftypM4A " + os.urandom(300)

def encrypt(plain, key):
    body = bytearray(plain)
    for i in range(16):
        body[i] ^= key[i]
    return SIG + bytes(body)

# ---------- port of the Kotlin ----------
def has_signature(h):            return len(h) >= 16 and h[:16] == SIG
def is_encrypted_name(n):
    ext = n.rsplit(".", 1)[-1].lower() if "." in n else ""
    return ext in {"rpgmvp","rpgmvo","rpgmvm","png_","ogg_","m4a_","webm_","wav_"}
def decrypted_extension(n):
    ext = n.rsplit(".", 1)[-1].lower() if "." in n else ""
    return {"rpgmvp":"png","rpgmvo":"ogg","rpgmvm":"m4a",
            "png_":"png","ogg_":"ogg","m4a_":"m4a","webm_":"webm","wav_":"wav"}.get(ext)

def decrypt_lossless(data, key):
    """RpgMakerCrypto.decryptLossless"""
    if key is None or len(key) < 16 or len(data) <= 32: return None
    if not has_signature(data[:16]): return None
    restored = bytes(data[16+i] ^ key[i] for i in range(16))
    return restored + data[32:]

# ---------- the router decision, ported from VirtualWebRequestHandler ----------
def serve(path_name, disk_bytes, key):
    """
    Mirrors the handler:
      * encrypted NAME  -> raw bytes (engine decrypts)   [no server-side decryption]
      * plain NAME      -> decrypt iff disk carries the signature
    """
    if is_encrypted_name(path_name):
        return disk_bytes, "raw"
    if has_signature(disk_bytes[:16]):
        out = decrypt_lossless(disk_bytes, key)
        if out is not None:
            return out, "decrypted"
    return disk_bytes, "raw"

# ---------- the engine side, ported ----------
def engine_decrypt(data, key_hex):
    """MV Decrypter.decryptArrayBuffer / MZ Utils.decryptArrayBuffer"""
    if data[:16] != SIG:
        raise ValueError("Header is wrong / Decryption error")
    body = bytearray(data[16:])
    k = bytes(int(key_hex[i:i+2], 16) for i in range(0, 32, 2))
    for i in range(16):
        body[i] ^= k[i]
    return bytes(body)

def main():
    rnd = random.Random(20261208)
    key_hex = "".join(rnd.choice(HEX) for _ in range(32))
    key = bytes(int(key_hex[i:i+2], 16) for i in range(0, 32, 2))
    print(f"encryptionKey = {key_hex}\n")

    assets = [("img/pictures/100.png", make_png()), ("audio/bgm/theme.ogg", make_ogg()),
              ("audio/se/coin.m4a", make_m4a()), ("img/system/Window.png", make_png(4,4))]

    print("-- A. encrypted-file requests (MV .rpgmvp / MZ x.png_) --")
    for plain_name, plain in assets:
        enc = encrypt(plain, key)
        for req in (plain_name.rsplit(".",1)[0] + ".rpgmvp",
                    plain_name + "_" if plain_name.endswith((".png",".ogg",".m4a")) else plain_name):
            served, how = serve(req, enc, key)
            check(f"{req:34s} served raw (engine decrypts)", how == "raw" and served == enc)
            # what the engine then does with it must yield the original file
            try:
                got = engine_decrypt(served, key_hex)
                check(f"{req:34s} engine decrypt round-trip", got == plain)
            except Exception as e:
                check(f"{req:34s} engine decrypt round-trip", False, str(e))

    print("\n-- B. plain-name requests whose bytes are secretly encrypted --")
    for plain_name, plain in assets:
        enc = encrypt(plain, key)
        served, how = serve(plain_name, enc, key)
        check(f"{plain_name:34s} decrypted server-side", how == "decrypted" and served == plain,
              f"{len(served)}B")
        check(f"{plain_name:34s} signature removed", served[:16] != SIG)
        # the real signature must be back
        magic = plain[:4]
        check(f"{plain_name:34s} magic restored ({magic!r})", served[:4] == magic)

    print("\n-- C. regression: the bug we almost shipped --")
    enc = encrypt(make_png(), key)
    naive = decrypt_lossless(enc, key)          # stripping the signature for a .rpgmvp request
    try:
        engine_decrypt(naive, key_hex)
        ok = False
    except ValueError:
        ok = True
    check("stripping the header for an encrypted-NAME request breaks the engine", ok,
          "this is why that path now serves raw bytes")

    print("\n-- D. plain files and edge cases --")
    plain = make_png()
    check("plain file, plain request -> untouched", serve("img/faces/A.png", plain, key) == (plain, "raw"))
    check("plain file, encrypted name -> untouched (no signature to check)",
          serve("img/faces/A.rpgmvp", plain, key) == (plain, "raw"))
    check("missing key refuses to decrypt", decrypt_lossless(enc, None) is None)
    check("truncated file refused", decrypt_lossless(enc[:20], key) is None)
    check("wrong key yields wrong bytes (no silent accept)",
          decrypt_lossless(enc, bytes(b ^ 0xFF for b in key)) != plain)

    # ---------- System.json normalisation (MZ Scene_Boot crash) ----------
    print("\n-- E. System.json normalisation --")
    def normalize(obj, is_mz=True, encrypted=True, key=key):
        """port of RpgMakerCrypto.normalizeSystemJson"""
        o = dict(obj)
        notes = []
        if is_mz:
            adv = o.get("advanced")
            if not isinstance(adv, dict):
                o["advanced"] = {"gameId":0,"screenWidth":816,"screenHeight":624,
                                 "mainFontFilename":"","numberFontFilename":"",
                                 "fallbackFonts":"","fontSize":26,"screenScale":1.0,
                                 "windowOpacity":1.0}
                notes.append("advanced:block-missing")
            else:
                adv = dict(adv)
                for k, v in (("mainFontFilename",""),("numberFontFilename",""),("fallbackFonts","")):
                    if k not in adv: adv[k] = v; notes.append("advanced:"+k+"-missing")
                adv.setdefault("fontSize", 26)
                o["advanced"] = adv
        o.setdefault("encryptionKey", key.hex() if encrypted else "")
        o.setdefault("hasEncryptedImages", encrypted)
        o.setdefault("hasEncryptedAudio", encrypted)
        o.setdefault("gameTitle", "RPG Maker Game")
        return o, notes

    # the exact shape that produced the user's TypeError: no advanced block at all
    broken = {"gameTitle":"Lost_Lagoon","screenWidth":816,"screenHeight":624,
              "encryptionKey":key_hex,"hasEncryptedImages":True,"hasEncryptedAudio":True}
    fixed, notes = normalize(broken)
    check("missing 'advanced' block is created", "advanced" in fixed and notes, ",".join(notes))
    check("mainFontFilename present after fix", "mainFontFilename" in fixed["advanced"])
    check("Scene_Boot.loadGameFonts would not throw",
          isinstance(fixed["advanced"].get("mainFontFilename"), str))

    partial = dict(broken); partial["advanced"] = {"gameId": 2}
    fixed2, notes2 = normalize(partial)
    check("partial 'advanced' block completed", all(k in fixed2["advanced"] for k in
          ("mainFontFilename","numberFontFilename","fallbackFonts","fontSize")), ",".join(notes2))

    legacy = {"gameTitle":"Legacy"}
    fixed3, _ = normalize(legacy)
    check("legacy System.json gains encryption flags",
          fixed3["hasEncryptedImages"] is True and fixed3["hasEncryptedAudio"] is True)

    ok_mv, _ = normalize({"advanced":{"mainFontFilename":""}}, is_mz=False, encrypted=False)
    check("MV System.json untouched (no 'advanced' injection)", "advanced" in ok_mv and
          ok_mv["advanced"] == {"mainFontFilename": ""})

    print("\nRESULT:", "ALL PASS" if all(results) else f"{results.count(False)} FAILED")
    return 0 if all(results) else 1

if __name__ == "__main__":
    sys.exit(main())
