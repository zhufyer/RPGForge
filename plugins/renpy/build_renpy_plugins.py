#!/usr/bin/env python3
"""
Builds the two official-RAPT companion plugin APKs for RPGForge:
  - RPGForge-RenPy8-Plugin.apk (com.rpgforge.plugin.renpy8, Ren'Py 8.3.6, Python 3.9)
  - RPGForge-RenPy7-Plugin.apk (com.rpgforge.plugin.renpy7, Ren'Py 7.7.1, Python 2.7)
"""
import hashlib
import os
import shutil
import subprocess
import sys
import tarfile
import zipfile
from pathlib import Path

CACHE_DIR = Path("/home/user/.cache/renpy-rapt")
BUILD_WORK = Path("/home/user/.cache/build-env/work/renpy-plugins")
PLUGIN_SRC = Path("/home/user/RPGForge/plugins/renpy")
OUT_DIR = Path("/home/user")

PLUGINS = [
    {
        "id": "renpy8",
        "package": "com.rpgforge.plugin.renpy8",
        "label": "RPGForge Ren'Py 8 Core",
        "version_name": "8.3.6-rpgforge.2",
        "version_code": 8030602,
        "rapt_zip": CACHE_DIR / "rapt8.zip",
        "sdk_zip": CACHE_DIR / "sdk8.zip",
        "sdk_prefix": "renpy-8.3.6-sdk/",
        "py_lib_dir": "lib/python3.9",
        "out_apk": OUT_DIR / "RPGForge-RenPy8-Plugin.apk",
    },
    {
        "id": "renpy7",
        "package": "com.rpgforge.plugin.renpy7",
        "label": "RPGForge Ren'Py 7 Core",
        "version_name": "7.7.1-rpgforge.2",
        "version_code": 7070102,
        "rapt_zip": CACHE_DIR / "rapt7.zip",
        "sdk_zip": CACHE_DIR / "sdk7.zip",
        "sdk_prefix": "renpy-7.7.1-sdk/",
        "py_lib_dir": "lib/python2.7",
        "out_apk": OUT_DIR / "RPGForge-RenPy7-Plugin.apk",
    },
]

# Trim ONLY desktop-GUI-only stdlib modules (NEVER strip renpy/test, distutils, or unittest!)
STDLIB_SKIP_PARTS = {
    "idlelib", "tkinter", "turtledemo", "ensurepip", "lib-tk",
    "__pycache__", "plat-darwin", "plat-mac", "plat-sunos5",
}


def should_include_sdk_member(rel: str, py_lib_dir: str, all_rels: set) -> bool:
    if rel.endswith("/"):
        return False
    # Never ship desktop native binaries inside Android private.mp3
    if rel.endswith((".so", ".dll", ".dylib", ".exe")):
        return False
    if rel.startswith("renpy/"):
        parts = set(rel.split("/"))
        if "__pycache__" in parts:
            return False
        # Skip .pyc/.pyo inside renpy/ ONLY when the .py source exists alongside it;
        # keep compiled-only modules (e.g. renpy/six.pyo & renpy/audio/androidhw.pyo in Ren'Py 7)!
        if rel.endswith((".pyc", ".pyo")):
            if (rel[:-4] + ".py") in all_rels:
                return False
        return True
    if rel.startswith(py_lib_dir + "/"):
        # Official Ren'Py SDK ships stdlib + android/ + jnius/ + pygame_sdl2/ as precompiled .pyc/.pyo
        parts = set(rel.split("/"))
        if parts & STDLIB_SKIP_PARTS:
            return False
        return True
    return False


