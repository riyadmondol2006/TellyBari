# kotlinx.serialization: keep generated serializers for @Serializable classes (settings, backups, nav routes).
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.riyadm.tellybari.** {
    *** Companion;
}
-keepclasseswithmembers class com.riyadm.tellybari.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.riyadm.tellybari.**$$serializer { *; }

# OkHttp / Okio platform probes
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
