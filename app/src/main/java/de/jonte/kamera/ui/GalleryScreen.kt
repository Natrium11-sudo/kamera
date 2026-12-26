package de.jonte.kamera.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.jonte.kamera.CameraUiState
import de.jonte.kamera.data.GalleryItem
import de.jonte.kamera.data.ImageStore
import de.jonte.kamera.ui.theme.Accent
import de.jonte.kamera.ui.theme.Ink
import de.jonte.kamera.ui.theme.Paper
import de.jonte.kamera.ui.theme.PillBorder

@Composable
fun GalleryScreen(
    state: CameraUiState,
    imageStore: ImageStore,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    var viewerItem by remember { mutableStateOf<GalleryItem?>(null) }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Zurück", tint = Paper)
                }
                Column(Modifier.weight(1f)) {
                    Text("Galerie", color = Paper, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${state.gallery.size} Bilder · ${state.storage.label}",
                        color = Paper.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Aktualisieren", tint = Paper)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Einstellungen", tint = Paper)
                }
            }

            when {
                state.galleryLoading && state.gallery.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Accent)
                    }
                }
                state.gallery.isEmpty() -> {
                    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Noch keine Bilder in ${state.storage.label}.",
                            color = Paper.copy(alpha = 0.6f),
                            fontSize = 14.sp,
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp),
                    ) {
                        items(state.gallery, key = { it.uri }) { item ->
                            GalleryCell(item = item, imageStore = imageStore, onClick = { viewerItem = item })
                        }
                    }
                }
            }
        }

        viewerItem?.let { item ->
            ImageViewer(item = item, imageStore = imageStore, onClose = { viewerItem = null })
        }
    }
}

@Composable
private fun GalleryCell(item: GalleryItem, imageStore: ImageStore, onClick: () -> Unit) {
    val bitmap by produceState<Bitmap?>(initialValue = imageStore.loadThumbnail(item.uri, 160), item.uri) {
        if (value == null) {
            value = runCatching { imageStore.loadThumbnail(item.uri, 160) }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick),
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (item.isRaw) {
            Text(
                text = "RAW",
                color = Ink,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Accent)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun ImageViewer(item: GalleryItem, imageStore: ImageStore, onClose: () -> Unit) {
    val bitmap by produceState<Bitmap?>(initialValue = null, item.uri) {
        value = runCatching { imageStore.loadBitmap(item.uri, 2048) }.getOrNull()
    }
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose),
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.fileName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(top = 72.dp, bottom = 24.dp),
            )
        } else {
            CircularProgressIndicator(color = Accent, modifier = Modifier.align(Alignment.Center))
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(8.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, PillBorder, RoundedCornerShape(50)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Schließen", tint = Paper)
                }
            }
            Text(
                text = item.fileName,
                color = Paper.copy(alpha = 0.85f),
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
