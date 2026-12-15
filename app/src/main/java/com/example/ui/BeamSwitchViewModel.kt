package com.example.ui

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.SignalingRepository
import com.example.data.model.FileCategory
import com.example.data.model.FileTransferProgress
import com.example.data.model.SelectedFileItem
import com.example.data.model.TransferItemStatus
import com.example.data.model.TransferMetrics
import com.example.data.model.TransferPhase
import com.example.data.model.TransferRole
import com.example.data.model.TransferSession
import com.example.utils.ContactHelper
import com.example.utils.DeviceContact
import com.example.utils.FileHelper
import com.example.utils.FormatUtils
import com.example.utils.QrCodeGenerator
import com.example.webrtc.WebRtcTransferEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppScreen {
    HOME,
    SENDER_FILES,
    SENDER_PAIR,
    QR_SCANNER,
    RECEIVER_WAIT,
    TRANSFER_ACTIVE,
    HISTORY
}

sealed interface SessionHistoryUiState {
    data object Loading : SessionHistoryUiState
    data class Success(val sessions: List<TransferSession>) : SessionHistoryUiState
    data class Error(val message: String) : SessionHistoryUiState
}

data class BeamSwitchUiState(
    val currentScreen: AppScreen = AppScreen.HOME,
    val isDarkTheme: Boolean = true,
    val role: TransferRole = TransferRole.NONE,
    val phase: TransferPhase = TransferPhase.IDLE,
    val roomCode: String = "",
    val senderCodeInput: String = "",
    val qrBitmap: ImageBitmap? = null,
    val localDeviceName: String = defaultDeviceName(),
    val peerDeviceName: String = "",
    val selectedFiles: List<SelectedFileItem> = emptyList(),
    val transferFiles: List<FileTransferProgress> = emptyList(),
    val metrics: TransferMetrics = TransferMetrics(),
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val isSavingAll: Boolean = false,
    val showContactsPicker: Boolean = false,
    val contactsList: List<DeviceContact> = emptyList(),
    val selectedContactIds: Set<String> = emptySet(),
    val isLoadingContacts: Boolean = false,
    val contactsNotice: String? = null,
    val contactsPermissionDenied: Boolean = false
) {
    val totalSelectedBytes: Long
        get() = selectedFiles.sumOf { it.sizeBytes }

    val selectedContactsCount: Int
        get() = selectedFiles.filter { it.category == FileCategory.CONTACTS }.sumOf { it.itemCount ?: 1 }

    fun categoryCount(category: FileCategory): Int =
        selectedFiles.count { it.category == category }

    fun categoryBytes(category: FileCategory): Long =
        selectedFiles.filter { it.category == category }.sumOf { it.sizeBytes }
}

private fun defaultDeviceName(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
    val model = Build.MODEL.orEmpty()
    val combined = if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"
    return combined.trim().ifBlank { "Dispositivo Android" }.take(60)
}

