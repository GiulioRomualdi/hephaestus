import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

/**
 * The version comes from the newest git tag: on tag v1.4.2 the build is versionName 1.4.2 and
 * versionCode 10402, later commits read 1.4.2-3-g1a2b3c4. Without tags (or git) it is 0.0.0.
 */
val gitVersion =
    runCatching {
        providers.exec {
            commandLine("git", "describe", "--tags", "--match", "v[0-9]*.[0-9]*.[0-9]*")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().removePrefix("v")
    }.getOrNull().orEmpty().ifEmpty { "0.0.0" }
val (major, minor, patch) = Regex("""^(\d+)\.(\d+)\.(\d+)""").find(gitVersion)!!.destructured.toList().map(String::toInt)
require(minor < 100 && patch < 100) { "Minor and patch versions must stay below 100 (got $gitVersion)" }

/** Release signing comes from an untracked keystore.properties (see README). */
val signing =
    Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) file.inputStream().use(::load)
    }

android {
    namespace = "io.github.giulioromualdi.hephaestus"
    // Current libraries need API 37.1+ to compile; targetSdk (runtime behavior) stays at 36.
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "io.github.giulioromualdi.hephaestus"
        minSdk = 26
        targetSdk = 36
        versionCode = maxOf(1, major * 10_000 + minor * 100 + patch)
        versionName = gitVersion
    }
    signingConfigs {
        if (signing.containsKey("storeFile"))
            create("release") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin") }
    dependenciesInfo {
        // No signed dependency metadata, so APKs stay reproducible.
        includeInApk = false
        includeInBundle = false
    }
}

// ScreenshotTest compares the demo screens with the images in src/test/screenshots (see its KDoc).
roborazzi { outputDir.set(file("src/test/screenshots")) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.browser:browser:1.10.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
    implementation("io.coil-kt.coil3:coil-gif:3.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.82.0")
    testImplementation("org.json:json:20261213")
    testImplementation("com.squareup.okhttp3:mockwebserver:5.5.1")
}
