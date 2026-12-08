#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# RPGForge — one-shot release build
#
# Fetches the two official Godot AARs and the prebuilt native blobs that are
# intentionally kept out of git, then builds all three APKs, zipaligns and signs
# them with the project-bundled key (signing/debug.keystore).
#
#   ./scripts/build_release.sh                 # official Godot 4.5.2 AAR
#   USE_GODOT_46=1 ./scripts/build_release.sh  # own 4.6 template, built with disable_path_overrides=no
#   VERSION=1.3.2 CODE=119 ./scripts/build_release.sh
#
# Requires: JDK 17, Android SDK (platform 35, build-tools 35.0.0,
#           ndk 27.2.12479018, cmake 3.22.1), Gradle 8.11+.
# ---------------------------------------------------------------------------
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

VERSION="${VERSION:-1.3.1}"
CODE="${CODE:-118}"

# Godot 4: 4.5.2 is the newest OFFICIAL AAR that still allows an external --main-pack.
# 4.6+ templates are compiled with disable_path_overrides=yes and abort in
# Main::setup(), so a custom template has to be built with disable_path_overrides=no
# (see scripts/build_godot_46_template.sh) and dropped in with GODOT4_AAR=<path>.
USE_GODOT_46="${USE_GODOT_46:-0}"

GODOT4_AAR_URL="https://github.com/godotengine/godot/releases/download/4.5.2-stable/godot-lib.4.5.2.stable.template_release.aar"
GODOT3_AAR_URL="https://github.com/godotengine/godot/releases/download/3.6.3-stable/godot-lib.3.6.3.stable.release.aar"
GODOT4_AAR_SHA="e920f3b514907931621f3639b30069fd124ca008d68b366d43a36f41388be8c7"
GODOT3_AAR_SHA="8375005ada94c72d2a2608cc3c09a24a77cf640cde04126b43365faf6e4775a3"

# Godot 4.5.2 is the newest official AAR WITHOUT the disable_path_overrides lock
# (4.6+ aborts on an external --main-pack). Set this to use a custom template:
#   GODOT4_AAR=/path/to/godot-lib.4.7.2.stable.template_release.aar ./scripts/build_release.sh
GODOT4_AAR="${GODOT4_AAR:-}"
GODOT3_AAR="${GODOT3_AAR:-}"

log() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }

# ---------------------------------------------------------------- prerequisites
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  echo "ANDROID_HOME / ANDROID_SDK_ROOT is not set" >&2
  exit 1
fi
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
BUILD_TOOLS="$(ls -d "$SDK"/build-tools/35.* 2>/dev/null | sort -V | tail -1 || true)"
APKSIGNER="$BUILD_TOOLS/apksigner"
ZIPALIGN="$BUILD_TOOLS/zipalign"

# --------------------------------------------------------------------- Godot AAR
log "Godot engine AARs"
mkdir -p plugins/godot4-module/libs plugins/godot3-module/libs

fetch_aar() { # url sha dest
  if [ -f "$3" ]; then echo "  ✓ $(basename "$3") already present"; return; fi
  echo "  ↓ $(basename "$3")"
  curl -fL --retry 3 -o "$3.part" "$1"
  echo "$2  $3.part" | sha256sum -c -
  mv "$3.part" "$3"
}

if [ -z "$GODOT4_AAR" ] && [ "$USE_GODOT_46" = "1" ]; then
  GODOT4_AAR="$ROOT/build/godot46/godot-lib.4.6.x.stable.template_release.aar"
  if [ ! -f "$GODOT4_AAR" ]; then
    echo "Custom 4.6 template not found: $GODOT4_AAR" >&2
    echo "Run scripts/build_godot_46_template.sh first." >&2
    exit 1
  fi
fi
# packs exported by Godot 4.6+ are format-compatible with the 4.6 runtime only,
# so the manifest/extractor gate is relaxed by the same flag:
if [ "$USE_GODOT_46" = "1" ]; then
  echo "  · USE_GODOT_46=1 -> GodotPackExtractor accepts Godot 4.6 packs"
