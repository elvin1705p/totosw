package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class SignalingRoom(
    @DocumentId val roomCode: String = "",
    val receiverUid: String = "",
    val receiverName: String = "",
    val offerSdp: String = "",
    val receiverIce: List<String> = emptyList(),
    val senderUid: String? = null,
    val senderName: String? = null,
    val answerSdp: String? = null,
    val senderIce: List<String> = emptyList(),
    val status: String = "waiting",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TransferSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val direction: String = "sent",
    val peerName: String = "",
    val roomCode: String = "",
    val fileCount: Long = 0L,
    val totalBytes: Long = 0L,
    val status: String = "completed",
    val fileNames: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
