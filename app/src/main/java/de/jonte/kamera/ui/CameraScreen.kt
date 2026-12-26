package de.jonte.kamera.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.jonte.kamera.BuildConfig
import de.jonte.kamera.CameraViewModel
import de.jonte.kamera.camera.FrameData
import de.jonte.kamera.core.FilmLook
import de.jonte.kamera.core.FlashMode
import de.jonte.kamera.core.GridMode
import de.jonte.kamera.core.ManualControls
import de.jonte.kamera.core.MomentBurst
import de.jonte.kamera.core.ResolutionPreset
import de.jonte.kamera.core.ShotMode
import de.jonte.kamera.core.StorageLocation
import de.jonte.kamera.ui.theme.Accent
import de.jonte.kamera.ui.theme.Ink
import de.jonte.kamera.ui.theme.InkSoft
import de.jonte.kamera.ui.theme.Paper
import de.jonte.kamera.ui.theme.PillBackground
import de.jonte.kamera.ui.theme.PillBorder
import de.jonte.kamera.ui.theme.RecRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CameraRoute(vm: CameraViewModel) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val frames by vm.frames.collectAsStateWithLifecycle()

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var audioGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }
    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { audioGranted = it }
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        if (!cameraGranted) cameraLauncher.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(cameraGranted) {
        if (cameraGranted && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            legacyLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(2800)
            vm.consumeMessage()
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        if (!cameraGranted) {
            PermissionScreen(onRequest = { cameraLauncher.launch(Manifest.permission.CAMERA) })
        } else {
            Viewfinder(
                state = state,
                frames = frames,
                vm = vm,
                onShutter = {
                    if (state.mode == ShotMode.VIDEO && !state.recording && !audioGranted) {
                        audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                    vm.onShutter(audioAllowed = audioGranted)
                },
            )
            if (state.galleryOpen) {
                GalleryScreen(
                    state = state,
                    imageStore = vm.imageStore,
                    onBack = vm::closeGallery,
                    onOpenSettings = vm::openSettings,
                    onRefresh = vm::refreshGallery,
                )
            }
            state.moment?.let { moment ->
                MomentReview(
                    frames = moment.frames,
                    selectedIndex = moment.selectedIndex,
                    bitmaps = moment.bitmaps,
                    onSelect = vm::onMomentSelect,
                    onKeep = vm::onMomentKeep,
                    onDiscard = vm::onMomentDiscard,
                )
            }
            if (state.settingsOpen) {
                SettingsSheet(state = state, vm = vm)
            }
        }
        state.message?.let { message ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 148.dp, start = 24.dp, end = 24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE626211A))
                    .border(1.dp, PillBorder, RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(text = message, color = Paper, fontSize = 13.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Kamera", color = Paper, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Text(
            "Kamera braucht Zugriff auf die Kamera, um Bilder aufzunehmen.",
            color = Paper.copy(alpha = 0.7f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        PillButton(text = "Zugriff erlauben", active = true, onClick = onRequest)
    }
}

@Composable
private fun Viewfinder(
    state: de.jonte.kamera.CameraUiState,
    frames: FrameData,
    vm: CameraViewModel,
    onShutter: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    LaunchedEffect(previewView, lifecycleOwner) {
        vm.attachPreview(lifecycleOwner, previewView)
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Approximation of the look in the live preview (vignette, warm wash)
        LookOverlay(state.effectiveLook, Modifier.fillMaxSize())

        // Tap = focus, pinch = zoom
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.mode) {
                    detectTapGestures { offset ->
                        vm.onTapFocus(offset.x / size.width, offset.y / size.height)
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        vm.onZoomGesture(zoomChange)
                    }
                },
        )

        GridOverlay(state.grid, Modifier.fillMaxSize())
        if (state.peaking && state.mode == ShotMode.PRO) {
            PeakingOverlay(frames.peaking, Modifier.fillMaxSize())
        }
        FocusReticle(state.focus, Modifier.fillMaxSize())

        // Top: three small pills only
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopPills(state = state, vm = vm)
            if (state.lookMenuOpen) {
                Spacer(Modifier.height(10.dp))
                LookChooser(state = state, vm = vm)
            }
            if (state.bursting) {
                Spacer(Modifier.height(10.dp))
                PillLabel("Moment läuft …")
            }
            if (state.recording) {
                Spacer(Modifier.height(10.dp))
                RecordingIndicator()
            }
        }

        // Histogram: bottom left, above the controls
        if (state.histogram) {
            HistogramOverlay(
                histogram = frames.histogram,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 14.dp, bottom = 160.dp),
            )
        }

        // Pro strip slides in from the right
        AnimatedVisibility(
            visible = state.mode == ShotMode.PRO && state.moment == null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .navigationBarsPadding()
                .padding(end = 8.dp, bottom = 80.dp),
        ) {
            ProPanel(state = state, vm = vm)
        }

        // Bottom: thumbnail, shutter, swipeable mode strip
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ThumbnailButton(state, onClick = vm::openGallery)
            ShutterButton(state = state, onClick = onShutter)
            ModeStrip(state = state, onModeSelected = vm::selectMode)
        }
    }
}

