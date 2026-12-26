package de.jonte.kamera

import android.graphics.Bitmap
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.jonte.kamera.camera.CameraConfig
import de.jonte.kamera.camera.CameraController
import de.jonte.kamera.camera.CameraEvent
import de.jonte.kamera.camera.FrameData
import de.jonte.kamera.camera.ManualSettings
import de.jonte.kamera.core.DeviceCapabilities
import de.jonte.kamera.core.FilmLook
import de.jonte.kamera.core.FlashMode
import de.jonte.kamera.core.FocusAction
import de.jonte.kamera.core.FocusControl
import de.jonte.kamera.core.FocusPoint
import de.jonte.kamera.core.FocusUiState
import de.jonte.kamera.core.GridMode
import de.jonte.kamera.core.KameraSettings
import de.jonte.kamera.core.ManualControls
import de.jonte.kamera.core.MomentBurst
import de.jonte.kamera.core.ResolutionPreset
import de.jonte.kamera.core.SettingsStore
import de.jonte.kamera.core.ShotMode
import de.jonte.kamera.core.StorageLocation
import de.jonte.kamera.data.GalleryItem
import de.jonte.kamera.data.ImageStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.ln

data class ProUiState(
    val supportedExposure: Boolean = false,
    val supportedFocus: Boolean = false,
    val manualExposure: Boolean = false,
    val isoSteps: List<Int> = listOf(100),
    val isoIndex: Int = 0,
    val shutterSteps: List<Long> = listOf(10_000_000L),
    val shutterIndex: Int = 0,
    val manualFocus: Boolean = false,
    val focusProgress: Float = 0f,
    val focusDiopters: Float = 0f,
    val maxFocusDiopters: Float = 0f,
) {
    val iso: Int get() = isoSteps[isoIndex.coerceIn(isoSteps.indices)]
    val exposureNs: Long get() = shutterSteps[shutterIndex.coerceIn(shutterSteps.indices)]
    val isoProgress: Float get() = ManualControls.indexToProgress(isoIndex, isoSteps.size)
    val shutterProgress: Float get() = ManualControls.indexToProgress(shutterIndex, shutterSteps.size)

    /** Manual settings to send to the camera, or null when everything stays automatic. */
    fun toManualSettings(): ManualSettings? {
        val exposureManual = manualExposure && supportedExposure
        val focusManual = manualFocus && supportedFocus
        if (!exposureManual && !focusManual) return null
        return ManualSettings(
            iso = iso,
            exposureNs = exposureNs,
            focusDiopters = if (focusManual) focusDiopters else null,
        )
    }
}

data class MomentUiState(
    val frames: List<File> = emptyList(),
    val selectedIndex: Int = 0,
    val bitmaps: List<Bitmap?> = emptyList(),
)

data class CameraUiState(
    val mode: ShotMode = ShotMode.FOTO,
    val look: FilmLook = FilmLook.STANDARD,
    val flash: FlashMode = FlashMode.AUTO,
    val histogram: Boolean = false,
    val peaking: Boolean = false,
    val grid: GridMode = GridMode.OFF,
    val rawEnabled: Boolean = false,
    val resolution: ResolutionPreset = ResolutionPreset.MAX,
    val storage: StorageLocation = StorageLocation.PICTURES,
    val settingsOpen: Boolean = false,
    val lookMenuOpen: Boolean = false,
    val focus: FocusUiState = FocusUiState(),
    val zoom: Float = 0f,
    val pro: ProUiState = ProUiState(),
    val capabilities: DeviceCapabilities = DeviceCapabilities(hasCamera = false),
    val capturing: Boolean = false,
    val bursting: Boolean = false,
    val recording: Boolean = false,
    val moment: MomentUiState? = null,
    val galleryOpen: Boolean = false,
    val gallery: List<GalleryItem> = emptyList(),
    val galleryLoading: Boolean = false,
    val lastThumbnail: Bitmap? = null,
    val message: String? = null,
) {
    /** Retro mode always uses the CCD look. */
    val effectiveLook: FilmLook get() = if (mode == ShotMode.RETRO) FilmLook.RETRO else look

    /** Flash value that is really used for the capture. Retro uses a hard flash. */
    val effectiveFlash: FlashMode
        get() = if (mode == ShotMode.RETRO && capabilities.hasFlash) FlashMode.ON else flash

    val shutterLabel: String
        get() = when {
            mode == ShotMode.VIDEO && recording -> "Stopp"
            mode == ShotMode.VIDEO -> "Aufnahme"
            mode == ShotMode.MOMENT -> "Moment"
            else -> "Auslöser"
        }
}

