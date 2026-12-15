package io.github.giulioromualdi.hephaestus.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.giulioromualdi.hephaestus.Listing
import okhttp3.HttpUrl

internal fun openWeb(context: Context, url: HttpUrl) = openWeb(context, url.toString())

internal fun openWeb(context: Context, url: String) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url.toUri())
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Install a web browser to open this link.", Toast.LENGTH_LONG).show()
    }
}

internal fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier, maxLines: Int = 2) =
    Text(
        text,
        modifier,
        style = if (text.length > 28) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )

@Composable
internal fun ErrorLine(text: String) =
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

@Composable
internal fun ToggleRow(text: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Switch(on, change)
    }
}

@Composable
internal fun Dot(color: Color, size: Int = 10, filled: Boolean = true) =
    Box(
        Modifier.size(size.dp)
            .then(if (filled) Modifier.background(color, CircleShape) else Modifier.border(2.dp, color, CircleShape))
    )

@Composable
internal fun StateBadge(state: String) {
    val color = stateColor(state)
    Row(
        Modifier.background(color.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(color, 7)
        Spacer(Modifier.width(5.dp))
        Text(state.ifBlank { "unknown" }, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )

@Composable
internal fun KeyValue(key: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Muted(key)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A compact (44 dp) rounded search box; Material's text fields are at least 56 dp tall. */
@Composable
internal fun SearchField(value: String, update: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        value,
        update,
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(colors.surfaceContainerHigh, RoundedCornerShape(50))
            .border(if (focused) 2.dp else 1.dp, if (focused) colors.primary else colors.outlineVariant, RoundedCornerShape(50)),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        interactionSource = interaction,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    ) { field ->
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (value.isNotEmpty())
                IconButton(onClick = {
                    update("")
                    focus.clearFocus()
                }) { Icon(Icons.Default.Clear, "Clear", Modifier.size(20.dp)) }
            else Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * Tabs whose pages also follow a sideways swipe; only the visible page is composed, so a page
 * loads its data when it is shown. Pass [pager] to change the page from outside.
 */
@Composable
internal fun SwipeTabs(names: List<String>, scrollable: Boolean = false, pager: PagerState = rememberPagerState { names.size }, page: @Composable (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    // Leaving a page closes its keyboard; a focused field would also keep the old page composed.
    LaunchedEffect(pager.currentPage) { focus.clearFocus() }
    val tabs: @Composable () -> Unit = {
        names.forEachIndexed { i, name ->
            Tab(selected = pager.currentPage == i, onClick = { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(name) })
        }
    }
    if (scrollable) PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage, edgePadding = 0.dp, tabs = tabs)
    else PrimaryTabRow(selectedTabIndex = pager.currentPage, tabs = tabs)
    HorizontalPager(pager, Modifier.fillMaxSize().padding(top = 8.dp), verticalAlignment = Alignment.Top, pageSpacing = 16.dp) { i ->
        Column(Modifier.fillMaxSize()) { page(i) }
    }
}

/** Footer of a paged list; requests the next page as soon as it scrolls into view. */
@Composable
internal fun <T> PageFooter(page: Listing<T>, empty: Boolean, emptyText: String, emptyEmoji: String = "🔭", load: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            page.busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
            page.error != null -> {
                ErrorLine(page.error)
                OutlinedButton(onClick = { load(page.failedMore) }) { Text("Retry") }
            }
            else -> {
                if (empty) EmptyState(emptyEmoji, "Nothing here yet", emptyText)
                if (page.next != null) {
                    LaunchedEffect(page.next) { load(true) }
                    OutlinedButton(onClick = { load(true) }) { Text("Load more") }
                }
            }
        }
    }
}

/**
 * Labels for runs shown together: names sharing a long prefix (common with sweeps and numbered
 * experiments) keep only what differs, e.g. "…lr3" and "…lr6".
 */
fun shortLabels(names: List<String>): List<String> {
    if (names.size < 2) return names
    var prefix = names.reduce { a, b -> a.commonPrefixWith(b) }
    if (names.any { it.length == prefix.length }) prefix = prefix.dropLast(1)
    val cut = prefix.indexOfLast { it in "_-/. " }
    if (cut < 7) return names
    return names.map { "…" + it.substring(cut + 1) }
}

/** Short labels for runs, keyed by run id. */
@Composable
internal fun rememberRunLabels(ids: List<String>, name: (String) -> String): Map<String, String> {
    val names = ids.map(name)
    return remember(ids, names) { ids.zip(shortLabels(names)).toMap() }
}

/** First letters of the first and last word, so similar long names still look different. */
internal fun initials(name: String): String {
    val words = name.split(Regex("[^A-Za-z0-9]+")).filter(String::isNotEmpty)
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> "${words.first().first()}${words.last().first()}".uppercase()
    }
}

@Composable
internal fun Avatar(name: String, size: Int = 44) {
    val color = nameColor(name)
    Box(
        Modifier.size(size.dp).background(color.copy(alpha = 0.18f), RoundedCornerShape(30)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials(name),
            color = color,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** A soft, filled card used for list rows and panels. */
@Composable
internal fun SoftCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null)
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = colors, border = border, content = content)
    else Card(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = colors, border = border, content = content)
}

@Composable
internal fun EmptyState(emoji: String, title: String, text: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(emoji, style = MaterialTheme.typography.displaySmall)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** A rounded pill with a count or short label. */
@Composable
internal fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primary) =
    Text(
        text,
        Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 2.dp),
        color = color,
        style = MaterialTheme.typography.labelMedium,
    )

/** Star toggle for favorite projects. */
@Composable
internal fun FavoriteButton(on: Boolean, name: String, toggle: () -> Unit) =
    IconButton(onClick = toggle) {
        Icon(
            Icons.Filled.Star,
            if (on) "Remove $name from favorites" else "Add $name to favorites",
            tint = if (on) Color(0xFFF2A516) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        )
    }
