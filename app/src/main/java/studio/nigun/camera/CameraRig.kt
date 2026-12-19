package studio.nigun.camera

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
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
import java.util.Locale

/** One camera the app can open, as reported by Camera2. */
data class LensOption(
    val id: String,
    val front: Boolean,
    /** Shortest focal length of the lens in millimetres (0 if unknown). */
    val focalMm: Float,
    /** What the bind plan needs to know (frame-rate ranges, minimum frame durations at the planned sizes). */
    val caps: LensCaps,
    /** Capture timestamps use SystemClock.elapsedRealtimeNanos, so camera delay can be measured. */
    val realtimeClock: Boolean,
    val hardwareLevel: String = "?",
) {
    /** 60 fps is offered only when the lens can stream both planned sizes at 60 fps. */
    val supports60: Boolean get() = BindPlanner.supports60(caps)

    fun diag() = LensDiag(id, front, focalMm, hardwareLevel,
        caps.fpsRanges.joinToString(" ") { "[${it.first},${it.second}]" }, supports60, realtimeClock)
}

/** CameraX set-up for hand tracking: lens enumeration, use cases for a [BindConfig], exposure/focus lock. */
@OptIn(ExperimentalCamera2Interop::class)
object CameraRig {
    fun lenses(provider: ProcessCameraProvider): List<LensOption> = provider.availableCameraInfos.mapNotNull { info ->
        runCatching {
            val c2 = Camera2CameraInfo.from(info)
            val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
            if (facing == CameraMetadata.LENS_FACING_EXTERNAL) return@runCatching null
            val focal = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: 0f
            val ranges = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.map { it.lower to it.upper } ?: emptyList()
            val map = c2.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val ts = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
            val level = when (c2.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "?"
            }
            LensOption(c2.cameraId, facing == CameraMetadata.LENS_FACING_FRONT, focal,
                LensCaps(ranges, yuvFrameNs(map), previewFrameNs(map)),
                ts == CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME, level)
        }.getOrNull()
    }

    private fun yuvFrameNs(map: StreamConfigurationMap?): Long = runCatching {
        val a = BindPlanner.ANALYSIS
        map?.getOutputMinFrameDuration(ImageFormat.YUV_420_888, Size(a.w, a.h)) ?: 0L
    }.getOrDefault(0L)

    /** Minimum frame duration of the preview size CameraX will pick under the cap (largest 4:3 not above it). */
    private fun previewFrameNs(map: StreamConfigurationMap?): Long = runCatching {
        val cap = BindPlanner.PREVIEW_CAP
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java) ?: return@runCatching 0L
        val pick = sizes.filter { it.width * 3 == it.height * 4 && it.width <= cap.w && it.height <= cap.h }
            .maxByOrNull { it.width * it.height } ?: return@runCatching 0L
        map.getOutputMinFrameDuration(SurfaceTexture::class.java, pick)
    }.getOrDefault(0L)

    fun selector(id: String): CameraSelector = CameraSelector.Builder()
        .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == id } }
        .build()

    private fun resolution(target: Dim?, cap: Boolean) = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .apply {
            if (target != null) setResolutionStrategy(ResolutionStrategy(Size(target.w, target.h),
                if (cap) ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER else ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
        }
        .build()

    fun preview(rotation: Int, cfg: BindConfig): Preview {
        val b = Preview.Builder().setTargetRotation(rotation)
        if (cfg.previewMax != null) b.setResolutionSelector(resolution(cfg.previewMax, cap = true))
        cfg.fps?.let { Camera2Interop.Extender(b).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(it.first, it.second)) }
        return b.build()
    }

    fun analysis(rotation: Int, cfg: BindConfig): ImageAnalysis {
        val b = ImageAnalysis.Builder()
            .setTargetRotation(rotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        // Small frames are all the landmarker needs (it resizes to 224 px internally) and convert fastest.
        if (cfg.analysisSize != null) b.setResolutionSelector(resolution(cfg.analysisSize, cap = false))
        cfg.fps?.let { Camera2Interop.Extender(b).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(it.first, it.second)) }
        return b.build()
    }

    fun sizeText(s: Size?): String? = s?.let { String.format(Locale.US, "%dx%d", it.width, it.height) }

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
