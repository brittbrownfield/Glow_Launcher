# Glow Launcher release shrinking (R8).

# Settings and layout are stored as JSON via kotlinx.serialization: keep generated serializers.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers @kotlinx.serialization.Serializable class com.glowlauncher.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.glowlauncher.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.glowlauncher.**$$serializer { *; }
-keepclassmembers class com.glowlauncher.** {
    *** Companion;
}

# Keep model enums' names (stored as strings).
-keepclassmembers enum com.glowlauncher.** { *; }

# Readable crash traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
