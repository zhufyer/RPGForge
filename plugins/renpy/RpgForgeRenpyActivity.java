package com.rpgforge.plugin.renpy;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import org.renpy.android.PythonSDLActivity;

import java.io.File;

/**
 * RPGForge Ren'Py Companion Plugin Activity.
 * Subclasses official RAPT PythonSDLActivity to inject external PC Ren'Py game paths
 * and RPGForge runtime preferences into librenpython.so before main.py boots.
 */
public class RpgForgeRenpyActivity extends PythonSDLActivity {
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

        // On Android 11+ (API 30+), external /storage/emulated/0 Ren'Py game folders require All Files Access.
        if (!gameDir.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            Toast.makeText(
                this,
                "Grant All Files Access to RPGForge Ren'Py Plugin so it can read external game folders.",
                Toast.LENGTH_LONG
            ).show();
            try {
                Intent permIntent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                permIntent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(permIntent);
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                } catch (Exception ignored) {
                }
            }
            finish();
            return;
        }

        super.onCreate(savedInstanceState);
    }

    private void readLaunchExtras(Intent intent) {
        if (intent == null) return;
        String dir = intent.getStringExtra("rpgforge_game_dir");
        if (dir == null || dir.isEmpty()) {
            dir = intent.getStringExtra("game");
        }
        if (dir == null || dir.isEmpty()) {
            dir = intent.getStringExtra("path");
        }
        if (dir != null) {
            gameDir = dir;
        }

        String title = intent.getStringExtra("rpgforge_game_title");
        if (title != null) gameTitle = title;

        String ren = intent.getStringExtra("rpgforge_renderer");
        if (ren != null && !ren.isEmpty()) renderer = ren;

        hwVideo = intent.getBooleanExtra("rpgforge_hw_video", true);
        devConsole = intent.getBooleanExtra("rpgforge_dev_console", true);
        autoSavePause = intent.getBooleanExtra("rpgforge_autosave_pause", true);
        isolatedSaves = intent.getBooleanExtra("rpgforge_isolated_saves", true);

        Log.i(TAG, "Launch config: gameDir=" + gameDir + " renderer=" + renderer + " isolatedSaves=" + isolatedSaves);
    }

    @Override
    public void preparePython() {
        // Unpack assets/private.mp3 and populate ANDROID_PRIVATE / ANDROID_PUBLIC / ANDROID_APK first.
        super.preparePython();

        if (!gameDir.isEmpty()) {
            nativeSetEnv("RPGFORGE_GAME_DIR", gameDir);
            if (isolatedSaves) {
                File gameSaves = new File(gameDir, "rpgforge_saves");
                if (!gameSaves.exists()) {
                    gameSaves.mkdirs();
                }
                if (gameSaves.exists() && gameSaves.canWrite()) {
                    nativeSetEnv("ANDROID_PUBLIC", gameSaves.getAbsolutePath());
                }
            }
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
        // terminate cleanly on exit so the next launched game starts with a fresh interpreter.
        if (!isChangingConfigurations()) {
            System.exit(0);
        }
    }
}
