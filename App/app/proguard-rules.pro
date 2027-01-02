# ProGuard rules for RADD Stream

# Keep Retrofit service interfaces
-keep interface com.raddstream.app.network.** { *; }

# Keep data models (Gson serialization)
-keep class com.raddstream.app.network.models.** { *; }

# Hilt
-keep class * extends dagger.hilt.android.internal.managers.ApplicationComponentManager { *; }

# ExoPlayer / Media3
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# NextLib FFmpeg decoder (library bump 2026-11-23): FfmpegLibrary is
# reached by reflection from FfmpegSupport (Class.forName), so R8 cannot
# trace that reference — keep the decoder package, or a release build
# silently loses the software decoder (debug builds do not minify, so
# this only bites releases). The renderer itself is referenced directly
# by NextRenderersFactory and survives without this rule; the keep is
# for the reflection-loaded library class and its JNI bridge.
-keep class io.github.anilbeesetti.nextlib.media3ext.** { *; }
-dontwarn io.github.anilbeesetti.nextlib.media3ext.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Retrofit
-keepattributes Signature
-keepattributes Exceptions
-keep class retrofit2.** { *; }

# APP-13 (review B-2): the diagnostics implementation lives in the debug
# source set and is never compiled into a release build, so R8 has nothing
# to strip — source-set exclusion is the mechanism, and this is belt and
# braces so a future reference warns instead of breaking the release build.
-dontwarn com.raddstream.app.diagnostics.debug.**

# Gson models outside network.models (e.g. PlaybackBeacon,
# DownloadMetadataSnapshot): field names are the wire contract, R8
# renaming them silently breaks serialization in release only.
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Download prepare/mint persistence: these types cross Gson
# encode/decode boundaries (recipe plan JSON in the download row,
# the row ledger itself, metadata snapshot, playback beacon) and
# carry NO @SerializedName on most fields, so the Kotlin field
# name IS the stored key. R8 renaming any of them breaks the
# release download path while debug (unminified) keeps working.
# Keep class + member names exactly; CI release-arm64 verifies
# this against mapping.txt so a future rule edit cannot regress.
-keep class com.raddstream.app.player.recipe.RecipePlan { *; }
-keep class com.raddstream.app.data.downloads.DeviceDownloadEntity { *; }
-keep class com.raddstream.app.player.Coverage { *; }
-keep class com.raddstream.app.player.EpisodeCoverage { *; }
-keep class com.raddstream.app.player.OffsetReport { *; }
-keep class com.raddstream.app.data.downloads.DownloadMetadataSnapshot { *; }
-keep class com.raddstream.app.data.PlaybackBeacon { *; }
-keep class com.raddstream.app.viewmodel.CachedHomePayload { *; }
-keep class com.raddstream.app.viewmodel.CachedHomeSection { *; }
-keep class com.raddstream.app.viewmodel.LiveTvCache$CachedList { *; }
# HomePacketMeta is Gson-persisted to disk (packet meta file) with no
# @SerializedName: without this keep, every app update whose R8 mapping
# changes makes the stored meta unreadable (defaults/garbage), so the
# home packet is discarded and re-downloaded after each update.
-keep class com.raddstream.app.data.HomePacketMeta { *; }

# Enum constants ride Gson by name (download state in the ledger,
# recipe error class in reports): keep values()/valueOf and the
# constant names themselves.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
# Gson generic signatures / TypeToken
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-dontwarn com.google.gson.**

# HiltWorker (CacheSweepWorker): instantiated by WorkManager via
# generated factory + class name; keep worker constructors.
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
