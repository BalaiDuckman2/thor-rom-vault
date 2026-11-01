package com.thor.romvault.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thor.romvault.data.DownloadStatus
import com.thor.romvault.data.Platforms
import com.thor.romvault.util.formatSize

@Composable
fun CatalogScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val games by vm.catalog.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val platforms by vm.platforms.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val dual by vm.secondScreenActive.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val hidden by vm.hiddenByRegion.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val firstItem = remember { FocusRequester() }

    val chipState = rememberLazyListState()
    var searchFocused by remember { mutableStateOf(false) }
    val firstId = games.firstOrNull()?.game?.id

    // Filtre / tri changé (L1/R1, SELECT) : retour en haut et focus sur la 1re carte,
    // sauf pendant la saisie d'une recherche.
    LaunchedEffect(filter.platform, filter.sort, firstId) {
        // On ne vole le focus que si l'utilisateur n'est pas en train de taper une recherche.
        if (firstId == null || (searchFocused && filter.query.isNotEmpty())) return@LaunchedEffect
        gridState.scrollToItem(0)
        repeat(20) {
            withFrameNanos { }
            if (runCatching { firstItem.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    // Garde la puce de plateforme active visible.
    LaunchedEffect(filter.platform, platforms.size) {
        val idx = if (filter.platform == null) 0 else platforms.indexOfFirst { it.folder == filter.platform } + 1
        if (idx >= 0) chipState.animateScrollToItem(idx)
    }

    val sortMenu = rememberSortMenuState()
    LaunchedEffect(Unit) { vm.sortMenuRequests.collect { sortMenu.open = !sortMenu.open } }

    Box(modifier.fillMaxSize().sortMenuHost(sortMenu)) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PadSearchField(
                query = filter.query,
                onQueryChange = vm::setQuery,
                onExitDown = { runCatching { firstItem.requestFocus() } },
                onFocusChange = { searchFocused = it },
                modifier = Modifier.weight(1f),
            )
            SortSelectButton(sortMenu, filter.sort)
            PadAction(
                if (settings.euFrOnly) "Europe / FR" else "Toutes régions",
                { vm.setEuFrOnly(!settings.euFrOnly) },
                icon = Icons.Default.Public, primary = settings.euFrOnly,
            )
            if (selection.isNotEmpty()) {
                PadAction("Télécharger (${selection.size})", vm::downloadSelectionOrFocused, icon = Icons.Default.Download, primary = true)
                PadAction("Désélect.", vm::clearSelection)
            } else {
                PadAction("Tout sélect.", vm::selectAllVisible)
            }
        }

        LazyRow(
            state = chipState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 6.dp),
        ) {
            item { PlatformChip("Toutes (${platforms.sumOf { it.count }})", filter.platform == null) { vm.setPlatform(null) } }
            items(platforms, key = { it.folder }) { p ->
                PlatformChip("${p.label} (${p.count})", filter.platform == p.folder) { vm.setPlatform(p.folder) }
            }
        }

        // Tri par note sans aucune note disponible : on propose de télécharger la base.
        if ((filter.sort == SortMode.RATING || filter.sort == SortMode.POPULARITY) && games.isNotEmpty() && games.none { it.rating != null }) {
            RatingsBanner(vm, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        if (games.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        platforms.isEmpty() && hidden > 0 -> "$hidden jeu(x) masqué(s) par le filtre Europe / FR."
                        platforms.isEmpty() -> "Catalogue vide : ajoutez ou rafraîchissez une source dans l'onglet Sources."
                        else -> "Aucun résultat."
                    },
                    color = Muted,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                state = gridState,
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(games, key = { _, it -> it.game.id }) { idx, g ->
                    GameCard(
                        g = g,
                        selected = g.game.id in selection,
                        modifier = if (idx == 0) Modifier.focusRequester(firstItem) else Modifier,
                        onFocus = { vm.setFocused(g) },
                        onClick = {
                            if (dual || selection.isNotEmpty()) vm.toggleSelection(g.game.id) else vm.openDetail(g)
                        },
                        onLongClick = { vm.toggleSelection(g.game.id) },
                    )
                }
            }
        }
        PadHints(
            listOf(
                "A" to if (dual) "Sélection" else "Détails", "X" to "Sélection", "Y" to "Télécharger",
                "L1/R1" to "Plateforme", "SELECT" to "Tri", "START" to "File",
            ),
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
    SortMenuOverlay(sortMenu, filter.sort, vm::setSort)
    }
}

@Composable
internal fun PlatformChip(text: String, active: Boolean, onClick: () -> Unit) {
    PadAction(text, onClick, primary = active)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameCard(
    g: GameUi,
    selected: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .focusRing(shape)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .clip(shape)
            .background(if (selected) AccentSoft else Panel)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(8.dp))) {
            Cover(g.covers, g.game.title, g.game.platform, Modifier.fillMaxSize())
            Column(Modifier.align(Alignment.TopStart).padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RatingBadge(g.rating)
                if (g.anyInstalled) Badge("Installé", Ok)
                if (g.variants.isNotEmpty()) Badge("${g.variants.size + 1} versions", AccentSoftLight)
                g.download?.takeIf { !it.status.isFinished || it.status == DownloadStatus.FAILED }?.let { d ->
                    val pct = progressOf(d)?.let { " ${(it * 100).toInt()}%" }.orEmpty()
                    Badge(statusLabel(d) + pct, statusColor(d.status))
                }
            }
            if (selected) {
                Icon(
                    Icons.Default.CheckCircle, "Sélectionné", tint = Accent,
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).background(Color.White, CircleShape),
                )
            }
        }
        Text(
            g.game.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Platforms.label(g.game.platform), color = Muted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(90.dp))
            Text(g.game.sizeLabel ?: formatSize(g.game.sizeBytes), color = Muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}
