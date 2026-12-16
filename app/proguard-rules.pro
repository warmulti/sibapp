# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.sibvpn.app.data.model.**$$serializer { *; }
-keepclassmembers class com.sibvpn.app.data.model.** {
    *** Companion;
}

# Keep WireGuard & optional sing-box / OpenVPN native JNI classes
-keep class com.wireguard.** { *; }
-keep class io.nekohasekai.libbox.** { *; }
-keep class de.blinkt.openvpn.** { *; }
