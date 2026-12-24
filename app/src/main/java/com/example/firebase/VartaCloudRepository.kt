package com.example.firebase

import android.content.Context
import com.example.R
import com.example.data.CallDirection
import com.example.data.CallType
import com.example.data.ThemeMode
import com.google.firebase.Firebase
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

class VartaCloudRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.logFirestoreErrors(operation: OperationType, path: String, ownerUid: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: (error as? Exception)
            if (root != null && auth.currentUser?.uid == ownerUid) {
                handleFirestoreError(root, operation, path)
            }
            throw error
        }

    // --- Profile & Directory ---

    fun observeProfile(userId: String): Flow<CloudUserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        CloudUserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .logFirestoreErrors(OperationType.GET, path, uid),
        )
    }

    suspend fun ensureUserProfile(
        displayName: String,
        email: String?,
        photoUrl: String?,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val userPath = "users/$uid"
        val dirPath = "directory/$uid"
        return try {
            val cleanName = displayName.trim().ifBlank { "Varta User" }.take(60)
            val cleanPhoto = photoUrl.orEmpty().take(500)
            val cleanEmail = email.orEmpty().take(120)
            val handle = cleanName.lowercase().filter { it.isLetterOrDigit() }.take(18).ifBlank { "user" }

            val userRef = db.collection("users").document(uid)
            val existingUser = userRef.get().await()
            if (!existingUser.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "email" to cleanEmail,
                    "photoUrl" to cleanPhoto,
                    "callHandle" to handle,
                    "callTonesEnabled" to true,
                    "themeMode" to ThemeMode.SYSTEM.name,
                    "discoverable" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                userRef.set(payload).await()
            }

            val dirRef = db.collection("directory").document(uid)
            val existingDir = dirRef.get().await()
            if (!existingDir.exists()) {
                val dirPayload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "callHandle" to handle,
                    "photoUrl" to cleanPhoto,
                    "discoverable" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                dirRef.set(dirPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$userPath | $dirPath")
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        displayName: String,
        callHandle: String,
        themeMode: ThemeMode,
        callTonesEnabled: Boolean,
        discoverable: Boolean,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val cleanName = displayName.trim().ifBlank { "Varta User" }.take(60)
            val cleanHandle = callHandle.trim().take(40)
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "callHandle" to cleanHandle,
                    "themeMode" to themeMode.name,
                    "callTonesEnabled" to callTonesEnabled,
                    "discoverable" to discoverable,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "callHandle" to cleanHandle,
                    "discoverable" to discoverable,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeDirectory(): Flow<List<DirectoryEntry>> = flow {
        val uid = requireUserId()
        val path = "directory"
        emitAll(
            db.collection("directory")
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DirectoryEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).filter { it.userId != uid && it.userId.isNotBlank() }
                        .sortedBy { it.displayName.lowercase() }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid),
        )
    }

    // --- Contacts ---

    fun observeContacts(userId: String): Flow<List<CloudContact>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/contacts"
        emitAll(
            db.collection("users").document(uid).collection("contacts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudContact::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedWith(compareByDescending<CloudContact> { it.favorite }.thenBy { it.name.lowercase() })
                }
                .logFirestoreErrors(OperationType.LIST, path, uid),
        )
    }

    suspend fun saveContact(
        contactId: String,
        name: String,
        phone: String,
        handle: String,
        linkedUserId: String,
        avatarColor: Long,
        favorite: Boolean,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = name.trim().take(60)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Name is required."))
        val colRef = db.collection("users").document(uid).collection("contacts")
        return try {
            if (contactId.isBlank()) {
                val docRef = colRef.document()
                val payload = mapOf(
                    "name" to cleanName,
                    "phone" to phone.trim().take(30),
                    "handle" to handle.trim().take(50),
                    "linkedUserId" to linkedUserId.trim().take(128),
                    "avatarColor" to avatarColor,
                    "favorite" to favorite,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            } else {
                colRef.document(contactId).update(
                    mapOf(
                        "name" to cleanName,
                        "phone" to phone.trim().take(30),
                        "handle" to handle.trim().take(50),
                        "linkedUserId" to linkedUserId.trim().take(128),
                        "avatarColor" to avatarColor,
                        "favorite" to favorite,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/contacts/$contactId")
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(contactId: String, favorite: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/contacts/$contactId"
        return try {
            db.collection("users").document(uid).collection("contacts").document(contactId)
                .update(
                    mapOf(
                        "favorite" to favorite,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteContact(contactId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/contacts/$contactId"
        return try {
            db.collection("users").document(uid).collection("contacts").document(contactId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Call History ---

    fun observeCallLogs(userId: String): Flow<List<CloudCallLog>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/call_logs"
        emitAll(
            db.collection("users").document(uid).collection("call_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudCallLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .logFirestoreErrors(OperationType.LIST, path, uid),
        )
    }

    suspend fun logCall(
        displayName: String,
        phone: String,
        peerUserId: String,
        avatarColor: Long,
        callType: CallType,
        direction: CallDirection,
        durationSeconds: Int,
        roomCode: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/call_logs"
        return try {
            val payload = mapOf(
                "displayName" to displayName.trim().ifBlank { "Varta Call" }.take(80),
                "phone" to phone.trim().take(30),
                "peerUserId" to peerUserId.trim().take(128),
                "avatarColor" to avatarColor,
                "callType" to callType.name,
                "direction" to direction.name,
                "durationSeconds" to durationSeconds.coerceIn(0, 86400).toLong(),
                "roomCode" to roomCode.trim().take(40),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(uid).collection("call_logs").document().set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearCallLogs(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/call_logs"
        return try {
            val snapshot = db.collection("users").document(uid).collection("call_logs").get().await()
            val batch = db.batch()
            snapshot.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Real-Time Call Signaling (/calls/{callId}) ---

    fun observeActiveCalls(userId: String): Flow<List<CloudCallSession>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "calls"
        emitAll(
            db.collection("calls")
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudCallSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .logFirestoreErrors(OperationType.LIST, path, uid),
        )
    }

    suspend fun createCallSignal(
        callerName: String,
        calleeId: String,
        calleeName: String,
        callType: CallType,
        roomCode: String,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("calls").document()
        return try {
            val cleanCallee = calleeId.trim().take(128)
            val participants = if (cleanCallee.isNotBlank() && cleanCallee != uid) {
                listOf(uid, cleanCallee)
            } else {
                listOf(uid)
            }
            val payload = mapOf(
                "callerId" to uid,
                "calleeId" to cleanCallee,
                "callerName" to callerName.trim().ifBlank { "Caller" }.take(60),
                "calleeName" to calleeName.trim().ifBlank { "Room" }.take(60),
                "callType" to callType.name,
                "status" to CallSessionStatus.RINGING.name,
                "roomCode" to roomCode.trim().ifBlank { "varta-call" }.take(40),
                "participantIds" to participants,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateCallStatus(callId: String, status: CallSessionStatus): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (callId.isBlank()) return Result.success(Unit)
        val path = "calls/$callId"
        return try {
            db.collection("calls").document(callId).update(
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCallType(callId: String, callType: CallType): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (callId.isBlank()) return Result.success(Unit)
        val path = "calls/$callId"
        return try {
            db.collection("calls").document(callId).update(
                mapOf(
                    "callType" to callType.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
