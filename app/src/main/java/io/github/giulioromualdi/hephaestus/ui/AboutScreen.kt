package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.giulioromualdi.hephaestus.BuildConfig
import io.github.giulioromualdi.hephaestus.R

private data class Library(val name: String, val owner: String, val license: String, val url: String)

private const val APACHE = "Apache License 2.0"

private val libraries =
    listOf(
        Library("AndroidX (Activity, Browser, Compose, Lifecycle, Material 3)", "The Android Open Source Project", APACHE, "https://developer.android.com/jetpack/androidx"),
        Library("AndroidX Media3 ExoPlayer", "The Android Open Source Project", APACHE, "https://github.com/androidx/media"),
        Library("Kotlin standard library and kotlinx.coroutines", "JetBrains s.r.o.", APACHE, "https://github.com/Kotlin/kotlinx.coroutines"),
        Library("OkHttp and Okio", "Square, Inc.", APACHE, "https://github.com/square/okhttp"),
        Library("Coil", "Coil Contributors", APACHE, "https://github.com/coil-kt/coil"),
    )

@Composable
internal fun AboutScreen() {
    val ctx = LocalContext.current
    var license by remember { mutableStateOf<String?>(null) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Heading("About Hephaestus")
            Muted("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        }
        item {
            Text(
                "Hephaestus is a mobile viewer for machine learning experiments tracked with Weights & Biases (wandb), now part of CoreWeave Forge. " +
                    "Named after Hephaestus, the Italian name of Hephaestus, the Greek god of the forge, " +
                    "it brings the runs coming out of your forge to your phone: " +
                    "workspaces with line plots, smoothing and zoom, videos and images, system metrics, console logs, files and artifacts."
            )
        }
        item {
            SectionTitle("Not an official app")
            Text(
                "Hephaestus is an independent open-source project. It is not affiliated with, sponsored or endorsed by " +
                    "Weights & Biases, Inc. or CoreWeave, Inc. \"Weights & Biases\", \"W&B\", \"wandb\" and \"CoreWeave Forge\" are trademarks of their " +
                    "respective owners and are used only to describe compatibility."
            )
        }
        item {
            SectionTitle("Privacy")
            Text(
                "Hephaestus has no servers, analytics, ads or trackers. Your API key and server addresses stay on this device, " +
                    "encrypted with a key held by the Android Keystore, and are sent only to the W&B server you sign in to. " +
                    "Media and files are downloaded directly from the storage links that server provides."
            )
        }
        item {
            SectionTitle("License")
            Text("Copyright 2026 Giulio Romualdi. Licensed under the MIT License. The libraries below are under the Apache License 2.0.")
        }
        item { SectionTitle("Open-source software") }
        items(libraries) { lib ->
            ListItem(
                headlineContent = { Text(lib.name) },
                supportingContent = { Muted("${lib.owner} · ${lib.license}") },
                modifier = Modifier.clickable { openWeb(ctx, lib.url) },
            )
        }
        item {
            OutlinedButton(onClick = {
                license = license?.let { null } ?: ctx.resources.openRawResource(R.raw.apache_license).bufferedReader().use { it.readText() }
            }) { Text(if (license == null) "Show Apache License 2.0" else "Hide license text") }
        }
        license?.let { text -> item { Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } }
    }
}
