# Keep kotlinx.serialization serializers & models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.thormcp.app.**$$serializer { *; }
-keepclassmembers class com.thormcp.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.thormcp.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room entities/DB
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep Ktor & MCP SDK reflection / SLF4J
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-dontwarn io.modelcontextprotocol.**
-keep class io.modelcontextprotocol.** { *; }
