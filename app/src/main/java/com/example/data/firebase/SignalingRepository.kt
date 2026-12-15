package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.SignalingRoom
import com.example.data.model.TransferSession
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class SignalingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Debes iniciar sesión con Google para sincronizar.")
    }

    suspend fun createRoom(
        roomCode: String,
        offerSdp: String,
        receiverName: String
    ): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            require(roomCode.matches(Regex("^[0-9]{6}$"))) { "Código de sala inválido" }
            val safeName = receiverName.trim().ifBlank { "Dispositivo Android" }.take(80)
            val safeOffer = offerSdp.take(32768)
            val payload = mapOf(
                "receiverUid" to uid,
                "receiverName" to safeName,
                "offerSdp" to safeOffer,
                "receiverIce" to emptyList<String>(),
                "senderIce" to emptyList<String>(),
                "status" to "waiting",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(roomCode).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun getRoom(roomCode: String): Result<SignalingRoom?> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            require(roomCode.matches(Regex("^[0-9]{6}$"))) { "Código inválido de 6 dígitos" }
            val snap = db.collection("rooms").document(roomCode).get().await()
            val room = if (snap.exists()) {
                snap.toObject(SignalingRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            Result.success(room)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomWithAnswer(
        roomCode: String,
        answerSdp: String,
        senderName: String
    ): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            require(roomCode.matches(Regex("^[0-9]{6}$"))) { "Código inválido de 6 dígitos" }
            val safeName = senderName.trim().ifBlank { "Dispositivo Android" }.take(80)
            val safeAnswer = answerSdp.take(32768)
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "senderUid" to uid,
                    "senderName" to safeName,
                    "answerSdp" to safeAnswer,
                    "status" to "paired",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendReceiverIce(roomCode: String, candidateEntry: String): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "receiverIce" to FieldValue.arrayUnion(candidateEntry.take(1500)),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendSenderIce(roomCode: String, candidateEntry: String): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "senderIce" to FieldValue.arrayUnion(candidateEntry.take(1500)),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRoomStatus(roomCode: String, status: String): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            require(status in setOf("transferring", "completed", "cancelled"))
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeRoom(roomCode: String): Flow<SignalingRoom?> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode"
        emitAll(
            db.collection("rooms").document(roomCode)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            SignalingRoom::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun deleteRoom(roomCode: String): Result<Unit> {
        val path = "rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("rooms").document(roomCode).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordSession(
        userId: String,
        direction: String,
        peerName: String,
        roomCode: String,
        fileCount: Int,
        totalBytes: Long,
        status: String,
        fileNames: List<String>
    ): Result<Unit> {
        val sessionId = UUID.randomUUID().toString()
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuario autenticado cambió." }
            val safeDir = if (direction == "received") "received" else "sent"
            val safeStatus = when (status) {
                "completed", "cancelled", "failed" -> status
                else -> "completed"
            }
            val safeFileCount = fileCount.coerceIn(1, 10000)
            val safeNames = fileNames.take(50).map { it.take(255) }
            val payload = mapOf(
                "userId" to uid,
                "direction" to safeDir,
                "peerName" to peerName.trim().ifBlank { "Dispositivo" }.take(80),
                "roomCode" to roomCode.take(6),
                "fileCount" to safeFileCount,
                "totalBytes" to totalBytes.coerceAtLeast(0L),
                "status" to safeStatus,
                "fileNames" to safeNames,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid)
                .collection("sessions").document(sessionId)
                .set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeSessions(userId: String): Flow<List<TransferSession>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/sessions"
        emitAll(
            db.collection("users").document(uid).collection("sessions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TransferSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun deleteSession(userId: String, sessionId: String): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid)
                .collection("sessions").document(sessionId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
