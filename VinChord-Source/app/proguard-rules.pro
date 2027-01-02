# ==============================================================================
# VinChord R8 / ProGuard Rules (Android 16 / Play Store Release - Hardened)
# ==============================================================================

# Preserve exact JNI bridge class names & native method signatures
# (Oboe, ALAC, DSD, and USB Audio Transport - allows all other DSP/audio Kotlin code to be shrunk & obfuscated)
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.vinchord.player.audio.decoder.NativeAlacDecoder {
    native <methods>;
}
-keep class com.vinchord.player.audio.decoder.NativeDsdDecoder {
    native <methods>;
}
-keep class com.vinchord.player.audio.usb.NativeUsbAudioTransport {
    native <methods>;
}
-keep class com.vinchord.player.playback.NativeAudioEngine {
    native <methods>;
}

# Keep Room Database, Entities, FTS tables, and DAOs (leave repositories/helpers in data.local shrinkable)
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Database class * { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Fts4 class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# Keep manifest-declared PlaybackService & AppWidget/Broadcast components
# (Media3 AARs ship their own consumer ProGuard rules; service/widget internals remain shrinkable & obfuscated)
-keep class com.vinchord.player.playback.VinChordPlaybackService
-keep class * extends android.appwidget.AppWidgetProvider
-keep class * extends android.content.BroadcastReceiver
-dontwarn androidx.media3.**

# Keep Jetpack WindowManager foldable extensions
-keep class androidx.window.layout.** { *; }
-dontwarn androidx.window.**

# Keep Kotlin Metadata & Coroutines runtime safety
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn org.json.**
-dontwarn javax.annotation.**

# Keep ML Kit (language-id & translate) ComponentRegistrar constructors (required under AGP 9 / R8 full mode)
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}
-keep class com.google.mlkit.** { *; }
-keep class com.google.firebase.components.** { *; }
-dontwarn com.google.mlkit.**

# Strip ALL Logcat and console debug calls in release builds for zero runtime logging overhead
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static int println(...);
}
-assumenosideeffects class kotlin.io.ConsoleKt {
    public static void print(...);
    public static void println(...);
}

# Keep WorkManager OTA UpdateCheckWorker constructor for reflection instantiation under R8 full mode
-keep class com.vinchord.player.update.UpdateCheckWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep Google Cast OptionsProvider constructor for reflection instantiation under R8 full mode
-keep class com.vinchord.player.cast.VinChordCastOptionsProvider {
    public <init>();
}
-dontwarn com.google.android.gms.cast.**