def build_private_tar(spec: dict, stage_private: Path, out_mp3: Path) -> str:
    if stage_private.exists():
        shutil.rmtree(stage_private)
    stage_private.mkdir(parents=True, exist_ok=True)

    # 1. Extract complete renpy/ (including renpy/test & compiled-only modules) + python stdlib
    prefix = spec["sdk_prefix"]
    py_lib_dir = spec["py_lib_dir"]
    count = 0
    with zipfile.ZipFile(spec["sdk_zip"], "r") as zf:
        all_rels = {
            info.filename[len(prefix):]
            for info in zf.infolist()
            if info.filename.startswith(prefix)
        }
        for info in zf.infolist():
            name = info.filename
            if not name.startswith(prefix):
                continue
            rel = name[len(prefix):]
            if not should_include_sdk_member(rel, py_lib_dir, all_rels):
                continue
            dest = stage_private / rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(info, "r") as src, open(dest, "wb") as dst:
                shutil.copyfileobj(src, dst)
            count += 1

    # 2. Place our custom external-game bootloader as main.py
    shutil.copy2(PLUGIN_SRC / "rpgforge_main.py", stage_private / "main.py")

    # 3. Place friendly welcome stub game/script.rpy (used only if user opens plugin directly)
    stub_dir = stage_private / "game"
    stub_dir.mkdir(parents=True, exist_ok=True)
    shutil.copy2(PLUGIN_SRC / "stub_script.rpy", stub_dir / "script.rpy")

    # 4. Pack as GNU tar.gz named private.mp3 (exact format expected by AssetExtract.java!)
    out_mp3.parent.mkdir(parents=True, exist_ok=True)
    added = set()
    with tarfile.open(out_mp3, "w:gz", format=tarfile.GNU_FORMAT) as tf:
        def add_path(full: Path, rel_str: str):
            chain = []
            cur_f, cur_r = full, rel_str
            while cur_r and cur_r != ".":
                chain.append((cur_f, cur_r))
                cur_f = cur_f.parent
                cur_r = os.path.dirname(cur_r)
            chain.reverse()
            for f, r in chain:
                if r not in added:
                    added.add(r)
                    tf.add(str(f), arcname=r, recursive=False)

        for root, dirs, files in os.walk(stage_private):
            dirs.sort()
            files.sort()
            root_p = Path(root)
            for d in dirs:
                fp = root_p / d
                add_path(fp, fp.relative_to(stage_private).as_posix())
            for fn in files:
                fp = root_p / fn
                add_path(fp, fp.relative_to(stage_private).as_posix())

    md5 = hashlib.md5(out_mp3.read_bytes()).hexdigest()
    print(f"[{spec['id']}] Packed {count} SDK files into {out_mp3.name} ({out_mp3.stat().st_size / 1e6:.2f} MB, md5={md5})")
    return md5