/**
 * Holds all UI state and the logic behind it. Talks to the camera only through
 * [CameraController], so every rule here can be unit tested without a phone.
 */
class CameraViewModel(
    private val controller: CameraController,
    val imageStore: ImageStore,
    private val settingsStore: SettingsStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    /** Live histogram and focus peaking data. Kept separate from the main state to reduce recomposition. */
    private val _frames = MutableStateFlow(FrameData())
    val frames: StateFlow<FrameData> = _frames.asStateFlow()

    init {
        viewModelScope.launch {
            controller.events.collect { handleEvent(it) }
        }
        loadLastThumbnail()
    }

    private fun loadInitialState(): CameraUiState {
        val saved = runCatching { settingsStore.load() }.getOrDefault(KameraSettings())
        return CameraUiState(
            look = saved.look,
            flash = saved.flash,
            grid = saved.grid,
            rawEnabled = saved.rawEnabled,
            resolution = saved.resolution,
            storage = saved.storage,
        )
    }

    /** Called by the UI once the preview view exists. */
    fun attachPreview(owner: LifecycleOwner, view: PreviewView) {
        controller.attach(owner, view)
    }

    // ---------------------------------------------------------------- mode and top pills

    fun selectMode(mode: ShotMode) {
        val current = _state.value
        if (current.mode == mode) return
        current.moment?.let { controller.discardMoment(it.frames) }
        if (current.recording) controller.stopVideo()
        _state.update { s ->
            val pro = if (mode == ShotMode.PRO) buildProState(s.capabilities, s.pro) else s.pro
            s.copy(
                mode = mode,
                focus = FocusUiState(),
                settingsOpen = false,
                lookMenuOpen = false,
                moment = null,
                bursting = false,
                recording = false,
                capturing = false,
                pro = pro,
                histogram = if (mode == ShotMode.PRO) true else s.histogram,
                peaking = mode == ShotMode.PRO,
            )
        }
        _state.update { it.copy(pro = if (mode == ShotMode.PRO) buildProState(it.capabilities, it.pro) else it.pro) }
        pushConfig()
    }

    fun selectLook(look: FilmLook) {
        _state.update { s ->
            if (s.mode == ShotMode.RETRO) {
                // Choosing a look leaves Retro and goes back to normal photo mode
                s.copy(
                    mode = ShotMode.FOTO,
                    look = look,
                    lookMenuOpen = false,
                    focus = FocusUiState(),
                    peaking = false,
                    pro = s.pro,
                )
            } else {
                s.copy(look = look, lookMenuOpen = false)
            }
        }
        saveSettings()
        pushConfig()
    }

    fun toggleLookMenu() {
        _state.update { it.copy(lookMenuOpen = !it.lookMenuOpen) }
    }

    fun closeLookMenu() {
        _state.update { it.copy(lookMenuOpen = false) }
    }

    fun onFlashClick() {
        val current = _state.value
        if (!current.capabilities.hasFlash) {
            showMessage("Dieses Gerät hat keinen Blitz")
            return
        }
        if (current.mode == ShotMode.RETRO) {
            showMessage("Retro blitzt immer hart")
            return
        }
        val next = current.flash.next()
        _state.update { it.copy(flash = next) }
        saveSettings()
        pushConfig()
    }

    fun onHistogramClick() {
        _state.update { it.copy(histogram = !it.histogram) }
        if (!_state.value.histogram) _frames.value = _frames.value.copy(histogram = null)
        pushConfig()
    }

    // ---------------------------------------------------------------- viewfinder gestures

    fun onTapFocus(x: Float, y: Float) {
        val current = _state.value
        if (current.mode.isVideo) return
        if (current.moment != null) return
        val action = FocusControl.onTap(current.focus, FocusPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)))
        val newFocus = FocusControl.apply(current.focus, action)
        val reenableAutoFocus = current.mode == ShotMode.PRO && current.pro.manualFocus
        _state.update {
            it.copy(
                focus = newFocus,
                pro = if (reenableAutoFocus) it.pro.copy(manualFocus = false) else it.pro,
            )
        }
        if (reenableAutoFocus) pushConfig()
        when (action) {
            is FocusAction.Focus -> controller.focusAt(action.point, action.lock)
            is FocusAction.UnlockAndFocus -> {
                controller.clearFocus()
                controller.focusAt(action.point, lock = false)
            }
            FocusAction.None -> Unit
        }
    }

    fun onZoomGesture(scaleFactor: Float) {
        if (scaleFactor <= 0f) return
        val delta = (ln(scaleFactor.toDouble()) * ZOOM_SENSITIVITY).toFloat()
        val newZoom = (_state.value.zoom + delta).coerceIn(0f, 1f)
        if (newZoom == _state.value.zoom) return
        _state.update { it.copy(zoom = newZoom) }
        controller.setZoom(newZoom)
    }

    // ---------------------------------------------------------------- Pro sliders

    fun onProIso(progress: Float) {
        _state.update { s ->
            val pro = s.pro
            val index = ManualControls.progressToIndex(progress, pro.isoSteps.size)
            s.copy(pro = pro.copy(isoIndex = index, manualExposure = true))
        }
        pushConfig()
    }

    fun onProShutter(progress: Float) {
        _state.update { s ->
            val pro = s.pro
            val index = ManualControls.progressToIndex(progress, pro.shutterSteps.size)
            s.copy(pro = pro.copy(shutterIndex = index, manualExposure = true))
        }
        pushConfig()
    }

    fun onProFocus(progress: Float) {
        _state.update { s ->
            val pro = s.pro
            if (!pro.supportedFocus) return@update s
            val p = progress.coerceIn(0f, 1f)
            val diopters = ManualControls.focusProgressToDiopters(p, pro.maxFocusDiopters)
            s.copy(
                pro = pro.copy(manualFocus = true, focusProgress = p, focusDiopters = diopters),
                focus = FocusUiState(),
            )
        }
        pushConfig()
    }

    fun onProAutoFocus() {
        _state.update { s ->
            s.copy(pro = s.pro.copy(manualFocus = false, focusProgress = 0f, focusDiopters = 0f))
        }
        pushConfig()
    }

    // ---------------------------------------------------------------- shutter

    fun onShutter(audioAllowed: Boolean = false) {
        val current = _state.value
        when {
            current.mode.isVideo -> {
                if (current.recording) controller.stopVideo() else controller.startVideo(withAudio = audioAllowed)
            }
            current.mode.isMoment -> {
                if (current.bursting || current.moment != null) return
                _state.update { it.copy(bursting = true, lookMenuOpen = false) }
                controller.startMomentBurst()
            }
            else -> {
                if (current.capturing) return
                _state.update { it.copy(capturing = true, lookMenuOpen = false) }
                controller.capturePhoto()
            }
        }
    }

    // ---------------------------------------------------------------- moment review

    fun onMomentSelect(index: Int) {
        _state.update { s ->
            val moment = s.moment ?: return@update s
            val safe = index.coerceIn(0, (moment.frames.size - 1).coerceAtLeast(0))
            s.copy(moment = moment.copy(selectedIndex = safe))
        }
    }

    fun onMomentKeep() {
        val current = _state.value
        val moment = current.moment ?: return
        _state.update { it.copy(moment = null, capturing = true) }
        controller.finishMoment(moment.frames, moment.selectedIndex, current.effectiveLook, current.storage)
    }

    fun onMomentDiscard() {
        val moment = _state.value.moment ?: return
        controller.discardMoment(moment.frames)
        _state.update { it.copy(moment = null, bursting = false) }
    }

    // ---------------------------------------------------------------- settings

    fun openSettings() {
        _state.update { it.copy(settingsOpen = true, lookMenuOpen = false) }
    }

    fun closeSettings() {
        _state.update { it.copy(settingsOpen = false) }
    }

    fun setRaw(enabled: Boolean) {
        val caps = _state.value.capabilities
        if (enabled && !caps.supportsRaw) {
            showMessage("RAW wird von diesem Gerät nicht unterstützt")
            _state.update { it.copy(rawEnabled = false) }
            return
        }
        _state.update { it.copy(rawEnabled = enabled) }
        saveSettings()
        pushConfig()
    }

    fun setResolution(preset: ResolutionPreset) {
        _state.update { it.copy(resolution = preset) }
        saveSettings()
        pushConfig()
    }

    fun setStorage(location: StorageLocation) {
        _state.update { it.copy(storage = location) }
        saveSettings()
        pushConfig()
        if (_state.value.galleryOpen) refreshGallery()
    }

    fun setGrid(grid: GridMode) {
        _state.update { it.copy(grid = grid) }
        saveSettings()
    }

    // ---------------------------------------------------------------- gallery

    fun openGallery() {
        _state.update { it.copy(galleryOpen = true, settingsOpen = false, lookMenuOpen = false) }
        refreshGallery()
    }

    fun closeGallery() {
        _state.update { it.copy(galleryOpen = false) }
    }

    fun refreshGallery() {
        val storage = _state.value.storage
        _state.update { it.copy(galleryLoading = true) }
        viewModelScope.launch(ioDispatcher) {
            val items = runCatching { imageStore.loadGallery(storage) }.getOrDefault(emptyList())
            _state.update { it.copy(gallery = items, galleryLoading = false) }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    // ---------------------------------------------------------------- events from camera

    private suspend fun handleEvent(event: CameraEvent) {
        when (event) {
            is CameraEvent.CapabilitiesChanged -> onCapabilities(event.capabilities)
            is CameraEvent.Frame -> {
                val s = _state.value
                _frames.value = FrameData(
                    histogram = if (s.histogram) event.data.histogram else null,
                    peaking = if (s.peaking && s.mode == ShotMode.PRO) event.data.peaking else null,
                )
            }
            is CameraEvent.FocusFinished -> _state.update { it.copy(focus = FocusControl.onFocusDone(it.focus)) }
            is CameraEvent.PhotoSaved -> onPhotoSaved(event)
            is CameraEvent.MomentReady -> onMomentReady(event.frames)
            is CameraEvent.RecordingStarted -> {
                _state.update { it.copy(recording = event.started) }
                if (!event.started) showMessage("Video konnte nicht gestartet werden")
            }
            is CameraEvent.VideoSaved -> {
                _state.update { it.copy(recording = false, capturing = false) }
                if (event.error != null) {
                    showMessage(event.error)
                } else {
                    event.uri?.let { uri ->
                        _state.update { it.copy(lastThumbnail = imageStore.loadThumbnail(uri, 256)) }
                    }
                    showMessage("Video gespeichert")
                    if (_state.value.galleryOpen) refreshGallery()
                }
            }
            is CameraEvent.Failure -> {
                _state.update { it.copy(capturing = false, bursting = false) }
                showMessage(event.message)
            }
        }
    }

    private fun onCapabilities(caps: DeviceCapabilities) {
        val before = _state.value
        var fallbackMessage: String? = null
        _state.update { s ->
            val raw = s.rawEnabled && caps.supportsRaw
            if (s.rawEnabled && !caps.supportsRaw) fallbackMessage = RAW_UNSUPPORTED
            val flash = if (!caps.hasFlash) FlashMode.OFF else s.flash
            s.copy(
                capabilities = caps,
                rawEnabled = raw,
                flash = flash,
                pro = buildProState(caps, s.pro),
            )
        }
        if (before.rawEnabled && !caps.supportsRaw) {
            saveSettings()
            fallbackMessage?.let { showMessage(it) }
        }
        pushConfig()
    }

    private fun onPhotoSaved(event: CameraEvent.PhotoSaved) {
        _state.update { it.copy(capturing = false, moment = null, bursting = false) }
        val thumb = imageStore.loadThumbnail(event.uri, 256)
        _state.update { it.copy(lastThumbnail = thumb) }
        if (event.rawUri != null) showMessage("Foto + RAW (DNG) gespeichert")
        if (_state.value.galleryOpen) refreshGallery()
    }

    private fun onMomentReady(frames: List<File>) {
        val selection = MomentBurst.initialSelection(frames.size)
        _state.update { s ->
            s.copy(
                bursting = false,
                capturing = false,
                moment = MomentUiState(frames = frames, selectedIndex = selection),
            )
        }
        viewModelScope.launch(ioDispatcher) {
            val bitmaps = frames.map { file -> runCatching { imageStore.loadBitmapFromFile(file, 480) }.getOrNull() }
            _state.update { s ->
                if (s.moment?.frames == frames) s.copy(moment = s.moment?.copy(bitmaps = bitmaps)) else s
            }
        }
    }

    override fun onCleared() {
        controller.release()
        super.onCleared()
    }

    // ---------------------------------------------------------------- helpers

    private fun buildProState(caps: DeviceCapabilities, old: ProUiState): ProUiState {
        val isoSteps = ManualControls.isoSteps(caps.isoRange)
        val shutterSteps = ManualControls.shutterSteps(caps.exposureRangeNs)
        val isoIndex = if (old.isoSteps.isNotEmpty() && old.supportedExposure) {
            old.isoIndex.coerceIn(0, isoSteps.size - 1)
        } else {
            nearestIndex(isoSteps, 200)
        }
        val shutterIndex = if (old.shutterSteps.isNotEmpty() && old.supportedExposure) {
            old.shutterIndex.coerceIn(0, shutterSteps.size - 1)
        } else {
            nearestIndex(shutterSteps, 16_666_667L)
        }
        return ProUiState(
            supportedExposure = caps.supportsManualExposure,
            supportedFocus = caps.supportsManualFocus,
            manualExposure = caps.supportsManualExposure,
            isoSteps = isoSteps,
            isoIndex = isoIndex,
            shutterSteps = shutterSteps,
            shutterIndex = shutterIndex,
            manualFocus = old.manualFocus && caps.supportsManualFocus,
            focusProgress = old.focusProgress,
            focusDiopters = old.focusDiopters,
            maxFocusDiopters = caps.minFocusDistance,
        )
    }

    private fun nearestIndex(values: List<Int>, target: Int): Int {
        if (values.isEmpty()) return 0
        return values.indices.minByOrNull { kotlin.math.abs(values[it] - target) } ?: 0
    }

    private fun nearestIndex(values: List<Long>, target: Long): Int {
        if (values.isEmpty()) return 0
        return values.indices.minByOrNull { kotlin.math.abs(values[it] - target) } ?: 0
    }

    private fun showMessage(text: String) {
        _state.update { it.copy(message = text) }
    }

    private fun saveSettings() {
        val s = _state.value
        runCatching {
            settingsStore.save(
                KameraSettings(
                    rawEnabled = s.rawEnabled,
                    resolution = s.resolution,
                    storage = s.storage,
                    grid = s.grid,
                    look = s.look,
                    flash = s.flash,
                ),
            )
        }
    }

    private fun pushConfig() {
        val s = _state.value
        controller.applyConfig(
            CameraConfig(
                mode = s.mode,
                look = s.effectiveLook,
                flash = s.effectiveFlash,
                histogram = s.histogram,
                peaking = s.peaking && s.mode == ShotMode.PRO,
                manual = if (s.mode == ShotMode.PRO) s.pro.toManualSettings() else null,
                raw = s.rawEnabled && s.capabilities.supportsRaw && (s.mode == ShotMode.FOTO || s.mode == ShotMode.PRO),
                resolution = s.resolution,
                storage = s.storage,
            ),
        )
    }

    private fun loadLastThumbnail() {
        viewModelScope.launch(ioDispatcher) {
            val storage = _state.value.storage
            val latest = runCatching { imageStore.loadGallery(storage).firstOrNull() }.getOrNull() ?: return@launch
            val thumb = runCatching { imageStore.loadThumbnail(latest.uri, 256) }.getOrNull() ?: return@launch
            _state.update { it.copy(lastThumbnail = thumb) }
        }
    }

    companion object {
        private const val ZOOM_SENSITIVITY = 0.35
        const val RAW_UNSUPPORTED = "RAW wird von diesem Gerät nicht unterstützt"
    }
}
