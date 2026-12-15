package io.github.giulioromualdi.hephaestus.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.giulioromualdi.hephaestus.HephaestusViewModel
import io.github.giulioromualdi.hephaestus.R
import io.github.giulioromualdi.hephaestus.data.Site
import io.github.giulioromualdi.hephaestus.data.extractApiKey

private fun clipboardText(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(context)?.toString()

/** Removes [key] from the clipboard so it does not linger for other apps. */
private fun forgetClipboardKey(context: Context, key: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    if (extractApiKey(clipboardText(context)) != key) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip()
    else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
}

@Composable
internal fun LoginScreen(m: HephaestusViewModel) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") } // Deliberately excluded from saved instance state.
    var custom by rememberSaveable { mutableStateOf(false) }
    var api by rememberSaveable { mutableStateOf("") }
    var web by rememberSaveable { mutableStateOf("") }
    var keep by rememberSaveable { mutableStateOf(true) }
    var manual by rememberSaveable { mutableStateOf(false) }
    // Set when the user went to the W&B key page; the clipboard is read only after that.
    var awaitingKey by rememberSaveable { mutableStateOf(false) }
    var copied by remember { mutableStateOf<String?>(null) }
    var usedCopied by remember { mutableStateOf<String?>(null) }
    val targetSite = if (custom) runCatching { Site.parse(api, web) }.getOrNull() else Site.cloud
    val browserBase = if (custom) runCatching { Site.parse(web, web) }.getOrNull() else Site.cloud

    // Android only lets the focused window read the clipboard, and focus comes back after onResume:
    // read it when the window regains focus after the user left for the W&B page.
    val focused = LocalWindowInfo.current.isWindowFocused
    var away by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(focused, awaitingKey) {
        if (!awaitingKey) return@LaunchedEffect
        if (!focused) away = true
        else if (away) {
            away = false
            copied = extractApiKey(clipboardText(ctx))
        }
    }
    // Leaving the login screen after using a copied key means the sign-in succeeded.
    DisposableEffect(Unit) {
        onDispose { usedCopied?.let { if (m.account != null) forgetClipboardKey(ctx, it) } }
    }

    fun signIn(value: String) {
        val site = targetSite ?: return
        m.connect(site.api.toString(), site.web.toString(), extractApiKey(value) ?: value.trim(), keep)
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_hephaestus_logo), null, Modifier.size(112.dp).padding(top = 8.dp))
        Text("Hephaestus", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text(
            "Your machine learning runs, always in sight.",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Feature("📈", "Live charts")
            Feature("🎬", "Videos")
            Feature("📜", "Logs")
        }
        Spacer(Modifier.height(4.dp))
        m.authError?.let { error ->
            ErrorLine(error)
            if (m.hasSavedSession) Button(onClick = m::resumeSaved, enabled = !m.busy) { Text("Retry with the saved sign-in") }
        }
        if (m.busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        val found = copied
        if (found != null) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🔑  API key found in the clipboard", style = MaterialTheme.typography.titleSmall)
                    Muted("${found.take(4)}••••${found.takeLast(4)}")
                    Button(
                        onClick = {
                            usedCopied = found
                            awaitingKey = false
                            signIn(found)
                        },
                        enabled = !m.busy && targetSite != null,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text("Sign in with the copied key") }
                }
            }
        }
        Button(
            onClick = {
                browserBase?.let {
                    awaitingKey = true
                    copied = null
                    openWeb(ctx, it.apiKeyPage())
                }
            },
            enabled = !m.busy && browserBase != null,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text("Sign in with W&B", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            if (awaitingKey && found == null)
                "On the W&B page, create or copy an API key, then come back here. If W&B shows a different page " +
                    "after you log in, come back and tap Sign in with W&B again."
            else "We'll open W&B in your browser. Copy your API key there and come back: that's it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = m::startDemo, enabled = !m.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Explore the demo, no account needed")
        }
        TextButton(onClick = { manual = !manual }) {
            Text(if (manual) "Hide advanced options" else "Advanced: self-hosted instance or manual key")
        }
        if (manual) {
            SoftCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ToggleRow("Dedicated or self-hosted instance", custom) { custom = it }
                    if (custom) {
                        OutlinedTextField(api, { api = it }, Modifier.fillMaxWidth(), label = { Text("API base URL (HTTPS)") }, singleLine = true, placeholder = { Text("https://api.example.com") })
                        OutlinedTextField(web, { web = it }, Modifier.fillMaxWidth(), label = { Text("Web app base URL (HTTPS)") }, singleLine = true, placeholder = { Text("https://wandb.example.com") })
                    } else Muted("W&B multi-tenant cloud · ${Site.cloud.api.host}")
                    ToggleRow("Remember on this device", keep) { keep = it }
                    OutlinedTextField(
                        key,
                        { key = it },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !m.busy,
                        label = { Text("W&B API key") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedButton(onClick = { signIn(key) }, enabled = key.isNotBlank() && !m.busy && targetSite != null, modifier = Modifier.fillMaxWidth()) {
                        Text("Sign in with this key")
                    }
                }
            }
        }
        if (m.hasSavedSession) TextButton(onClick = m::disconnect, enabled = !m.busy) { Text("Forget saved sign-in") }
        Text(
            "Independent open-source app, not affiliated with Weights & Biases or CoreWeave. " +
                "Your key stays on this device and only talks to your W&B server.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun Feature(emoji: String, label: String) =
    Row(
        Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
