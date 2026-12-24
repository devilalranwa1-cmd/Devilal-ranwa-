package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class CallType {
    VOICE,
    VIDEO,
}

enum class CallDirection {
    OUTGOING,
    INCOMING,
    MISSED,
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val handle: String = "",
    val avatarUri: String? = null,
    val avatarColor: Long = 0xFF006B5E,
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long? = null,
    val displayName: String,
    val phone: String = "",
    val avatarUri: String? = null,
    val avatarColor: Long = 0xFF006B5E,
    val callType: String = CallType.VOICE.name,
    val direction: String = CallDirection.OUTGOING.name,
    val durationSeconds: Int = 0,
    val roomCode: String = "",
    val timestamp: Long = System.currentTimeMillis(),
) {
    val resolvedCallType: CallType
        get() = CallType.entries.firstOrNull { it.name == callType } ?: CallType.VOICE

    val resolvedDirection: CallDirection
        get() = CallDirection.entries.firstOrNull { it.name == direction } ?: CallDirection.OUTGOING
}
