package com.thor.romvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.thor.romvault.data.DownloadEntity
import com.thor.romvault.data.DownloadStatus
import com.thor.romvault.data.Platforms
import com.thor.romvault.util.formatSize

val Accent = Color(0xFFFF5A36)
val AccentSoft = Color(0xFF3A2320)
val AccentSoftLight = Color(0xFFFFB199)
val Ok = Color(0xFF3DDC97)
val Warn = Color(0xFFFFC145)
val Bg = Color(0xFF0F1117)
val Panel = Color(0xFF181B24)
val PanelHi = Color(0xFF232836)
val Muted = Color(0xFF8A91A6)

private val colors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    secondary = Ok,
    background = Bg,
    surface = Panel,
    surfaceVariant = PanelHi,
    onSurface = Color(0xFFE9ECF3),
    onSurfaceVariant = Muted,
    error = Color(0xFFFF6B6B),
)

@Composable
fun RomVaultTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

/** Anneau de focus bien visible pour la navigation à la manette. À placer avant clickable. */
fun Modifier.focusRing(shape: Shape = RoundedCornerShape(12.dp)): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this
        .onFocusChanged { focused = it.isFocused }
        .border(3.dp, if (focused) Accent else Color.Transparent, shape)
}

/** Bouton plat focalisable (manette + tactile). */
@Composable
fun PadAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        !enabled -> PanelHi.copy(alpha = 0.4f)
        focused -> Accent
        primary -> AccentSoft
        else -> PanelHi
    }
    Row(
        modifier
            .clip(shape)
            .onFocusChanged { focused = it.isFocused }
            .background(bg, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
        Text(text, color = if (enabled) Color.White else Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

/**
 * Jaquette : essaie [urls] dans l'ordre (manifeste puis libretro), avec un repli lisible
 * quand aucune image n'est disponible.
 */
@Composable
fun Cover(urls: List<String>, title: String, platform: String, modifier: Modifier = Modifier, small: Boolean = false) {
    val fallback: @Composable () -> Unit = if (small) {
        {
            Box(Modifier.fillMaxSize().background(PanelHi), contentAlignment = Alignment.Center) {
                Text(platform.uppercase(), color = Accent, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1)
            }
        }
    } else {
        {
            Box(
                Modifier.fillMaxSize().background(PanelHi).padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        Platforms.label(platform), color = Accent, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        title, color = Color.White, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
    var index by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(index)
    if (url == null) {
        Box(modifier) { fallback() }
    } else {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = modifier,
            loading = { fallback() },
            error = { fallback() },
            onError = { index++ },
        )
    }
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.background(color, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold,
    )
}

fun statusLabel(d: DownloadEntity): String = when (d.status) {
    DownloadStatus.QUEUED -> if (d.error != null) "En attente (réessai)" else "En file"
    DownloadStatus.DOWNLOADING -> "Téléchargement"
    DownloadStatus.VERIFYING -> "Vérification SHA-1"
    DownloadStatus.EXTRACTING -> "Installation"
    DownloadStatus.PAUSED -> "En pause"
    DownloadStatus.COMPLETED -> "Installé"
    DownloadStatus.FAILED -> "Échec"
    DownloadStatus.CANCELLED -> "Annulé"
}

fun statusColor(s: DownloadStatus): Color = when (s) {
    DownloadStatus.COMPLETED -> Ok
    DownloadStatus.FAILED -> Color(0xFFFF6B6B)
    DownloadStatus.PAUSED, DownloadStatus.CANCELLED -> Muted
    else -> Warn
}

/** Avancement 0..1 tenant compte de la phase en cours. */
fun progressOf(d: DownloadEntity): Float? = when (d.status) {
    DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED, DownloadStatus.QUEUED ->
        if (d.totalBytes > 0) (d.downloadedBytes.toFloat() / d.totalBytes).coerceIn(0f, 1f) else null
    DownloadStatus.VERIFYING, DownloadStatus.EXTRACTING -> d.phaseProgress.coerceIn(0f, 1f)
    DownloadStatus.COMPLETED -> 1f
    else -> null
}

/** "45 s", "1 min 20 s", "2 h 05 min". */
fun formatEta(seconds: Long): String = when {
    seconds < 60 -> "$seconds s"
    seconds < 3600 -> "${seconds / 60} min ${"%02d".format(seconds % 60)} s"
    else -> "${seconds / 3600} h ${"%02d".format((seconds % 3600) / 60)} min"
}

/** [speed] : débit en octets/s (0 si inconnu). */
@Composable
fun DownloadProgress(d: DownloadEntity, modifier: Modifier = Modifier, speed: Long = 0) {
    Column(modifier) {
        val p = progressOf(d)
        if (p != null) {
            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = statusColor(d.status), trackColor = PanelHi)
        } else if (d.status.isActive) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = statusColor(d.status), trackColor = PanelHi)
        }
        val sizeText = when (d.status) {
            DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED, DownloadStatus.QUEUED ->
                "${formatSize(d.downloadedBytes)} / ${formatSize(d.totalBytes)}"
            else -> formatSize(d.totalBytes)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(statusLabel(d), color = statusColor(d.status), fontSize = 12.sp)
            if (d.status == DownloadStatus.DOWNLOADING && speed > 0) {
                val remaining = (d.totalBytes - d.downloadedBytes).coerceAtLeast(0)
                val eta = if (d.totalBytes > 0) " · reste ${formatEta(remaining / speed)}" else ""
                Text("${formatSize(speed)}/s$eta", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            Text(sizeText, color = Muted, fontSize = 12.sp)
        }
        d.error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

/**
 * Recherche compatible manette. Au repos, c'est un **bouton** : le D-pad le traverse sans jamais
 * entrer dans un champ texte (sinon le clavier — ou la barre Gboard affichée avec une manette —
 * capte les touches). A (ou un tap) passe en saisie ; Rechercher, Bas ou Retour en ressortent.
 */
@Composable
fun PadSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onExitDown: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Rechercher…",
    onFocusChange: (Boolean) -> Unit = {},
) {
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    var returnToButton by remember { mutableStateOf(false) }

    fun stopEditing(toGrid: Boolean) {
        keyboard?.hide()
        editing = false
        onFocusChange(false)
        if (toGrid) onExitDown() else returnToButton = true
    }

    if (!editing) {
        LaunchedEffect(returnToButton) {
            if (returnToButton) {
                withFrameNanos { }
                runCatching { buttonFocus.requestFocus() }
                returnToButton = false
            }
        }
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier
                    .weight(1f)
                    .focusRequester(buttonFocus)
                    .onFocusChanged { focused = it.isFocused }
                    .clip(shape)
                    .background(if (focused) Accent else PanelHi, shape)
                    .clickable { editing = true; onFocusChange(true) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.Search, null, tint = Color.White)
                Text(
                    query.ifEmpty { placeholder },
                    color = if (query.isEmpty() && !focused) Muted else Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (query.isNotEmpty()) PadAction("Effacer", { onQueryChange("") }, icon = Icons.Default.Close)
        }
    } else {
        var value by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { fieldFocus.requestFocus() }
            keyboard?.show()
        }
        OutlinedTextField(
            value = value,
            onValueChange = { value = it; if (it.text != query) onQueryChange(it.text) },
            singleLine = true,
            placeholder = { Text(placeholder) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { stopEditing(toGrid = true) }),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent),
            modifier = modifier
                .focusRequester(fieldFocus)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> { stopEditing(toGrid = true); true }
                        Key.DirectionUp, Key.Back, Key.Escape -> { stopEditing(toGrid = false); true }
                        else -> false
                    }
                },
        )
    }
}

/** « 4,5 » avec une décimale, à la française. */
fun formatRating(r: Float): String = String.format(java.util.Locale.FRANCE, "%.1f", r)

/** Pastille ★ note, en bas à droite d'une jaquette. */
@Composable
fun RatingBadge(rating: Float?, modifier: Modifier = Modifier) {
    if (rating == null) return
    Text(
        "★ ${formatRating(rating)}",
        modifier.background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = Warn, fontSize = 12.sp, fontWeight = FontWeight.Bold,
    )
}

/** Légende des boutons manette. */
@Composable
fun PadHints(hints: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        hints.forEach { (key, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    key, Modifier.background(PanelHi, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
                    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                )
                Text(" $label", color = Muted, fontSize = 12.sp)
            }
        }
    }
}
