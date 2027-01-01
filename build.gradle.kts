// Root Gradle entry point for AI Studio Android previews.
// Mirrors App/build.gradle.kts so the existing App/ layout and GitHub Actions CI stay intact.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose)      apply false
    alias(libs.plugins.hilt)                apply false
    alias(libs.plugins.legacy.kapt)         apply false
    alias(libs.plugins.google.services)     apply false
    alias(libs.plugins.crashlytics)         apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
}

// Mirror the debug APK into app/build/outputs/apk/debug/ so the preview emulator finds it.
val copyDebugApkToRoot = tasks.register<Copy>("copyDebugApkToRoot") {
    from(project(":app").layout.buildDirectory.dir("outputs/apk/debug"))
    include("*.apk")
    into(layout.projectDirectory.dir("app/build/outputs/apk/debug"))
}

project(":app") {
    afterEvaluate {
        tasks.matching { it.name == "assembleDebug" }.configureEach {
            finalizedBy(copyDebugApkToRoot)
        }
    }
}
