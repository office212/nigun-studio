package studio.nigun.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider

/** One camera the app can open, as reported by Camera2. */
data class LensOption(
    val id: String,
    val front: Boolean,
    /** Shortest focal length of the lens in millimetres (0 if unknown). */
    val focalMm: Float,
    /** Best frame-rate range reaching 60 fps, or null when the camera tops out lower. */
    val fps60: Range<Int>?,
    /** Capture timestamps use SystemClock.elapsedRealtimeNanos, so camera delay can be measured. */
    val realtimeClock: Boolean,
)

/** CameraX set-up for hand tracking: lens enumeration, 4:3 preview + 640x480 analysis, exposure/focus lock. */
@OptIn(ExperimentalCamera2Interop::class)
object CameraRig {
    fun lenses(provider: ProcessCameraProvider): List<LensOption> = provider.availableCameraInfos.mapNotNull { info ->
        runCatching {
            val c2 = Camera2CameraInfo.from(info)
            val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
            if (facing == CameraMetadata.LENS_FACING_EXTERNAL) return@runCatching null
            val focal = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: 0f
            val ranges = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            val fps60 = ranges?.filter { it.upper >= 60 }?.maxWithOrNull(compareBy<Range<Int>> { it.lower }.thenBy { -it.upper })
            val ts = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
            LensOption(c2.cameraId, facing == CameraMetadata.LENS_FACING_FRONT, focal, fps60,
                ts == CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME)
        }.getOrNull()
    }

    fun selector(id: String): CameraSelector = CameraSelector.Builder()
        .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == id } }
        .build()

    private fun resolution(analysis: Boolean) = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .apply {
            // Small frames are all the landmarker needs (it resizes to 224 px internally) and convert fastest.
            if (analysis) setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
        }
        .build()

    fun preview(rotation: Int, fps: Range<Int>?): Preview {
        val b = Preview.Builder().setResolutionSelector(resolution(false)).setTargetRotation(rotation)
        if (fps != null) Camera2Interop.Extender(b).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
        return b.build()
    }

    fun analysis(rotation: Int, fps: Range<Int>?): ImageAnalysis {
        val b = ImageAnalysis.Builder()
            .setResolutionSelector(resolution(true))
            .setTargetRotation(rotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        if (fps != null) Camera2Interop.Extender(b).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
        return b.build()
    }

    /**
     * Locks auto-exposure and auto-white-balance and focuses once at the centre, then holds focus,
     * so brightness and sharpness do not change under the moving hands. Unlocking returns to auto.
     */
    fun setLocked(camera: Camera, locked: Boolean) {
        val c2 = Camera2CameraControl.from(camera.cameraControl)
        if (locked) {
            val point = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(0.5f, 0.5f)
            runCatching {
                camera.cameraControl.startFocusAndMetering(
                    FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).disableAutoCancel().build()
                )
            }
            c2.setCaptureRequestOptions(
                CaptureRequestOptions.Builder()
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
                    .build()
            )
        } else {
            c2.clearCaptureRequestOptions()
            runCatching { camera.cameraControl.cancelFocusAndMetering() }
        }
    }
}
