# Keep line numbers and obfuscated source file names for crash stack trace readability.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve kotlinx.serialization metadata, generated serializers, and @Serializable models.
-keepattributes *Annotation*,InnerClasses,Signature
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep generated serializers and companion accessors for app data models (cn.lianji.*).
-keep,includedescriptorclasses class cn.lianji.**$$serializer { *; }
-keepclassmembers class cn.lianji.** {
    *** Companion;
}
-keepclasseswithmembers class cn.lianji.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers enum cn.lianji.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve Compose & Android framework annotations cleanly under R8 full mode.
-dontwarn kotlin.Metadata
