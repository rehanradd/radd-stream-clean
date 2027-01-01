pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("App/gradle/libs.versions.toml"))
        }
    }
}

// Mirror the brand-driven project name from brand.properties while keeping
// the existing App/ folder layout and GitHub Actions CI workflows untouched.
val brandName = run {
    val file = File(settingsDir, "brand.properties")
    if (!file.exists()) return@run "radd-stream-app"
    val props = java.util.Properties()
    file.inputStream().use { props.load(it) }
    (props.getProperty("identity.name") ?: "").trim().lowercase().replace(' ', '-') + "-app"
}
rootProject.name = brandName.ifBlank { "radd-stream-app" }

include(":app", ":baselineprofile")
project(":app").projectDir = file("App/app")
project(":baselineprofile").projectDir = file("App/baselineprofile")
