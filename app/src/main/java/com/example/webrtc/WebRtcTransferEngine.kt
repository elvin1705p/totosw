package com.example.webrtc

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.model.FileCategory
import com.example.data.model.FileTransferProgress
import com.example.data.model.SelectedFileItem
import com.example.data.model.TransferItemStatus
import com.example.utils.ContactHelper
import com.example.utils.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

class WebRtcTransferEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "WebRtcTransferEngine"
        const val CHUNK_SIZE_BYTES = 16 * 1024 // 16 KB chunks per spec
        private const val HIGH_WATER_MARK = 256 * 1024L // 256 KB backpressure threshold
        private const val LOW_WATER_MARK = 64 * 1024L // 64 KB resume threshold
        private const val CHANNEL_LABEL = "totoswitch-data"

        private val factoryInitLock = Any()
        @Volatile
        private var isWebRtcInitialized = false

        private fun ensureInitialized(appContext: Context) {
            if (!isWebRtcInitialized) {
                synchronized(factoryInitLock) {
                    if (!isWebRtcInitialized) {
                        PeerConnectionFactory.initialize(
                            PeerConnectionFactory.InitializationOptions.builder(appContext)
                                .createInitializationOptions()
                        )
                        isWebRtcInitialized = true
                    }
                }
            }
        }
    }

    sealed interface Event {
        data class LocalIceCandidate(val encoded: String) : Event
        data object DataChannelOpen : Event
        data object PeerConnected : Event
        data class PeerDisconnected(val reason: String) : Event
        data class ManifestReceived(val items: List<FileTransferProgress>) : Event
        data class FileUpdated(val item: FileTransferProgress) : Event
        data class GlobalBytesUpdated(val bytesTransferred: Long, val totalBytes: Long) : Event
        data object BatchCompleted : Event
        data object RemoteCancelled : Event
        data class Error(val message: String) : Event
    }

    private val appContext = context.applicationContext
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 128)
    val events: SharedFlow<Event> = _events.asSharedFlow()

    private val _channelOpen = MutableStateFlow(false)
    val channelOpen: StateFlow<Boolean> = _channelOpen.asStateFlow()

    private val bufferDrainSignal = Channel<Unit>(Channel.CONFLATED)
    private var remoteDescriptionSet = false
    private val pendingRemoteIce = mutableListOf<IceCandidate>()
    private val appliedRemoteIceKeys = mutableSetOf<String>()

    private val isCancelled = AtomicBoolean(false)
    private var sendJob: Job? = null

    // Receiver active file state
    private var incomingFiles = linkedMapOf<String, FileTransferProgress>()
    private var currentIncomingFileId: String? = null
    private var currentIncomingFile: File? = null
    private var currentOutputStream: BufferedOutputStream? = null
    private var expectedIncomingTotalBytes: Long = 0L
    private var totalIncomingBytesReceived: Long = 0L

    private fun createFactory(): PeerConnectionFactory {
        ensureInitialized(appContext)
        return factory ?: PeerConnectionFactory.builder().createPeerConnectionFactory().also {
            factory = it
        }
    }

    private fun createPeerConnection(): PeerConnection {
        val pcFactory = createFactory()
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
        )
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val pc = pcFactory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                Log.d(TAG, "ICE connection state: $state")
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        _events.tryEmit(Event.PeerConnected)
                    }
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.DISCONNECTED,
                    PeerConnection.IceConnectionState.CLOSED -> {
                        _events.tryEmit(Event.PeerDisconnected("Conexión P2P cerrada ($state)"))
                    }
                    else -> {}
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate ?: return
                val encoded = "${candidate.sdpMid ?: ""}\n${candidate.sdpMLineIndex}\n${candidate.sdp}"
                _events.tryEmit(Event.LocalIceCandidate(encoded))
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}

            override fun onDataChannel(dc: DataChannel?) {
                dc ?: return
                attachDataChannel(dc)
            }

            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {}
        }) ?: throw IllegalStateException("No se pudo crear PeerConnection")

        peerConnection = pc
        return pc
    }

    private fun attachDataChannel(dc: DataChannel) {
        dataChannel = dc
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {
                if (dc.bufferedAmount() <= LOW_WATER_MARK) {
                    bufferDrainSignal.trySend(Unit)
                }
            }

            override fun onStateChange() {
                val state = dc.state()
                Log.d(TAG, "DataChannel state: $state")
                val open = state == DataChannel.State.OPEN
                _channelOpen.value = open
                if (open) {
                    _events.tryEmit(Event.DataChannelOpen)
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer?) {
                buffer ?: return
                val data = buffer.data
                val bytes = ByteArray(data.remaining())
                data.get(bytes)
                if (!buffer.binary) {
                    val jsonText = String(bytes, Charsets.UTF_8)
                    handleControlMessage(jsonText)
                } else {
                    handleBinaryChunk(bytes)
                }
            }
        })
        if (dc.state() == DataChannel.State.OPEN) {
            _channelOpen.value = true
            _events.tryEmit(Event.DataChannelOpen)
        }
    }

    suspend fun createReceiverOffer(): String = withContext(Dispatchers.IO) {
        resetSessionState()
        val pc = createPeerConnection()
        val dcInit = DataChannel.Init().apply {
            ordered = true
        }
        val dc = pc.createDataChannel(CHANNEL_LABEL, dcInit)
        attachDataChannel(dc)

        val offer = suspendCreateSdp { observer ->
            pc.createOffer(observer, MediaConstraints())
        }
        suspendSetSdp { observer ->
            pc.setLocalDescription(observer, offer)
        }
        offer.description
    }

    suspend fun acceptOfferAndCreateAnswer(offerSdp: String): String = withContext(Dispatchers.IO) {
        resetSessionState()
        val pc = createPeerConnection()
        val remoteOffer = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        suspendSetSdp { observer ->
            pc.setRemoteDescription(observer, remoteOffer)
        }
        synchronized(pendingRemoteIce) {
            remoteDescriptionSet = true
            pendingRemoteIce.forEach { pc.addIceCandidate(it) }
            pendingRemoteIce.clear()
        }
        val answer = suspendCreateSdp { observer ->
            pc.createAnswer(observer, MediaConstraints())
        }
        suspendSetSdp { observer ->
            pc.setLocalDescription(observer, answer)
        }
        answer.description
    }

    suspend fun setRemoteAnswer(answerSdp: String) = withContext(Dispatchers.IO) {
        val pc = peerConnection ?: return@withContext
        val remoteAnswer = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
        suspendSetSdp { observer ->
            pc.setRemoteDescription(observer, remoteAnswer)
        }
        synchronized(pendingRemoteIce) {
            remoteDescriptionSet = true
            pendingRemoteIce.forEach { pc.addIceCandidate(it) }
            pendingRemoteIce.clear()
        }
    }

    fun addRemoteIceCandidates(encodedCandidates: List<String>) {
        val pc = peerConnection ?: return
        encodedCandidates.forEach { entry ->
            if (!appliedRemoteIceKeys.add(entry)) return@forEach
            val parts = entry.split("\n", limit = 3)
            if (parts.size < 3) return@forEach
            val sdpMid = parts[0].ifBlank { null }
            val sdpMLineIndex = parts[1].toIntOrNull() ?: 0
            val sdp = parts[2]
            val candidate = IceCandidate(sdpMid, sdpMLineIndex, sdp)
            synchronized(pendingRemoteIce) {
                if (remoteDescriptionSet) {
                    pc.addIceCandidate(candidate)
                } else {
                    pendingRemoteIce.add(candidate)
                }
            }
        }
    }

    fun sendFiles(files: List<SelectedFileItem>) {
        if (files.isEmpty()) return
        val dc = dataChannel
        if (dc == null || dc.state() != DataChannel.State.OPEN) {
            _events.tryEmit(Event.Error("El canal de transferencia aún no está listo."))
            return
        }
        isCancelled.set(false)
        sendJob?.cancel()
        sendJob = scope.launch(Dispatchers.IO) {
            val totalBytes = files.sumOf { it.sizeBytes }
            var totalSent = 0L
            try {
                // 1. Send manifest
                val manifestArray = JSONArray()
                files.forEach { file ->
                    manifestArray.put(JSONObject().apply {
                        put("id", file.id)
                        put("name", file.name)
                        put("size", file.sizeBytes)
                        put("mime", file.mimeType)
                        put("category", file.category.name)
                        if (file.itemCount != null) put("itemCount", file.itemCount)
                    })
                }
                val manifestJson = JSONObject().apply {
                    put("type", "manifest")
                    put("totalFiles", files.size)
                    put("totalBytes", totalBytes)
                    put("files", manifestArray)
                }
                sendControlJson(dc, manifestJson)

                // 2. Stream each file in 16 KB chunks with backpressure flow control
                val chunkBuffer = ByteArray(CHUNK_SIZE_BYTES)
                for (file in files) {
                    if (isCancelled.get()) break

                    var progressItem = FileTransferProgress(
                        fileId = file.id,
                        name = file.name,
                        mimeType = file.mimeType,
                        category = file.category,
                        sizeBytes = file.sizeBytes,
                        bytesTransferred = 0L,
                        status = TransferItemStatus.TRANSFERRING,
                        itemCount = file.itemCount
                    )
                    _events.tryEmit(Event.FileUpdated(progressItem))

                    sendControlJson(
                        dc,
                        JSONObject().apply {
                            put("type", "file_start")
                            put("fileId", file.id)
                            put("name", file.name)
                            put("size", file.sizeBytes)
                            put("mime", file.mimeType)
                            put("category", file.category.name)
                            if (file.itemCount != null) put("itemCount", file.itemCount)
                        }
                    )

                    var fileBytesSent = 0L
                    var lastEmitTime = 0L
                    appContext.contentResolver.openInputStream(file.uri)?.use { inputStream ->
                        while (!isCancelled.get()) {
                            val bytesRead = inputStream.read(chunkBuffer)
                            if (bytesRead <= 0) break

                            waitForBackpressure(dc)
                            if (isCancelled.get()) break

                            val payload = if (bytesRead == chunkBuffer.size) {
                                chunkBuffer.copyOf()
                            } else {
                                chunkBuffer.copyOf(bytesRead)
                            }
                            val sent = dc.send(DataChannel.Buffer(ByteBuffer.wrap(payload), true))
                            if (!sent) {
                                throw IllegalStateException("Error enviando bloque WebRTC")
                            }
                            fileBytesSent += bytesRead
                            totalSent += bytesRead

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 80L || fileBytesSent >= file.sizeBytes) {
                                lastEmitTime = now
                                progressItem = progressItem.copy(bytesTransferred = fileBytesSent)
                                _events.tryEmit(Event.FileUpdated(progressItem))
                                _events.tryEmit(Event.GlobalBytesUpdated(totalSent, totalBytes))
                            }
                        }
                    } ?: throw IllegalStateException("No se pudo abrir ${file.name}")

                    if (isCancelled.get()) {
                        _events.tryEmit(
                            Event.FileUpdated(
                                progressItem.copy(
                                    bytesTransferred = fileBytesSent,
                                    status = TransferItemStatus.CANCELLED
                                )
                            )
                        )
                        break
                    }

                    sendControlJson(
                        dc,
                        JSONObject().apply {
                            put("type", "file_end")
                            put("fileId", file.id)
                        }
                    )
                    _events.tryEmit(
                        Event.FileUpdated(
                            progressItem.copy(
                                bytesTransferred = file.sizeBytes.coerceAtLeast(fileBytesSent),
                                status = TransferItemStatus.COMPLETED
                            )
                        )
                    )
                    _events.tryEmit(Event.GlobalBytesUpdated(totalSent, totalBytes))
                }

                if (!isCancelled.get()) {
                    sendControlJson(dc, JSONObject().apply { put("type", "batch_complete") })
                    _events.tryEmit(Event.BatchCompleted)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error during sendFiles", e)
                _events.tryEmit(Event.Error(e.localizedMessage ?: "Error en la transferencia"))
            }
        }
    }

    fun cancelTransfer() {
        isCancelled.set(true)
        sendJob?.cancel()
        val dc = dataChannel
        if (dc != null && dc.state() == DataChannel.State.OPEN) {
            runCatching {
                val payload = JSONObject().apply { put("type", "cancel") }.toString()
                dc.send(DataChannel.Buffer(ByteBuffer.wrap(payload.toByteArray(Charsets.UTF_8)), false))
            }
        }
        closeActiveOutputStream(deleteIncomplete = true)
    }

    private suspend fun waitForBackpressure(dc: DataChannel) {
        while (!isCancelled.get() && dc.state() == DataChannel.State.OPEN && dc.bufferedAmount() > HIGH_WATER_MARK) {
            withTimeoutOrNull(30L) {
                bufferDrainSignal.receive()
            }
            if (dc.bufferedAmount() > HIGH_WATER_MARK) {
                delay(5L)
            }
        }
    }

    private fun sendControlJson(dc: DataChannel, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
    }

    private fun handleControlMessage(jsonText: String) {
        runCatching {
            val json = JSONObject(jsonText)
            when (json.optString("type")) {
                "manifest" -> {
                    expectedIncomingTotalBytes = json.optLong("totalBytes", 0L)
                    totalIncomingBytesReceived = 0L
                    val array = json.optJSONArray("files") ?: JSONArray()
                    val parsed = mutableListOf<FileTransferProgress>()
                    incomingFiles.clear()
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val fileId = obj.getString("id")
                        val name = obj.getString("name")
                        val mime = obj.optString("mime", "application/octet-stream")
                        val category = FileCategory.entries.firstOrNull {
                            it.name == obj.optString("category")
                        } ?: FileCategory.fromMimeOrName(mime, name)
                        val count = obj.optInt("itemCount", 0).takeIf { it > 0 }
                        val item = FileTransferProgress(
                            fileId = fileId,
                            name = name,
                            mimeType = mime,
                            category = category,
                            sizeBytes = obj.optLong("size", 0L),
                            bytesTransferred = 0L,
                            status = TransferItemStatus.QUEUED,
                            itemCount = count
                        )
                        incomingFiles[fileId] = item
                        parsed.add(item)
                    }
                    _events.tryEmit(Event.ManifestReceived(parsed))
                    _events.tryEmit(Event.GlobalBytesUpdated(0L, expectedIncomingTotalBytes))
                }

                "file_start" -> {
                    closeActiveOutputStream(deleteIncomplete = false)
                    val fileId = json.getString("fileId")
                    val name = json.getString("name")
                    val size = json.optLong("size", 0L)
                    val mime = json.optString("mime", "application/octet-stream")
                    val category = FileCategory.entries.firstOrNull {
                        it.name == json.optString("category")
                    } ?: FileCategory.fromMimeOrName(mime, name)
                    val count = json.optInt("itemCount", 0).takeIf { it > 0 }

                    val dir = File(appContext.cacheDir, "received")
                    if (!dir.exists()) dir.mkdirs()
                    val safeName = FormatUtils.sanitizeFileName(name)
                    val outFile = File(dir, "${System.currentTimeMillis()}_$safeName")
                    currentIncomingFileId = fileId
                    currentIncomingFile = outFile
                    currentOutputStream = BufferedOutputStream(FileOutputStream(outFile), CHUNK_SIZE_BYTES * 2)

                    val item = (incomingFiles[fileId] ?: FileTransferProgress(
                        fileId = fileId,
                        name = name,
                        mimeType = mime,
                        category = category,
                        sizeBytes = size,
                        bytesTransferred = 0L,
                        status = TransferItemStatus.TRANSFERRING,
                        itemCount = count
                    )).copy(
                        status = TransferItemStatus.TRANSFERRING,
                        localPath = outFile.absolutePath,
                        localUri = Uri.fromFile(outFile),
                        itemCount = count ?: incomingFiles[fileId]?.itemCount
                    )
                    incomingFiles[fileId] = item
                    _events.tryEmit(Event.FileUpdated(item))
                }

                "file_end" -> {
                    val fileId = json.getString("fileId")
                    closeActiveOutputStream(deleteIncomplete = false)
                    val existing = incomingFiles[fileId]
                    if (existing != null) {
                        val resolvedCount = existing.itemCount ?: if (existing.category == FileCategory.CONTACTS && existing.localPath != null) {
                            ContactHelper.countVcardsInFile(existing.localPath)
                        } else {
                            null
                        }
                        val completed = existing.copy(
                            bytesTransferred = existing.sizeBytes.coerceAtLeast(existing.bytesTransferred),
                            status = TransferItemStatus.COMPLETED,
                            itemCount = resolvedCount
                        )
                        incomingFiles[fileId] = completed
                        _events.tryEmit(Event.FileUpdated(completed))
                    }
                    currentIncomingFileId = null
                    currentIncomingFile = null
                }

                "batch_complete" -> {
                    closeActiveOutputStream(deleteIncomplete = false)
                    _events.tryEmit(Event.BatchCompleted)
                }

                "cancel" -> {
                    isCancelled.set(true)
                    closeActiveOutputStream(deleteIncomplete = true)
                    _events.tryEmit(Event.RemoteCancelled)
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Error parsing control message", e)
        }
    }

    private fun handleBinaryChunk(bytes: ByteArray) {
        val stream = currentOutputStream ?: return
        val fileId = currentIncomingFileId ?: return
        try {
            stream.write(bytes)
            totalIncomingBytesReceived += bytes.size
            val existing = incomingFiles[fileId] ?: return
            val updatedBytes = existing.bytesTransferred + bytes.size
            val updated = existing.copy(bytesTransferred = updatedBytes)
            incomingFiles[fileId] = updated
            _events.tryEmit(Event.FileUpdated(updated))
            _events.tryEmit(Event.GlobalBytesUpdated(totalIncomingBytesReceived, expectedIncomingTotalBytes))
        } catch (e: Exception) {
            Log.e(TAG, "Error writing received chunk", e)
            _events.tryEmit(Event.Error("Error guardando bloque recibido: ${e.localizedMessage}"))
        }
    }

    private fun closeActiveOutputStream(deleteIncomplete: Boolean) {
        runCatching {
            currentOutputStream?.flush()
            currentOutputStream?.close()
        }
        currentOutputStream = null
        if (deleteIncomplete) {
            runCatching { currentIncomingFile?.delete() }
        }
    }

    private fun resetSessionState() {
        close()
        isCancelled.set(false)
        remoteDescriptionSet = false
        synchronized(pendingRemoteIce) {
            pendingRemoteIce.clear()
        }
        appliedRemoteIceKeys.clear()
        incomingFiles.clear()
        expectedIncomingTotalBytes = 0L
        totalIncomingBytesReceived = 0L
    }

    fun close() {
        sendJob?.cancel()
        sendJob = null
        closeActiveOutputStream(deleteIncomplete = false)
        _channelOpen.value = false
        runCatching { dataChannel?.unregisterObserver() }
        runCatching { dataChannel?.close() }
        runCatching { dataChannel?.dispose() }
        dataChannel = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
    }

    fun disposeFactory() {
        close()
        runCatching { factory?.dispose() }
        factory = null
    }

    private suspend fun suspendCreateSdp(block: (SdpObserver) -> Unit): SessionDescription {
        val deferred = CompletableDeferred<SessionDescription>()
        block(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp != null) deferred.complete(sdp)
                else deferred.completeExceptionally(IllegalStateException("SDP nulo"))
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(err: String?) {
                deferred.completeExceptionally(IllegalStateException(err ?: "Error creando SDP"))
            }
            override fun onSetFailure(err: String?) {}
        })
        return deferred.await()
    }

    private suspend fun suspendSetSdp(block: (SdpObserver) -> Unit) {
        val deferred = CompletableDeferred<Unit>()
        block(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {}
            override fun onSetSuccess() {
                deferred.complete(Unit)
            }
            override fun onCreateFailure(err: String?) {}
            override fun onSetFailure(err: String?) {
                deferred.completeExceptionally(IllegalStateException(err ?: "Error aplicando SDP"))
            }
        })
        deferred.await()
    }
}
