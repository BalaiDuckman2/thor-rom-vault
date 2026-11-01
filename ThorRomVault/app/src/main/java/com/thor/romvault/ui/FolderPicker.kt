package com.thor.romvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thor.romvault.data.Platforms

/**
 * Choix du dossier de rangement d'une plateforme, dans le dossier ROMs.
 * A : entrer dans un dossier · bouton « Utiliser » : valider le dossier courant · B : annuler.
 */
@Composable
fun FolderPickerPanel(
    prompt: FolderPrompt,
    onEnter: (String) -> Unit,
    onUp: () -> Unit,
    onChoose: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = Platforms.label(prompt.platform)
    val current = prompt.path.joinToString("/")
    val primary = remember { FocusRequester() }
    LaunchedEffect(prompt.platform, prompt.path, prompt.loading) {
        if (!prompt.loading) runCatching { primary.requestFocus() }
    }

    Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (prompt.forDownload) "Dossier introuvable pour $label" else "Dossier des jeux $label",
            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
        )
        Text(
            if (prompt.forDownload)
                "Aucun dossier « ${prompt.platform} » dans votre dossier ROMs. Choisissez où ranger ces jeux : " +
                    "entrez dans un dossier existant puis « Utiliser », ou créez « ${prompt.platform} ». Ce choix est mémorisé."
            else "Choisissez le dossier (dans votre dossier ROMs) où ranger les jeux $label.",
            color = Muted, fontSize = 13.sp,
        )

        // Emplacement courant
        Row(
            Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text("ROMs", color = Accent, fontWeight = FontWeight.SemiBold)
            prompt.path.forEach { Text("  /  $it", color = Color.White) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val target = if (current.isEmpty()) prompt.platform else "$current/${prompt.platform}"
            if (current.isEmpty()) {
                PadAction(
                    "Créer « ${prompt.platform} »", { onChoose(target) },
                    icon = Icons.Default.CreateNewFolder, primary = true, modifier = Modifier.focusRequester(primary),
                )
            } else {
                PadAction(
                    "Utiliser « ${prompt.path.last()} »", { onChoose(current) },
                    icon = Icons.Default.Check, primary = true, modifier = Modifier.focusRequester(primary),
                )
                PadAction("Créer « ${prompt.platform} » ici", { onChoose(target) }, icon = Icons.Default.CreateNewFolder)
                PadAction("Dossier parent", onUp, icon = Icons.Default.ArrowUpward)
            }
            PadAction("Annuler", onCancel, icon = Icons.Default.Close)
        }

        if (prompt.loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent, trackColor = PanelHi)
        } else if (prompt.folders.isEmpty()) {
            Text("Aucun sous-dossier ici.", color = Muted, fontSize = 13.sp)
        } else {
            Box(Modifier.heightIn(max = 320.dp)) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(200.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(prompt.folders, key = { it }) { name ->
                        PadAction(name, { onEnter(name) }, icon = Icons.Default.Folder, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
