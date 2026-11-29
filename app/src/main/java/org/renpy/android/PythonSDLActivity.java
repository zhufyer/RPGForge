package org.renpy.android;

import org.libsdl.app.SDLActivity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager.NameNotFoundException;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

public class PythonSDLActivity extends SDLActivity {

    public static PythonSDLActivity mActivity = null;

    public FrameLayout mFrameLayout;
    public LinearLayout mVbox;
    public StoreInterface mStore = null;
    public ImageView mPresplash = null;

    ResourceManager resourceManager;

    protected String getNativeLibraryName() {
        return "renpython8";
    }

    protected String getModuleSubdir() {
        return "renpy8";
    }

    protected void onPreparePythonExtra(File privateDir, File publicDir) {
    }

    protected void onRenpyPresplashHidden() {
    }

    @Override
    protected String[] getLibraries() {
        return new String[] {
            getNativeLibraryName(),
        };
    }

    public void createStore() {
    }

    public void addView(View view, int index) {
        if (mVbox != null) {
            mVbox.addView(view, index, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                0.0f
            ));
        }
    }

    public void removeView(View view) {
        if (mVbox != null) {
            mVbox.removeView(view);
        }
    }

    @Override
    public void setContentView(View view) {
        mFrameLayout = new FrameLayout(this);
        mFrameLayout.addView(view);

        mVbox = new LinearLayout(this);
        mVbox.setOrientation(LinearLayout.VERTICAL);
        mVbox.addView(mFrameLayout, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1.0f
        ));

        super.setContentView(mVbox);
    }

    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
    }

    public volatile String mLastStartupErrorSummary = null;
    public volatile String mLastStartupErrorDetail = null;

    public void reportStartupError(final String summary, final String detail) {
        mLastStartupErrorSummary = summary;
        mLastStartupErrorDetail = detail;
        Log.e("RPGForgeRenPy", "Startup error: " + summary + "\n" + detail);
    }

    public void toastError(final String msg) {
        mLastStartupErrorSummary = msg;
        final Activity thisActivity = this;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(thisActivity, msg, Toast.LENGTH_LONG).show();
            }
        });
        synchronized (this) {
            try {
                this.wait(800);
            } catch (InterruptedException ignored) {
            }
        }
    }

    public native void nativeSetEnv(String variable, String value);

    public void preparePython() {
        Log.i("RPGForgeRenPy", "Starting preparePython (" + getModuleSubdir() + ")");
        mActivity = this;
        resourceManager = new ResourceManager(this);

        File privateDir = new File(getFilesDir(), "rf_modules/" + getModuleSubdir());
        if (!privateDir.exists()) {
            privateDir.mkdirs();
        }
        new File(privateDir, "main.pyo").delete();

        File oldExternalStorage = new File(Environment.getExternalStorageDirectory(), getPackageName());
        File externalStorage = getExternalFilesDir(null);
        if (externalStorage == null) {
            externalStorage = oldExternalStorage;
        }
        if (!externalStorage.exists()) {
            externalStorage.mkdirs();
        }

        try {
            File bootLog = new File(externalStorage, "rpgforge_renpy_boot.log");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(bootLog, false);
            String hdr = "[Java] preparePython(" + getModuleSubdir() + ") private=" + privateDir.getAbsolutePath() + "\n";
            fos.write(hdr.getBytes("UTF-8"));
            fos.close();
        } catch (Exception ignored) {
        }

        nativeSetEnv("ANDROID_PRIVATE", privateDir.getAbsolutePath());
        nativeSetEnv("ANDROID_PUBLIC", externalStorage.getAbsolutePath());
        nativeSetEnv("ANDROID_OLD_PUBLIC", oldExternalStorage.getAbsolutePath());

        String apkFilePath = "";
        try {
            ApplicationInfo appInfo = getApplication().getPackageManager()
                .getApplicationInfo(getPackageName(), 0);
            apkFilePath = appInfo.sourceDir;
        } catch (NameNotFoundException ignored) {
        }
        if (apkFilePath == null || apkFilePath.isEmpty()) {
            ApplicationInfo ai = getApplicationInfo();
            if (ai != null && ai.sourceDir != null) {
                apkFilePath = ai.sourceDir;
            }
        }
        nativeSetEnv("ANDROID_APK", apkFilePath);

        onPreparePythonExtra(privateDir, externalStorage);
    }

    Bitmap getBitmap(String assetName) {
        try {
            InputStream is = getAssets().open(assetName);
            Bitmap rv = BitmapFactory.decodeStream(is);
            is.close();
            return rv;
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mActivity = this;
    }

    public static void hidePresplash() {
        final PythonSDLActivity act = mActivity;
        if (act == null) {
            return;
        }
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (act.mPresplash != null && act.mLayout != null) {
                    act.mLayout.removeView(act.mPresplash);
                    act.mPresplash = null;
                }
                act.onRenpyPresplashHidden();
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mStore != null) {
            mStore.destroy();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    public boolean mStopDone = true;
    public boolean mPauseDone = true;

    @Override
    protected void onPause() {
        mPauseDone = true;
        super.onPause();
    }

    public void finishOnPause() {
        synchronized (this) {
            mPauseDone = true;
            this.notifyAll();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        long startTime = System.currentTimeMillis();
        synchronized (this) {
            while (!mStopDone && (startTime + 2500 > System.currentTimeMillis())) {
                try {
                    this.wait(100);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        }
    }

    public void armOnStop() {
        mStopDone = false;
    }

    public void finishOnStop() {
        synchronized (this) {
            mStopDone = true;
            this.notifyAll();
        }
    }

    public void openUrl(String url) {
        openURL(url);
    }

    public void openEditor(String file) {
        try {
            File f = new File(file);
            Uri uri = Uri.fromFile(f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "text/plain");
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Log.w("RPGForgeRenPy", "openEditor failed: " + e.getMessage());
        }
    }

    public void vibrate(double s) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) {
                long ms = Math.max(10L, (long) (1000.0 * s));
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    @SuppressWarnings("deprecation")
                    long legacy = ms;
                    v.vibrate(legacy);
                }
            }
        } catch (Exception ignored) {
        }
    }

    public int getDPI() {
        DisplayMetrics metrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(metrics);
        return metrics.densityDpi;
    }

    public PowerManager.WakeLock wakeLock = null;

    public void setWakeLock(boolean active) {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    @SuppressWarnings("deprecation")
                    PowerManager.WakeLock wl = pm.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                        "RPGForge:RenPyScreenOn"
                    );
                    wl.setReferenceCounted(false);
                    wakeLock = wl;
                }
            }
            if (wakeLock != null) {
                if (active) wakeLock.acquire();
                else if (wakeLock.isHeld()) wakeLock.release();
            }
        } catch (Exception ignored) {
        }
    }

    public int mActivityResultRequestCode = -1;
    public int mActivityResultResultCode = -1;
    public Intent mActivityResultResultData = null;

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent resultData) {
        if (mStore != null && mStore.onActivityResult(requestCode, resultCode, resultData)) {
            return;
        }
        mActivityResultRequestCode = requestCode;
        mActivityResultResultCode = resultCode;
        mActivityResultResultData = resultData;
        super.onActivityResult(requestCode, resultCode, resultData);
    }
}
