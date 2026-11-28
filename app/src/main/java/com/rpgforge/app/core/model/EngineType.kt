package com.rpgforge.app.core.model

enum class EngineType(
    val shortLabel: String,
    val displayName: String,
    val coreName: String,
    val requiresRtp: Boolean
) {
    RMMZ("MZ", "RPG Maker MZ", "WebRuntime", false),
    RMMV("MV", "RPG Maker MV", "WebRuntime", false),
    RMVXA("VX Ace", "RPG Maker VX Ace", "mkxp-z", true),
    RMVX("VX", "RPG Maker VX", "mkxp-z", true),
    RMXP("XP", "RPG Maker XP", "mkxp-z", true),
    RM2003("2003", "RPG Maker 2003", "EasyRPG", true),
    RM2000("2000", "RPG Maker 2000", "EasyRPG", true),
    RENPY_8("RP8", "Ren'Py 8 (Py3)", "Ren'Py 8 Plugin", false),
    RENPY_7("RP7", "Ren'Py 7 (Py2)", "Ren'Py 7 Plugin", false);

    val isWebEngine: Boolean get() = this == RMMZ || this == RMMV
    val isRgssEngine: Boolean get() = this == RMXP || this == RMVX || this == RMVXA
    val isEasyRpgEngine: Boolean get() = this == RM2000 || this == RM2003
    val isRenpyEngine: Boolean get() = this == RENPY_8 || this == RENPY_7
}
