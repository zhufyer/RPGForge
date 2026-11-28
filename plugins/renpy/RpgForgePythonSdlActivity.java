package com.rpgforge.plugin.renpy;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import org.renpy.android.PythonSDLActivity;

/**
 * Native SDL2 + Python Ren'Py engine Activity for RPGForge Companion Plugins.
 * Injects external PC Ren'Py game paths and user runtime options into librenpython.so
 * immediately after PythonSDLActivity.preparePython() unpacks assets/private.mp3.
 */
public class RpgForgePythonSdlActivity extends PythonSDLActivity {
    private static final String TAG = "RPGForgeRenPy";

    private String gameDir = "";
    private String gameTitle = "";
    private String renderer = "auto";
    private boolean hwVideo = true;
    private boolean devConsole = true;
    private boolean autoSavePause = true;
    private boolean isolatedSaves = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        readLaunchExtras(getIntent());
        super.onCreate(savedInstanceState);
    }

    private void readLaunchExtras(Intent intent) {
        if (intent == null) return;
        String dir = intent.getStringExtra("rpgforge_game_dir");
        if (dir == null || dir.isEmpty()) dir = intent.getStringExtra("game");
        if (dir == null || dir.isEmpty()) dir = intent.getStringExtra("path");
        if (dir != null) gameDir = dir.trim();

        String title = intent.getStringExtra("rpgforge_game_title");
        if (title != null) gameTitle = title;

        String ren = intent.getStringExtra("rpgforge_renderer");
        if (ren != null && !ren.isEmpty()) renderer = ren;

        hwVideo = intent.getBooleanExtra("rpgforge_hw_video", true);
        devConsole = intent.getBooleanExtra("rpgforge_dev_console", true);
        autoSavePause = intent.getBooleanExtra("rpgforge_autosave_pause", true);
        isolatedSaves = intent.getBooleanExtra("rpgforge_isolated_saves", true);

        Log.i(TAG, "Starting Ren'Py engine: gameDir=" + gameDir + " renderer=" + renderer + " isolatedSaves=" + isolatedSaves);
    }

    @Override
    public void preparePython() {
        // Unpack assets/private.mp3 and populate ANDROID_PRIVATE / ANDROID_PUBLIC / ANDROID_APK first.
        super.preparePython();

        if (!gameDir.isEmpty()) {
            nativeSetEnv("RPGFORGE_GAME_DIR", gameDir);
        }
        if (!gameTitle.isEmpty()) {
            nativeSetEnv("RPGFORGE_GAME_TITLE", gameTitle);
        }
        nativeSetEnv("RPGFORGE_RENDERER", renderer);
        nativeSetEnv("RPGFORGE_HW_VIDEO", hwVideo ? "1" : "0");
        nativeSetEnv("RPGFORGE_DEV_CONSOLE", devConsole ? "1" : "0");
        nativeSetEnv("RPGFORGE_AUTOSAVE_PAUSE", autoSavePause ? "1" : "0");
        nativeSetEnv("RPGFORGE_ISOLATED_SAVES", isolatedSaves ? "1" : "0");

        if ("gles2".equalsIgnoreCase(renderer)) {
            nativeSetEnv("RENPY_RENDERER", "gles2");
        } else if ("angle".equalsIgnoreCase(renderer)) {
            nativeSetEnv("RENPY_RENDERER", "angle2");
        }
        if (!hwVideo) {
            nativeSetEnv("RENPY_ANDROID_HW_VIDEO", "0");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Ren'Py's embedded Python interpreter is single-shot per Linux process;
        // terminate cleanly on exit so the next launched game starts fresh.
        if (!isChangingConfigurations()) {
            System.exit(0);
        }
    }
}
