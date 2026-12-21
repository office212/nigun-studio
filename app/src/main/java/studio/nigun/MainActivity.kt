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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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
        StartupTrace.section("vm.create") { vm }
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLifecycle)
        // the live (wedding) mode: the screen never turns off while it is open
        lifecycleScope.launch {
            vm.ui.map { it.screen == Screen.LIVE }.distinctUntilChanged().collect { live -> keepScreenOn(live) }
        }
        traceFirstFrames()
        setContent {
            val ui by vm.ui.collectAsState()
            val dark = when (ui.theme) { "light" -> false; "system" -> isSystemInDarkTheme(); else -> true }
            NigunTheme(dark) {
                BackHandler { if (!vm.back()) moveTaskToBack(true) }
                StudioApp(vm)
            }
        }
    }

    /**
     * Startup milestones (StartupTrace, shown in Settings): the first frame drawn, then the first frame
     * with the project on screen ("fully drawn", also reported to Android: `adb shell am start -W` and
     * Play Console's startup vitals read it).
     */
    private fun traceFirstFrames() {
        if (StartupTrace.fullyDrawnMs >= 0) return
        val decor = window.decorView
        val listener = object : android.view.ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                StartupTrace.markFirstFrame()
                if (vm.project.value != null && StartupTrace.fullyDrawnMs < 0) {
                    StartupTrace.markFullyDrawn()
                    runCatching { reportFullyDrawn() }
                    android.util.Log.i("Nigun", "startup: " + StartupTrace.report())
                    val self = this
                    decor.post { if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnDrawListener(self) }
                }
            }
        }
        decor.viewTreeObserver.addOnDrawListener(listener)
    }

    /** Foreground/background of the whole app (not of this activity: rotation and dialogs do not count). */
    private val appLifecycle = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = vm.onAppForeground()
        override fun onStop(owner: LifecycleOwner) = vm.onAppBackground()
    }

    /** FLAG_KEEP_SCREEN_ON while the live mode is open (cleared when it is left). */
    fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** The live mode: a Bluetooth page turner (Page Down / arrows) or, if chosen there, the volume keys turn songs. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (vm.ui.value.screen == Screen.LIVE && vm.live.handleKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    /** The process outlives the activity: do not leave it holding this one (and its view model). */
    override fun onDestroy() { ProcessLifecycleOwner.get().lifecycle.removeObserver(appLifecycle); super.onDestroy() }

    override fun onPause() { super.onPause(); vm.saveNow() }

    /** The S25 Ultra panel goes to 120 Hz; ask for the fastest mode at the current resolution. */
    private fun requestHighestRefreshRate() {
        // (a test host without a display throws here: then there is nothing to ask for)
        val display = runCatching { if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay }.getOrNull()
        val d = display ?: return
        val cur = d.mode
        val best = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
    }
}
