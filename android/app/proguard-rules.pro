# Aero Gallery ProGuard / R8 Keep Rules

# UniFFI & JNA native bindings for rust/aero-gallery-core
-keep class com.sun.jna.** { *; }
-keep interface com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure { *; }
-keep class uniffi.** { *; }
-keep class io.github.krrish1411.aerogallery.bridge.** { *; }

# Biometrics (Phase 3 ready)
-keep class androidx.biometric.** { *; }

# Media3 / ExoPlayer (Phase 2 ready)
-keep class androidx.media3.** { *; }

# SQLCipher (Phase 3 ready)
-keep class net.zetetic.** { *; }
-keep class net.sqlcipher.** { *; }

# Room database generated classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# WorkManager & People add-on workers
-keep class androidx.work.** { *; }
-keep class io.github.krrish1411.aerogallery.data.people.** { *; }

# Keep Kotlin coroutines metadata
-dontwarn kotlinx.coroutines.**
-dontwarn java.awt.**
-dontwarn org.w3c.dom.**
