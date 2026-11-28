package com.rpgforge.app.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LiveCheatFlags(
    val godMode: Boolean = false,
    val infiniteMpTp: Boolean = false,
    val oneHitKill: Boolean = false,
    val noClip: Boolean = false,
    val noEncounters: Boolean = false,
    val forceSaveMenu: Boolean = false,
    val gameSpeed: Float = 1.0f
)

@Serializable
data class AudioControlState(
    val masterVolume: Float = 1.0f,
    val muted: Boolean = false,
    val bgmMuted: Boolean = false,
    val seMuted: Boolean = false
)

enum class ScreenRotationMode(val label: String, val subtitle: String) {
    AUTO("Auto Sensor", "Follows device orientation"),
    LANDSCAPE("Landscape", "Standard horizontal widescreen"),
    REVERSE_LANDSCAPE("Reverse Landscape", "Flipped horizontal orientation"),
    PORTRAIT("Portrait", "Vertical one-handed mode")
}

@Serializable
data class LiveActor(
    val id: Int,
    val name: String,
    val level: Int,
    val hp: Int,
    val maxHp: Int,
    val mp: Int,
    val maxMp: Int,
    val atk: Int,
    val def: Int,
    val mat: Int,
    val agi: Int
)

@Serializable
data class LiveSwitch(
    val id: Int,
    val name: String,
    val value: Boolean
)

@Serializable
data class LiveVariable(
    val id: Int,
    val name: String,
    val value: String,
    val locked: Boolean = false
)

@Serializable
data class LiveItem(
    val id: Int,
    val kind: String = "item",
    val name: String,
    val count: Int
)

@Serializable
data class LiveMapInfo(
    val id: Int,
    val name: String
)

@Serializable
data class LiveGameSnapshot(
    val ready: Boolean = false,
    val gold: Int = 0,
    val mapId: Int = 0,
    val playerX: Int = 0,
    val playerY: Int = 0,
    val actors: List<LiveActor> = emptyList(),
    val switches: List<LiveSwitch> = emptyList(),
    val variables: List<LiveVariable> = emptyList(),
    val items: List<LiveItem> = emptyList(),
    val maps: List<LiveMapInfo> = emptyList()
)

@Serializable
data class ScriptEvalResult(
    val ok: Boolean,
    val output: String
)
