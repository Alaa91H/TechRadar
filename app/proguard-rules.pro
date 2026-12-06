# Keep serialized domain models used for stored payloads.
-keep class com.techradar.core.model.** { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class com.techradar.** {
    *** Companion;
}
-keepclasseswithmembers class com.techradar.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.techradar.**$$serializer { *; }
