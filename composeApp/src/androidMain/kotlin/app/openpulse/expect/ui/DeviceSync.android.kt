package app.openpulse.expect.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.openpulse.extension.findActivity
import app.openpulse.ui.component.QrScanner
import app.openpulse.ui.theme.typo
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.login_sync_allow_camera
import openpulse.composeapp.generated.resources.login_sync_camera_blocked
import openpulse.composeapp.generated.resources.login_sync_camera_needed
import openpulse.composeapp.generated.resources.login_sync_no_camera
import openpulse.composeapp.generated.resources.login_sync_open_settings
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform.getKoin

actual val canScanCodes: Boolean = true

@Composable
actual fun CodeScanner(
    onCode: (String) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    // Camera, plus the local network on Android 17+, without which devices at home are not found.
    val permissions = remember { loginSyncPermissions() }

    fun allowed() = permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(allowed()) }
    var blocked by remember { mutableStateOf(false) }
    var noCamera by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            granted = allowed()
            blocked = !granted && !context.findActivity().shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(permissions.toTypedArray()) }
    // Back from the system settings.
    LifecycleResumeEffect(Unit) {
        granted = allowed()
        onPauseOrDispose { }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            noCamera -> Note(stringResource(Res.string.login_sync_no_camera))

            granted -> QrScanner(onResult = onCode, onCameraUnavailable = { noCamera = true }, modifier = Modifier.fillMaxSize())

            blocked ->
                Note(stringResource(Res.string.login_sync_camera_blocked), stringResource(Res.string.login_sync_open_settings)) {
                    context.openAppSettings()
                }

            else ->
                Note(stringResource(Res.string.login_sync_camera_needed), stringResource(Res.string.login_sync_allow_camera)) {
                    launcher.launch(permissions.toTypedArray())
                }
        }
    }
}

@Composable
private fun Note(
    text: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        Modifier.padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, style = typo().bodyMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

actual fun restartAfterSyncedSettings() {
    val context: Context = getKoin().get()
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
    context.startActivity(Intent.makeRestartActivityTask(launch?.component))
    Runtime.getRuntime().exit(0)
}
