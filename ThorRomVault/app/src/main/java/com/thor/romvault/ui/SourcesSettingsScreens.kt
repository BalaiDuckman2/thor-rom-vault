package com.thor.romvault.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thor.romvault.BuildConfig
import com.thor.romvault.data.Platforms
import com.thor.romvault.data.SourceEntity
import com.thor.romvault.data.SourceType
import java.text.DateFormat
import java.util.Date

@Composable
fun SourcesScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val sources by vm.sources.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var url by rememberSaveable { mutableStateOf("") }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Sources", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Une source = l'URL d'un manifeste JSON (ex. http://192.168.1.20:8080/roms.json servi par roms_server.py).",
            color = Muted, fontSize = 13.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                singleLine = true,
                placeholder = { Text("http://nas.local:8080/roms.json") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (url.isNotBlank()) { vm.addSource(url); url = "" } }),
                modifier = Modifier.weight(1f).focusRing(RoundedCornerShape(4.dp)),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent),
            )
            PadAction("Ajouter", { if (url.isNotBlank()) { vm.addSource(url); url = "" } }, icon = Icons.Default.Add, primary = true, enabled = !busy)
            PadAction("Tout rafraîchir", { vm.refreshAll() }, icon = Icons.Default.Refresh, enabled = !busy)
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(sources, key = { it.id }) { s -> SourceRow(vm, s, busy) }
        }
    }
}

@Composable
private fun SourceRow(vm: MainViewModel, s: SourceEntity, busy: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                if (s.builtIn) Badge("Intégré", Ok)
                if (s.type == SourceType.HOMEBREW_HUB) Badge("Homebrew", Warn)
            }
            Text(s.url, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val refreshed = if (s.lastRefresh > 0) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.lastRefresh)) else "jamais"
            Text("${s.itemCount} jeux · mis à jour : $refreshed", color = Muted, fontSize = 12.sp)
            s.lastError?.let { Text("Erreur : $it", color = Color(0xFFFF8A80), fontSize = 12.sp) }
        }
        Row(
            Modifier.focusRing(RoundedCornerShape(20.dp)).clickable { vm.setSourceEnabled(s, !s.enabled) }.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (s.enabled) "Active" else "Inactive", color = Muted, fontSize = 12.sp)
            Switch(checked = s.enabled, onCheckedChange = null, modifier = Modifier.padding(start = 6.dp))
        }
        PadAction("Rafraîchir", { vm.refreshSource(s) }, icon = Icons.Default.Refresh, enabled = !busy && s.enabled)
        if (!s.builtIn) PadAction("Supprimer", { vm.deleteSource(s) }, icon = Icons.Default.Delete)
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val platforms by vm.platforms.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.setRomFolder(uri)
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Réglages", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Thor ROM Vault ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp)

        SettingCard("Dossier ROMs", "Racine ES-DE / Daijishō (ex. carte SD → ROMs). Les jeux sont rangés dans <dossier>/<plateforme>/.") {
            val label = settings.romTreeUri?.let { readableTree(it) } ?: "Non configuré"
            Text(label, color = if (settings.romTreeUri == null) Warn else Ok, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                PadAction("Choisir le dossier…", { picker.launch(settings.romTreeUri) }, icon = Icons.Default.Folder, primary = true)
                PadAction("Rescanner les jeux installés", { vm.rescanLibrary() }, icon = Icons.Default.Refresh, enabled = !busy && settings.romTreeUri != null)
            }
        }
        SettingCard(
            "Dossiers par plateforme",
            "Par défaut : <dossier ROMs>/<plateforme> (noms ES-DE). Changez-le si vos jeux sont rangés ailleurs, ex. « PS2 » ou « Sony/PS2 ».",
        ) {
            val all = (platforms.map { it.folder } + settings.platformFolders.keys).distinct()
                .sortedBy { Platforms.label(it).lowercase() }
            if (all.isEmpty()) Text("Aucune plateforme dans le catalogue pour l'instant.", color = Muted, fontSize = 13.sp)
            all.forEach { p ->
                val custom = settings.platformFolders[p]
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(Platforms.label(p), color = Color.White, modifier = Modifier.weight(0.35f))
                    Text(
                        "→ " + (custom ?: p) + "/" + if (custom == null) "  (par défaut)" else "",
                        color = if (custom == null) Muted else Ok, fontSize = 13.sp, modifier = Modifier.weight(0.65f),
                    )
                    PadAction("Changer", { vm.openFolderPrompt(p) }, icon = Icons.Default.Folder, enabled = settings.romTreeUri != null)
                    if (custom != null) PadAction("Par défaut", { vm.resetPlatformFolder(p) })
                }
            }
        }
        RatingsSettingsCard(vm)
        ToggleRow(
            "Europe / français uniquement",
            "Masque les ROMs hors Europe sans français (tags No-Intro / Redump : « (Europe) », « (France) », « (En,Fr) »…). Les titres sans tag restent visibles.",
            settings.euFrOnly, vm::setEuFrOnly,
        )
        ToggleRow(
            "Une seule version par jeu",
            "Regroupe les versions d'un même jeu (Europe, USA, France, Rev 1…) sous une carte et affiche la meilleure pour vous ; les autres restent dans la fiche.",
            settings.oneVersionPerGame, vm::setOneVersionPerGame,
        )
        ToggleRow("Wi-Fi uniquement", "Les téléchargements attendent un réseau non limité.", settings.wifiOnly, vm::setWifiOnly)
        ToggleRow("Extraire .zip / .7z", "Décompresse automatiquement (sauf arcade / MAME / Neo Geo / FBNeo).", settings.extractArchives, vm::setExtract)
        ToggleRow("Utiliser le 2e écran", "Affiche détails et file sur l'écran inférieur de la Thor.", settings.useSecondScreen, vm::setSecondScreen)

        SettingCard("Commandes manette", null) {
            Text(
                "A : valider / détails · B : retour · X : (dé)sélectionner · Y : télécharger\n" +
                    "L1 / R1 : plateforme précédente / suivante (ou onglet) · SELECT : tri · START : file de téléchargement",
                color = Muted, fontSize = 13.sp,
            )
        }
    }
}

private fun readableTree(uri: Uri): String = runCatching {
    val id = DocumentsContract.getTreeDocumentId(uri)
    val (vol, path) = id.substringBefore(':') to id.substringAfter(':')
    (if (vol == "primary") "Stockage interne" else "Carte SD ($vol)") + " / " + path
}.getOrDefault(uri.toString())

@Composable
private fun SettingCard(title: String, subtitle: String?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(14.dp)) {
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
        subtitle?.let { Text(it, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp)) }
        content()
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().focusRing(shape).background(Panel, shape).clickable { onChange(!checked) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
