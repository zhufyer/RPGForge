# =============================================================================
#  Godot 4.6.x Android template with --main-pack support
#
#  Why: since 4.6 the official Android export templates are compiled with
#  `disable_path_overrides=yes`. Main::setup() then aborts with
#      "--main-pack is attempting to load from outside of the executable ..."
#  so a launcher such as RPGForge can no longer hand Godot an external .pck.
#  Godot 4.5.2 (the AAR currently bundled) has no such lock, but any game
#  exported with 4.6+ needs the matching runtime.
#
#  What this produces:
#      build/godot46/godot-lib.4.6.x.stable.template_release.aar
#  with arm64-v8a + armeabi-v7a libs, built with
#      disable_path_overrides=no
#  Then:  USE_GODOT_46=1 ./scripts/build_release.sh
#
#  Requirements: JDK 17, Android SDK + NDK, cmake, python3, scons, ~30 GB disk.
#  Wall clock: roughly 30-60 min on a 8-core machine (CI runner: ~70 min).
# =============================================================================
set -euo pipefail

GODOT_VERSION="${GODOT_VERSION:-4.6.3-stable}"
WORK="${WORK:-$PWD/build/godot46}"
OUT="$PWD/build/godot46/godot-lib.4.6.x.stable.template_release.aar"

log() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }

# ---------------------------------------------------------------- toolchain
: "${ANDROID_HOME:?set ANDROID_HOME to your Android SDK}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$ANDROID_HOME/ndk/29.0.14206865}"
export ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
command -v scons >/dev/null || python3 -m pip install --user scons
command -v javac >/dev/null || { echo "JDK 17 required" >&2; exit 1; }

mkdir -p "$WORK"
cd "$WORK"

# ------------------------------------------------------------------- source
if [ ! -d godot ]; then
  log "Fetching Godot $GODOT_VERSION source"
  curl -fL --retry 3 -o godot.tar.xz \
    "https://github.com/godotengine/godot/releases/download/$GODOT_VERSION/godot-${GODOT_VERSION%-stable}-stable.tar.xz"
  tar -xf godot.tar.xz
  mv "godot-${GODOT_VERSION%-stable}-stable" godot
fi
cd godot

# ------------------------------------------------------------------ compile
# Both ABIs are required: the template build merges them into one AAR.
log "Compiling libgodot.android (template_release, path overrides ENABLED)"
for arch in arm32 arm64; do
  scons platform=android target=template_release arch=$arch \
    disable_path_overrides=no \
    swappy=no \
    production=yes \
    -j"$(nproc)"
done

# ------------------------------------------------------------------ package
log "Packaging the AAR (Gradle)"
cd platform/android/java
./gradlew --no-daemon generateGodotTemplates

log "Locating the template AAR"
AAR="$(find "$WORK/godot" -name 'godot-lib*template_release*.aar' -newermt '-1 day' | head -1)"
[ -n "$AAR" ] || { echo "AAR not produced — inspect the Gradle log above" >&2; exit 1; }
mkdir -p "$(dirname "$OUT")"
cp "$AAR" "$OUT"

log "Verifying the fix inside the produced binary"
python3 - "$OUT" <<'PY'
import sys, zipfile
aar = sys.argv[1]
z = zipfile.ZipFile(aar)
bad = 0
for n in z.namelist():
    if n.endswith('libgodot_android.so'):
        d = z.read(n)
        lock = (d.count(b'without support for path overrides')
                + d.count(b'attempting to load from outside of the executable'))
        print(f"  {n}: {len(d):,} bytes, disable_path_overrides={lock}")
        bad += lock
print("\nRESULT:", "❌ still locked" if bad else "✅ external --main-pack is allowed")
sys.exit(1 if bad else 0)
PY

echo
echo "Done: $OUT"
echo "Next: USE_GODOT_46=1 ./scripts/build_release.sh"
