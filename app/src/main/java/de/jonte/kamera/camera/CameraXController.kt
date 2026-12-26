package de.jonte.kamera.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import de.jonte.kamera.core.DeviceCapabilities
import de.jonte.kamera.core.FilmLook
import de.jonte.kamera.core.FlashMode
import de.jonte.kamera.core.FocusPeaking
import de.jonte.kamera.core.FocusPoint
import de.jonte.kamera.core.HistogramCalculator
import de.jonte.kamera.core.MomentBurst
import de.jonte.kamera.core.ResolutionPreset
import de.jonte.kamera.core.ShotMode
import de.jonte.kamera.core.StorageLocation
import de.jonte.kamera.data.ImageStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * CameraX implementation. Uses Camera2 interop for manual ISO, shutter time, focus distance
 * and for RAW (DNG + JPEG) capture. Every hardware feature is checked first; if the device
 * cannot do something, the app reports it and keeps running.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Suppress("DEPRECATION")
class CameraXController(
    private val context: Context,
    private val imageStore: ImageStore,
) : CameraController {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _events = MutableSharedFlow<CameraEvent>(extraBufferCapacity = 64)
    override val events: Flow<CameraEvent> = _events.asSharedFlow()

    private var provider: ProcessCameraProvider? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var previewView: PreviewView? = null

    private var camera: Camera? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    @Volatile
    private var config = CameraConfig()
    @Volatile
    private var capabilities = DeviceCapabilities(hasCamera = false)
    @Volatile
    private var rawSupported = false
    private var rawBound = false
    private var boundKey: BindingKey? = null
    private var attached = false
    private var momentJob: Job? = null
    private var lastFrameEmit = 0L

    private data class BindingKey(
        val video: Boolean,
        val raw: Boolean,
        val analysis: Boolean,
        val resolution: ResolutionPreset,
    )

    // ---------------------------------------------------------------- lifecycle

    override fun attach(owner: LifecycleOwner, view: PreviewView) {
        lifecycleOwner = owner
        previewView = view
        view.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        view.scaleType = PreviewView.ScaleType.FILL_CENTER
        applyPreviewLook()
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                provider = future.get()
                attached = true
                bindUseCases()
            } catch (e: Exception) {
                Log.e(TAG, "Camera provider not available", e)
                emit(CameraEvent.Failure(FailureKind.CAMERA, "Kamera konnte nicht gestartet werden"))
            }
        }, mainExecutor)
    }

    override fun applyConfig(config: CameraConfig) {
        val previous = this.config
        this.config = config
        applyPreviewLook()
        if (!attached) return
        val key = bindingKey(config)
        if (key != boundKey) {
            bindUseCases()
        } else {
            applyDynamicControls()
        }
        // Video stop when leaving video mode, moment burst cancel when leaving moment mode
        if (previous.mode == ShotMode.VIDEO && config.mode != ShotMode.VIDEO) stopVideo()
        if (previous.mode == ShotMode.MOMENT && config.mode != ShotMode.MOMENT) cancelMomentJob()
    }

    override fun release() {
        cancelMomentJob()
        stopVideo()
        scope.cancel()
        runCatching { provider?.unbindAll() }
        cameraExecutor.shutdown()
        analysisExecutor.shutdown()
    }

    // ---------------------------------------------------------------- binding

    private fun bindingKey(config: CameraConfig): BindingKey {
        val video = config.mode.isVideo
        val raw = config.raw && rawSupported && (config.mode == ShotMode.FOTO || config.mode == ShotMode.PRO)
        val analysis = (config.histogram || config.peaking) && !video
        return BindingKey(video, raw, analysis, config.resolution)
    }

    private fun bindUseCases() {
        val ok = bindInternal()
        if (!ok && rawSupported && config.raw) {
            // RAW binding failed on this device: fall back to normal JPEG and tell the user
            rawSupported = false
            emit(CameraEvent.CapabilitiesChanged(capabilities.copy(supportsRaw = false)))
            emit(CameraEvent.Failure(FailureKind.RAW, "RAW wird von diesem Gerät nicht unterstützt"))
            bindInternal()
        }
    }

    private fun bindInternal(): Boolean {
        val prov = provider ?: return false
        val owner = lifecycleOwner ?: return false
        val view = previewView ?: return false
        val key = bindingKey(config)
        val useRaw = key.raw
        return try {
            prov.unbindAll()
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(view.surfaceProvider)
            this.preview = preview
            val useCases = mutableListOf<androidx.camera.core.UseCase>(preview)

            if (key.video) {
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.fromOrderedList(
                            listOf(Quality.FHD, Quality.HD, Quality.SD),
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                        ),
                    )
                    .build()
                val vc = VideoCapture.withOutput(recorder)
                videoCapture = vc
                imageCapture = null
                imageAnalysis = null
                useCases += vc
            } else {
                val builder = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(config.flash.toCameraX())
                    .setResolutionSelector(resolutionSelector(config.resolution))
                if (useRaw) builder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
                val ic = builder.build()
                imageCapture = ic
                useCases += ic

                if (key.analysis) {
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(640, 480),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                    ),
                                )
                                .build(),
                        )
                        .build()
                    analysis.setAnalyzer(analysisExecutor) { image -> analyze(image) }
                    imageAnalysis = analysis
                    useCases += analysis
                } else {
                    imageAnalysis = null
                }
                videoCapture = null
            }

            val cam = prov.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, *useCases.toTypedArray())
            camera = cam
            rawBound = useRaw
            boundKey = key
            readCapabilities(cam)
            applyDynamicControls()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Binding failed", e)
            imageCapture = null
            videoCapture = null
            imageAnalysis = null
            emit(CameraEvent.Failure(FailureKind.CAMERA, "Kamera konnte nicht gestartet werden"))
            false
        }
    }

    private fun resolutionSelector(preset: ResolutionPreset): ResolutionSelector {
        return when (preset) {
            ResolutionPreset.MAX -> ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                .build()
            ResolutionPreset.HIGH -> ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(4032, 3024), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                )
                .build()
            ResolutionPreset.MEDIUM -> ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(2048, 1536), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                )
                .build()
        }
    }

    // ---------------------------------------------------------------- capabilities

    private fun readCapabilities(cam: Camera) {
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val available = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val rawHardware = available.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        val manualHardware = available.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
        val rawCamerax = rawHardware && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
            ImageCapture.getImageCaptureCapabilities(cam.cameraInfo)
                .supportedOutputFormats
                .contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
        }.getOrDefault(false)
        rawSupported = rawCamerax

        val isoRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exposureRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val hasFlash = info.getCameraCharacteristic(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f

        capabilities = DeviceCapabilities(
            hasCamera = true,
            hasFlash = hasFlash,
            supportsRaw = rawCamerax,
            supportsManualExposure = manualHardware && isoRange != null && exposureRange != null,
            supportsManualFocus = minFocus > 0f,
            isoRange = isoRange?.let { it.lower..it.upper } ?: DeviceCapabilities().isoRange,
            exposureRangeNs = exposureRange?.let { it.lower..it.upper } ?: DeviceCapabilities().exposureRangeNs,
            minFocusDistance = minFocus,
            maxZoomRatio = maxZoom,
        )
        emit(CameraEvent.CapabilitiesChanged(capabilities))
    }

    // ---------------------------------------------------------------- dynamic controls

    private fun applyPreviewLook() {
        val view = previewView ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val look = config.look
            if (look == FilmLook.STANDARD) {
                view.setRenderEffect(null)
            } else {
                val filter = ColorMatrixColorFilter(ColorMatrix(look.matrixValues()))
                view.setRenderEffect(RenderEffect.createColorFilterEffect(filter))
            }
        }
    }

    private fun applyDynamicControls() {
        val cam = camera ?: return
        imageCapture?.flashMode = config.flash.toCameraX()
        if (config.mode.isVideo) return
        val c2 = runCatching { Camera2CameraControl.from(cam.cameraControl) }.getOrNull() ?: return
        runCatching {
            val options = CaptureRequestOptions.Builder()
            val manual = config.manual
            val caps = capabilities
            if (manual != null && caps.supportsManualExposure) {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                options.setCaptureRequestOption(
                    CaptureRequest.SENSOR_SENSITIVITY,
                    manual.iso.coerceIn(caps.isoRange.first, caps.isoRange.last),
                )
                options.setCaptureRequestOption(
                    CaptureRequest.SENSOR_EXPOSURE_TIME,
                    manual.exposureNs.coerceIn(caps.exposureRangeNs.first, caps.exposureRangeNs.last),
                )
            } else {
                // Automatic exposure (also when the device has no manual sensor control)
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            if (manual?.focusDiopters != null && caps.supportsManualFocus) {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                options.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, manual.focusDiopters)
            } else {
                options.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                )
            }
            c2.setCaptureRequestOptions(options.build())
        }.onFailure { Log.w(TAG, "Manual controls not applied: ${it.message}") }
    }

    // ---------------------------------------------------------------- focus and zoom

    override fun focusAt(point: FocusPoint, lock: Boolean) {
        val cam = camera ?: return
        val view = previewView ?: return
        if (config.mode.isVideo) return
        runCatching {
            val w = view.width.coerceAtLeast(1)
            val h = view.height.coerceAtLeast(1)
            val meteringPoint = view.meteringPointFactory.createPoint(point.x * w, point.y * h)
            val manualExposure = config.manual != null && capabilities.supportsManualExposure
            val flags = if (manualExposure) {
                FocusMeteringAction.FLAG_AF
            } else {
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
            }
            val builder = FocusMeteringAction.Builder(meteringPoint, flags)
            if (lock) builder.disableAutoCancel()
            val future = cam.cameraControl.startFocusAndMetering(builder.build())
            future.addListener(
                {
                    val converged = runCatching {
                        future.get(1500, TimeUnit.MILLISECONDS).isFocusSuccessful
                    }.getOrDefault(false)
                    emit(CameraEvent.FocusFinished(converged))
                },
                mainExecutor,
            )
        }.onFailure { Log.w(TAG, "Focus failed: ${it.message}") }
    }

    override fun clearFocus() {
        runCatching { camera?.cameraControl?.cancelFocusAndMetering() }
        applyDynamicControls()
    }

    override fun setZoom(linear: Float) {
        runCatching { camera?.cameraControl?.setLinearZoom(linear.coerceIn(0f, 1f)) }
    }

    // ---------------------------------------------------------------- analysis

    private fun analyze(image: ImageProxy) {
        try {
            val wantHistogram = config.histogram
            val wantPeaking = config.peaking
            if (!wantHistogram && !wantPeaking) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastFrameEmit < FRAME_INTERVAL_MS) return
            lastFrameEmit = now
            val plane = image.planes[0]
            val buffer = plane.buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val histogram = if (wantHistogram) {
                HistogramCalculator.compute(bytes, image.width, image.height, plane.rowStride, plane.pixelStride)
            } else {
                null
            }
            val peaking = if (wantPeaking) {
                FocusPeaking.detect(bytes, image.width, image.height, plane.rowStride, plane.pixelStride)
            } else {
                null
            }
            emit(CameraEvent.Frame(FrameData(histogram, peaking)))
        } catch (e: Exception) {
            Log.w(TAG, "Analysis frame failed: ${e.message}")
        } finally {
            image.close()
        }
    }

    // ---------------------------------------------------------------- photos

    override fun capturePhoto() {
        val ic = imageCapture
        if (ic == null) {
            emit(CameraEvent.Failure(FailureKind.CAPTURE, "Kamera ist noch nicht bereit"))
            return
        }
        val snapshot = config
        if (rawBound && snapshot.raw) {
            captureRawAndJpeg(ic, snapshot)
        } else {
            captureSingleJpeg(ic, snapshot)
        }
    }

    private fun captureSingleJpeg(ic: ImageCapture, snapshot: CameraConfig) {
        val tmp = File(context.cacheDir, "shot_${System.currentTimeMillis()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(tmp).build()
        ic.takePicture(
            options,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    if (!tmp.exists()) {
                        emit(CameraEvent.Failure(FailureKind.CAPTURE, "Aufnahme fehlgeschlagen"))
                        return
                    }
                    val uri = savePhoto(tmp, snapshot)
                    tmp.delete()
                    if (uri != null) {
                        emit(CameraEvent.PhotoSaved(uri))
                    } else {
                        emit(CameraEvent.Failure(FailureKind.CAPTURE, "Speichern fehlgeschlagen"))
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    tmp.delete()
                    emit(CameraEvent.Failure(FailureKind.CAPTURE, "Aufnahme fehlgeschlagen: ${exception.message ?: "unbekannt"}"))
                }
            },
        )
    }

    /** Applies the active look and writes the photo into the gallery. Runs on the camera executor. */
    private fun savePhoto(file: File, snapshot: CameraConfig): String? {
        val look = snapshot.look
        val isRetro = snapshot.mode == ShotMode.RETRO
        if (!look.needsPostProcessing && !isRetro) {
            return imageStore.saveJpegFile(file, snapshot.storage)
        }
        val source = decodeSampled(file, MAX_PROCESS_PIXELS) ?: return null
        val processed = LookProcessor.process(source, look, addGrainAndVignette = true)
        val bytes = ByteArrayOutputStream().use { out ->
            processed.compress(Bitmap.CompressFormat.JPEG, 94, out)
            processed.recycle()
            out.toByteArray()
        }
        return imageStore.saveJpeg(bytes, snapshot.storage)
    }

    private fun decodeSampled(file: File, maxPixels: Long): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth > 0 && bounds.outHeight > 0 &&
            (bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > maxPixels
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }

    /** RAW + JPEG: CameraX writes both files, we only clear the pending flag and report the uris. */
    private fun captureRawAndJpeg(ic: ImageCapture, snapshot: CameraConfig) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            captureSingleJpeg(ic, snapshot)
            return
        }
        val resolver = context.contentResolver
        val stamp = System.currentTimeMillis()
        val baseName = "IMG_${stamp}"
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val rawValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$baseName.dng")
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            put(MediaStore.Images.Media.RELATIVE_PATH, snapshot.storage.relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val jpegValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$baseName.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, snapshot.storage.relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val rawUri = runCatching { resolver.insert(collection, rawValues) }.getOrNull()
        val jpegUri = runCatching { resolver.insert(collection, jpegValues) }.getOrNull()
        if (rawUri == null || jpegUri == null) {
            rawUri?.let { runCatching { resolver.delete(it, null, null) } }
            jpegUri?.let { runCatching { resolver.delete(it, null, null) } }
            emit(CameraEvent.Failure(FailureKind.RAW, "RAW-Speichern fehlgeschlagen, mache normales Foto"))
            rawSupported = false
            bindUseCases()
            captureSingleJpeg(ic, snapshot)
            return
        }
        val rawOptions = ImageCapture.OutputFileOptions.Builder(resolver, collection, rawValues).build()
        val jpegOptions = ImageCapture.OutputFileOptions.Builder(resolver, collection, jpegValues).build()
        val remaining = AtomicInteger(2)
        val failed = ConcurrentHashMap<String, String>()

        fun finish() {
            if (remaining.decrementAndGet() != 0) return
            if (failed.isNotEmpty()) {
                runCatching { resolver.delete(rawUri, null, null) }
                runCatching { resolver.delete(jpegUri, null, null) }
                emit(CameraEvent.Failure(FailureKind.RAW, "RAW-Aufnahme fehlgeschlagen"))
                return
            }
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            runCatching { resolver.update(rawUri, done, null, null) }
            runCatching { resolver.update(jpegUri, done, null, null) }
            emit(CameraEvent.PhotoSaved(jpegUri.toString(), rawUri.toString()))
        }

        ic.takePicture(
            rawOptions,
            jpegOptions,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    finish()
                }

                override fun onError(exception: ImageCaptureException) {
                    failed["error"] = exception.message ?: "error"
                    finish()
                }
            },
        )
    }

    // ---------------------------------------------------------------- moment burst

    override fun startMomentBurst() {
        val ic = imageCapture ?: run {
            emit(CameraEvent.Failure(FailureKind.MOMENT, "Kamera ist noch nicht bereit"))
            return
        }
        cancelMomentJob()
        momentJob = scope.launch {
            val files = mutableListOf<File>()
            val start = SystemClock.elapsedRealtime()
            while (MomentBurst.nextStep(SystemClock.elapsedRealtime() - start, files.size) == MomentBurst.Step.CAPTURE) {
                val file = File(context.cacheDir, "moment_${start}_${files.size}.jpg")
                val saved = suspendCancellableCoroutine<Boolean> { continuation ->
                    val options = ImageCapture.OutputFileOptions.Builder(file).build()
                    ic.takePicture(
                        options,
                        cameraExecutor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                if (continuation.isActive) continuation.resume(file.exists() && file.length() > 0L)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                file.delete()
                                if (continuation.isActive) continuation.resume(false)
                            }
                        },
                    )
                }
                if (saved) files.add(file) else file.delete()
                if (files.size < MomentBurst.MAX_FRAMES) delay(MomentBurst.MIN_INTERVAL_MS)
            }
            if (files.isEmpty()) {
                emit(CameraEvent.Failure(FailureKind.MOMENT, "Moment-Aufnahme fehlgeschlagen"))
            } else {
                emit(CameraEvent.MomentReady(files.toList()))
            }
        }
    }

    private fun cancelMomentJob() {
        momentJob?.cancel()
        momentJob = null
    }

    override fun finishMoment(frames: List<File>, keepIndex: Int, look: FilmLook, storage: StorageLocation) {
        scope.launch(Dispatchers.IO) {
            val keep = frames.getOrNull(keepIndex)
            var uri: String? = null
            if (keep != null && keep.exists()) {
                val snapshotLike = config.copy(look = look, storage = storage)
                uri = if (look.needsPostProcessing) savePhoto(keep, snapshotLike) else imageStore.saveJpegFile(keep, storage)
            }
            frames.forEach { runCatching { it.delete() } }
            if (uri != null) {
                emit(CameraEvent.PhotoSaved(uri))
            } else {
                emit(CameraEvent.Failure(FailureKind.CAPTURE, "Speichern fehlgeschlagen"))
            }
        }
    }

    override fun discardMoment(frames: List<File>) {
        scope.launch(Dispatchers.IO) {
            frames.forEach { runCatching { it.delete() } }
        }
    }

    // ---------------------------------------------------------------- video

    override fun startVideo(withAudio: Boolean) {
        val vc = videoCapture
        if (vc == null) {
            emit(CameraEvent.Failure(FailureKind.VIDEO, "Video ist noch nicht bereit"))
            return
        }
        if (activeRecording != null) return
        runCatching {
            val name = "VID_${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Kamera")
                }
            }
            val options = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                .setContentValues(values)
                .build()
            var pending = vc.output.prepareRecording(context, options)
            if (withAudio) pending = runCatching { pending.withAudioEnabled() }.getOrDefault(pending)
            activeRecording = pending.start(cameraExecutor) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    activeRecording = null
                    val uri = if (!event.hasError()) event.outputResults.outputUri?.toString() else null
                    val error = if (event.hasError()) "Video-Aufnahme fehlgeschlagen (${event.error})" else null
                    emit(CameraEvent.VideoSaved(uri, error))
                }
            }
            emit(CameraEvent.RecordingStarted(true))
        }.onFailure {
            activeRecording = null
            emit(CameraEvent.RecordingStarted(false))
            emit(CameraEvent.Failure(FailureKind.VIDEO, "Video konnte nicht gestartet werden"))
        }
    }

    override fun stopVideo() {
        runCatching { activeRecording?.stop() }
        activeRecording = null
    }

    // ---------------------------------------------------------------- helpers

    private fun emit(event: CameraEvent) {
        _events.tryEmit(event)
    }

    private fun FlashMode.toCameraX(): Int = when (this) {
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
    }

    private companion object {
        const val TAG = "CameraXController"
        const val FRAME_INTERVAL_MS = 55L
        const val MAX_PROCESS_PIXELS = 16_000_000L
    }
}
