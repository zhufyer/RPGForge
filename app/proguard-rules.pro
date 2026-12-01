-keep class com.rpgforge.app.engine.web.NwjsNodeBridge { *; }
-keepclassmembers class com.rpgforge.app.engine.web.NwjsNodeBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.rpgforge.app.engine.rgss.RgssNativeBridge { *; }
-keep class com.rpgforge.app.engine.easyrpg.EasyRpgNativeBridge { *; }
-keep class com.rpgforge.app.engine.shared.FrameGenEngine { *; }
-keep class com.rpgforge.app.engine.shared.NativeMemoryScanner { *; }

# Keep ALL JNI / SDL2 / RAPT / pyjnius classes intact in Release R8 builds!
-keep class org.libsdl.app.** { *; }
-keep class org.renpy.android.** { *; }
-keep class org.jnius.** { *; }
-keep class org.kamranzafar.jtar.** { *; }
-keep class com.rpgforge.app.engine.renpy.** { *; }
-dontwarn org.libsdl.app.**
-dontwarn org.renpy.android.**
-dontwarn org.jnius.**

-keepattributes *Annotation*
