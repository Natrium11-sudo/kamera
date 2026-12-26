package de.jonte.kamera.camera

import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import de.jonte.kamera.core.DeviceCapabilities
import de.jonte.kamera.core.FilmLook
import de.jonte.kamera.core.FlashMode
import de.jonte.kamera.core.FocusPoint
import de.jonte.kamera.core.Histogram
import de.jonte.kamera.core.PeakingFrame
import de.jonte.kamera.core.ResolutionPreset
import de.jonte.kamera.core.ShotMode
import de.jonte.kamera.core.StorageLocation
import kotlinx.coroutines.flow.Flow
import java.io.File

/** Manual values for the Pro sliders. [focusDiopters] null = autofocus. */
data class ManualSettings(
    val iso: Int,
    val exposureNs: Long,
    val focusDiopters: Float? = null,
)

data class FrameData(
    val histogram: Histogram? = null,
    val peaking: PeakingFrame? = null,
)

/** Everything the hardware layer needs to know. */
data class CameraConfig(
    val mode: ShotMode = ShotMode.FOTO,
    val look: FilmLook = FilmLook.STANDARD,
    val flash: FlashMode = FlashMode.AUTO,
    val histogram: Boolean = false,
    val peaking: Boolean = false,
    val manual: ManualSettings? = null,
    val raw: Boolean = false,
    val resolution: ResolutionPreset = ResolutionPreset.MAX,
    val storage: StorageLocation = StorageLocation.PICTURES,
)

enum class FailureKind { CAMERA, CAPTURE, VIDEO, RAW, MOMENT, PERMISSION }

sealed interface CameraEvent {
    data class CapabilitiesChanged(val capabilities: DeviceCapabilities) : CameraEvent
    data class Frame(val data: FrameData) : CameraEvent
    data class FocusFinished(val converged: Boolean) : CameraEvent
    data class PhotoSaved(val uri: String, val rawUri: String? = null) : CameraEvent
    data class MomentReady(val frames: List<File>) : CameraEvent
    data class RecordingStarted(val started: Boolean) : CameraEvent
    data class VideoSaved(val uri: String?, val error: String? = null) : CameraEvent
    data class Failure(val kind: FailureKind, val message: String) : CameraEvent
}

/**
 * Bridge between the ViewModel and the camera hardware.
 * The real implementation is CameraXController; unit tests use a fake.
 */
interface CameraController {
    val events: Flow<CameraEvent>

    /** Connects the controller to the preview surface. No-op in tests. */
    fun attach(owner: LifecycleOwner, view: PreviewView)

    fun applyConfig(config: CameraConfig)
    fun focusAt(point: FocusPoint, lock: Boolean)
    fun clearFocus()
    fun setZoom(linear: Float)
    fun capturePhoto()
    fun startMomentBurst()
    fun finishMoment(frames: List<File>, keepIndex: Int, look: FilmLook, storage: StorageLocation)
    fun discardMoment(frames: List<File>)
    fun startVideo(withAudio: Boolean)
    fun stopVideo()
    fun release()
}
