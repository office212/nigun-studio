package studio.nigun

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import studio.nigun.ui.StudioApp
import studio.nigun.ui.theme.NigunTheme

class MainActivity : ComponentActivity() {
    private val vm: StudioViewModel by viewModels()

    /** Notes the contact size of every finger that lands (instruments turn it into velocity). */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        studio.nigun.ui.instruments.TouchSize.record(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighestRefreshRate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = vm.onAppForeground()
            override fun onStop(owner: LifecycleOwner) = vm.onAppBackground()
        })
        setContent {
            val ui by vm.ui.collectAsState()
            val dark = when (ui.theme) { "light" -> false; "system" -> isSystemInDarkTheme(); else -> true }
            NigunTheme(dark) {
                BackHandler { if (!vm.back()) moveTaskToBack(true) }
                StudioApp(vm)
            }
        }
    }

    override fun onPause() { super.onPause(); vm.saveNow() }

    /** The S25 Ultra panel goes to 120 Hz; ask for the fastest mode at the current resolution. */
    private fun requestHighestRefreshRate() {
        val display = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        val d = display ?: return
        val cur = d.mode
        val best = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
    }
}
