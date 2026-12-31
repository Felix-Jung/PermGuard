-keep class com.permguard.app.xposed.** { *; }
-keep class com.permguard.app.model.** { *; }
-keep class com.permguard.app.receiver.** { *; }
-dontwarn de.robv.android.xposed.**

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Kyant0 AndroidLiquidGlass (io.github.kyant0:backdrop) AGSL RuntimeShaders & Backdrop nodes
-keep class com.kyant.backdrop.** { *; }
-dontwarn com.kyant.backdrop.**
-keep,includedescriptorclasses class com.permguard.app.model.**$$serializer { *; }
-keepclassmembers class com.permguard.app.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.permguard.app.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.permguard.app.data.**$$serializer { *; }
-keepclassmembers class com.permguard.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.permguard.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.permguard.app.noir.**$$serializer { *; }
-keepclassmembers class com.permguard.app.noir.** {
    *** Companion;
}
-keepclasseswithmembers class com.permguard.app.noir.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers enum com.permguard.app.noir.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static final <fields>;
}

# Shizuku
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
