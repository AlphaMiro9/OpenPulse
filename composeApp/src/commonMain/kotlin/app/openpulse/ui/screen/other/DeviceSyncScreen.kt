package app.openpulse.ui.screen.other

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.openpulse.Platform
import app.openpulse.domain.data.model.devicesync.DeviceSyncState
import app.openpulse.domain.data.model.devicesync.LinkTrouble
import app.openpulse.domain.data.model.devicesync.LinkedDevice
import app.openpulse.expect.copyToClipboard
import app.openpulse.expect.ui.CodeScanner
import app.openpulse.expect.ui.DesktopMiniPlayerClearance
import app.openpulse.expect.ui.PendingSettingsCard
import app.openpulse.expect.ui.SyncProblemBox
import app.openpulse.expect.ui.canScanCodes
import app.openpulse.expect.ui.restartAfterSyncedSettings
import app.openpulse.expect.ui.syncedAgo
import app.openpulse.getPlatform
import app.openpulse.ui.component.GlassAlertDialog
import app.openpulse.ui.component.QrCodeImage
import app.openpulse.ui.component.SettingGroup
import app.openpulse.ui.component.SettingItem
import app.openpulse.ui.component.TopSearch
import app.openpulse.ui.icon.ArrowBackIosNew
import app.openpulse.ui.icon.QrCode2
import app.openpulse.ui.icon.QrCodeScanner
import app.openpulse.ui.icon.SimpIcons
import app.openpulse.ui.icon.Smartphone
import app.openpulse.ui.icon.Sync
import app.openpulse.ui.theme.typo
import app.openpulse.viewModel.DeviceSyncViewModel
import openpulse.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private enum class Pairing { NONE, SHOW, SCAN }

