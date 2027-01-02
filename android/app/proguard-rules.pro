# ProGuard / R8 keep rules for Personal Finance (release hardening)

# Preserve stack trace line numbers & annotations needed by Capacitor / Room reflection
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,Signature,InnerClasses,EnclosingMethod,Exceptions

# --- Capacitor Core & Custom Plugins ---
-keep public class * extends com.getcapacitor.Plugin
-keep @com.getcapacitor.annotation.CapacitorPlugin class * { *; }
-keepclassmembers class * extends com.getcapacitor.Plugin {
    @com.getcapacitor.PluginMethod public *;
    @com.getcapacitor.annotation.ActivityCallback *;
    @com.getcapacitor.annotation.PermissionCallback *;
    @android.webkit.JavascriptInterface public *;
}
-keep class com.getcapacitor.** { *; }
-keep class com.personalfinance.bridge.FinanceBridgePlugin { *; }
-keepclassmembers class com.personalfinance.app.MainActivity { *; }

# --- Room Database, Entities, DAOs & generated implementations ---
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.personalfinance.database.** { *; }
-keep class com.personalfinance.repositories.** { *; }
-keep class **_Impl { *; }
-dontwarn androidx.room.paging.**

# --- SQLCipher ---
-keep class net.zetetic.** { *; }
-keep class net.sqlcipher.** { *; }
-dontwarn net.zetetic.**
-dontwarn net.sqlcipher.**

# --- ML Kit Text Recognition (offline bundled) ---
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_bundled_common.** { *; }
-keep class com.google.android.libraries.vision.visionkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# --- AndroidX Biometric ---
-keep class androidx.biometric.** { *; }

# --- AndroidX WorkManager ---
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class androidx.work.** { *; }

# --- Local AI Engine (llamacpp-kotlin / Qwen3-1.7B GGUF) ---
-keep class io.github.ljcamargo.** { *; }
-keep class com.arm.** { *; }
-dontwarn io.github.ljcamargo.**
-keep class com.personalfinance.ai.** { *; }

# --- Android Notification Listener & BroadcastReceiver ---
-keep class com.personalfinance.notifications.BankNotificationListenerService { *; }
-keep class com.personalfinance.notifications.AssistedMovementReplyReceiver { *; }
-keep class com.personalfinance.integrations.receipt.ReceiptOcrProcessor { *; }

# --- Kotlin metadata & enums used in JSON/DB serialization ---
-keepclassmembers enum com.personalfinance.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn kotlin.Metadata
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
