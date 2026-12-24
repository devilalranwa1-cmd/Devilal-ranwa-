package com.example.firebase

import androidx.annotation.Keep
import com.example.data.CallDirection
import com.example.data.CallType
import com.example.data.ThemeMode
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CallSessionStatus {
    RINGING,
    ACCEPTED,
    REJECTED,
    ENDED,
    MISSED,
}

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val callHandle: String = "",
    val callTonesEnabled: Boolean = true,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val discoverable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val resolvedThemeMode: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == themeMode } ?: ThemeMode.SYSTEM
}

@Keep
@IgnoreExtraProperties
data class DirectoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val callHandle: String = "",
    val photoUrl: String = "",
    val discoverable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudContact(
    @DocumentId val id: String = "",
    val name: String = "",
    val phone: String = "",
    val handle: String = "",
    val linkedUserId: String = "",
    val avatarColor: Long = 0xFF006B5E,
    val favorite: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudCallLog(
    @DocumentId val id: String = "",
    val displayName: String = "",
    val phone: String = "",
    val peerUserId: String = "",
    val avatarColor: Long = 0xFF006B5E,
    val callType: String = CallType.VOICE.name,
    val direction: String = CallDirection.OUTGOING.name,
    val durationSeconds: Long = 0L,
    val roomCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val resolvedCallType: CallType
        get() = CallType.entries.firstOrNull { it.name == callType } ?: CallType.VOICE

    val resolvedDirection: CallDirection
        get() = CallDirection.entries.firstOrNull { it.name == direction } ?: CallDirection.OUTGOING
}

@Keep
@IgnoreExtraProperties
data class CloudCallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val calleeId: String = "",
    val callerName: String = "",
    val calleeName: String = "",
    val callType: String = CallType.VOICE.name,
    val status: String = CallSessionStatus.RINGING.name,
    val roomCode: String = "",
    val participantIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val resolvedCallType: CallType
        get() = CallType.entries.firstOrNull { it.name == callType } ?: CallType.VOICE

    val resolvedStatus: CallSessionStatus
        get() = CallSessionStatus.entries.firstOrNull { it.name == status } ?: CallSessionStatus.ENDED
}
