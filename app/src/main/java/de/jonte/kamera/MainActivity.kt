package de.jonte.kamera

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.jonte.kamera.camera.CameraXController
import de.jonte.kamera.data.AndroidImageStore
import de.jonte.kamera.data.PrefsSettingsStore
import de.jonte.kamera.ui.CameraRoute
import de.jonte.kamera.ui.theme.KameraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KameraTheme {
                KameraApp()
            }
        }
    }
}

@Composable
private fun KameraApp() {
    val context = LocalContext.current.applicationContext
    val vm: CameraViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val imageStore = AndroidImageStore(context)
                CameraViewModel(
                    controller = CameraXController(context, imageStore),
                    imageStore = imageStore,
                    settingsStore = PrefsSettingsStore(context),
                )
            }
        },
    )
    CameraRoute(vm)
}
