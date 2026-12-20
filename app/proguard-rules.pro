# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in proguard-android-optimize.txt

# Keep Kotlin metadata and annotations required for Hilt, Room, and reflection
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Preserve line numbers in release stack traces while obscuring local filenames
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room v7 (entities incl. NotifiedEventEntity, DAOs, and generated database impl)
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**
-keep class tw.edu.irika.nttueclass.data.local.db.entity.** { *; }
-keep interface tw.edu.irika.nttueclass.data.local.db.dao.** { *; }

# WorkManager & Hilt Work (@HiltWorker / AssistedInject)
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.Worker { *; }
-keep class * extends androidx.work.CoroutineWorker { *; }
-keep class androidx.work.WorkerParameters { *; }
-keep class androidx.hilt.work.** { *; }
-keep @androidx.hilt.work.HiltWorker class * { *; }
-dontwarn androidx.hilt.work.**

# DataStore Preferences / Protobuf
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn androidx.datastore.preferences.protobuf.**

# kotlinx-collections-immutable
-keep class kotlinx.collections.immutable.** { *; }
-dontwarn kotlinx.collections.immutable.**

# Jsoup
-keep public class org.jsoup.** { public *; }

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# ZXing
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Tesseract4Android / Leptonica native JNI callbacks & pointer fields
# (tesseract4android AAR ships no consumer proguard.txt)
-keep class cz.adaptech.tesseract4android.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-dontwarn cz.adaptech.tesseract4android.**
-dontwarn com.googlecode.tesseract.android.**
-dontwarn com.googlecode.leptonica.android.**

# Google Play Billing 8.0 & Play Integrity
-keep class com.android.billingclient.api.** { *; }
-keep class com.android.vending.billing.** { *; }
-keep class com.google.android.play.core.** { *; }
-dontwarn com.google.android.play.core.**

# Pass Crypto & Data Models
-keep class tw.edu.irika.nttueclass.pass.crypto.** { *; }

# Notifications & Manifest BroadcastReceivers
-keep class tw.edu.irika.nttueclass.notification.NotificationHelper { *; }
-keep class tw.edu.irika.nttueclass.notification.BootCompletedReceiver { *; }
-keep class tw.edu.irika.nttueclass.notification.ClassReminderReceiver { *; }
