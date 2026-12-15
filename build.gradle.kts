plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 compiles Kotlin itself; the Compose compiler plugin's version also sets the Kotlin version.
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("io.github.takahirom.roborazzi") version "1.82.0" apply false
}