@Composable
private fun TopPills(state: de.jonte.kamera.CameraUiState, vm: CameraViewModel) {
    val flashLabel = when {
        state.effectiveFlash == FlashMode.ON -> "An"
        state.effectiveFlash == FlashMode.AUTO -> "Auto"
        else -> "Aus"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PillButton(
            text = "Film-Look · ${state.effectiveLook.displayName}",
            active = state.lookMenuOpen || state.effectiveLook != FilmLook.STANDARD,
            onClick = vm::toggleLookMenu,
        )
        PillButton(
            text = "Blitz · $flashLabel",
            active = state.effectiveFlash != FlashMode.OFF,
            onClick = vm::onFlashClick,
        )
        PillButton(
            text = "Histogramm",
            active = state.histogram,
            onClick = vm::onHistogramClick,
        )
    }
}

@Composable
private fun PillLabel(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(PillBackground)
            .border(1.dp, PillBorder, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(text, color = Paper, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RecordingIndicator() {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(PillBackground)
            .border(1.dp, PillBorder, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(RecRed))
        Text("REC", color = Paper, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookChooser(state: de.jonte.kamera.CameraUiState, vm: CameraViewModel) {
    Column(
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(PillBackground)
            .border(1.dp, PillBorder, RoundedCornerShape(18.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            maxItemsInEachRow = 3,
        ) {
            FilmLook.entries.forEach { look ->
                PillButton(
                    text = look.displayName,
                    active = look == state.effectiveLook,
                    onClick = { vm.selectLook(look) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = state.effectiveLook.description,
            color = Paper.copy(alpha = 0.65f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ProPanel(state: de.jonte.kamera.CameraUiState, vm: CameraViewModel) {
    val pro = state.pro
    Column(
        modifier = Modifier
            .width(76.dp)
            .height(320.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(PillBackground)
            .border(1.dp, PillBorder, RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VerticalSlider(
            label = "ISO",
            valueText = if (pro.supportedExposure) ManualControls.formatIso(pro.iso) else "n/v",
            progress = pro.isoProgress,
            enabled = pro.supportedExposure,
            onChange = vm::onProIso,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.height(10.dp))
        VerticalSlider(
            label = "Zeit",
            valueText = if (pro.supportedExposure) ManualControls.formatShutter(pro.exposureNs) else "n/v",
            progress = pro.shutterProgress,
            enabled = pro.supportedExposure,
            onChange = vm::onProShutter,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.height(10.dp))
        VerticalSlider(
            label = "Fokus",
            valueText = when {
                !pro.supportedFocus -> "n/v"
                pro.manualFocus -> ManualControls.formatFocus(pro.focusDiopters)
                else -> "AF"
            },
            progress = if (pro.supportedFocus) pro.focusProgress else 0f,
            enabled = pro.supportedFocus,
            onChange = vm::onProFocus,
            modifier = Modifier.weight(1f),
        )
        if (pro.supportedFocus && pro.manualFocus) {
            Spacer(Modifier.height(8.dp))
            PillButton(text = "AF", onClick = vm::onProAutoFocus)
        }
        if (!pro.supportedExposure || !pro.supportedFocus) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Gerät kann nicht alle Pro-Regler",
                color = Paper.copy(alpha = 0.5f),
                fontSize = 8.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ThumbnailButton(state: de.jonte.kamera.CameraUiState, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val thumb = state.lastThumbnail
        if (thumb != null) {
            androidx.compose.foundation.Image(
                bitmap = thumb.asImageBitmap(),
                contentDescription = "Galerie öffnen",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Text("Bilder", color = Paper.copy(alpha = 0.6f), fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ShutterButton(state: de.jonte.kamera.CameraUiState, onClick: () -> Unit) {
    val recording = state.mode == ShotMode.VIDEO && state.recording
    val blocked = state.capturing || state.bursting || (state.mode == ShotMode.MOMENT && state.moment != null)
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(enabled = !blocked, onClick = onClick)
            .padding(5.dp)
            .border(3.5.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            recording -> Box(Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(RecRed))
            state.mode == ShotMode.VIDEO -> Box(Modifier.size(58.dp).clip(CircleShape).background(RecRed))
            state.bursting -> Box(Modifier.size(58.dp).clip(CircleShape).background(Accent))
            state.mode == ShotMode.RETRO -> Box(Modifier.size(58.dp).clip(CircleShape).background(Color(0xFFFFE2B8)))
            state.mode == ShotMode.MOMENT -> Box(Modifier.size(58.dp).clip(CircleShape).background(Accent))
            else -> Box(Modifier.size(58.dp).clip(CircleShape).background(Paper))
        }
        if (state.capturing) {
            CircularProgressIndicator(modifier = Modifier.size(42.dp), color = Ink, strokeWidth = 2.5.dp)
        }
    }
}

@Composable
private fun ModeStrip(state: de.jonte.kamera.CameraUiState, onModeSelected: (ShotMode) -> Unit) {
    val scope = rememberCoroutineScope()
    val modes = ShotMode.entries
    val pagerState = rememberPagerState(initialPage = state.mode.ordinal, pageCount = { modes.size })

    LaunchedEffect(pagerState) {
        snapshotFlowSettledPage(pagerState).collect { page ->
            val mode = modes[page]
            if (mode != state.mode) onModeSelected(mode)
        }
    }
    LaunchedEffect(state.mode) {
        val target = state.mode.ordinal
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.width(130.dp).height(48.dp),
        pageSize = PageSize.Fixed(86.dp),
        contentPadding = PaddingValues(horizontal = 22.dp),
        pageSpacing = 0.dp,
    ) { page ->
        val mode = modes[page]
        val selected = page == pagerState.currentPage
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { scope.launch { pagerState.animateScrollToPage(page) } },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = mode.label,
                color = if (selected) Accent else Paper.copy(alpha = 0.55f),
                fontSize = if (selected) 15.sp else 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MomentReview(
    frames: List<java.io.File>,
    selectedIndex: Int,
    bitmaps: List<android.graphics.Bitmap?>,
    onSelect: (Int) -> Unit,
    onKeep: () -> Unit,
    onDiscard: () -> Unit,
) {
    val count = frames.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = selectedIndex.coerceIn(0, count - 1), pageCount = { count })
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlowSettledPage(pagerState).collect { page -> onSelect(page) }
    }
    LaunchedEffect(selectedIndex) {
        if (pagerState.currentPage != selectedIndex && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(selectedIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Moment", color = Paper, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Wischen zum Vergleichen · ${MomentBurst.selectionLabel(selectedIndex, frames.size)}",
                    color = Paper.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                )
            }
            IconButton(onClick = onDiscard) {
                Icon(Icons.Default.Close, contentDescription = "Verwerfen", tint = Paper)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            val bitmap = bitmaps.getOrNull(page)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (bitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Moment-Bild ${page + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CircularProgressIndicator(color = Accent)
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            items(frames.size) { index ->
                val bitmap = bitmaps.getOrNull(index)
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(
                            width = if (index == selectedIndex) 2.dp else 1.dp,
                            color = if (index == selectedIndex) Accent else PillBorder,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .clickable { scope.launch { pagerState.animateScrollToPage(index) } },
                ) {
                    if (bitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Bild ${index + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, PillBorder, RoundedCornerShape(50))
                    .clickable(onClick = onDiscard),
                contentAlignment = Alignment.Center,
            ) {
                Text("Verwerfen", color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Accent)
                    .clickable(onClick = onKeep),
                contentAlignment = Alignment.Center,
            ) {
                Text("Behalten", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsSheet(state: de.jonte.kamera.CameraUiState, vm: CameraViewModel) {
    ModalBottomSheet(
        onDismissRequest = vm::closeSettings,
        containerColor = InkSoft,
        contentColor = Paper,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(top = 22.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text("Einstellungen", color = Paper, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("RAW (DNG)", color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (state.capabilities.supportsRaw) {
                            "Speichert zusätzlich ein RAW-Bild (Foto & Pro)."
                        } else {
                            "Dieses Gerät unterstützt kein RAW. Die Option bleibt aus."
                        },
                        color = Paper.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = state.rawEnabled && state.capabilities.supportsRaw,
                    onCheckedChange = vm::setRaw,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Ink,
                        checkedTrackColor = Accent,
                        uncheckedThumbColor = Paper.copy(alpha = 0.7f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.12f),
                        uncheckedBorderColor = PillBorder,
                    ),
                )
            }

            OptionRow(
                title = "Auflösung",
                options = ResolutionPreset.entries,
                selected = state.resolution,
                label = { it.label },
                onSelect = vm::setResolution,
            )
            OptionRow(
                title = "Speicherort",
                options = StorageLocation.entries,
                selected = state.storage,
                label = { it.label },
                onSelect = vm::setStorage,
            )
            OptionRow(
                title = "Raster",
                options = GridMode.entries,
                selected = state.grid,
                label = { it.label },
                onSelect = vm::setGrid,
            )
            Text(
                "Kamera ${BuildConfig.VERSION_NAME}",
                color = Paper.copy(alpha = 0.35f),
                fontSize = 11.sp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> OptionRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                PillButton(
                    text = label(option),
                    active = option == selected,
                    onClick = { onSelect(option) },
                )
            }
        }
    }
}

/** Collects the settled page of a pager as a flow without extra dependencies. */
private fun snapshotFlowSettledPage(pagerState: androidx.compose.foundation.pager.PagerState) =
    androidx.compose.runtime.snapshotFlow { pagerState.settledPage }
