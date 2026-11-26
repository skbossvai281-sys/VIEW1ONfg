# VIEW1ON ProGuard / R8 Release Optimization & Keep Rules

# Preserve source line numbers in obfuscated crash stack traces without leaking original file names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Firestore & Realtime Database reflection-mapped POJOs and lifecycle/vault models
-keep class com.example.data.model.** { *; }
-keep class com.example.control.** { *; }
-keep class com.example.ui.navigation.** { *; }

# Keep @Serializable navigation route keys & kotlinx.serialization metadata
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}

# Moshi & Retrofit interfaces / generated adapters
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
    @com.squareup.moshi.JsonClass *;
}
-keep interface * extends retrofit2.Call
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Firebase Auth / Firestore / App Check / Credential Manager
-keep class com.google.firebase.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
