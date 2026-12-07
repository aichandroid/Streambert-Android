# R8 / ProGuard hardening untuk Streambert Android (Task 20)

-keepattributes SourceFile,LineNumberTable,*Annotation*,InnerClasses,Signature
-renamesourcefileattribute SourceFile

# Kotlinx Serialization
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.streambert.android.**$$serializer { *; }
-keepclassmembers class com.streambert.android.** {
    *** Companion;
}
-keepclasseswithmembers class com.streambert.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# WebView JS Bridges
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Room Database & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.streambert.android.** { *; }

# WorkManager Workers (instantiated via reflection)
-keep public class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Media3 & Networking
-keep class com.streambert.android.feature.downloads.StreambertDownloadService
-dontwarn androidx.media3.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
