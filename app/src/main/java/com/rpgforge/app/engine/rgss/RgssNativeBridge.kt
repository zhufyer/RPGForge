package com.rpgforge.app.engine.rgss

object RgssNativeBridge {
    private var libraryLoaded = false

    init {
        libraryLoaded = runCatching {
            System.loadLibrary("rpgforge_native")
            true
        }.getOrDefault(false)
    }

    fun isCoreAvailable(): Boolean = libraryLoaded && runCatching { nativeIsCoreAvailable() }.getOrDefault(false)

    fun launchGame(gameDir: String, saveDir: String, preloadScriptPath: String, ipcPort: Int): Int {
        if (!libraryLoaded) return -10
        return nativeLaunchGame(gameDir, saveDir, preloadScriptPath, ipcPort)
    }

    private external fun nativeIsCoreAvailable(): Boolean
    private external fun nativeLaunchGame(
        gameDir: String,
        saveDir: String,
        preloadScriptPath: String,
        ipcPort: Int
    ): Int
}
