rootProject.name = "devuz"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

plugins {
    // Daemon JVM'i (JDK 21) gerekirse otomatik bulup indirir
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
        // JitPack yalnız GitHub'dan derlenen kütüphaneler (com.github.*) için sorulur; başka grupların
        // adı JitPack'e gitmez (hem hız hem tedarik zinciri: yanlışlıkla oradan paket çözülmez)
        maven("https://jitpack.io") {
            content { includeGroupByRegex("""com\.github\..*""") }
        }
    }
}

include(":shared", ":core", ":cli", ":app")

val hasAndroidSdk = sequenceOf(
    System.getenv("ANDROID_HOME"),
    System.getenv("ANDROID_SDK_ROOT"),
    System.getenv("LOCALAPPDATA")?.let { "$it/Android/Sdk" },
    System.getProperty("user.home")?.let { "$it/Library/Android/sdk" },
    System.getProperty("user.home")?.let { "$it/Android/Sdk" },
).any { !it.isNullOrBlank() && java.io.File(it).isDirectory } ||
    java.io.File(rootDir, "local.properties").takeIf { it.isFile }?.readText()?.contains("sdk.dir=") == true ||
    providers.gradleProperty("includeTv").orNull == "true"

if (hasAndroidSdk) {
    include(":tv")
}
