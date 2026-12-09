plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersion = providers.gradleProperty("seyirVersion").get()
val releaseVersion = providers.gradleProperty("seyirReleaseVersion").orElse(appVersion).get()
val cleanNumericVersion = appVersion.substringBefore('-')
val versionParts = cleanNumericVersion.split('.').map { it.toIntOrNull() ?: 0 }
val computedVersionCode = (versionParts.getOrElse(0) { 1 } * 10_000) +
    (versionParts.getOrElse(1) { 0 } * 100) +
    versionParts.getOrElse(2) { 0 }

android {
    namespace = "devuz.tv"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.devuz.app"
        minSdk = 26
        targetSdk = 34
        versionCode = computedVersionCode
        versionName = releaseVersion
    }

    signingConfigs {
        val ksPath = System.getenv("ANDROID_KEYSTORE_PATH")?.takeIf { it.isNotBlank() && file(it).isFile }
        if (ksPath != null) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASS").orEmpty()
                keyAlias = System.getenv("ANDROID_KEY_ALIAS").orEmpty()
                keyPassword = System.getenv("ANDROID_KEY_PASS").orEmpty()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.all { test ->
            test.doFirst {
                test.systemProperties.remove("java.library.path")
                test.jvmArgumentProviders.removeAll { it.javaClass.name.contains("Library") || it.asArguments().any { a -> a.contains("java.library.path") } }
                test.jvmArgs = test.jvmArgs.filterNot { it.contains("java.library.path") }
            }
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module",
            )
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.nicehttp)
    implementation(libs.jsoup)
    implementation(libs.gson)
    implementation(libs.jspecify)
    implementation(libs.bouncycastle)
    implementation(libs.newpipe)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons)
    implementation(libs.androidx.tv.material)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.session)

    testImplementation(kotlin("test-junit"))
    testImplementation("junit:junit:4.13.2")
}
