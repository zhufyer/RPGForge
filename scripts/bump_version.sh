#!/usr/bin/env bash
# Bump app + companion module versions in one go.
#   ./scripts/bump_version.sh 1.3.2 119 105 104
#                 version  app  g4  g3
set -euo pipefail
V="$1"; APP="${2:?app versionCode}"; G4="${3:?godot4 versionCode}"; G3="${4:?godot3 versionCode}"
cd "$(dirname "$0")/.."
sed -i -E "s/versionName\\) \\?: \"[0-9.]+\"/versionName\\) ?: \"$V\"/" app/build.gradle.kts
sed -i -E "s/versionCode\\) \\?: [0-9]+/versionCode) ?: $APP/" app/build.gradle.kts
sed -i -E "s/versionName\\) \\?: \"[0-9.]+\"/versionName\\) ?: \"$V\"/" plugins/godot4-module/module/build.gradle.kts
sed -i -E "s/versionCode\\) \\?: [0-9]+/versionCode) ?: $G4/" plugins/godot4-module/module/build.gradle.kts
sed -i -E "s/versionName\\) \\?: \"[0-9.]+\"/versionName\\) ?: \"$V\"/" plugins/godot3-module/module/build.gradle.kts
sed -i -E "s/versionCode\\) \\?: [0-9]+/versionCode) ?: $G3/" plugins/godot3-module/module/build.gradle.kts
sed -i -E "s/^  VERSION: .*/  VERSION: $V/;s/^  VERSION_CODE: .*/  VERSION_CODE: $APP/" .github/workflows/build-apk.yml
grep -n 'versionCode = (project' app/build.gradle.kts plugins/*/module/build.gradle.kts
grep -n 'VERSION' .github/workflows/build-apk.yml | head -3
