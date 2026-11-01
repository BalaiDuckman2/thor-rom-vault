package com.thor.romvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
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
import com.thor.romvault.data.Covers
import com.thor.romvault.data.DownloadEntity
import com.thor.romvault.data.DownloadStatus
import com.thor.romvault.data.GameEntity
import com.thor.romvault.data.Platforms
import com.thor.romvault.data.Versions
import com.thor.romvault.util.formatSize
import java.text.DateFormat
import java.util.Date

/** Fiche détaillée d'un jeu (fenêtre en écran unique, ou 2e écran). */
@Composable
fun DetailPanel(
    g: GameUi,
    selected: Boolean,
    onDownload: () -> Unit,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    requestInitialFocus: Boolean = false,
    compact: Boolean = false,
    speed: Long = 0,
    onDownloadVersion: ((GameEntity) -> Unit)? = null,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(g.game.id, requestInitialFocus) { if (requestInitialFocus) runCatching { focus.requestFocus() } }
    Row(modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Cover(
            g.covers, g.game.title, g.game.platform,
            Modifier.width(if (compact) 110.dp else 180.dp).height(if (compact) 146.dp else 240.dp).clip(RoundedCornerShape(10.dp)),
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(g.game.title, color = Color.White, fontSize = if (compact) 18.sp else 22.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(Platforms.label(g.game.platform), Accent)
                if (g.installed) Badge("Déjà installé", Ok)
                if (selected) Badge("Sélectionné", Warn)
            }
            g.rating?.let { InfoLine("Note", "★ ${formatRating(it)} / 5  (${g.ratingCount} votes)") }
            listOfNotNull(g.genre, g.year.takeIf { it > 0 }?.toString()).takeIf { it.isNotEmpty() }
                ?.let { InfoLine("Genre", it.joinToString(" · ")) }
            InfoLine("Taille", g.game.sizeLabel ?: formatSize(g.game.sizeBytes))
            if (g.game.uploadDate > 0) InfoLine("Ajouté le", DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(g.game.uploadDate)))
            InfoLine("Fichier", g.game.fileName)
            InfoLine("Dossier", "${g.folder}/")
            g.game.sha1?.let { InfoLine("SHA-1", it.take(16) + "…") }
            g.download?.let { DownloadProgress(it, Modifier.padding(vertical = 8.dp), speed) }
            Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val inQueue = g.download?.status?.let { !it.isFinished } == true
                PadAction(
                    if (inQueue) "Déjà en file" else if (g.installed) "Retélécharger" else "Télécharger",
                    onDownload, icon = Icons.Default.Download, primary = true, enabled = !inQueue,
                    modifier = Modifier.focusRequester(focus),
                )
                PadAction(if (selected) "Retirer de la sélection" else "Sélectionner", onToggleSelect)
                if (onClose != null) PadAction("Fermer", onClose, icon = Icons.Default.Close)
            }
            if (g.variants.isNotEmpty()) {
                Text(
                    "Version affichée : ${Versions.tagsOf(g.game.title)}",
                    color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    "Autres versions (${g.variants.size})", color = Color.White, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                )
                g.variants.forEach { v -> VersionRow(v, onDownloadVersion) }
                Spacer(Modifier.height(8.dp))
            }
            g.game.description?.let { Text(it, color = Muted, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun VersionRow(v: GameUi, onDownload: ((GameEntity) -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).background(PanelHi, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(Versions.tagsOf(v.game.title), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(v.game.sizeLabel ?: formatSize(v.game.sizeBytes), color = Muted, fontSize = 11.sp)
        }
        val inQueue = v.download?.status?.let { !it.isFinished } == true
        when {
            v.installed -> Badge("Installé", Ok)
            inQueue -> Badge(statusLabel(v.download!!), Warn)
            onDownload != null -> PadAction("Télécharger", { onDownload(v.game) }, icon = Icons.Default.Download)
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Text("$label : ", color = Muted, fontSize = 13.sp)
        Text(value, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** File de téléchargement (onglet principal et 2e écran). */
@Composable
fun QueuePanel(vm: MainViewModel, downloads: List<DownloadEntity>, modifier: Modifier = Modifier, compact: Boolean = false) {
    val speeds by vm.speeds.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val active = downloads.count { !it.status.isFinished }
            val total = speeds.values.sum()
            Text(
                "File : $active en cours" + if (total > 0) " · ${formatSize(total)}/s" else "",
                color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            PadAction("Tout suspendre", { vm.pauseAll() }, icon = Icons.Default.Pause)
            PadAction("Tout reprendre", { vm.resumeAll() }, icon = Icons.Default.PlayArrow)
            if (!compact) PadAction("Effacer terminés", { vm.clearFinished() }, icon = Icons.Default.DeleteSweep)
        }
        if (downloads.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Aucun téléchargement. Sélectionnez des jeux dans le catalogue puis appuyez sur Y.", color = Muted)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(downloads, key = { it.id }) { d -> QueueRow(vm, d, compact, speeds[d.id] ?: 0) }
            }
        }
    }
}

@Composable
private fun QueueRow(vm: MainViewModel, d: DownloadEntity, compact: Boolean, speed: Long) {
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!compact) Cover(Covers.candidates(d.coverUrl, d.platform, d.title), d.title, d.platform, Modifier.size(48.dp, 64.dp).clip(RoundedCornerShape(6.dp)), small = true)
        Column(Modifier.weight(1f)) {
            Text(d.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${Platforms.label(d.platform)} → ${d.installedPath ?: d.platform + "/"}", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            DownloadProgress(d, speed = speed)
        }
        when (d.status) {
            DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> PadAction("Pause", { vm.pause(d.id) }, icon = Icons.Default.Pause)
            DownloadStatus.PAUSED -> PadAction("Reprendre", { vm.resume(d.id) }, icon = Icons.Default.PlayArrow)
            DownloadStatus.FAILED -> PadAction("Réessayer", { vm.resume(d.id) }, icon = Icons.Default.Refresh)
            else -> Unit
        }
        if (!d.status.isFinished || d.status == DownloadStatus.FAILED) {
            PadAction("Annuler", { vm.cancel(d.id) }, icon = Icons.Default.Close)
        }
    }
}
