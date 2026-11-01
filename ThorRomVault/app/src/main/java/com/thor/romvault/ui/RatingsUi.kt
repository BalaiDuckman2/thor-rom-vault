package com.thor.romvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thor.romvault.data.RatingsState
import java.text.DateFormat
import java.util.Date

/** Progression / statut de l'index des notes, réutilisé par le bandeau et les Réglages. */
@Composable
private fun RatingsStatus(state: RatingsState) {
    when (state) {
        is RatingsState.Working -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                state.label + (state.progress?.let { " ${(it * 100).toInt()} %" } ?: ""),
                color = Color.White, fontSize = 13.sp,
            )
            val p = state.progress
            if (p != null) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth(), color = Accent, trackColor = PanelHi)
            else LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent, trackColor = PanelHi)
        }
        is RatingsState.Failed -> Text("Échec : ${state.message}", color = Color(0xFFFF8A80), fontSize = 13.sp)
        is RatingsState.Ready -> Text(
            if (state.count == 0) "Pas encore téléchargées."
            else "${state.count} titres notés · mis à jour le " +
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(state.updatedAt)),
            color = if (state.count == 0) Warn else Ok, fontSize = 13.sp,
        )
    }
}

/** Bandeau du catalogue quand on trie par note alors qu'aucun jeu affiché n'a de note. */
@Composable
fun RatingsBanner(vm: MainViewModel, modifier: Modifier = Modifier) {
    val state by vm.ratingsState.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier.fillMaxWidth().background(Panel, shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Aucune note pour ces jeux", color = Color.White, fontWeight = FontWeight.SemiBold)
            if (state is RatingsState.Ready && (state as RatingsState.Ready).count > 0) {
                Text("Ces titres ne figurent pas dans la base LaunchBox (homebrews, noms non standard) : ils sont triés par nom.", color = Muted, fontSize = 12.sp)
            } else {
                RatingsStatus(state)
            }
        }
        val ready = state as? RatingsState.Ready
        if (state !is RatingsState.Working && (ready == null || ready.count == 0)) {
            PadAction("Télécharger les notes (~110 Mo)", vm::updateRatings, icon = Icons.Default.Download, primary = true)
        }
    }
}

/** Carte des Réglages : base de notes LaunchBox. */
@Composable
fun RatingsSettingsCard(vm: MainViewModel) {
    val state by vm.ratingsState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(14.dp)) {
        Text("Notes et popularité", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text(
            "Base publique LaunchBox (note 0-5, nombre de votes, genre, année) utilisée pour les tris « Note » et « Popularité », " +
                "quelle que soit la source. Téléchargement unique d'environ 110 Mo, mis à jour chaque mois en Wi-Fi.",
            color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp),
        )
        RatingsStatus(state)
        if (state !is RatingsState.Working) {
            val count = when (val s = state) {
                is RatingsState.Ready -> s.count
                is RatingsState.Failed -> s.count
                else -> 0
            }
            PadAction(
                if (count == 0) "Télécharger les notes" else "Mettre à jour les notes",
                vm::updateRatings,
                icon = if (count == 0) Icons.Default.Download else Icons.Default.Refresh,
                primary = count == 0,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
