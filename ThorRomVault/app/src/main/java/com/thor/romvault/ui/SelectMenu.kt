package com.thor.romvault.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Liste déroulante de tri, dessinée dans la fenêtre principale (pas de Popup) pour que
 * la manette (A = valider, B = fermer, D-pad) y fonctionne. Usage :
 *
 *     val menu = rememberSortMenuState()
 *     Box { ...contenu avec SortSelectButton(menu, ...)... ; SortMenuOverlay(menu, ...) }
 */
class SortMenuState {
    var open by mutableStateOf(false)
    /** Position du bouton, en coordonnées racine. */
    var anchor by mutableStateOf(Rect.Zero)
    /** Position du conteneur (Box) qui accueille la liste, en coordonnées racine. */
    var host by mutableStateOf(Rect.Zero)
    internal val buttonFocus = FocusRequester()
    internal var returnFocus by mutableStateOf(false)
}

@Composable
fun rememberSortMenuState() = remember { SortMenuState() }

/** À poser sur la Box qui contient l'écran (sert de repère pour placer la liste). */
fun Modifier.sortMenuHost(state: SortMenuState): Modifier = onGloballyPositioned { state.host = it.boundsInRoot() }

@Composable
fun SortSelectButton(state: SortMenuState, current: SortMode, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    LaunchedEffect(state.returnFocus) {
        if (state.returnFocus) {
            withFrameNanos { }
            runCatching { state.buttonFocus.requestFocus() }
            state.returnFocus = false
        }
    }
    Row(
        modifier
            .onGloballyPositioned { state.anchor = it.boundsInRoot() }
            .focusRequester(state.buttonFocus)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused || state.open) Accent else PanelHi, shape)
            .clickable { state.open = !state.open }
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Default.Sort, null, Modifier.size(18.dp), tint = Color.White)
        Text("Tri : ${current.label}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp), tint = Color.White)
    }
}

/** La liste elle-même ; à placer en dernier dans la Box hôte pour être au-dessus du contenu. */
@Composable
fun BoxScope.SortMenuOverlay(state: SortMenuState, current: SortMode, onSelect: (SortMode) -> Unit) {
    if (!state.open) return
    fun close() {
        state.open = false
        state.returnFocus = true
    }
    BackHandler { close() }
    val density = LocalDensity.current
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { selectedFocus.requestFocus() }
    }
    // Zone transparente : un tap à côté ferme la liste.
    Box(
        Modifier.matchParentSize().clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { close() },
        )
    )
    val menuWidth = 240.dp
    val x = with(density) { (state.anchor.right - state.host.left - menuWidth.toPx()).coerceAtLeast(0f) }
    val y = state.anchor.bottom - state.host.top + with(density) { 6.dp.toPx() }
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .width(menuWidth)
            .clip(shape)
            .background(Panel, shape)
            .border(1.dp, PanelHi, shape)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(6.dp),
    ) {
        SortMode.entries.forEach { mode ->
            var focused by remember { mutableStateOf(false) }
            val itemShape = RoundedCornerShape(8.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (mode == current) Modifier.focusRequester(selectedFocus) else Modifier)
                    .onFocusChanged { focused = it.isFocused }
                    .clip(itemShape)
                    .background(if (focused) Accent else Color.Transparent, itemShape)
                    .clickable { onSelect(mode); close() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(18.dp)) {
                    if (mode == current) Icon(Icons.Default.Check, null, tint = if (focused) Color.White else Accent)
                }
                Text(mode.label, color = Color.White, fontSize = 14.sp, fontWeight = if (mode == current) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
