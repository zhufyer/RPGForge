package com.rpgforge.app

import android.app.Application
import android.os.Build
import android.webkit.WebView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class RpgForgeApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        // Required on Android 9+ (API 28+) when any Activity runs in a separate process (:engine_web)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val processName = getProcessName()
            if (processName != packageName) {
                val suffix = processName.substringAfter(':', "sub")
                    .replace(Regex("[^a-zA-Z0-9_]"), "_")
                runCatching { WebView.setDataDirectorySuffix(suffix) }
            }
        }

        // Persist last uncaught stacktrace for diagnostics
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                File(filesDir, "last_crash.log").writeText(
                    "Thread: ${thread.name}\n${sw}"
                )
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
    }
}