def build_plugin(spec: dict):
    proj_dir = BUILD_WORK / spec["id"]
    if proj_dir.exists():
        shutil.rmtree(proj_dir)
    proj_dir.mkdir(parents=True, exist_ok=True)

    # 1. Extract rapt/prototype/* into proj_dir
    proto_prefix = "rapt/prototype/"
    with zipfile.ZipFile(spec["rapt_zip"], "r") as zf:
        for info in zf.infolist():
            name = info.filename
            if not name.startswith(proto_prefix) or name.endswith("/"):
                continue
            rel = name[len(proto_prefix):]
            if "/x86_64/" in rel or rel.endswith(".orig"):
                continue
            dest = proj_dir / rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(info, "r") as src, open(dest, "wb") as dst:
                shutil.copyfileobj(src, dst)

    # 2. Pack assets/private.mp3
    assets_dir = proj_dir / "app" / "src" / "main" / "assets"
    private_md5 = build_private_tar(spec, BUILD_WORK / f"stage_{spec['id']}", assets_dir / "private.mp3")

    # 3. Generate Constants.java
    constants_java = proj_dir / "renpyandroid" / "src" / "main" / "java" / "org" / "renpy" / "android" / "Constants.java"
    constants_java.write_text(
        'package org.renpy.android;\n'
        'public class Constants {\n'
        '    public static String store = "none";\n'
        '    public static String assetPacks[] = { };\n'
        '}\n',
        encoding="utf-8",
    )

    # 4. Copy RpgForgeRenpyActivity.java (trampoline) + RpgForgePythonSdlActivity.java (SDL2 engine)
    pkg_dir = proj_dir / "app" / "src" / "main" / "java" / "com" / "rpgforge" / "plugin" / "renpy"
    pkg_dir.mkdir(parents=True, exist_ok=True)
    shutil.copy2(PLUGIN_SRC / "RpgForgeRenpyActivity.java", pkg_dir / "RpgForgeRenpyActivity.java")
    shutil.copy2(PLUGIN_SRC / "RpgForgePythonSdlActivity.java", pkg_dir / "RpgForgePythonSdlActivity.java")

    # 5. Copy RPGForge launcher icons
    rpg_res = Path("/home/user/RPGForge/app/src/main/res")
    app_res = proj_dir / "app" / "src" / "main" / "res"
    for mip in ("drawable", "mipmap-anydpi-v26"):
        src_d = rpg_res / mip
        if src_d.exists():
            dst_d = app_res / mip
            dst_d.mkdir(parents=True, exist_ok=True)
            for item in src_d.iterdir():
                if item.is_file() and ("launcher" in item.name):
                    shutil.copy2(item, dst_d / item.name)
    old_icon = app_res / "mipmap-anydpi-v26" / "icon.xml"
    if old_icon.exists():
        old_icon.unlink()

    # 6. Write strings.xml (contains private_version used by PythonSDLActivity.unpackData!)
    escaped_label = spec["label"].replace("'", "\\'")
    (app_res / "values").mkdir(parents=True, exist_ok=True)
    (app_res / "values" / "strings.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<resources>\n'
        f'    <string name="appName">{escaped_label}</string>\n'
        f'    <string name="iconName">{escaped_label}</string>\n'
        f'    <string name="private_version">{private_md5}</string>\n'
        '</resources>\n',
        encoding="utf-8",
    )

    # 7. Write app AndroidManifest.xml with exported trampoline + internal SDL2 engine activity
    (proj_dir / "app" / "src" / "main" / "AndroidManifest.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<manifest xmlns:android="http://schemas.android.com/apk/res/android" android:installLocation="auto">\n'
        '  <uses-feature android:glEsVersion="0x00020000" android:required="true"/>\n'
        '  <uses-feature android:name="android.hardware.touchscreen" android:required="false" />\n'
        '  <uses-permission android:name="android.permission.WAKE_LOCK" />\n'
        '  <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />\n'
        '  <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />\n'
        '  <uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" />\n'
        '  <application\n'
        '      android:allowBackup="false"\n'
        '      android:icon="@mipmap/ic_launcher"\n'
        '      android:label="@string/appName"\n'
        '      android:isGame="true"\n'
        '      android:requestLegacyExternalStorage="true"\n'
        '      android:theme="@android:style/Theme.NoTitleBar.Fullscreen"\n'
        '      android:hardwareAccelerated="true">\n'
        '    <activity\n'
        '        android:name="com.rpgforge.plugin.renpy.RpgForgeRenpyActivity"\n'
        '        android:label="@string/iconName"\n'
        '        android:exported="true"\n'
        '        android:theme="@android:style/Theme.Translucent.NoTitleBar">\n'
        '      <intent-filter>\n'
        '        <action android:name="android.intent.action.MAIN" />\n'
        '        <category android:name="android.intent.category.LAUNCHER" />\n'
        '      </intent-filter>\n'
        '    </activity>\n'
        '    <activity\n'
        '        android:name="com.rpgforge.plugin.renpy.RpgForgePythonSdlActivity"\n'
        '        android:label="@string/iconName"\n'
        '        android:alwaysRetainTaskState="true"\n'
        '        android:configChanges="layoutDirection|locale|orientation|uiMode|screenLayout|screenSize|smallestScreenSize|keyboard|keyboardHidden|navigation"\n'
        '        android:launchMode="singleTask"\n'
        '        android:screenOrientation="sensorLandscape"\n'
        '        android:exported="false" />\n'
        '  </application>\n'
        '</manifest>\n',
        encoding="utf-8",
    )

    # 8. Write modern Gradle files matching our installed AGP 8.7.3 + Android SDK 35 + Gradle 8.11.1!
    (proj_dir / "settings.gradle").write_text(
        'pluginManagement {\n'
        '    repositories {\n'
        '        google()\n'
        '        mavenCentral()\n'
        '        gradlePluginPortal()\n'
        '    }\n'
        '}\n'
        'dependencyResolutionManagement {\n'
        '    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)\n'
        '    repositories {\n'
        '        google()\n'
        '        mavenCentral()\n'
        '    }\n'
        '}\n'
        'include ":renpyandroid", ":app"\n',
        encoding="utf-8",
    )

    (proj_dir / "build.gradle").write_text(
        'plugins {\n'
        '    id "com.android.application" version "8.7.3" apply false\n'
        '    id "com.android.library" version "8.7.3" apply false\n'
        '}\n',
        encoding="utf-8",
    )

    (proj_dir / "gradle.properties").write_text(
        'org.gradle.jvmargs=-Xmx800m -XX:MaxMetaspaceSize=420m -XX:+UseSerialGC\n'
        'android.useAndroidX=true\n'
        'android.enableJetifier=true\n'
        'android.nonTransitiveRClass=false\n',
        encoding="utf-8",
    )

    (proj_dir / "local.properties").write_text(
        'sdk.dir=/home/user/.cache/build-env/android-sdk\n',
        encoding="utf-8",
    )

    (proj_dir / "renpyandroid" / "build.gradle").write_text(
        'plugins {\n'
        '    id "com.android.library"\n'
        '}\n'
        'android {\n'
        '    namespace "org.renpy.android"\n'
        '    compileSdk 35\n'
        '    defaultConfig {\n'
        '        minSdk 21\n'
        '        targetSdk 35\n'
        '    }\n'
        '    compileOptions {\n'
        '        sourceCompatibility JavaVersion.VERSION_11\n'
        '        targetCompatibility JavaVersion.VERSION_11\n'
        '    }\n'
        '    packaging {\n'
        '        jniLibs { keepDebugSymbols += ["**/*.so"] }\n'
        '    }\n'
        '}\n'
        'dependencies {\n'
        '    api "com.google.android.play:asset-delivery:2.2.2"\n'
        '    implementation "org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.8.10"\n'
        '    implementation "org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.10"\n'
        '    implementation "androidx.activity:activity:1.7.2"\n'
        '    implementation "org.slf4j:slf4j-api:1.7.25"\n'
        '    implementation "uk.uuid.slf4j:slf4j-android:1.7.25-1"\n'
        '}\n',
        encoding="utf-8",
    )

    (proj_dir / "app" / "build.gradle").write_text(
        'plugins {\n'
        '    id "com.android.application"\n'
        '}\n'
        'android {\n'
        f'    namespace "{spec["package"]}"\n'
        '    compileSdk 35\n'
        '    defaultConfig {\n'
        f'        applicationId "{spec["package"]}"\n'
        '        minSdk 21\n'
        '        targetSdk 35\n'
        f'        versionCode {spec["version_code"]}\n'
        f'        versionName "{spec["version_name"]}"\n'
        '    }\n'
        '    compileOptions {\n'
        '        sourceCompatibility JavaVersion.VERSION_11\n'
        '        targetCompatibility JavaVersion.VERSION_11\n'
        '    }\n'
        '    androidResources {\n'
        '        noCompress += ["mp3", "ogg", "opus", "png", "jpg", "rpyc", "rpyb"]\n'
        '    }\n'
        '    packaging {\n'
        '        jniLibs { keepDebugSymbols += ["**/*.so"] }\n'
        '    }\n'
        '}\n'
        'dependencies {\n'
        '    implementation project(":renpyandroid")\n'
        '}\n',
        encoding="utf-8",
    )

    # 9. Run Gradle assembleDebug!
    env = os.environ.copy()
    env["JAVA_HOME"] = "/home/user/.cache/build-env/jdk17"
    env["ANDROID_HOME"] = "/home/user/.cache/build-env/android-sdk"
    env["GRADLE_USER_HOME"] = "/home/user/.cache/build-env/gradle-home"
    env["GRADLE_OPTS"] = "-Xmx800m -XX:MaxMetaspaceSize=420m -XX:+UseSerialGC"
    env["PATH"] = f'{env["JAVA_HOME"]}/bin:/home/user/.cache/build-env/gradle/bin:{env["ANDROID_HOME"]}/build-tools/35.0.0:{env["PATH"]}'

    print(f"[{spec['id']}] Running Gradle :app:assembleDebug ...")
    subprocess.run(
        ["gradle", ":app:assembleDebug", "--no-daemon", "--max-workers=1"],
        cwd=str(proj_dir),
        env=env,
        check=True,
    )

    built = proj_dir / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    shutil.copy2(built, spec["out_apk"])
    print(f"[{spec['id']}] Built {spec['out_apk']} ({spec['out_apk'].stat().st_size / 1e6:.2f} MB)")


def main():
    targets = sys.argv[1:] if len(sys.argv) > 1 else ["renpy8", "renpy7"]
    for spec in PLUGINS:
        if spec["id"] in targets:
            build_plugin(spec)


if __name__ == "__main__":
    main()
