-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-keep public class * extends androidx.work.Worker { public <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep public class * extends android.service.wallpaper.WallpaperService
-keep public class * extends android.accessibilityservice.AccessibilityService
