package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.FileCategory
import com.example.data.model.SelectedFileItem
import com.example.data.model.TransferPhase
import com.example.ui.BeamSwitchUiState
import com.example.ui.theme.AmberHighlight
import com.example.ui.theme.IndigoCategory
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PurpleBright
import com.example.ui.theme.PurpleSoft
import com.example.ui.theme.PurpleVibrant
import com.example.ui.theme.RoseCategory
import com.example.ui.theme.VioletCategory
import com.example.utils.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SenderFilesScreen(
    uiState: BeamSwitchUiState,
    onAddFiles: (List<android.net.Uri>, FileCategory?) -> Unit,
    onOpenContactsPicker: () -> Unit,
    onLoadPhoneContacts: () -> Unit,
    onContactsPermissionDenied: () -> Unit,
    onImportVcfFiles: (List<android.net.Uri>) -> Unit,
    onToggleContact: (String) -> Unit,
    onToggleSelectAllContacts: (List<String>) -> Unit,
    onConfirmContacts: () -> Unit,
    onCloseContactsPicker: () -> Unit,
    onRemoveFile: (String) -> Unit,
    onClearAll: () -> Unit,
    onContinueToPair: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        onAddFiles(uris, FileCategory.PHOTOS)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        onAddFiles(uris, FileCategory.VIDEOS)
    }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        onAddFiles(uris, FileCategory.DOCUMENTS)
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        onAddFiles(uris, FileCategory.AUDIO)
    }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        onAddFiles(uris, FileCategory.APKS)
    }

    val otherPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        onAddFiles(uris, FileCategory.OTHER)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.sender_select_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("sender_files_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    },
                    actions = {
                        if (uiState.selectedFiles.isNotEmpty()) {
                            IconButton(
                                onClick = onClearAll,
                                modifier = Modifier.testTag("clear_files_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = stringResource(R.string.cd_clear_selection)
                                )
                            }
                        }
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
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = "${uiState.selectedFiles.size} archivo(s) seleccionados",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Peso total: ${FormatUtils.formatBytes(uiState.totalSelectedBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = MonoFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            Button(
                                onClick = onContinueToPair,
                                enabled = uiState.selectedFiles.isNotEmpty(),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .heightIn(min = 50.dp)
                                    .testTag("continue_to_pair_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.sender_continue),
                                    maxLines = 1
                                )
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
                item {
                    Text(
                        text = stringResource(R.string.sender_categories_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    AnimatedVisibility(visible = uiState.statusBanner != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .border(1.dp, PurpleVibrant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        ) {
                            Text(
                                text = uiState.statusBanner.orEmpty(),
                                color = PurpleSoft,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                item {
                    CategoryCard(
                        category = FileCategory.PHOTOS,
                        icon = Icons.Rounded.PhotoLibrary,
                        accent = PurpleVibrant,
                        count = uiState.categoryCount(FileCategory.PHOTOS),
                        totalBytes = uiState.categoryBytes(FileCategory.PHOTOS),
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        testTag = "category_photos"
                    )
                }

                item {
                    CategoryCard(
                        category = FileCategory.VIDEOS,
                        icon = Icons.Rounded.VideoLibrary,
                        accent = PurpleBright,
                        count = uiState.categoryCount(FileCategory.VIDEOS),
                        totalBytes = uiState.categoryBytes(FileCategory.VIDEOS),
                        onClick = {
                            videoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        testTag = "category_videos"
                    )
                }

                item {
                    CategoryCard(
                        category = FileCategory.DOCUMENTS,
                        icon = Icons.Rounded.Description,
                        accent = IndigoCategory,
                        count = uiState.categoryCount(FileCategory.DOCUMENTS),
                        totalBytes = uiState.categoryBytes(FileCategory.DOCUMENTS),
                        onClick = { docPicker.launch(FileCategory.DOCUMENTS.mimeFilters) },
                        testTag = "category_documents"
                    )
                }

                item {
                    CategoryCard(
                        category = FileCategory.AUDIO,
                        icon = Icons.Rounded.AudioFile,
                        accent = RoseCategory,
                        count = uiState.categoryCount(FileCategory.AUDIO),
                        totalBytes = uiState.categoryBytes(FileCategory.AUDIO),
                        onClick = { audioPicker.launch(FileCategory.AUDIO.mimeFilters) },
                        testTag = "category_audio"
                    )
                }

                item {
                    CategoryCard(
                        category = FileCategory.CONTACTS,
                        icon = Icons.Rounded.Contacts,
                        accent = PurpleBright,
                        count = uiState.categoryCount(FileCategory.CONTACTS),
                        totalBytes = uiState.categoryBytes(FileCategory.CONTACTS),
                        emptySubtitle = "Del teléfono o archivo .vcf",
                        selectedSummaryOverride = if (uiState.selectedContactsCount > 0) {
                            "${uiState.selectedContactsCount} contacto(s) en .vcf · ${FormatUtils.formatBytes(uiState.categoryBytes(FileCategory.CONTACTS))}"
                        } else null,
                        onClick = onOpenContactsPicker,
                        testTag = "category_contacts"
                    )
                }

                item {
                    CategoryCard(
                        category = FileCategory.APKS,
                        icon = Icons.Rounded.Android,
                        accent = PurpleVibrant,
                        count = uiState.categoryCount(FileCategory.APKS),
                        totalBytes = uiState.categoryBytes(FileCategory.APKS),
                        emptySubtitle = "Archivos .apk, .xapk o .apks",
                        onClick = { apkPicker.launch(FileCategory.APKS.mimeFilters) },
                        testTag = "category_apks"
                    )
                }

                item {
                    CategoryCard(
                        category = FileCategory.OTHER,
                        icon = Icons.Rounded.FolderZip,
                        accent = AmberHighlight,
                        count = uiState.categoryCount(FileCategory.OTHER),
                        totalBytes = uiState.categoryBytes(FileCategory.OTHER),
                        onClick = { otherPicker.launch(FileCategory.OTHER.mimeFilters) },
                        testTag = "category_other"
                    )
                }

                if (uiState.selectedFiles.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.sender_selected_list_header),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    items(uiState.selectedFiles, key = { it.id }) { file ->
                        SelectedFileRow(
                            item = file,
                            onRemove = { onRemoveFile(file.id) }
                        )
                    }
                }
            }
        }
        }

        AnimatedVisibility(
            visible = uiState.showContactsPicker,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            ContactsPickerDialog(
                uiState = uiState,
                onLoadPhoneContacts = onLoadPhoneContacts,
                onContactsPermissionDenied = onContactsPermissionDenied,
                onImportVcfFiles = onImportVcfFiles,
                onToggleContact = onToggleContact,
                onToggleSelectAll = onToggleSelectAllContacts,
                onConfirmSelection = onConfirmContacts,
                onDismiss = onCloseContactsPicker
            )
        }
    }
}

@Composable
private fun CategoryCard(
    category: FileCategory,
    icon: ImageVector,
    accent: Color,
    count: Int,
    totalBytes: Long,
    onClick: () -> Unit,
    testTag: String,
    emptySubtitle: String = "Toca para seleccionar",
    selectedSummaryOverride: String? = null
) {
    val formattedSize = if (category == FileCategory.APKS) {
        FormatUtils.formatMb(totalBytes)
    } else {
        FormatUtils.formatBytes(totalBytes)
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(
                width = if (count > 0) 1.5.dp else 1.dp,
                color = if (count > 0) accent else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        count == 0 -> emptySubtitle
                        selectedSummaryOverride != null -> selectedSummaryOverride
                        else -> "$count seleccionado(s) · $formattedSize"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (count > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_add_files),
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SelectedFileRow(
    item: SelectedFileItem,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline,
                RoundedCornerShape(16.dp)
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.category == FileCategory.PHOTOS) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else if (item.category == FileCategory.CONTACTS) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PurpleBright.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Contacts,
                        contentDescription = null,
                        tint = PurpleBright
                    )
                }
            } else if (item.category == FileCategory.APKS) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PurpleVibrant.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Android,
                        contentDescription = null,
                        tint = PurpleVibrant
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PurpleSoft.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
                        contentDescription = null,
                        tint = PurpleSoft
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val sizeLabel = if (item.category == FileCategory.APKS) {
                    FormatUtils.formatMb(item.sizeBytes)
                } else {
                    FormatUtils.formatBytes(item.sizeBytes)
                }
                val detailPrefix = if (item.category == FileCategory.CONTACTS && item.itemCount != null) {
                    "${item.itemCount} contacto(s) (.vcf)"
                } else {
                    item.category.displayName
                }
                Text(
                    text = "$detailPrefix · $sizeLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_remove_file),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SenderPairScreen(
    uiState: BeamSwitchUiState,
    onCodeChanged: (String) -> Unit,
    onConnectClick: () -> Unit,
    onScanQrClick: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val isConnecting = uiState.phase == TransferPhase.JOINING_ROOM ||
        uiState.phase == TransferPhase.CONNECTING_P2P

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.sender_pair_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("pair_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onConnectClick,
                            enabled = uiState.senderCodeInput.length == 6 && !isConnecting,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("connect_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (isConnecting) "Conectando..." else stringResource(R.string.sender_connect_btn),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onScanQrClick,
                            enabled = !isConnecting,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("scan_qr_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.sender_scan_qr_btn),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
            Column(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Listo para enviar",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${uiState.selectedFiles.size} archivo(s) · ${FormatUtils.formatBytes(uiState.totalSelectedBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TextButton(onClick = onBack) {
                            Text("Editar")
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))

                Text(
                    text = stringResource(R.string.sender_enter_code_title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.sender_enter_code_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(24.dp))

                OutlinedTextField(
                    value = uiState.senderCodeInput,
                    onValueChange = onCodeChanged,
                    enabled = !isConnecting,
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "000000",
                            fontFamily = MonoFontFamily,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    },
                    textStyle = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = MonoFontFamily,
                        textAlign = TextAlign.Center,
                        letterSpacing = 6.dp.value.let { androidx.compose.ui.unit.TextUnit.Unspecified }
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (uiState.senderCodeInput.length == 6 && !isConnecting) {
                                onConnectClick()
                            }
                        }
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pair_code_input")
                )

                Spacer(Modifier.height(16.dp))

                AnimatedVisibility(visible = uiState.errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = isConnecting && uiState.statusBanner != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(bottom = 16.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = uiState.statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