class BeamSwitchViewModel(
    private val appContext: Context,
    private val repository: SignalingRepository,
    private val currentUserId: String
) : ViewModel() {

    private val engine = WebRtcTransferEngine(appContext, viewModelScope)

    private val _uiState = MutableStateFlow(BeamSwitchUiState())
    val uiState: StateFlow<BeamSwitchUiState> = _uiState.asStateFlow()

    val historyState: StateFlow<SessionHistoryUiState> = repository.observeSessions(currentUserId)
        .map<List<TransferSession>, SessionHistoryUiState> { SessionHistoryUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing transfer history", rootError)
            emit(SessionHistoryUiState.Error(rootError.localizedMessage ?: "Error cargando historial"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SessionHistoryUiState.Loading
        )

    private var roomObserverJob: Job? = null
    private var speedTickerJob: Job? = null
    private var remoteAnswerApplied = false
    private var transferStarted = false
    private var sessionRecorded = false
    private var transferStartMillis = 0L

    init {
        observeEngineEvents()
    }

    private fun observeEngineEvents() {
        viewModelScope.launch {
            engine.events.collect { event ->
                when (event) {
                    is WebRtcTransferEngine.Event.LocalIceCandidate -> {
                        val state = _uiState.value
                        val code = state.roomCode
                        if (code.length == 6) {
                            when (state.role) {
                                TransferRole.RECEIVER -> repository.appendReceiverIce(code, event.encoded)
                                TransferRole.SENDER -> repository.appendSenderIce(code, event.encoded)
                                TransferRole.NONE -> {}
                            }
                        }
                    }

                    WebRtcTransferEngine.Event.PeerConnected -> {
                        Log.d(TAG, "WebRTC P2P peer connected")
                    }

                    WebRtcTransferEngine.Event.DataChannelOpen -> {
                        val state = _uiState.value
                        if (state.role == TransferRole.SENDER && !transferStarted) {
                            transferStarted = true
                            startSpeedTicker()
                            _uiState.update {
                                it.copy(
                                    currentScreen = AppScreen.TRANSFER_ACTIVE,
                                    phase = TransferPhase.TRANSFERRING,
                                    transferFiles = it.selectedFiles.map { sel ->
                                        FileTransferProgress(
                                            fileId = sel.id,
                                            name = sel.name,
                                            mimeType = sel.mimeType,
                                            category = sel.category,
                                            sizeBytes = sel.sizeBytes,
                                            bytesTransferred = 0L,
                                            status = TransferItemStatus.QUEUED,
                                            itemCount = sel.itemCount
                                        )
                                    },
                                    metrics = TransferMetrics(
                                        bytesTransferred = 0L,
                                        totalBytes = it.totalSelectedBytes
                                    ),
                                    errorMessage = null
                                )
                            }
                            if (state.roomCode.length == 6) {
                                repository.updateRoomStatus(state.roomCode, "transferring")
                            }
                            engine.sendFiles(state.selectedFiles)
                        } else if (state.role == TransferRole.RECEIVER) {
                            _uiState.update {
                                it.copy(
                                    currentScreen = AppScreen.TRANSFER_ACTIVE,
                                    phase = TransferPhase.CONNECTED,
                                    errorMessage = null
                                )
                            }
                        }
                    }

                    is WebRtcTransferEngine.Event.ManifestReceived -> {
                        startSpeedTicker()
                        _uiState.update {
                            it.copy(
                                currentScreen = AppScreen.TRANSFER_ACTIVE,
                                phase = TransferPhase.TRANSFERRING,
                                transferFiles = event.items
                            )
                        }
                    }

                    is WebRtcTransferEngine.Event.FileUpdated -> {
                        _uiState.update { state ->
                            val existingIndex = state.transferFiles.indexOfFirst { it.fileId == event.item.fileId }
                            val updatedList = if (existingIndex >= 0) {
                                state.transferFiles.toMutableList().apply {
                                    val prev = this[existingIndex]
                                    this[existingIndex] = event.item.copy(
                                        savedToDownloads = prev.savedToDownloads,
                                        localUri = event.item.localUri ?: prev.localUri,
                                        localPath = event.item.localPath ?: prev.localPath,
                                        itemCount = event.item.itemCount ?: prev.itemCount
                                    )
                                }
                            } else {
                                state.transferFiles + event.item
                            }
                            state.copy(transferFiles = updatedList)
                        }
                    }

                    is WebRtcTransferEngine.Event.GlobalBytesUpdated -> {
                        _uiState.update { state ->
                            state.copy(
                                metrics = state.metrics.copy(
                                    bytesTransferred = event.bytesTransferred,
                                    totalBytes = event.totalBytes
                                )
                            )
                        }
                    }

                    WebRtcTransferEngine.Event.BatchCompleted -> {
                        stopSpeedTicker()
                        val state = _uiState.value
                        _uiState.update {
                            it.copy(
                                phase = TransferPhase.COMPLETED,
                                metrics = it.metrics.copy(
                                    bytesTransferred = it.metrics.totalBytes,
                                    etaSeconds = 0L
                                )
                            )
                        }
                        if (state.roomCode.length == 6) {
                            repository.updateRoomStatus(state.roomCode, "completed")
                        }
                        recordCompletedSession("completed")
                    }

                    WebRtcTransferEngine.Event.RemoteCancelled -> {
                        stopSpeedTicker()
                        _uiState.update { state ->
                            state.copy(
                                phase = TransferPhase.CANCELLED,
                                transferFiles = state.transferFiles.map { item ->
                                    if (item.status == TransferItemStatus.COMPLETED) item
                                    else item.copy(status = TransferItemStatus.CANCELLED)
                                },
                                statusBanner = "Transferencia cancelada por el otro dispositivo."
                            )
                        }
                        recordCompletedSession("cancelled")
                    }

                    is WebRtcTransferEngine.Event.PeerDisconnected -> {
                        val state = _uiState.value
                        if (state.phase == TransferPhase.TRANSFERRING) {
                            stopSpeedTicker()
                            _uiState.update {
                                it.copy(
                                    phase = TransferPhase.ERROR,
                                    errorMessage = event.reason
                                )
                            }
                            recordCompletedSession("failed")
                        }
                    }

                    is WebRtcTransferEngine.Event.Error -> {
                        stopSpeedTicker()
                        _uiState.update {
                            it.copy(
                                phase = TransferPhase.ERROR,
                                errorMessage = event.message
                            )
                        }
                    }
                }
            }
        }
    }

    private fun startSpeedTicker() {
        speedTickerJob?.cancel()
        transferStartMillis = System.currentTimeMillis()
        speedTickerJob = viewModelScope.launch {
            var lastBytes = _uiState.value.metrics.bytesTransferred
            var lastTime = System.currentTimeMillis()
            var smoothedSpeed = 0.0
            while (isActive) {
                delay(450L)
                val now = System.currentTimeMillis()
                val currentBytes = _uiState.value.metrics.bytesTransferred
                val totalBytes = _uiState.value.metrics.totalBytes
                val deltaMs = (now - lastTime).coerceAtLeast(1L)
                val deltaBytes = (currentBytes - lastBytes).coerceAtLeast(0L)
                val instantSpeed = (deltaBytes * 1000.0) / deltaMs.toDouble()
                smoothedSpeed = if (smoothedSpeed == 0.0) instantSpeed else (smoothedSpeed * 0.6 + instantSpeed * 0.4)
                val speedLong = smoothedSpeed.toLong().coerceAtLeast(0L)
                val remaining = (totalBytes - currentBytes).coerceAtLeast(0L)
                val eta = FormatUtils.estimateEtaSeconds(remaining, speedLong)
                _uiState.update {
                    it.copy(
                        metrics = it.metrics.copy(
                            speedBytesPerSec = speedLong,
                            etaSeconds = eta
                        )
                    )
                }
                lastBytes = currentBytes
                lastTime = now
            }
        }
    }

    private fun stopSpeedTicker() {
        speedTickerJob?.cancel()
        speedTickerJob = null
    }

    fun toggleTheme() {
        _uiState.update { it.copy(isDarkTheme = !it.isDarkTheme) }
    }

    fun openHistory() {
        _uiState.update { it.copy(currentScreen = AppScreen.HISTORY, errorMessage = null) }
    }

    fun startSenderRole() {
        resetTransferInternal()
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.SENDER_FILES,
                role = TransferRole.SENDER,
                phase = TransferPhase.IDLE,
                errorMessage = null,
                statusBanner = null
            )
        }
    }

    fun addPickedFiles(uris: List<Uri>, category: FileCategory?) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val resolved = FileHelper.resolvePickedUris(appContext, uris, category)
            if (resolved.isNotEmpty()) {
                _uiState.update { state ->
                    val existingUris = state.selectedFiles.map { it.uri }.toSet()
                    val filtered = resolved.filterNot { it.uri in existingUris }
                    state.copy(
                        selectedFiles = state.selectedFiles + filtered,
                        statusBanner = null,
                        errorMessage = null
                    )
                }
            } else if (category == FileCategory.APKS) {
                _uiState.update {
                    it.copy(statusBanner = "Selecciona archivos con extensión .apk, .xapk o .apks.")
                }
            }
        }
    }

    fun removeSelectedFile(fileId: String) {
        _uiState.update { state ->
            val remaining = state.selectedFiles.filterNot { it.id == fileId }
            val hasContacts = remaining.any { it.category == FileCategory.CONTACTS }
            state.copy(
                selectedFiles = remaining,
                selectedContactIds = if (hasContacts) state.selectedContactIds else emptySet()
            )
        }
    }

    fun clearSelectedFiles() {
        _uiState.update {
            it.copy(
                selectedFiles = emptyList(),
                selectedContactIds = emptySet()
            )
        }
    }

    fun openContactsPicker() {
        _uiState.update {
            it.copy(
                showContactsPicker = true,
                contactsNotice = null
            )
        }
    }

    fun closeContactsPicker() {
        _uiState.update {
            it.copy(
                showContactsPicker = false,
                contactsNotice = null
            )
        }
    }

    fun loadPhoneContacts() {
        _uiState.update {
            it.copy(
                isLoadingContacts = true,
                contactsPermissionDenied = false,
                contactsNotice = null
            )
        }
        viewModelScope.launch {
            val phoneContacts = runCatching { ContactHelper.loadDeviceContacts(appContext) }.getOrElse { emptyList() }
            _uiState.update { state ->
                val existingImported = state.contactsList.filter { it.id.startsWith("vcf_") }
                val merged = (phoneContacts + existingImported).distinctBy { it.id }
                val notice = if (phoneContacts.isEmpty()) {
                    "No se encontraron contactos en el teléfono. Puedes importar un archivo .vcf."
                } else {
                    null
                }
                state.copy(
                    contactsList = merged,
                    isLoadingContacts = false,
                    contactsNotice = notice
                )
            }
        }
    }

    fun onContactsPermissionDenied() {
        _uiState.update {
            it.copy(
                isLoadingContacts = false,
                contactsPermissionDenied = true,
                contactsNotice = "Permiso de contactos no concedido. Usa \"Importar archivo (.vcf)\" como respaldo."
            )
        }
    }

    fun importVcfContacts(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _uiState.update { it.copy(isLoadingContacts = true, contactsNotice = null) }
        viewModelScope.launch {
            val parsed = ContactHelper.parseVcfUris(appContext, uris)
            _uiState.update { state ->
                if (parsed.isEmpty()) {
                    state.copy(
                        isLoadingContacts = false,
                        contactsNotice = "No se encontraron contactos válidos en el archivo .vcf seleccionado."
                    )
                } else {
                    val newIds = parsed.map { it.id }.toSet()
                    state.copy(
                        contactsList = (state.contactsList + parsed).distinctBy { it.id },
                        selectedContactIds = state.selectedContactIds + newIds,
                        isLoadingContacts = false,
                        contactsNotice = "${parsed.size} contacto(s) importado(s) desde archivo .vcf."
                    )
                }
            }
        }
    }

    fun toggleContactSelection(contactId: String) {
        _uiState.update { state ->
            val next = if (contactId in state.selectedContactIds) {
                state.selectedContactIds - contactId
            } else {
                state.selectedContactIds + contactId
            }
            state.copy(selectedContactIds = next)
        }
    }

    fun toggleSelectAllContacts(visibleIds: List<String>) {
        _uiState.update { state ->
            val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in state.selectedContactIds }
            val next = if (allSelected) {
                state.selectedContactIds - visibleIds.toSet()
            } else {
                state.selectedContactIds + visibleIds
            }
            state.copy(selectedContactIds = next)
        }
    }

    fun confirmSelectedContacts() {
        val state = _uiState.value
        val chosen = state.contactsList.filter { it.id in state.selectedContactIds }
        if (chosen.isEmpty()) {
            _uiState.update {
                it.copy(
                    selectedFiles = it.selectedFiles.filterNot { f -> f.category == FileCategory.CONTACTS },
                    showContactsPicker = false
                )
            }
            return
        }
        viewModelScope.launch {
            val vcfItem = ContactHelper.writeSingleVcfFile(appContext, chosen)
            _uiState.update { current ->
                val withoutOldContacts = current.selectedFiles.filterNot { it.category == FileCategory.CONTACTS }
                current.copy(
                    selectedFiles = withoutOldContacts + vcfItem,
                    showContactsPicker = false,
                    statusBanner = null,
                    errorMessage = null
                )
            }
        }
    }

    fun proceedToSenderPairing() {
        if (_uiState.value.selectedFiles.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Selecciona al menos un archivo para enviar.") }
            return
        }
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.SENDER_PAIR,
                errorMessage = null,
                statusBanner = null
            )
        }
    }

    fun updateSenderCodeInput(code: String) {
        val digitsOnly = code.filter { it.isDigit() }.take(6)
        _uiState.update { it.copy(senderCodeInput = digitsOnly, errorMessage = null) }
    }

    fun openQrScanner() {
        _uiState.update { it.copy(currentScreen = AppScreen.QR_SCANNER, errorMessage = null) }
    }

    fun onQrScanned(rawPayload: String) {
        val extracted = FormatUtils.extractSixDigitCode(rawPayload)
        if (extracted != null) {
            _uiState.update {
                it.copy(
                    senderCodeInput = extracted,
                    currentScreen = AppScreen.SENDER_PAIR,
                    errorMessage = null
                )
            }
            connectWithSixDigitCode(extracted)
        } else {
            _uiState.update {
                it.copy(
                    currentScreen = AppScreen.SENDER_PAIR,
                    errorMessage = "El código QR no contiene un código válido de 6 dígitos."
                )
            }
        }
    }

    fun connectWithSixDigitCode(codeOverride: String? = null) {
        val code = (codeOverride ?: _uiState.value.senderCodeInput).trim()
        if (!Regex("^[0-9]{6}$").matches(code)) {
            _uiState.update { it.copy(errorMessage = "Ingresa un código válido de 6 dígitos.") }
            return
        }
        if (_uiState.value.selectedFiles.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Selecciona archivos antes de conectar.") }
            return
        }

        _uiState.update {
            it.copy(
                roomCode = code,
                phase = TransferPhase.JOINING_ROOM,
                errorMessage = null,
                statusBanner = "Buscando dispositivo receptor..."
            )
        }

        viewModelScope.launch {
            val roomResult = repository.getRoom(code)
            roomResult.onFailure { err ->
                _uiState.update {
                    it.copy(
                        phase = TransferPhase.ERROR,
                        errorMessage = err.localizedMessage ?: "No se pudo consultar el código."
                    )
                }
                return@launch
            }
            val room = roomResult.getOrNull()
            if (room == null) {
                _uiState.update {
                    it.copy(
                        phase = TransferPhase.IDLE,
                        errorMessage = "No se encontró ninguna sesión activa con el código $code."
                    )
                }
                return@launch
            }
            if (room.status != "waiting") {
                _uiState.update {
                    it.copy(
                        phase = TransferPhase.IDLE,
                        errorMessage = "Esa sesión ya está emparejada o finalizada."
                    )
                }
                return@launch
            }

            try {
                _uiState.update {
                    it.copy(
                        phase = TransferPhase.CONNECTING_P2P,
                        peerDeviceName = room.receiverName,
                        statusBanner = "Estableciendo enlace seguro WebRTC..."
                    )
                }
                val answerSdp = engine.acceptOfferAndCreateAnswer(room.offerSdp)
                engine.addRemoteIceCandidates(room.receiverIce)

                val joinRes = repository.joinRoomWithAnswer(
                    roomCode = code,
                    answerSdp = answerSdp,
                    senderName = _uiState.value.localDeviceName
                )
                joinRes.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            phase = TransferPhase.ERROR,
                            errorMessage = err.localizedMessage ?: "No se pudo vincular con el receptor."
                        )
                    }
                    return@launch
                }

                startObservingRoom(code, isReceiver = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        phase = TransferPhase.ERROR,
                        errorMessage = e.localizedMessage ?: "Error iniciando WebRTC"
                    )
                }
            }
        }
    }

    fun startReceiverRole() {
        resetTransferInternal()
        val code = FormatUtils.generateSixDigitCode()
        val qrBitmap = QrCodeGenerator.generateQrBitmap(FormatUtils.buildQrPayload(code))
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.RECEIVER_WAIT,
                role = TransferRole.RECEIVER,
                phase = TransferPhase.CREATING_ROOM,
                roomCode = code,
                qrBitmap = qrBitmap,
                peerDeviceName = "",
                errorMessage = null,
                statusBanner = "Generando sala segura WebRTC..."
            )
        }

        viewModelScope.launch {
            try {
                val offerSdp = engine.createReceiverOffer()
                val createResult = repository.createRoom(
                    roomCode = code,
                    offerSdp = offerSdp,
                    receiverName = _uiState.value.localDeviceName
                )
                createResult.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            phase = TransferPhase.ERROR,
                            errorMessage = err.localizedMessage ?: "No se pudo crear la sala de recepción."
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        phase = TransferPhase.WAITING_FOR_PEER,
                        statusBanner = "Esperando dispositivo emisor..."
                    )
                }
                startObservingRoom(code, isReceiver = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        phase = TransferPhase.ERROR,
                        errorMessage = e.localizedMessage ?: "Error creando enlace WebRTC"
                    )
                }
            }
        }
    }

    private fun startObservingRoom(roomCode: String, isReceiver: Boolean) {
        roomObserverJob?.cancel()
        roomObserverJob = viewModelScope.launch {
            repository.observeRoom(roomCode)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    _uiState.update {
                        it.copy(
                            phase = TransferPhase.ERROR,
                            errorMessage = (firestoreError ?: error).localizedMessage
                                ?: "Error de sincronización en tiempo real"
                        )
                    }
                }
                .collect { room ->
                    if (room == null) return@collect
                    if (isReceiver) {
                        val answer = room.answerSdp
                        if (!answer.isNullOrBlank() && !remoteAnswerApplied) {
                            remoteAnswerApplied = true
                            _uiState.update {
                                it.copy(
                                    phase = TransferPhase.CONNECTING_P2P,
                                    peerDeviceName = room.senderName.orEmpty().ifBlank { "Emisor" },
                                    statusBanner = "Conectando vía WebRTC DataChannel..."
                                )
                            }
                            runCatching { engine.setRemoteAnswer(answer) }
                                .onFailure { err ->
                                    _uiState.update {
                                        it.copy(
                                            phase = TransferPhase.ERROR,
                                            errorMessage = err.localizedMessage ?: "Error procesando respuesta SDP"
                                        )
                                    }
                                }
                        }
                        if (room.senderIce.isNotEmpty()) {
                            engine.addRemoteIceCandidates(room.senderIce)
                        }
                    } else {
                        if (room.receiverIce.isNotEmpty()) {
                            engine.addRemoteIceCandidates(room.receiverIce)
                        }
                    }

                    if (room.status == "cancelled" && _uiState.value.phase == TransferPhase.TRANSFERRING) {
                        stopSpeedTicker()
                        _uiState.update {
                            it.copy(
                                phase = TransferPhase.CANCELLED,
                                statusBanner = "Sesión cancelada."
                            )
                        }
                    }
                }
        }
    }

    fun cancelActiveTransfer() {
        stopSpeedTicker()
        engine.cancelTransfer()
        val code = _uiState.value.roomCode
        viewModelScope.launch {
            if (code.length == 6) {
                repository.updateRoomStatus(code, "cancelled")
            }
            recordCompletedSession("cancelled")
        }
        _uiState.update { state ->
            state.copy(
                phase = TransferPhase.CANCELLED,
                transferFiles = state.transferFiles.map { item ->
                    if (item.status == TransferItemStatus.COMPLETED) item
                    else item.copy(status = TransferItemStatus.CANCELLED)
                },
                statusBanner = "Transferencia cancelada."
            )
        }
    }

    fun downloadSingleFile(fileId: String) {
        val item = _uiState.value.transferFiles.firstOrNull { it.fileId == fileId } ?: return
        val localPath = item.localPath ?: return
        viewModelScope.launch {
            val res = FileHelper.saveToDownloads(appContext, localPath, item.name, item.mimeType)
            res.onSuccess { savedUri ->
                _uiState.update { state ->
                    state.copy(
                        transferFiles = state.transferFiles.map { f ->
                            if (f.fileId == fileId) f.copy(savedToDownloads = true, localUri = savedUri) else f
                        },
                        statusBanner = "Guardado en Descargas: ${item.name}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: "No se pudo guardar ${item.name}")
                }
            }
        }
    }

    fun saveAllReceivedFiles() {
        val completed = _uiState.value.transferFiles.filter {
            it.status == TransferItemStatus.COMPLETED && !it.savedToDownloads && it.localPath != null
        }
        if (completed.isEmpty()) return
        _uiState.update { it.copy(isSavingAll = true) }
        viewModelScope.launch {
            var savedCount = 0
            val updatedIds = mutableMapOf<String, Uri>()
            for (item in completed) {
                val path = item.localPath ?: continue
                val res = FileHelper.saveToDownloads(appContext, path, item.name, item.mimeType)
                res.onSuccess { uri ->
                    savedCount++
                    updatedIds[item.fileId] = uri
                }
            }
            _uiState.update { state ->
                state.copy(
                    isSavingAll = false,
                    transferFiles = state.transferFiles.map { f ->
                        val uri = updatedIds[f.fileId]
                        if (uri != null) f.copy(savedToDownloads = true, localUri = uri) else f
                    },
                    statusBanner = "$savedCount archivo(s) guardados en Descargas/Toto Switch."
                )
            }
        }
    }

    fun openReceivedFile(item: FileTransferProgress) {
        val path = item.localPath ?: return
        if (item.category == FileCategory.CONTACTS) {
            FileHelper.openVcfInContacts(appContext, path)
        } else {
            FileHelper.openReceivedFile(appContext, path, item.mimeType)
        }
    }

    fun downloadAndImportVcf(fileId: String) {
        val item = _uiState.value.transferFiles.firstOrNull { it.fileId == fileId } ?: return
        val localPath = item.localPath ?: return
        viewModelScope.launch {
            if (!item.savedToDownloads) {
                val res = FileHelper.saveToDownloads(appContext, localPath, item.name, item.mimeType)
                res.onSuccess { savedUri ->
                    _uiState.update { state ->
                        state.copy(
                            transferFiles = state.transferFiles.map { f ->
                                if (f.fileId == fileId) f.copy(savedToDownloads = true, localUri = savedUri) else f
                            },
                            statusBanner = "Guardado en Descargas: ${item.name}"
                        )
                    }
                }
            }
            FileHelper.openVcfInContacts(appContext, localPath)
        }
    }

    private fun recordCompletedSession(finalStatus: String) {
        if (sessionRecorded) return
        val state = _uiState.value
        if (state.transferFiles.isEmpty()) return
        sessionRecorded = true

        val direction = if (state.role == TransferRole.RECEIVER) "received" else "sent"
        val peerName = state.peerDeviceName.ifBlank { "Dispositivo cercano" }
        val roomCode = state.roomCode.ifBlank { "000000" }
        val fileNames = state.transferFiles.map { it.name }
        val totalBytes = state.transferFiles.sumOf { it.sizeBytes }

        viewModelScope.launch {
            repository.recordSession(
                userId = currentUserId,
                direction = direction,
                peerName = peerName,
                roomCode = roomCode,
                fileCount = state.transferFiles.size,
                totalBytes = totalBytes,
                status = finalStatus,
                fileNames = fileNames
            )
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(currentUserId, sessionId)
        }
    }

    fun navigateBack() {
        val state = _uiState.value
        when (state.currentScreen) {
            AppScreen.HOME -> {}
            AppScreen.SENDER_FILES, AppScreen.HISTORY -> {
                returnHome()
            }
            AppScreen.SENDER_PAIR -> {
                _uiState.update {
                    it.copy(
                        currentScreen = AppScreen.SENDER_FILES,
                        phase = TransferPhase.IDLE,
                        errorMessage = null
                    )
                }
            }
            AppScreen.QR_SCANNER -> {
                _uiState.update {
                    it.copy(
                        currentScreen = AppScreen.SENDER_PAIR,
                        errorMessage = null
                    )
                }
            }
            AppScreen.RECEIVER_WAIT -> {
                cleanupRoomAndReturnHome()
            }
            AppScreen.TRANSFER_ACTIVE -> {
                if (state.phase == TransferPhase.TRANSFERRING) {
                    cancelActiveTransfer()
                } else {
                    cleanupRoomAndReturnHome()
                }
            }
        }
    }

    fun returnHome() {
        resetTransferInternal()
        _uiState.update { state ->
            BeamSwitchUiState(
                currentScreen = AppScreen.HOME,
                isDarkTheme = state.isDarkTheme,
                localDeviceName = state.localDeviceName
            )
        }
    }

    private fun cleanupRoomAndReturnHome() {
        val code = _uiState.value.roomCode
        val role = _uiState.value.role
        val phase = _uiState.value.phase
        viewModelScope.launch {
            if (code.length == 6 && role == TransferRole.RECEIVER && phase == TransferPhase.WAITING_FOR_PEER) {
                repository.deleteRoom(code)
            }
        }
        returnHome()
    }

    private fun resetTransferInternal() {
        stopSpeedTicker()
        roomObserverJob?.cancel()
        roomObserverJob = null
        remoteAnswerApplied = false
        transferStarted = false
        sessionRecorded = false
        engine.close()
    }

    override fun onCleared() {
        super.onCleared()
        stopSpeedTicker()
        roomObserverJob?.cancel()
        engine.disposeFactory()
    }

    private companion object {
        const val TAG = "BeamSwitchVM"
    }
}
