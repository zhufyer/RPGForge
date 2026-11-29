package com.rpgforge.app.core.model

import com.rpgforge.app.core.storage.EngineModuleId

enum class EngineType(
    val shortLabel: String,
    val displayName: String,
    val coreName: String,
    val requiresRtp: Boolean
) {
    RMMZ("MZ", "RPG Maker MZ", "rpgmaker-rf01.5", false),
    RMMV("MV", "RPG Maker MV", "rpgmaker-rf01.5", false),
    RMVXA("VX Ace", "RPG Maker VX Ace", "rpgmaker-rf01.5", true),
    RMVX("VX", "RPG Maker VX", "rpgmaker-rf01.5", true),
    RMXP("XP", "RPG Maker XP", "rpgmaker-rf01.5", true),
    RM2003("2003", "RPG Maker 2003", "rpgmaker-rf01.5", true),
    RM2000("2000", "RPG Maker 2000", "rpgmaker-rf01.5", true),
    RENPY_8("Ren'Py 8", "Ren'Py 8 (Py3)", "renpy8-rf01.1", false),
    RENPY_7("Ren'Py 7", "Ren'Py 7 (Py2)", "renpy7-rf0.1.1", false),
    GODOT_4("Godot 4", "Godot 4 (4.5)", "godot4-rf01.0", false),
    GODOT_3("Godot 3", "Godot 3 (3.6)", "godot3-rf01.0", false);

    val isWebEngine: Boolean get() = this == RMMZ || this == RMMV
    val isRgssEngine: Boolean get() = this == RMXP || this == RMVX || this == RMVXA
    val isEasyRpgEngine: Boolean get() = this == RM2000 || this == RM2003
    val isRenpyEngine: Boolean get() = this == RENPY_8 || this == RENPY_7
    val isGodotEngine: Boolean get() = this == GODOT_4 || this == GODOT_3

    val requiredModule: EngineModuleId
        get() = when (this) {
            RENPY_8 -> EngineModuleId.RENPY_8
            RENPY_7 -> EngineModuleId.RENPY_7
            GODOT_4 -> EngineModuleId.GODOT_4
            GODOT_3 -> EngineModuleId.GODOT_3
            else -> EngineModuleId.RPGMAKER
        }
}
