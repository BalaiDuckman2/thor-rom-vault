package com.thor.romvault.ui

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Contenu de l'écran inférieur (tactile) de la Thor : fiche du jeu focalisé + file.
 */
@Composable
fun SecondScreenContent(vm: MainViewModel) {
    val focused by vm.focused.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val speeds by vm.speeds.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Bg)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val f = focused
            if (f == null) {
                Text("Parcourez le catalogue : la fiche du jeu s'affiche ici.", color = Muted, modifier = Modifier.align(Alignment.Center))
            } else {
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
        HorizontalDivider(color = PanelHi)
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp)) {
            QueuePanel(vm, downloads, compact = true)
        }
    }
}

private class SecondScreenPresentation(
    private val activity: ComponentActivity,
    display: Display,
    private val vm: MainViewModel,
) : Presentation(activity, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // L'écran secondaire ne doit pas voler le focus manette à l'écran principal.
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        window?.decorView?.let {
            it.setViewTreeLifecycleOwner(activity)
            it.setViewTreeViewModelStoreOwner(activity)
            it.setViewTreeSavedStateRegistryOwner(activity)
        }
        setContentView(ComposeView(context).apply {
            setViewTreeLifecycleOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setContent { RomVaultTheme { SecondScreenContent(vm) } }
        })
    }
}

/**
 * Détecte le 2e écran (Presentation API) et y affiche [SecondScreenContent].
 * Sans 2e écran, l'application reste entièrement utilisable sur un seul écran.
 */
class SecondScreenController(private val activity: ComponentActivity, private val vm: MainViewModel) : DisplayManager.DisplayListener {
    private val dm = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private var presentation: Presentation? = null
    private var enabled = true

    fun start() {
        dm.registerDisplayListener(this, null)
        refresh()
    }

    fun stop() {
        dm.unregisterDisplayListener(this)
        dismiss()
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        refresh()
    }

    private fun targetDisplay(): Display? {
        val current = if (android.os.Build.VERSION.SDK_INT >= 30) activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.displayId
        return dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull { it.displayId != current }
            ?: dm.displays.firstOrNull { it.displayId != current && it.state != Display.STATE_OFF }
    }

    private fun refresh() {
        val target = if (enabled) targetDisplay() else null
        if (target == null) {
            dismiss(); return
        }
        if (presentation?.display?.displayId == target.displayId && presentation?.isShowing == true) return
        dismiss()
        val p = SecondScreenPresentation(activity, target, vm)
        try {
            p.show()
            presentation = p
            vm.secondScreenActive.value = true
        } catch (e: WindowManager.InvalidDisplayException) {
            vm.secondScreenActive.value = false
        } catch (e: RuntimeException) {
            vm.secondScreenActive.value = false
        }
    }

    private fun dismiss() {
        presentation?.let { runCatching { it.dismiss() } }
        presentation = null
        vm.secondScreenActive.value = false
    }

    override fun onDisplayAdded(displayId: Int) = refresh()
    override fun onDisplayRemoved(displayId: Int) = refresh()
    override fun onDisplayChanged(displayId: Int) = refresh()
}
