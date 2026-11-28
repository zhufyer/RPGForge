package com.rpgforge.plugin.renpy;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

/**
 * Exported entry-point Activity for RPGForge Ren'Py 7 & 8 Companion Plugins.
 * Safely verifies Android 11+ All Files Access BEFORE starting SDL2/Python
 * (avoiding SuperNotCalledException or native crashes when permissions are pending),
 * then forwards launch extras to RpgForgePythonSdlActivity.
 */
public class RpgForgeRenpyActivity extends Activity {

    private static final int REQ_ALL_FILES = 4041;
    private boolean waitingForPermission = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dispatchOrRequestPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForPermission) {
            waitingForPermission = false;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
                launchEngine();
            } else {
                Toast.makeText(
                    this,
                    "All Files Access is required to load external Ren'Py game folders.",
                    Toast.LENGTH_LONG
                ).show();
                finish();
            }
        }
    }

    private void dispatchOrRequestPermission() {
        String gameDir = extractGameDir(getIntent());
        if (!gameDir.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            waitingForPermission = true;
            Toast.makeText(
                this,
                "Grant All Files Access to RPGForge Ren'Py Core, then press Back to launch.",
                Toast.LENGTH_LONG
            ).show();
            try {
                Intent permIntent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                permIntent.setData(Uri.parse("package:" + getPackageName()));
                startActivityForResult(permIntent, REQ_ALL_FILES);
            } catch (Exception e) {
                try {
                    startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQ_ALL_FILES);
                } catch (Exception ignored) {
                    finish();
                }
            }
            return;
        }
        launchEngine();
    }

    private void launchEngine() {
        Intent engineIntent = new Intent(this, RpgForgePythonSdlActivity.class);
        if (getIntent() != null && getIntent().getExtras() != null) {
            engineIntent.putExtras(getIntent().getExtras());
        }
        startActivity(engineIntent);
        finish();
    }

    private static String extractGameDir(Intent intent) {
        if (intent == null) return "";
        String dir = intent.getStringExtra("rpgforge_game_dir");
        if (dir == null || dir.isEmpty()) dir = intent.getStringExtra("game");
        if (dir == null || dir.isEmpty()) dir = intent.getStringExtra("path");
        return dir == null ? "" : dir.trim();
    }
}
