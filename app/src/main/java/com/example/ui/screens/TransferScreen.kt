package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FileCategory
import com.example.data.model.FileTransferProgress
import com.example.data.model.TransferItemStatus
import com.example.data.model.TransferPhase
import com.example.data.model.TransferRole
import com.example.ui.BeamSwitchUiState
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PurpleSoft
import com.example.ui.theme.PurpleVibrant
import com.example.utils.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
    uiState: BeamSwitchUiState,
    onCancelTransfer: () -> Unit,
    onDownloadFile: (String) -> Unit,
    onSaveAll: () -> Unit,
    onOpenFile: (FileTransferProgress) -> Unit,
    onImportContacts: (String) -> Unit,
    onReturnHome: () -> Unit
) {
    BackHandler {
        if (uiState.phase == TransferPhase.TRANSFERRING) {
            onCancelTransfer()
        } else {
            onReturnHome()
        }
    }

    val isReceiver = uiState.role == TransferRole.RECEIVER
    val isActive = uiState.phase == TransferPhase.TRANSFERRING || uiState.phase == TransferPhase.CONNECTED
    val animatedGlobalProgress by animateFloatAsState(
        targetValue = uiState.metrics.globalProgress,
        animationSpec = tween(250),
        label = "global_progress"
    )
    val unsavedCompletedCount = uiState.transferFiles.count {
        it.status == TransferItemStatus.COMPLETED && !it.savedToDownloads && it.localPath != null
    }
    val hasApkFiles = uiState.transferFiles.any { it.category == FileCategory.APKS }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = if (isReceiver) stringResource(R.string.transfer_receiving_title)
                        else stringResource(R.string.transfer_sending_title)
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isActive) {
                            OutlinedButton(
                                onClick = onCancelTransfer,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("cancel_transfer_button")
                            ) {
                                Icon(Icons.Rounded.Cancel, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.transfer_cancel_btn),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            if (isReceiver && unsavedCompletedCount > 0) {
                                Button(
                                    onClick = onSaveAll,
                                    enabled = !uiState.isSavingAll,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .testTag("save_all_button")
                                ) {
                                    if (uiState.isSavingAll) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Rounded.DownloadDone, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.transfer_save_all),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = onReturnHome,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("done_home_button")
                            ) {
                                Icon(Icons.Rounded.Home, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.transfer_home_btn),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Global Progress & Telemetry Card
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(24.dp)
                            )
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when (uiState.phase) {
                                            TransferPhase.CONNECTED -> "Enlace WebRTC activo · Esperando archivos..."
                                            TransferPhase.TRANSFERRING -> "Transfiriendo en bloques de 16 KB"
                                            TransferPhase.COMPLETED -> "Transferencia completada"
                                            TransferPhase.CANCELLED -> "Transferencia cancelada"
                                            TransferPhase.ERROR -> "Error en la transferencia"
                                            else -> "Conectando..."
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = when (uiState.phase) {
                                            TransferPhase.COMPLETED -> EmeraldSuccess
                                            TransferPhase.CANCELLED, TransferPhase.ERROR -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.primary
                                        }
                                    )
                                    if (uiState.peerDeviceName.isNotBlank()) {
                                        Text(
                                            text = "Dispositivo: ${uiState.peerDeviceName}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Text(
                                    text = "${(animatedGlobalProgress * 100).toInt()}%",
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(Modifier.height(14.dp))

                            LinearProgressIndicator(
                                progress = { animatedGlobalProgress },
                                strokeCap = StrokeCap.Round,
                                trackColor = MaterialTheme.colorScheme.background,
                                color = if (uiState.phase == TransferPhase.COMPLETED) EmeraldSuccess
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(CircleShape)
                            )

                            Spacer(Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${FormatUtils.formatBytes(uiState.metrics.bytesTransferred)} / ${FormatUtils.formatBytes(uiState.metrics.totalBytes)}",
                                    fontFamily = MonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = FormatUtils.formatSpeed(uiState.metrics.speedBytesPerSec),
                                        fontFamily = MonoFontFamily,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (uiState.phase == TransferPhase.TRANSFERRING) {
                                        Spacer(Modifier.width(12.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.Timer,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = FormatUtils.formatEta(uiState.metrics.etaSeconds),
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    AnimatedVisibility(visible = uiState.statusBanner != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.statusBanner.orEmpty(),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                item {
                    AnimatedVisibility(visible = uiState.errorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.errorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                item {
                    AnimatedVisibility(visible = isReceiver && hasApkFiles) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    PurpleVibrant.copy(alpha = 0.65f),
                                    RoundedCornerShape(18.dp)
                                )
                                .testTag("receiver_apk_notice")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(PurpleVibrant.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Android,
                                        contentDescription = null,
                                        tint = PurpleVibrant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.receiver_apk_notice_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PurpleSoft
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.receiver_apk_notice_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                items(uiState.transferFiles, key = { it.fileId }) { file ->
                    TransferFileCard(
                        item = file,
                        isReceiver = isReceiver,
                        onDownload = { onDownloadFile(file.fileId) },
                        onOpen = { onOpenFile(file) },
                        onImportContacts = { onImportContacts(file.fileId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferFileCard(
    item: FileTransferProgress,
    isReceiver: Boolean,
    onDownload: () -> Unit,
    onOpen: () -> Unit,
    onImportContacts: () -> Unit
) {
    val itemProgress by animateFloatAsState(
        targetValue = item.progressFraction,
        animationSpec = tween(180),
        label = "item_progress"
    )

    val categoryIcon = when (item.category) {
        FileCategory.PHOTOS -> Icons.Rounded.PhotoLibrary
        FileCategory.VIDEOS -> Icons.Rounded.VideoLibrary
        FileCategory.DOCUMENTS -> Icons.Rounded.Description
        FileCategory.AUDIO -> Icons.Rounded.AudioFile
        FileCategory.CONTACTS -> Icons.Rounded.Contacts
        FileCategory.APKS -> Icons.Rounded.Android
        FileCategory.OTHER -> Icons.Rounded.FolderZip
    }

    val iconTint = if (item.category == FileCategory.APKS || item.category == FileCategory.CONTACTS) {
        PurpleVibrant
    } else {
        MaterialTheme.colorScheme.primary
    }

    val transferredText = when {
        item.category == FileCategory.APKS ->
            "${FormatUtils.formatMb(item.bytesTransferred)} / ${FormatUtils.formatMb(item.sizeBytes)}"
        item.category == FileCategory.CONTACTS && item.itemCount != null ->
            "${item.itemCount} contacto(s) · ${FormatUtils.formatBytes(item.bytesTransferred)} / ${FormatUtils.formatBytes(item.sizeBytes)}"
        else ->
            "${FormatUtils.formatBytes(item.bytesTransferred)} / ${FormatUtils.formatBytes(item.sizeBytes)}"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline,
                RoundedCornerShape(18.dp)
            )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(iconTint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = transferredText,
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when (item.status) {
                    TransferItemStatus.COMPLETED -> {
                        if (isReceiver && item.localPath != null) {
                            if (!item.savedToDownloads) {
                                IconButton(
                                    onClick = onDownload,
                                    modifier = Modifier.testTag("download_file_${item.fileId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = stringResource(R.string.cd_download_file),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else {
                                IconButton(onClick = onOpen) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = stringResource(R.string.cd_open_file),
                                        tint = EmeraldSuccess
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = stringResource(R.string.cd_completed),
                                tint = EmeraldSuccess
                            )
                        }
                    }

                    TransferItemStatus.CANCELLED, TransferItemStatus.FAILED -> {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    }

                    else -> {
                        Text(
                            text = "${(itemProgress * 100).toInt()}%",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { itemProgress },
                strokeCap = StrokeCap.Round,
                color = if (item.status == TransferItemStatus.COMPLETED) EmeraldSuccess
                else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )

            if (isReceiver &&
                item.category == FileCategory.CONTACTS &&
                item.status == TransferItemStatus.COMPLETED &&
                item.localPath != null
            ) {
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onImportContacts,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PurpleVibrant,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_contacts_${item.fileId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Contacts,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.receiver_open_import_contacts),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
