package com.thor.romvault

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.thor.romvault.ui.MainViewModel
import com.thor.romvault.ui.PadButton
import com.thor.romvault.ui.RomVaultTheme
import com.thor.romvault.ui.RootScreen
import com.thor.romvault.ui.SecondScreenController
import com.thor.romvault.ui.Tab
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_QUEUE = "open_queue"
    }

    private val vm: MainViewModel by viewModels()
    private lateinit var secondScreen: SecondScreenController

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RomVaultTheme { RootScreen(vm) } }

        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        handleIntent(intent)

        secondScreen = SecondScreenController(this, vm)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                secondScreen.start()
                try {
                    vm.settings.distinctUntilChangedBy { it.useSecondScreen }.collect { secondScreen.setEnabled(it.useSecondScreen) }
                } finally {
                    secondScreen.stop()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_QUEUE, false) == true) vm.selectTab(Tab.QUEUE)
    }

    /**
     * Manette : A -> Valider (DPAD_CENTER), B -> Retour ; X/Y/L1/R1/START/SELECT -> actions du ViewModel.
     * Le D-pad et le stick gauche sont gérés nativement par le système de focus.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> return super.dispatchKeyEvent(remap(event, KeyEvent.KEYCODE_DPAD_CENTER))
            KeyEvent.KEYCODE_BUTTON_B -> return super.dispatchKeyEvent(remap(event, KeyEvent.KEYCODE_BACK))
        }
        val pad = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_X -> PadButton.X
            KeyEvent.KEYCODE_BUTTON_Y -> PadButton.Y
            KeyEvent.KEYCODE_BUTTON_L1 -> PadButton.L1
            KeyEvent.KEYCODE_BUTTON_R1 -> PadButton.R1
            KeyEvent.KEYCODE_BUTTON_START -> PadButton.START
            KeyEvent.KEYCODE_BUTTON_SELECT -> PadButton.SELECT
            else -> null
        }
        if (pad != null) {
            if (event.action == KeyEvent.ACTION_UP && event.repeatCount == 0) vm.onPad(pad)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun remap(e: KeyEvent, code: Int) =
        KeyEvent(e.downTime, e.eventTime, e.action, code, e.repeatCount, e.metaState, e.deviceId, e.scanCode, e.flags, e.source)
}
