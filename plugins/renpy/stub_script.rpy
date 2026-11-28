define config.name = "RPGForge Ren'Py Core"
define config.screen_width = 1280
define config.screen_height = 720
define config.has_sound = False
define config.has_music = False
define config.has_voice = False

screen rpgforge_plugin_ready():
    add Solid("#000000")
    frame:
        background Solid("#0F0F16")
        xalign 0.5
        yalign 0.5
        xsize 980
        padding (44, 40)
        vbox:
            spacing 18
            text "RPGForge Ren'Py Runtime Plugin Ready" size 40 color "#D0BCFF" bold True
            text "This companion plugin provides the native SDL2 + Python Ren'Py engine for RPGForge." size 24 color "#E6E1E5"
            text "Open RPGForge, scan or add your Ren'Py 7.x or 8.x game folder, and tap Play to launch it directly here." size 22 color "#CAC4D0"
            null height 14
            textbutton "Close":
                action Quit(confirm=False)
                text_size 24
                text_color "#381E72"
                background Solid("#D0BCFF")
                padding (28, 12)

label main_menu:
    return

label start:
    call screen rpgforge_plugin_ready
    return