fi
if [ -n "$GODOT4_AAR" ]; then
  cp "$GODOT4_AAR" plugins/godot4-module/libs/godot4.aar
  echo "  ✓ custom Godot 4 AAR: $GODOT4_AAR"
else
  fetch_aar "$GODOT4_AAR_URL" "$GODOT4_AAR_SHA" plugins/godot4-module/libs/godot4.aar
fi
if [ -n "$GODOT3_AAR" ]; then
  cp "$GODOT3_AAR" plugins/godot3-module/libs/godot3.aar
else
  fetch_aar "$GODOT3_AAR_URL" "$GODOT3_AAR_SHA" plugins/godot3-module/libs/godot3.aar
fi

# ------------------------------------------------- prebuilt blobs (gitignored)
log "Prebuilt native libraries"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
curl -fL --retry 3 -o "$TMP/base.apk" \
  https://github.com/zhufyer/RPGForge/releases/download/v1.0.0/RPGForge-v1.0.0.apk
curl -fL --retry 3 -o "$TMP/mods.apk" \
  https://github.com/zhufyer/RPGForge/releases/download/v1.3.0/RPGForge-v1.3.0.apk
for abi in arm64-v8a armeabi-v7a; do
  mkdir -p "app/src/main/jniLibs/$abi"
  unzip -o -j "$TMP/base.apk" "lib/$abi/librenpython7.so" "lib/$abi/librenpython8.so" \
    -d "app/src/main/jniLibs/$abi" >/dev/null
  for mod in godot4 godot3; do
    mkdir -p "plugins/$mod-module/module/src/main/jniLibs/$abi"
    unzip -o -j "$TMP/mods.apk" "lib/$abi/librpgforge_native.so" \
      -d "plugins/$mod-module/module/src/main/jniLibs/$abi" >/dev/null
  done
done
find app/src/main/jniLibs plugins/*/module/src/main/jniLibs -name '*.so' | sort | sed 's/^/  ✓ /'

# ------------------------------------------------------------------------ build
log "Building (versionName $VERSION / versionCode $CODE)"
gradle -q :app:assembleRelease -PversionCode="$CODE" -PversionName="$VERSION" --stacktrace
gradle -q -p plugins/godot4-module :module:assembleRelease --stacktrace
gradle -q -p plugins/godot3-module :module:assembleRelease --stacktrace

# --------------------------------------------------------------- align & sign
log "Aligning + signing (v2+v3) with signing/debug.keystore"
OUT="$ROOT/dist"
mkdir -p "$OUT"
sign() { # unsigned.apk out.apk
  local tmp="$2.aligned"
  "$ZIPALIGN" -f -p 4 "$1" "$tmp"
  "$APKSIGNER" sign \
    --ks signing/debug.keystore --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias androiddebugkey \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
    --out "$2" "$tmp"
  rm -f "$tmp"
  "$APKSIGNER" verify --print-certs "$2" | head -3 | sed 's/^/    /'
}

sign app/build/outputs/apk/release/*-release-unsigned.apk "$OUT/RPGForge-v$VERSION.apk"
sign plugins/godot4-module/module/build/outputs/apk/release/*-release-unsigned.apk "$OUT/RPGForge-Godot4-v$VERSION.apk"
sign plugins/godot3-module/module/build/outputs/apk/release/*-release-unsigned.apk "$OUT/RPGForge-Godot3-v$VERSION.apk"

log "Done — artifacts in $OUT"
( cd "$OUT" && ls -l *.apk && sha256sum *.apk )
cat <<EOF

Next steps
  1. Update app/src/main/java/com/rpgforge/app/core/storage/ModuleManager.kt with the
     Godot 4/3 SHA-256 values above (expectedSha256) and the companion versionCodes.
  2. git tag v$VERSION && git push origin main --tags
  3. gh release create v$VERSION dist/*.apk -t "RPGForge v$VERSION" -F docs/RELEASE-v$VERSION.md
EOF
