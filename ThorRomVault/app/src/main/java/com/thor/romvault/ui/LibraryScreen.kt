package com.thor.romvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sort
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thor.romvault.data.Platforms
import com.thor.romvault.util.formatSize
import java.text.DateFormat
import java.util.Date

/** Onglet Bibliothèque : les jeux présents sur la console (scan du dossier ROMs). */
@Composable
fun LibraryScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val items by vm.library.collectAsStateWithLifecycle()
    val filter by vm.libFilter.collectAsStateWithLifecycle()
    val platforms by vm.libraryPlatforms.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val chipState = rememberLazyListState()
    val firstItem = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    val firstKey = items.firstOrNull()?.key

    LaunchedEffect(filter.platform, filter.sort, firstKey) {
        if (firstKey == null || (searchFocused && filter.query.isNotEmpty())) return@LaunchedEffect
        gridState.scrollToItem(0)
        repeat(20) {
            withFrameNanos { }
            if (runCatching { firstItem.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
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
                onQueryChange = vm::setLibQuery,
                onExitDown = { runCatching { firstItem.requestFocus() } },
                onFocusChange = { searchFocused = it },
                placeholder = "Rechercher dans mes jeux…",
                modifier = Modifier.weight(1f),
            )
            SortSelectButton(sortMenu, filter.sort)
            PadAction("Rescanner", { vm.rescanLibrary() }, icon = Icons.Default.Refresh, enabled = !busy && settings.romTreeUri != null)
        }

        LazyRow(
            state = chipState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 6.dp),
        ) {
            item { PlatformChip("Toutes (${platforms.sumOf { it.count }})", filter.platform == null) { vm.setLibPlatform(null) } }
            items(platforms, key = { it.folder }) { p ->
                PlatformChip("${p.label} (${p.count})", filter.platform == p.folder) { vm.setLibPlatform(p.folder) }
            }
        }

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        settings.romTreeUri == null -> "Choisissez d'abord le dossier ROMs dans Réglages."
                        platforms.isEmpty() -> "Aucun jeu trouvé dans le dossier ROMs. Appuyez sur « Rescanner » après avoir ajouté des jeux."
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
                itemsIndexed(items, key = { _, it -> it.key }) { idx, item ->
                    LibraryCard(
                        item,
                        modifier = if (idx == 0) Modifier.focusRequester(firstItem) else Modifier,
                        onClick = { vm.openLibDetail(item) },
                    )
                }
            }
        }
        val total = items.sumOf { it.entity.sizeBytes }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${items.size} jeu(x) · ${formatSize(total)}", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            PadHints(listOf("A" to "Détails", "L1/R1" to "Plateforme", "SELECT" to "Tri", "B" to "Retour"))
        }
    }
    SortMenuOverlay(sortMenu, filter.sort, vm::setLibSort)
    }
}

@Composable
private fun LibraryCard(item: LibraryItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .focusRing(shape)
            .clip(shape)
            .background(Panel)
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(8.dp))) {
            Cover(item.covers, item.title, item.entity.platform, Modifier.fillMaxSize())
            RatingBadge(item.rating, Modifier.align(Alignment.TopStart).padding(4.dp))
        }
        Text(
            item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Platforms.label(item.entity.platform), color = Muted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(90.dp))
            Text(if (item.entity.isDirectory) "dossier" else formatSize(item.entity.sizeBytes), color = Muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

/** Fiche d'un jeu installé, avec suppression en deux temps (confirmation). */
@Composable
fun LibraryDetailPanel(item: LibraryItem, onDelete: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var confirm by remember(item.key) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(item.key, confirm) { runCatching { focus.requestFocus() } }
    val e = item.entity
    Row(modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Cover(item.covers, item.title, e.platform, Modifier.width(180.dp).height(240.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(item.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(Platforms.label(e.platform), Accent)
                Badge("Installé", Ok)
            }
            item.rating?.let { Info("Note", "★ ${formatRating(it)} / 5  (${item.ratingCount} votes)") }
            Info("Emplacement", "ROMs/${e.folder}/${e.displayName}")
            Info("Taille", if (e.isDirectory) "dossier (jeu multi-fichiers)" else formatSize(e.sizeBytes))
            if (e.lastModified > 0) Info("Modifié le", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(e.lastModified)))
            Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!confirm) {
                    PadAction("Fermer", onClose, icon = Icons.Default.Close, modifier = Modifier.focusRequester(focus))
                    PadAction("Supprimer de la console", { confirm = true }, icon = Icons.Default.Delete)
                } else {
                    // Le focus va sur « Annuler » : une double pression sur A ne supprime pas par accident.
                    PadAction("Annuler", { confirm = false }, icon = Icons.Default.Close, modifier = Modifier.focusRequester(focus))
                    PadAction("Oui, supprimer définitivement", onDelete, icon = Icons.Default.Delete, primary = true)
                }
            }
            if (confirm) {
                Text("Le fichier sera effacé de la carte SD. Cette action est irréversible.", color = Color(0xFFFF8A80), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Info(label: String, value: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Text("$label : ", color = Muted, fontSize = 13.sp)
        Text(value, color = Color.White, fontSize = 13.sp)
    }
}
