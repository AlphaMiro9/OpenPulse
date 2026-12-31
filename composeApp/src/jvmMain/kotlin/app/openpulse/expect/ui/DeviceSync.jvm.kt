package app.openpulse.expect.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.system.exitProcess

actual val canScanCodes: Boolean = false

@Composable
actual fun CodeScanner(
    onCode: (String) -> Unit,
    modifier: Modifier,
) = Unit

// The same exit a restored backup takes; Desktop has no relaunch of its own.
actual fun restartAfterSyncedSettings() {
    exitProcess(0)
}
