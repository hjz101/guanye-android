# Guanye Android R8 / ProGuard keep rules (Zero GMS)

# Keep Kotlin metadata & coroutines
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class kotlin.Metadata { *; }

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.novelreader.app.**$$serializer { *; }
-keepclassmembers class com.novelreader.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.novelreader.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room Database, DAOs, and Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.novelreader.app.core.model.GuanyeDatabase_Impl { *; }

# QuickJS-kt JNI bindings (native C callbacks reflectively invoke these classes/methods)
-keep class com.dokar.quickjs.** { *; }
-keepclassmembers class com.dokar.quickjs.** { *; }

# Jetpack Glance AppWidgets, TileServices, Media3 Foreground Service
-keep class com.novelreader.app.widget.** { *; }
-keep class com.novelreader.app.tile.** { *; }
-keep class com.novelreader.app.core.reader.tts.GuanyeAudioPlaybackService { *; }
-keep class androidx.glance.** { *; }

# Media3 ExoPlayer & MediaSessionService
-keep class androidx.media3.** { *; }

# OkHttp / Ktor / Jsoup / Coil optional platform hooks
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-dontwarn org.fusesource.jansi.**
-dontwarn com.google.re2j.**
-dontwarn javax.naming.**
-dontwarn java.lang.management.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
