package com.rpgforge.app.engine.easyrpg

object EasyRpgNativeBridge {
    private var libraryLoaded = false

    init {
        libraryLoaded = runCatching {
            System.loadLibrary("rpgforge_native")
            true
        }.getOrDefault(false)
    }

    fun isCoreAvailable(): Boolean = libraryLoaded && runCatching { nativeIsCoreAvailable() }.getOrDefault(false)
    fun setSwitch(id: Int, value: Boolean) { if (libraryLoaded) nativeSetSwitch(id, value) }
    fun setVariable(id: Int, value: Int) { if (libraryLoaded) nativeSetVariable(id, value) }
    fun setGold(gold: Int) { if (libraryLoaded) nativeSetGold(gold) }
    fun setSpeed(speed: Float) { if (libraryLoaded) nativeSetSpeed(speed) }

    private external fun nativeIsCoreAvailable(): Boolean
    private external fun nativeSetSwitch(switchId: Int, value: Boolean)
    private external fun nativeSetVariable(varId: Int, value: Int)
    private external fun nativeSetGold(gold: Int)
    private external fun nativeSetSpeed(speed: Float)
}
