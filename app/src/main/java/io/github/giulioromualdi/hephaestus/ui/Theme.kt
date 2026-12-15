package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// The palette of the logo: blue, sunny yellow, coral and teal on warm cream (light) or navy (dark).
private val day =
    lightColorScheme(
        primary = Color(0xFF2F62D9),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE6FF),
        onPrimaryContainer = Color(0xFF0B2A66),
        secondary = Color(0xFF8A6100),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFE7A8),
        onSecondaryContainer = Color(0xFF3A2800),
        tertiary = Color(0xFFC2463D),
        tertiaryContainer = Color(0xFFFFDAD5),
        onTertiaryContainer = Color(0xFF410002),
        background = Color(0xFFFBF8F2),
        onBackground = Color(0xFF1F2A44),
        surface = Color(0xFFFBF8F2),
        onSurface = Color(0xFF1F2A44),
        surfaceVariant = Color(0xFFEDE8DE),
        onSurfaceVariant = Color(0xFF5A6275),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF7F3EB),
        surfaceContainer = Color(0xFFF3EEE4),
        surfaceContainerHigh = Color(0xFFEDE7DC),
        surfaceContainerHighest = Color(0xFFE7E1D5),
        outline = Color(0xFF8B8F9A),
        outlineVariant = Color(0xFFE0DACE),
    )

private val night =
    darkColorScheme(
        primary = Color(0xFF8AB4FF),
        onPrimary = Color(0xFF0B2A66),
        primaryContainer = Color(0xFF23407F),
        onPrimaryContainer = Color(0xFFDCE6FF),
        secondary = Color(0xFFFFC94D),
        onSecondary = Color(0xFF3A2800),
        secondaryContainer = Color(0xFF574000),
        onSecondaryContainer = Color(0xFFFFE7A8),
        tertiary = Color(0xFFFF8A80),
        tertiaryContainer = Color(0xFF6B1E19),
        onTertiaryContainer = Color(0xFFFFDAD5),
        background = Color(0xFF0F1424),
        onBackground = Color(0xFFE6E9F2),
        surface = Color(0xFF0F1424),
        onSurface = Color(0xFFE6E9F2),
        surfaceVariant = Color(0xFF242C42),
        onSurfaceVariant = Color(0xFFB7BED0),
        surfaceContainerLowest = Color(0xFF0B0F1C),
        surfaceContainerLow = Color(0xFF141A2B),
        surfaceContainer = Color(0xFF181F32),
        surfaceContainerHigh = Color(0xFF1F2639),
        surfaceContainerHighest = Color(0xFF262E43),
        outline = Color(0xFF6B7387),
        outlineVariant = Color(0xFF2E364C),
    )

private val shapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

private val typography =
    Typography().run {
        copy(
            headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
            titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        )
    }

@Composable
fun HephaestusTheme(content: @Composable () -> Unit) =
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) night else day,
        shapes = shapes,
        typography = typography,
        content = content,
    )

/** Run colors, assigned in the order runs are first seen; readable on both themes. */
val runPalette =
    listOf(
        Color(0xFF3D7EF0),
        Color(0xFFF2A516),
        Color(0xFFE5534B),
        Color(0xFF2BB39B),
        Color(0xFF9A6BE0),
        Color(0xFF27B3C6),
        Color(0xFFE56FB0),
        Color(0xFF8FB339),
        Color(0xFFC0773F),
        Color(0xFF7584AD),
        Color(0xFFD4B21F),
        Color(0xFF1E9C8F),
    )

fun runColor(index: Int) = runPalette[index.mod(runPalette.size)]

/** A stable, friendly color for a name (project avatars). */
fun nameColor(name: String) = runPalette[(name.hashCode() and 0x7fffffff) % runPalette.size]

fun stateColor(state: String): Color =
    when (state.lowercase()) {
        "running", "pending" -> Color(0xFF2BB39B)
        "finished" -> Color(0xFF3D7EF0)
        "crashed", "failed" -> Color(0xFFE5534B)
        "killed", "preempted", "preempting" -> Color(0xFFF2A516)
        else -> Color(0xFF8A93A8)
    }
