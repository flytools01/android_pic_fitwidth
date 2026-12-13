package app.fitwidth

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FitWidthTheme {
                EditorRoute()
            }
        }
    }
}

@Composable
private fun EditorRoute(viewModel: EditorViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val pickPhoto = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) viewModel.onPhotoPicked(uri)
    }
    val readPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        viewModel.onReadPermissionResult(result.values.any { granted -> granted })
    }
    val writePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onWritePermissionResult(granted)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                EditorEvent.RequestReadPermission ->
                    readPermission.launch(MediaPermissions.readPermissions())
                EditorEvent.RequestWritePermission -> {
                    val permission = MediaPermissions.writePermission()
                    if (permission == null) {
                        viewModel.onWritePermissionResult(true)
                    } else {
                        writePermission.launch(permission)
                    }
                }
            }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    EditorScreen(
        state = state,
        onChoosePhoto = {
            pickPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        },
        onResize = viewModel::onResizeClicked,
        onOpenSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                },
            )
        },
    )
}
