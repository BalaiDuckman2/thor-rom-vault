package com.thor.romvault.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thor.romvault.BuildConfig

@Composable
fun RootScreen(vm: MainViewModel) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val speeds by vm.speeds.collectAsStateWithLifecycle()
    val dual by vm.secondScreenActive.collectAsStateWithLifecycle()
    val folderPrompt by vm.folderPrompt.collectAsStateWithLifecycle()
    val libDetail by vm.libDetail.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // B = retour : ferme la fiche, vide la sélection, revient au catalogue.
    BackHandler(enabled = folderPrompt != null || libDetail != null || detail != null || selection.isNotEmpty() || tab != Tab.CATALOG) { vm.back() }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            NavRail(tab, downloads.count { !it.status.isFinished }, vm::selectTab)
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                // Écran unique et large : panneau de détails à droite du catalogue.
                val sidePanel = !dual && maxWidth > 1000.dp && tab == Tab.CATALOG
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when (tab) {
                            Tab.CATALOG -> CatalogScreen(vm)
                            Tab.LIBRARY -> LibraryScreen(vm)
                            Tab.SOURCES -> SourcesScreen(vm)
                            Tab.QUEUE -> QueuePanel(vm, downloads)
                            Tab.SETTINGS -> SettingsScreen(vm)
                        }
                    }
                    if (sidePanel) {
                        focused?.let { f ->
                            Box(Modifier.width(380.dp).fillMaxHeight().background(Panel)) {
                                DetailPanel(
                                    f, f.game.id in selection,
                                    onDownload = { vm.download(listOf(f.game)) },
                                    onToggleSelect = { vm.toggleSelection(f.game.id) },
                    onDownloadVersion = { vm.download(listOf(it)) },
                                    compact = true,
                                    speed = f.download?.let { speeds[it.id] } ?: 0,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Fiche détaillée en overlay dans la même fenêtre (une Dialog échapperait au remappage manette de l'Activity).
    detail?.let { d ->
        ModalOverlay(onDismiss = vm::closeDetail) {
            DetailPanel(
                d, d.game.id in selection,
                onDownload = { vm.download(listOf(d.game)); vm.closeDetail() },
                onToggleSelect = { vm.toggleSelection(d.game.id) },
                onDownloadVersion = { vm.download(listOf(it)) },
                onClose = vm::closeDetail,
                requestInitialFocus = true,
                speed = d.download?.let { speeds[it.id] } ?: 0,
            )
        }
    }
    libDetail?.let { item ->
        ModalOverlay(onDismiss = vm::closeLibDetail) {
            LibraryDetailPanel(item, onDelete = { vm.deleteInstalled(item) }, onClose = vm::closeLibDetail)
        }
    }
    // Choix du dossier d'une plateforme (au-dessus de tout le reste).
    folderPrompt?.let { p ->
        ModalOverlay(onDismiss = vm::cancelFolderPrompt) {
            FolderPickerPanel(
                p,
                onEnter = vm::folderPromptEnter,
                onUp = vm::folderPromptUp,
                onChoose = vm::chooseFolder,
                onCancel = vm::cancelFolderPrompt,
            )
        }
    }
    }
}

/** Panneau modal dans la fenêtre principale, avec le focus manette piégé à l'intérieur. */
@Composable
private fun ModalOverlay(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxWidth(0.85f).clip(RoundedCornerShape(16.dp)).background(Panel)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .pointerInput(Unit) { detectTapGestures { } }, // un tap dans le panneau ne ferme pas
        ) { content() }
    }
}

@Composable
private fun NavRail(current: Tab, activeDownloads: Int, onSelect: (Tab) -> Unit) {
    Column(
        Modifier.width(96.dp).fillMaxHeight().background(Panel).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("ROM\nVAULT", color = Accent, fontWeight = FontWeight.Black, fontSize = 12.sp, lineHeight = 13.sp)
        Text("v${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 4.dp))
        Tab.entries.forEach { t ->
            var focused by remember { mutableStateOf(false) }
            val active = t == current
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier
                    .size(84.dp, 56.dp)
                    .clip(shape)
                    .onFocusChanged { focused = it.isFocused }
                    .background(if (focused) Accent else if (active) AccentSoft else Color.Transparent, shape)
                    .clickable { onSelect(t) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val icon = when (t) {
                    Tab.CATALOG -> Icons.Default.GridView
                    Tab.LIBRARY -> Icons.Default.VideogameAsset
                    Tab.SOURCES -> Icons.Default.Storage
                    Tab.QUEUE -> Icons.Default.Download
                    Tab.SETTINGS -> Icons.Default.Settings
                }
                Box {
                    Icon(icon, t.label, tint = if (active || focused) Color.White else Muted)
                    if (t == Tab.QUEUE && activeDownloads > 0) {
                        Text(
                            "$activeDownloads",
                            Modifier.align(Alignment.TopEnd).padding(start = 18.dp).background(Warn, RoundedCornerShape(8.dp)).padding(horizontal = 4.dp),
                            color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Text(t.label, color = if (active || focused) Color.White else Muted, fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}
