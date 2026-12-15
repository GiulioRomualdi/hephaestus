package io.github.giulioromualdi.hephaestus

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.giulioromualdi.hephaestus.ui.HephaestusApp

class MainActivity : ComponentActivity() {
    private val model by viewModels<HephaestusViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent { HephaestusApp(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Opens W&B links shared to the app or tapped in other apps. */
    private fun handle(intent: Intent?) {
        val link =
            when (intent?.action) {
                Intent.ACTION_VIEW -> intent.dataString
                Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text -> Regex("https://\\S+").find(text)?.value }
                else -> null
            }
        if (!link.isNullOrBlank() && !model.openLink(link))
            Toast.makeText(this, model.linkError ?: "Hephaestus cannot open this link.", Toast.LENGTH_LONG).show()
    }
}