/** The user's own devices: adding one, what they exchange and how. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSyncScreen(
    navController: NavController,
    innerPadding: PaddingValues,
    viewModel: DeviceSyncViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pending by viewModel.pendingSettings.collectAsStateWithLifecycle()
    val joining by viewModel.joining.collectAsStateWithLifecycle()
    var pairing by rememberSaveable { mutableStateOf(Pairing.NONE) }
    var removing by remember { mutableStateOf<LinkedDevice?>(null) }

    // Whichever side scanned: once a new device is there, the code has done its work.
    val count = state.link.devices.size
    var known by rememberSaveable { mutableStateOf(count) }
    LaunchedEffect(count) {
        if (count > known) pairing = Pairing.NONE
        known = count
    }
    LaunchedEffect(pairing) { if (pairing == Pairing.SHOW) viewModel.showCode() else viewModel.hideCode() }
    DisposableEffect(viewModel) { onDispose { viewModel.hideCode() } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text(stringResource(Res.string.op_sync_title), style = typo().titleMedium) },
            navigationIcon = {
                // Desktop's top row already has a back button.
                if (!TopSearch.shown.value) {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(SimpIcons.ArrowBackIosNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(Res.string.op_sync_intro), style = typo().bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.link.trouble?.let { SyncProblemBox(troubleText(it)) }
                pending?.let {
                    PendingSettingsCard(
                        pending = it,
                        differ = stringResource(Res.string.op_sync_settings_differ),
                        onNotNow = viewModel::dismissSettings,
                        onApply = { viewModel.applySettings(::restartAfterSyncedSettings) },
                    )
                }
                state.link.devices.forEach { DeviceRow(it, onRemove = { removing = it }) }
                AnimatedContent(pairing) { shown ->
                    when (shown) {
                        Pairing.NONE ->
                            // One above the other on a phone, where two beside each other cut their words off.
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                maxItemsInEachRow = if (canScanCodes) 1 else 2,
                            ) {
                                Button(onClick = { pairing = if (canScanCodes) Pairing.SCAN else Pairing.SHOW }, Modifier.weight(1f)) {
                                    Icon(if (canScanCodes) SimpIcons.QrCodeScanner else SimpIcons.QrCode2, null, Modifier.size(20.dp))
                                    Text(
                                        stringResource(if (canScanCodes) Res.string.op_sync_scan_code else Res.string.op_sync_add),
                                        Modifier.padding(start = 8.dp),
                                        color = LocalContentColor.current,
                                        maxLines = 1,
                                    )
                                }
                                if (canScanCodes) {
                                    OutlinedButton(onClick = { pairing = Pairing.SHOW }, Modifier.weight(1f)) {
                                        Icon(SimpIcons.QrCode2, null, Modifier.size(20.dp))
                                        Text(stringResource(Res.string.op_sync_show_code), Modifier.padding(start = 8.dp), color = LocalContentColor.current, maxLines = 1)
                                    }
                                } else if (state.paired) {
                                    SyncNow(state, viewModel::syncNow, Modifier.weight(1f))
                                }
                            }

                        Pairing.SHOW ->
                            PairingBox(stringResource(Res.string.op_sync_show_hint), onCancel = { pairing = Pairing.NONE }) {
                                val code = state.link.invite
                                Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                                    if (code == null) CircularProgressIndicator() else QrCodeImage(code, Modifier.fillMaxSize())
                                }
                                if (code != null) {
                                    TextButton(onClick = { copyToClipboard("OpenPulse", code) }) { Text(stringResource(Res.string.op_sync_copy_code), color = LocalContentColor.current) }
                                }
                                if (!canScanCodes) PasteCode(joining, viewModel::isCode, viewModel::join)
                            }

                        Pairing.SCAN ->
                            PairingBox(stringResource(Res.string.op_sync_scan_hint), onCancel = { pairing = Pairing.NONE }) {
                                Box(
                                    Modifier
                                        .widthIn(max = 320.dp)
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (joining) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            CircularProgressIndicator()
                                            Text(stringResource(Res.string.op_sync_connecting), style = typo().bodyMedium)
                                        }
                                    } else {
                                        CodeScanner(
                                            onCode = {
                                                if (viewModel.isCode(it)) {
                                                    viewModel.join(it)
                                                }
                                            },
                                            Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                    }
                }
                if (canScanCodes && state.paired && pairing == Pairing.NONE) SyncNow(state, viewModel::syncNow, Modifier.fillMaxWidth())
                Text(
                    stringResource(Res.string.op_sync_encrypted),
                    style = typo().bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(Modifier.widthIn(max = 752.dp).fillMaxWidth()) {
                val options = state.options
                SettingGroup(title = stringResource(Res.string.op_sync_what)) {
                    SettingItem(
                        title = stringResource(Res.string.op_sync_library),
                        subtitle = stringResource(Res.string.op_sync_library_hint),
                        switch = options.library to { on -> viewModel.change { it.copy(library = on) } },
                    )
                    SettingItem(
                        title = stringResource(Res.string.op_sync_history),
                        subtitle = stringResource(Res.string.op_sync_history_hint),
                        switch = options.history to { on -> viewModel.change { it.copy(history = on) } },
                    )
                    SettingItem(
                        title = stringResource(Res.string.op_sync_resume),
                        subtitle = stringResource(Res.string.op_sync_resume_hint),
                        switch = options.resume to { on -> viewModel.change { it.copy(resume = on) } },
                    )
                    SettingItem(
                        title = stringResource(Res.string.op_sync_settings),
                        subtitle = stringResource(Res.string.op_sync_settings_hint),
                        switch = options.settings to { on -> viewModel.change { it.copy(settings = on) } },
                    )
                    if (options.settings) {
                        SettingItem(
                            title = stringResource(Res.string.op_sync_settings_unasked),
                            subtitle = "",
                            switch = options.settingsUnasked to { on -> viewModel.change { it.copy(settingsUnasked = on) } },
                        )
                    }
                }
                SettingGroup(title = stringResource(Res.string.op_sync_connection)) {
                    SettingItem(
                        title = stringResource(Res.string.op_sync_anywhere),
                        subtitle = stringResource(Res.string.op_sync_anywhere_hint),
                        switch = state.link.anywhere to viewModel::setAnywhere,
                    )
                    if (getPlatform() == Platform.Android) {
                        SettingItem(
                            title = stringResource(Res.string.op_sync_mobile),
                            subtitle = stringResource(Res.string.op_sync_mobile_hint),
                            switch = options.mobileData to { on -> viewModel.change { it.copy(mobileData = on) } },
                        )
                    }
                }
            }
            Spacer(Modifier.height(if (getPlatform() == Platform.Desktop) DesktopMiniPlayerClearance else innerPadding.calculateBottomPadding()))
        }
    }

    removing?.let { device ->
        GlassAlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(Res.string.op_sync_remove_title, device.name), style = typo().titleSmall) },
            text = { Text(stringResource(Res.string.op_sync_remove_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.remove(device.id)
                    removing = null
                }) { Text(stringResource(Res.string.library_sync_remove), color = LocalContentColor.current) }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text(stringResource(Res.string.cancel), color = LocalContentColor.current) }
            },
        )
    }
}

@Composable
private fun DeviceRow(
    device: LinkedDevice,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(SimpIcons.Smartphone, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(device.name, style = typo().titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                device.syncedAt?.let { stringResource(Res.string.library_sync_peer_synced, device.os, syncedAgo(it)) }
                    ?: stringResource(Res.string.library_sync_peer_not_synced, device.os),
                style = typo().bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onRemove) { Text(stringResource(Res.string.library_sync_remove), color = LocalContentColor.current) }
    }
}

@Composable
private fun SyncNow(
    state: DeviceSyncState,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    OutlinedButton(onClick = onClick, modifier, enabled = !state.link.busy) {
        if (state.link.busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(SimpIcons.Sync, null, Modifier.size(20.dp))
        }
        Text(stringResource(if (state.link.busy) Res.string.op_sync_busy else Res.string.op_sync_now), Modifier.padding(start = 8.dp), color = LocalContentColor.current, maxLines = 1)
    }
}

@Composable
private fun PairingBox(
    hint: String,
    onCancel: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(hint, style = typo().bodyMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        content()
        TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel), color = LocalContentColor.current) }
    }
}

/** For a computer, which has no camera to scan another computer's code. */
@Composable
private fun PasteCode(
    joining: Boolean,
    isCode: (String) -> Boolean,
    onJoin: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    Row(
        Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(stringResource(Res.string.op_sync_paste_hint), style = typo().bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            textStyle = typo().bodySmall,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = { onJoin(text) }, enabled = !joining && isCode(text)) {
            if (joining) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(stringResource(Res.string.op_sync_connect), color = LocalContentColor.current)
        }
    }
}

@Composable
private fun troubleText(trouble: LinkTrouble): String =
    stringResource(
        when (trouble) {
            LinkTrouble.OFFLINE -> Res.string.op_sync_offline
            LinkTrouble.AWAY -> Res.string.op_sync_away
            LinkTrouble.CODE -> Res.string.op_sync_bad_code
            LinkTrouble.PARTED -> Res.string.op_sync_parted
            LinkTrouble.CLOCK -> Res.string.op_sync_clock
            LinkTrouble.FAILED -> Res.string.op_sync_failed
        },
    )
