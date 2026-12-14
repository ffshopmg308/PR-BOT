# R8 / ProGuard rules for PR Bot (minimal APK optimization)
-keepattributes SourceFile,LineNumberTable

# ML Kit Play Services Text Recognition
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Accessibility & Foreground Services
-keep class com.example.service.** { *; }

# Room entities & DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**
