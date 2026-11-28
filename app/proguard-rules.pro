-keep class com.rpgforge.app.engine.web.NwjsNodeBridge { *; }
-keepclassmembers class com.rpgforge.app.engine.web.NwjsNodeBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.rpgforge.app.engine.rgss.RgssNativeBridge { *; }
-keep class com.rpgforge.app.engine.easyrpg.EasyRpgNativeBridge { *; }
-keepattributes *Annotation*
