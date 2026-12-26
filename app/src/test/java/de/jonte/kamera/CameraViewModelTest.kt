package de.jonte.kamera

import android.graphics.Bitmap
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import de.jonte.kamera.camera.CameraConfig
import de.jonte.kamera.camera.CameraController
import de.jonte.kamera.camera.CameraEvent
import de.jonte.kamera.core.DeviceCapabilities
import de.jonte.kamera.core.FilmLook
import de.jonte.kamera.core.FlashMode
import de.jonte.kamera.core.FocusState
import de.jonte.kamera.core.FocusPoint
import de.jonte.kamera.core.GridMode
import de.jonte.kamera.core.KameraSettings
import de.jonte.kamera.core.MomentBurst
import de.jonte.kamera.core.ResolutionPreset
import de.jonte.kamera.core.SettingsStore
import de.jonte.kamera.core.ShotMode
import de.jonte.kamera.core.StorageLocation
import de.jonte.kamera.data.GalleryItem
import de.jonte.kamera.data.ImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class CameraViewModelTest {

    private class FakeController : CameraController {
        override val events = MutableSharedFlow<CameraEvent>(extraBufferCapacity = 32)
        val configs = mutableListOf<CameraConfig>()
        val focusCalls = mutableListOf<Pair<FocusPoint, Boolean>>()
        val zooms = mutableListOf<Float>()
        var clearFocusCalls = 0
        var captureCalls = 0
        var momentBurstCalls = 0
        var finishMomentArgs: Triple<List<File>, Int, FilmLook>? = null
        var discardMomentCalls = 0
        var startVideoArgs = mutableListOf<Boolean>()
        var stopVideoCalls = 0
        var released = false

        val config: CameraConfig get() = configs.last()

        override fun attach(owner: LifecycleOwner, view: PreviewView) = Unit
        override fun applyConfig(config: CameraConfig) {
            configs.add(config)
        }

        override fun focusAt(point: FocusPoint, lock: Boolean) {
            focusCalls.add(point to lock)
        }

        override fun clearFocus() {
            clearFocusCalls++
        }

        override fun setZoom(linear: Float) {
            zooms.add(linear)
        }

        override fun capturePhoto() {
            captureCalls++
        }

        override fun startMomentBurst() {
            momentBurstCalls++
        }

        override fun finishMoment(frames: List<File>, keepIndex: Int, look: FilmLook, storage: StorageLocation) {
            finishMomentArgs = Triple(frames, keepIndex, look)
        }

        override fun discardMoment(frames: List<File>) {
            discardMomentCalls++
        }

        override fun startVideo(withAudio: Boolean) {
            startVideoArgs.add(withAudio)
        }

        override fun stopVideo() {
            stopVideoCalls++
        }

        override fun release() {
            released = true
        }

        fun emit(event: CameraEvent) {
            events.tryEmit(event)
        }
    }

    private class FakeImageStore : ImageStore {
        var savedJpegCount = 0
        var gallery: List<GalleryItem> = emptyList()
        override fun saveJpeg(bytes: ByteArray, storage: StorageLocation): String? {
            savedJpegCount++
            return "content://test/saved"
        }

        override fun saveJpegFile(file: File, storage: StorageLocation): String? {
            savedJpegCount++
            return "content://test/file"
        }

        override fun loadThumbnail(uri: String, maxSize: Int): Bitmap? = null
        override fun loadBitmap(uri: String, maxSize: Int): Bitmap? = null
        override fun loadBitmapFromFile(file: File, maxSize: Int): Bitmap? = null
        override fun loadGallery(storage: StorageLocation): List<GalleryItem> = gallery
        override fun clearCache() = Unit
    }

    private class FakeSettingsStore : SettingsStore {
        var saved: KameraSettings? = null
        override fun load(): KameraSettings = KameraSettings()
        override fun save(settings: KameraSettings) {
            saved = settings
        }
    }

    private lateinit var controller: FakeController
    private lateinit var imageStore: FakeImageStore
    private lateinit var settingsStore: FakeSettingsStore
    private lateinit var viewModel: CameraViewModel

    private val fullCaps = DeviceCapabilities(
        hasCamera = true,
        hasFlash = true,
        supportsRaw = true,
        supportsManualExposure = true,
        supportsManualFocus = true,
        isoRange = 100..6400,
        exposureRangeNs = 100_000L..1_000_000_000L,
        minFocusDistance = 8f,
        maxZoomRatio = 8f,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        controller = FakeController()
        imageStore = FakeImageStore()
        settingsStore = FakeSettingsStore()
        viewModel = CameraViewModel(controller, imageStore, settingsStore, UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `pro mode turns on histogram and focus peaking and enables manual exposure`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.PRO)

        val state = viewModel.state.value
        assertEquals(ShotMode.PRO, state.mode)
        assertTrue(state.histogram)
        assertTrue(state.peaking)
        assertTrue(state.pro.supportedExposure)
        assertTrue(state.pro.manualExposure)
        assertNotNull(controller.config.manual)
        assertTrue(controller.config.manual!!.iso > 0)
        assertTrue(controller.config.manual!!.exposureNs > 0)
        assertNull(controller.config.manual!!.focusDiopters)
    }

    @Test
    fun `pro sliders update manual settings and are sent to the camera`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.PRO)

        viewModel.onProIso(1f)
        viewModel.onProShutter(0f)
        viewModel.onProFocus(1f)

        val state = viewModel.state.value
        assertEquals(100..6400, fullCaps.isoRange)
        assertEquals(state.pro.isoSteps.last(), state.pro.iso)
        assertEquals(state.pro.shutterSteps.first(), state.pro.exposureNs)
        assertTrue(state.pro.manualFocus)

        val manual = controller.config.manual!!
        assertEquals(state.pro.iso, manual.iso)
        assertEquals(state.pro.exposureNs, manual.exposureNs)
        assertEquals(8f, manual.focusDiopters!!, 0.001f)

        viewModel.onProAutoFocus()
        assertFalse(viewModel.state.value.pro.manualFocus)
        assertNull(controller.config.manual!!.focusDiopters)
    }

    @Test
    fun `device without manual sensor keeps pro sliders disabled`() {
        val caps = DeviceCapabilities(hasCamera = true, supportsRaw = false, supportsManualExposure = false, supportsManualFocus = false)
        controller.emit(CameraEvent.CapabilitiesChanged(caps))
        viewModel.selectMode(ShotMode.PRO)

        val state = viewModel.state.value
        assertFalse(state.pro.supportedExposure)
        assertFalse(state.pro.supportedFocus)
        assertFalse(state.pro.manualExposure)
        assertNull(controller.config.manual)

        // moving a disabled slider must not crash or enable manual exposure
        viewModel.onProIso(0.5f)
        viewModel.onProFocus(0.5f)
        assertFalse(viewModel.state.value.pro.manualFocus)
        assertNull(controller.config.manual)
    }

    @Test
    fun `raw stays off and explains itself when the device cannot do raw`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps.copy(supportsRaw = false)))
        viewModel.setRaw(true)
        assertFalse(viewModel.state.value.rawEnabled)
        assertEquals(CameraViewModel.RAW_UNSUPPORTED, viewModel.state.value.message)
        assertFalse(controller.config.raw)
    }

    @Test
    fun `raw is enabled on capable devices and disabled when support disappears`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.setRaw(true)
        assertTrue(viewModel.state.value.rawEnabled)
        assertTrue(controller.config.raw)

        // e.g. camera switched to a lens without raw support
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps.copy(supportsRaw = false)))
        assertFalse(viewModel.state.value.rawEnabled)
        assertFalse(controller.config.raw)
        assertEquals(CameraViewModel.RAW_UNSUPPORTED, viewModel.state.value.message)
    }

    @Test
    fun `raw only applies to photo and pro modes`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.setRaw(true)
        assertTrue(controller.config.raw)

        viewModel.selectMode(ShotMode.MOMENT)
        assertFalse(controller.config.raw)

        viewModel.selectMode(ShotMode.FOTO)
        assertTrue(controller.config.raw)

        viewModel.selectMode(ShotMode.RETRO)
        assertFalse(controller.config.raw)
    }

    @Test
    fun `tap focus lock and unlock follow the focus state machine`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.onTapFocus(0.2f, 0.3f)
        assertEquals(FocusState.FOCUSING, viewModel.state.value.focus.state)
        assertEquals(1, controller.focusCalls.size)
        assertFalse(controller.focusCalls.last().second)

        controller.emit(CameraEvent.FocusFinished(true))
        assertEquals(FocusState.FOCUSED, viewModel.state.value.focus.state)

        // second tap -> lock at the first point
        viewModel.onTapFocus(0.8f, 0.8f)
        assertEquals(FocusState.LOCKED, viewModel.state.value.focus.state)
        assertEquals(FocusPoint(0.2f, 0.3f), viewModel.state.value.focus.point)
        assertTrue(controller.focusCalls.last().second)

        // tap while locked -> unlock and focus new point
        viewModel.onTapFocus(0.5f, 0.5f)
        assertEquals(FocusState.FOCUSING, viewModel.state.value.focus.state)
        assertEquals(FocusPoint(0.5f, 0.5f), viewModel.state.value.focus.point)
        assertTrue(controller.clearFocusCalls >= 1)
        assertFalse(controller.focusCalls.last().second)
    }

    @Test
    fun `tap focus does nothing in video mode`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.VIDEO)
        viewModel.onTapFocus(0.5f, 0.5f)
        assertTrue(controller.focusCalls.isEmpty())
        assertEquals(FocusState.IDLE, viewModel.state.value.focus.state)
    }

    @Test
    fun `zoom gesture increases zoom and forwards it`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.onZoomGesture(2f)
        assertTrue(viewModel.state.value.zoom > 0f)
        assertEquals(viewModel.state.value.zoom, controller.zooms.last(), 0.0001f)

        // pinch in again goes back to zero and never below
        viewModel.onZoomGesture(0.05f)
        assertEquals(0f, viewModel.state.value.zoom, 0.0001f)
        viewModel.onZoomGesture(0.0001f)
        assertTrue(viewModel.state.value.zoom >= 0f)
    }

    @Test
    fun `retro mode uses ccd look and hard flash`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.RETRO)
        val state = viewModel.state.value
        assertEquals(FilmLook.CCD, state.effectiveLook)
        assertEquals(FlashMode.ON, state.effectiveFlash)
        assertEquals(FilmLook.CCD, controller.config.look)
        assertEquals(FlashMode.ON, controller.config.flash)
    }

    @Test
    fun `choosing a look in retro mode goes back to photo mode`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.RETRO)
        viewModel.selectLook(FilmLook.WARM)
        assertEquals(ShotMode.FOTO, viewModel.state.value.mode)
        assertEquals(FilmLook.WARM, viewModel.state.value.effectiveLook)
        assertEquals(FilmLook.WARM, controller.config.look)
        assertFalse(viewModel.state.value.lookMenuOpen)
    }

    @Test
    fun `flash cycles auto on off and stops without hardware flash`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        assertEquals(FlashMode.AUTO, viewModel.state.value.flash)
        viewModel.onFlashClick()
        assertEquals(FlashMode.ON, viewModel.state.value.flash)
        viewModel.onFlashClick()
        assertEquals(FlashMode.OFF, viewModel.state.value.flash)
        viewModel.onFlashClick()
        assertEquals(FlashMode.AUTO, viewModel.state.value.flash)

        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps.copy(hasFlash = false)))
        assertEquals(FlashMode.OFF, viewModel.state.value.flash)
        viewModel.onFlashClick()
        assertEquals(FlashMode.OFF, viewModel.state.value.flash)
        assertEquals("Dieses Gerät hat keinen Blitz", viewModel.state.value.message)
    }

    @Test
    fun `histogram pill toggles histogram`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        assertFalse(viewModel.state.value.histogram)
        viewModel.onHistogramClick()
        assertTrue(viewModel.state.value.histogram)
        assertTrue(controller.config.histogram)
        viewModel.onHistogramClick()
        assertFalse(viewModel.state.value.histogram)
        assertFalse(controller.config.histogram)
    }

    @Test
    fun `photo capture sets capturing and saved photo clears it`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.onShutter()
        assertTrue(viewModel.state.value.capturing)
        assertEquals(1, controller.captureCalls)

        // second press while capturing is ignored
        viewModel.onShutter()
        assertEquals(1, controller.captureCalls)

        controller.emit(CameraEvent.PhotoSaved("content://test/1", rawUri = "content://test/1.dng"))
        assertFalse(viewModel.state.value.capturing)
        assertEquals("Foto + RAW (DNG) gespeichert", viewModel.state.value.message)
    }

    @Test
    fun `capture failure clears capturing and shows the message`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.onShutter()
        controller.emit(CameraEvent.Failure(de.jonte.kamera.camera.FailureKind.CAPTURE, "Speichern fehlgeschlagen"))
        assertFalse(viewModel.state.value.capturing)
        assertEquals("Speichern fehlgeschlagen", viewModel.state.value.message)
    }

    @Test
    fun `moment burst starts and review keeps the selected frame`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.MOMENT)
        viewModel.onShutter()
        assertTrue(viewModel.state.value.bursting)
        assertEquals(1, controller.momentBurstCalls)
        // second press during burst is ignored
        viewModel.onShutter()
        assertEquals(1, controller.momentBurstCalls)

        val frames = (0 until 6).map { File("moment_$it.jpg") }
        controller.emit(CameraEvent.MomentReady(frames))
        val moment = viewModel.state.value.moment
        assertNotNull(moment)
        assertFalse(viewModel.state.value.bursting)
        assertEquals(frames, moment!!.frames)
        assertEquals(MomentBurst.initialSelection(6), moment.selectedIndex)

        viewModel.onMomentSelect(2)
        assertEquals(2, viewModel.state.value.moment!!.selectedIndex)

        viewModel.onMomentKeep()
        assertNull(viewModel.state.value.moment)
        assertTrue(viewModel.state.value.capturing)
        val args = controller.finishMomentArgs!!
        assertEquals(frames, args.first)
        assertEquals(2, args.second)
        assertEquals(FilmLook.STANDARD, args.third)

        controller.emit(CameraEvent.PhotoSaved("content://test/moment"))
        assertFalse(viewModel.state.value.capturing)
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun `moment review discard frees the frames`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.MOMENT)
        viewModel.selectMode(ShotMode.FOTO)
        controller.emit(CameraEvent.MomentReady(listOf(File("a.jpg"), File("b.jpg"))))
        // A late burst result in another mode is still shown for review
        assertNotNull(viewModel.state.value.moment)

        viewModel.onMomentDiscard()
        assertNull(viewModel.state.value.moment)
        assertEquals(1, controller.discardMomentCalls)
    }

    @Test
    fun `changing mode while reviewing discards the moment frames`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.MOMENT)
        controller.emit(CameraEvent.MomentReady(listOf(File("a.jpg"), File("b.jpg"))))
        viewModel.selectMode(ShotMode.PRO)
        assertNull(viewModel.state.value.moment)
        assertEquals(1, controller.discardMomentCalls)
    }

    @Test
    fun `video mode starts and stops recording`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.VIDEO)
        assertTrue(controller.config.mode.isVideo)

        viewModel.onShutter(audioAllowed = true)
        assertEquals(listOf(true), controller.startVideoArgs)
        controller.emit(CameraEvent.RecordingStarted(true))
        assertTrue(viewModel.state.value.recording)

        viewModel.onShutter(audioAllowed = true)
        assertEquals(1, controller.stopVideoCalls)

        controller.emit(CameraEvent.VideoSaved("content://video/1"))
        assertFalse(viewModel.state.value.recording)
        assertEquals("Video gespeichert", viewModel.state.value.message)
    }

    @Test
    fun `video start failure resets the recording state`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.selectMode(ShotMode.VIDEO)
        viewModel.onShutter()
        controller.emit(CameraEvent.RecordingStarted(false))
        assertFalse(viewModel.state.value.recording)
        assertEquals("Video konnte nicht gestartet werden", viewModel.state.value.message)
    }

    @Test
    fun `settings are persisted and pushed to the camera`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.setResolution(ResolutionPreset.MEDIUM)
        viewModel.setStorage(StorageLocation.DCIM)
        viewModel.setGrid(GridMode.THIRDS)

        val saved = settingsStore.saved!!
        assertEquals(ResolutionPreset.MEDIUM, saved.resolution)
        assertEquals(StorageLocation.DCIM, saved.storage)
        assertEquals(GridMode.THIRDS, saved.grid)

        assertEquals(ResolutionPreset.MEDIUM, controller.config.resolution)
        assertEquals(StorageLocation.DCIM, controller.config.storage)
        assertEquals(GridMode.THIRDS, viewModel.state.value.grid)
    }

    @Test
    fun `gallery opens loads items and closes`() = runTest {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        imageStore.gallery = listOf(
            GalleryItem("content://test/1", "IMG_1.jpg", 100L, isRaw = false),
            GalleryItem("content://test/2", "IMG_2.dng", 200L, isRaw = true),
        )
        viewModel.openGallery()
        assertTrue(viewModel.state.value.galleryOpen)
        assertEquals(2, viewModel.state.value.gallery.size)
        assertFalse(viewModel.state.value.galleryLoading)

        viewModel.closeGallery()
        assertFalse(viewModel.state.value.galleryOpen)
    }

    @Test
    fun `message stays until consumed`() {
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps))
        viewModel.setRaw(true)
        assertNull(viewModel.state.value.message)
        // lens loses RAW support -> message appears
        controller.emit(CameraEvent.CapabilitiesChanged(fullCaps.copy(supportsRaw = false)))
        assertEquals(CameraViewModel.RAW_UNSUPPORTED, viewModel.state.value.message)
        viewModel.consumeMessage()
        assertNull(viewModel.state.value.message)
    }

}
