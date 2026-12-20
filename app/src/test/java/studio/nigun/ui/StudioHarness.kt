package studio.nigun.ui

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlin.math.log10
import kotlin.math.sqrt
import org.robolectric.Shadows.shadowOf
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.model.Project

/**
 * Runs the real app stack on the JVM: StudioViewModel -> AudioController -> JNI -> C++ engine
 * (host build). The test plays the role of the audio thread by calling the engine's callback.
 */
class StudioHarness {
    val app: Application = ApplicationProvider.getApplicationContext()
    val vm: StudioViewModel

    init {
        app.filesDir.resolve("projects").deleteRecursively()
        app.getSharedPreferences("nigun", 0).edit().clear().commit()
        vm = StudioViewModel(app)
        val deadline = System.currentTimeMillis() + 20_000
        while (vm.project.value == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        check(vm.project.value != null) { "project did not load" }
        // the native engine is one per process: a band or a held note left by an earlier test must not
        // play into this one (band and Play-screen slots are not part of any song)
        NativeEngine.nativeArrCommand(studio.nigun.arranger.ArrangerApi.CMD_STOP, 0, 0)
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
        NativeEngine.nativeResetDsp()
        vm.audio.flush()
    }

    val project: Project get() = vm.project.value!!

    fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Renders `seconds` of audio through the engine's audio callback (what the Oboe thread does on a phone). */
    fun render(seconds: Double, block: Int = 480): Pair<FloatArray, FloatArray> {
        vm.audio.flush()
        val n = (seconds * 48000).toInt() / block * block
        val L = FloatArray(n); val R = FloatArray(n)
        val l = FloatArray(block); val r = FloatArray(block)
        var i = 0
        while (i < n) {
            check(NativeEngine.nativeRenderBlock(l, r, null))
            l.copyInto(L, i); r.copyInto(R, i)
            i += block
        }
        return L to R
    }

    /** Starts playback from the start of the song and lets it settle. */
    fun playFromStart() {
        vm.seek(0); vm.play(); idle()
        render(0.3)
    }

    companion object {
        fun rms(x: FloatArray, from: Int = 0, to: Int = x.size): Double {
            var s = 0.0
            for (i in from until to) s += x[i].toDouble() * x[i]
            return sqrt(s / maxOf(1, to - from))
        }
        fun db(r: Double) = 20 * log10(maxOf(r, 1e-9))
        /** Goertzel magnitude of one frequency. */
        fun tone(x: FloatArray, f: Double): Double {
            val w = 2 * Math.PI * f / 48000; val c = 2 * Math.cos(w)
            var s1 = 0.0; var s2 = 0.0
            for (v in x) { val s0 = v + c * s1 - s2; s2 = s1; s1 = s0 }
            return sqrt(s1 * s1 + s2 * s2 - c * s1 * s2) / x.size
        }
    }
}
