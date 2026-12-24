package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.CallDirection
import com.example.data.CallLogEntity
import com.example.data.CallType
import com.example.data.ContactEntity
import com.example.data.PreferencesStore
import com.example.data.ThemeMode
import com.example.data.UserPreferences
import com.example.firebase.CallSessionStatus
import com.example.firebase.CloudCallSession
import com.example.firebase.DirectoryEntry
import com.example.firebase.VartaCloudRepository
import com.example.ui.theme.AvatarPalette
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class NavTab {
    CALLS,
    CONTACTS,
    KEYPAD,
}

enum class CallFilter {
    ALL,
    MISSED,
    VIDEO,
    VOICE,
}

data class ActiveCallSession(
    val cloudCallId: String = "",
    val peerUserId: String = "",
    val isOutgoing: Boolean = true,
    val contactId: Long? = null,
    val displayName: String,
    val phone: String = "",
    val avatarUri: String? = null,
    val avatarColor: Long = 0xFF006B5E,
    val roomCode: String = "",
    val callType: CallType,
    val signalStatus: CallSessionStatus = CallSessionStatus.RINGING,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isCameraOn: Boolean = true,
    val useFrontCamera: Boolean = true,
    val showInCallKeypad: Boolean = false,
    val inCallDigits: String = "",
    val isConnected: Boolean = false,
    val elapsedSeconds: Int = 0,
    val startedAtMillis: Long = System.currentTimeMillis(),
)

data class CloudAccountState(
    val userId: String,
    val displayName: String = "You",
    val email: String = "",
    val photoUrl: String = "",
    val callHandle: String = "",
    val discoverable: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val callTonesEnabled: Boolean = true,
)

class VartaViewModel(
    private val cloudRepository: VartaCloudRepository,
    private val preferencesStore: PreferencesStore,
    private val currentUserId: String,
    private val initialDisplayName: String,
    private val initialEmail: String?,
    private val initialPhotoUrl: String?,
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(NavTab.CALLS)
    val selectedTab: StateFlow<NavTab> = _selectedTab.asStateFlow()

    private val _callFilter = MutableStateFlow(CallFilter.ALL)
    val callFilter: StateFlow<CallFilter> = _callFilter.asStateFlow()

    private val _contactQuery = MutableStateFlow("")
    val contactQuery: StateFlow<String> = _contactQuery.asStateFlow()

    private val _dialDigits = MutableStateFlow("")
    val dialDigits: StateFlow<String> = _dialDigits.asStateFlow()

    private val _activeCall = MutableStateFlow<ActiveCallSession?>(null)
    val activeCall: StateFlow<ActiveCallSession?> = _activeCall.asStateFlow()

    private val _incomingCall = MutableStateFlow<CloudCallSession?>(null)
    val incomingCall: StateFlow<CloudCallSession?> = _incomingCall.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _accountState = MutableStateFlow(
        CloudAccountState(
            userId = currentUserId,
            displayName = initialDisplayName.ifBlank { "Varta User" },
            email = initialEmail.orEmpty(),
            photoUrl = initialPhotoUrl.orEmpty(),
            themeMode = preferencesStore.preferences.value.themeMode,
            callTonesEnabled = preferencesStore.preferences.value.callTonesEnabled,
        ),
    )
    val accountState: StateFlow<CloudAccountState> = _accountState.asStateFlow()

    // Keep legacy UserPreferences flow synced for convenience in theme & tones UI
    val preferences: StateFlow<UserPreferences> = _accountState
        .map {
            UserPreferences(
                displayName = it.displayName,
                themeMode = it.themeMode,
                callTonesEnabled = it.callTonesEnabled,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), preferencesStore.preferences.value)

    private val contactIdLookup = mutableMapOf<Long, String>()

    // Cloud contacts mapped to UI entity model
    val allContacts: StateFlow<List<ContactEntity>> = cloudRepository.observeContacts(currentUserId)
        .map { list ->
            list.map { c ->
                val stableId = (c.id.hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L)
                contactIdLookup[stableId] = c.id
                ContactEntity(
                    id = stableId,
                    name = c.name,
                    phone = c.phone,
                    handle = c.handle.ifBlank { if (c.linkedUserId.isNotBlank()) "Varta User" else "" },
                    avatarUri = null,
                    avatarColor = c.avatarColor,
                    isFavorite = c.favorite,
                    createdAt = c.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                )
            }
        }
        .catch { error ->
            val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fe == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing contacts", fe ?: error)
            _statusMessage.value = (fe ?: error).message ?: "Failed to load contacts"
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val linkedUserMap = MutableStateFlow<Map<Long, String>>(emptyMap())

    val favorites: StateFlow<List<ContactEntity>> = allContacts
        .map { list -> list.filter { it.isFavorite } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredContacts: StateFlow<List<ContactEntity>> = combine(
        allContacts,
        contactQuery,
    ) { contacts, query ->
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            contacts
        } else {
            contacts.filter {
                it.name.contains(trimmed, ignoreCase = true) ||
                    it.phone.contains(trimmed, ignoreCase = true) ||
                    it.handle.contains(trimmed, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val directoryUsers: StateFlow<List<DirectoryEntry>> = cloudRepository.observeDirectory()
        .catch { error ->
            val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fe == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing directory", fe ?: error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val matchingDialContact: StateFlow<ContactEntity?> = combine(
        allContacts,
        dialDigits,
    ) { contacts, digits ->
        val normalized = digits.filter { it.isDigit() }
        if (normalized.length < 2) null
        else contacts.firstOrNull { c ->
            c.phone.filter { it.isDigit() }.contains(normalized) || c.name.contains(digits, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val filteredCallLogs: StateFlow<List<CallLogEntity>> = combine(
        cloudRepository.observeCallLogs(currentUserId)
            .map { list ->
                list.map { log ->
                    CallLogEntity(
                        id = (log.id.hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L),
                        displayName = log.displayName,
                        phone = log.phone,
                        avatarUri = null,
                        avatarColor = log.avatarColor,
                        callType = log.callType,
                        direction = log.direction,
                        durationSeconds = log.durationSeconds.toInt(),
                        roomCode = log.roomCode,
                        timestamp = log.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    )
                }
            }
            .catch { error ->
                val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fe == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing call logs", fe ?: error)
                emit(emptyList())
            },
        callFilter,
    ) { logs, filter ->
        when (filter) {
            CallFilter.ALL -> logs
            CallFilter.MISSED -> logs.filter { it.resolvedDirection == CallDirection.MISSED }
            CallFilter.VIDEO -> logs.filter { it.resolvedCallType == CallType.VIDEO }
            CallFilter.VOICE -> logs.filter { it.resolvedCallType == CallType.VOICE }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var timerJob: Job? = null

    init {
        viewModelScope.launch {
            cloudRepository.ensureUserProfile(
                displayName = initialDisplayName,
                email = initialEmail,
                photoUrl = initialPhotoUrl,
            )
        }

        // Observe user's cloud profile preferences
        viewModelScope.launch {
            cloudRepository.observeProfile(currentUserId)
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing profile", fe ?: error)
                }
                .collect { profile ->
                    if (profile != null) {
                        _accountState.value = CloudAccountState(
                            userId = currentUserId,
                            displayName = profile.displayName.ifBlank { initialDisplayName },
                            email = profile.email.ifBlank { initialEmail.orEmpty() },
                            photoUrl = profile.photoUrl.ifBlank { initialPhotoUrl.orEmpty() },
                            callHandle = profile.callHandle,
                            discoverable = profile.discoverable,
                            themeMode = profile.resolvedThemeMode,
                            callTonesEnabled = profile.callTonesEnabled,
                        )
                        preferencesStore.setDisplayName(profile.displayName)
                        preferencesStore.setThemeMode(profile.resolvedThemeMode)
                        preferencesStore.setCallTonesEnabled(profile.callTonesEnabled)
                    }
                }
        }

        // Track linkedUserId map for contacts
        viewModelScope.launch {
            cloudRepository.observeContacts(currentUserId)
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                }
                .collect { rawList ->
                    val map = mutableMapOf<Long, String>()
                    rawList.forEach { c ->
                        val stableId = (c.id.hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L)
                        contactIdLookup[stableId] = c.id
                        if (c.linkedUserId.isNotBlank()) {
                            map[stableId] = c.linkedUserId
                        }
                    }
                    linkedUserMap.value = map
                }
        }

        // Real-time call signaling listener (incoming RINGING calls & active call status updates!)
        viewModelScope.launch {
            cloudRepository.observeActiveCalls(currentUserId)
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing call signals", fe ?: error)
                }
                .collect { sessions ->
                    val active = _activeCall.value
                    if (active != null && active.cloudCallId.isNotBlank()) {
                        val updated = sessions.firstOrNull { it.id == active.cloudCallId }
                        if (updated != null) {
                            when (updated.resolvedStatus) {
                                CallSessionStatus.ACCEPTED -> {
                                    if (!active.isConnected) {
                                        startTimer()
                                    }
                                    _activeCall.update {
                                        it?.copy(
                                            isConnected = true,
                                            signalStatus = CallSessionStatus.ACCEPTED,
                                            callType = updated.resolvedCallType,
                                        )
                                    }
                                }
                                CallSessionStatus.REJECTED,
                                CallSessionStatus.ENDED,
                                CallSessionStatus.MISSED,
                                -> {
                                    finishLocalCall(updateRemote = false, statusOverride = updated.resolvedStatus)
                                    _statusMessage.value = when (updated.resolvedStatus) {
                                        CallSessionStatus.REJECTED -> "Call declined"
                                        CallSessionStatus.MISSED -> "Call missed"
                                        else -> "Call ended"
                                    }
                                }
                                CallSessionStatus.RINGING -> {
                                    _activeCall.update {
                                        it?.copy(callType = updated.resolvedCallType)
                                    }
                                }
                            }
                        }
                    }

                    // Show incoming call alert for any RINGING call where current user is callee
                    val ringingForMe = sessions.firstOrNull {
                        it.calleeId == currentUserId &&
                            it.resolvedStatus == CallSessionStatus.RINGING &&
                            it.id != _activeCall.value?.cloudCallId
                    }
                    _incomingCall.value = ringingForMe
                }
        }
    }

    fun selectTab(tab: NavTab) {
        _selectedTab.value = tab
    }

    fun selectCallFilter(filter: CallFilter) {
        _callFilter.value = filter
    }

    fun updateContactQuery(query: String) {
        _contactQuery.value = query
    }

    fun appendDigit(digit: Char) {
        if (_dialDigits.value.length < 20) _dialDigits.value += digit
    }

    fun backspaceDigit() {
        val current = _dialDigits.value
        if (current.isNotEmpty()) _dialDigits.value = current.dropLast(1)
    }

    fun clearDigits() {
        _dialDigits.value = ""
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    fun saveContact(
        id: Long = 0L,
        name: String,
        phone: String,
        handle: String,
        avatarUri: String?,
        avatarColor: Long,
        isFavorite: Boolean,
        linkedUserId: String = "",
    ) {
        val docId = if (id == 0L) "" else contactIdLookup[id].orEmpty()
        viewModelScope.launch {
            val result = cloudRepository.saveContact(
                contactId = docId,
                name = name,
                phone = phone,
                handle = handle,
                linkedUserId = linkedUserId.ifBlank { linkedUserMap.value[id].orEmpty() },
                avatarColor = avatarColor,
                favorite = isFavorite,
            )
            _statusMessage.value = if (result.isSuccess) {
                if (docId.isBlank()) "Contact saved to cloud." else "Contact updated."
            } else {
                result.exceptionOrNull()?.message ?: "Could not save contact."
            }
        }
    }

    fun deleteContact(contact: ContactEntity) {
        val docId = contactIdLookup[contact.id] ?: return
        viewModelScope.launch {
            val result = cloudRepository.deleteContact(docId)
            _statusMessage.value = if (result.isSuccess) "${contact.name} removed." else "Could not remove contact."
        }
    }

    fun toggleFavorite(contact: ContactEntity) {
        val docId = contactIdLookup[contact.id] ?: return
        viewModelScope.launch {
            cloudRepository.toggleFavorite(docId, !contact.isFavorite)
        }
    }

    fun clearCallLogs() {
        viewModelScope.launch {
            val result = cloudRepository.clearCallLogs()
            _statusMessage.value = if (result.isSuccess) "Call history cleared." else "Could not clear history."
        }
    }

    fun logSystemDial(displayName: String, phone: String) {
        viewModelScope.launch {
            cloudRepository.logCall(
                displayName = displayName.ifBlank { phone },
                phone = phone,
                peerUserId = "",
                avatarColor = colorForLabel(displayName.ifBlank { phone }),
                callType = CallType.VOICE,
                direction = CallDirection.OUTGOING,
                durationSeconds = 0,
                roomCode = "",
            )
        }
    }

    fun startCallFromDirectory(entry: DirectoryEntry, callType: CallType) {
        val roomCode = generateRoomCode()
        launchCloudCall(
            calleeId = entry.userId,
            calleeName = entry.displayName,
            phone = "",
            avatarColor = colorForLabel(entry.displayName),
            callType = callType,
            roomCode = roomCode,
        )
    }

    fun startCallFromContact(contact: ContactEntity, callType: CallType) {
        val peerUid = linkedUserMap.value[contact.id].orEmpty()
        launchCloudCall(
            calleeId = peerUid,
            calleeName = contact.name,
            phone = contact.phone,
            avatarColor = contact.avatarColor,
            callType = callType,
            roomCode = generateRoomCode(),
        )
    }

    fun startRoomCall(roomCode: String, callType: CallType) {
        val code = roomCode.trim().ifBlank { generateRoomCode() }
        launchCloudCall(
            calleeId = "",
            calleeName = "Room · $code",
            phone = "",
            avatarColor = colorForLabel(code),
            callType = callType,
            roomCode = code,
        )
    }

    fun startCallFromNumber(number: String, callType: CallType) {
        val clean = number.trim()
        if (clean.isEmpty()) {
            startRoomCall(generateRoomCode(), callType)
            return
        }
        val match = allContacts.value.firstOrNull {
            it.phone.filter { ch -> ch.isDigit() } == clean.filter { ch -> ch.isDigit() } &&
                clean.any { ch -> ch.isDigit() }
        }
        if (match != null) {
            startCallFromContact(match, callType)
        } else {
            launchCloudCall(
                calleeId = "",
                calleeName = clean,
                phone = clean,
                avatarColor = colorForLabel(clean),
                callType = callType,
                roomCode = generateRoomCode(),
            )
        }
    }

    fun redialCallLog(log: CallLogEntity, overrideType: CallType? = null) {
        val type = overrideType ?: log.resolvedCallType
        launchCloudCall(
            calleeId = "",
            calleeName = log.displayName,
            phone = log.phone,
            avatarColor = log.avatarColor,
            callType = type,
            roomCode = log.roomCode.ifBlank { generateRoomCode() },
        )
    }

    private fun launchCloudCall(
        calleeId: String,
        calleeName: String,
        phone: String,
        avatarColor: Long,
        callType: CallType,
        roomCode: String,
    ) {
        timerJob?.cancel()
        val isPeerCall = calleeId.isNotBlank() && calleeId != currentUserId
        _activeCall.value = ActiveCallSession(
            peerUserId = calleeId,
            isOutgoing = true,
            displayName = calleeName,
            phone = phone,
            avatarColor = avatarColor,
            roomCode = roomCode,
            callType = callType,
            signalStatus = CallSessionStatus.RINGING,
            isSpeakerOn = callType == CallType.VIDEO,
            isCameraOn = callType == CallType.VIDEO,
            isConnected = false,
        )

        if (!isPeerCall) {
            // Solo room / phone preview connects locally right away
            viewModelScope.launch {
                val created = cloudRepository.createCallSignal(
                    callerName = _accountState.value.displayName,
                    calleeId = "",
                    calleeName = calleeName,
                    callType = callType,
                    roomCode = roomCode,
                )
                created.getOrNull()?.let { id ->
                    _activeCall.update { it?.copy(cloudCallId = id) }
                }
                delay(750L)
                _activeCall.update { it?.copy(isConnected = true) }
                startTimer()
            }
        } else {
            // Live cross-device peer call: ring remote user via Firestore!
            viewModelScope.launch {
                val created = cloudRepository.createCallSignal(
                    callerName = _accountState.value.displayName,
                    calleeId = calleeId,
                    calleeName = calleeName,
                    callType = callType,
                    roomCode = roomCode,
                )
                if (created.isSuccess) {
                    val callId = created.getOrThrow()
                    _activeCall.update { it?.copy(cloudCallId = callId) }
                } else {
                    _statusMessage.value = created.exceptionOrNull()?.message ?: "Could not ring user."
                    _activeCall.value = null
                }
            }
        }
    }

    fun acceptIncomingCall(session: CloudCallSession) {
        _incomingCall.value = null
        val type = session.resolvedCallType
        _activeCall.value = ActiveCallSession(
            cloudCallId = session.id,
            peerUserId = session.callerId,
            isOutgoing = false,
            displayName = session.callerName,
            avatarColor = colorForLabel(session.callerName),
            roomCode = session.roomCode,
            callType = type,
            signalStatus = CallSessionStatus.ACCEPTED,
            isSpeakerOn = type == CallType.VIDEO,
            isCameraOn = type == CallType.VIDEO,
            isConnected = true,
        )
        startTimer()
        viewModelScope.launch {
            cloudRepository.updateCallStatus(session.id, CallSessionStatus.ACCEPTED)
        }
    }

    fun declineIncomingCall(session: CloudCallSession) {
        _incomingCall.value = null
        viewModelScope.launch {
            cloudRepository.updateCallStatus(session.id, CallSessionStatus.REJECTED)
            cloudRepository.logCall(
                displayName = session.callerName,
                phone = "",
                peerUserId = session.callerId,
                avatarColor = colorForLabel(session.callerName),
                callType = session.resolvedCallType,
                direction = CallDirection.MISSED,
                durationSeconds = 0,
                roomCode = session.roomCode,
            )
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _activeCall.update { current ->
                    current?.copy(elapsedSeconds = current.elapsedSeconds + 1)
                }
            }
        }
    }

    fun toggleMute() {
        _activeCall.update { it?.copy(isMuted = !it.isMuted) }
    }

    fun toggleSpeaker() {
        _activeCall.update { it?.copy(isSpeakerOn = !it.isSpeakerOn) }
    }

    fun toggleCamera() {
        _activeCall.update { it?.copy(isCameraOn = !it.isCameraOn) }
    }

    fun flipCamera() {
        _activeCall.update { it?.copy(useFrontCamera = !it.useFrontCamera) }
    }

    fun switchCallType(target: CallType) {
        val current = _activeCall.value ?: return
        _activeCall.update {
            it?.copy(
                callType = target,
                isCameraOn = target == CallType.VIDEO,
                isSpeakerOn = if (target == CallType.VIDEO) true else it.isSpeakerOn,
            )
        }
        if (current.cloudCallId.isNotBlank()) {
            viewModelScope.launch {
                cloudRepository.updateCallType(current.cloudCallId, target)
            }
        }
    }

    fun toggleInCallKeypad() {
        _activeCall.update { it?.copy(showInCallKeypad = !it.showInCallKeypad) }
    }

    fun appendInCallDigit(digit: Char) {
        _activeCall.update {
            if (it == null) null else it.copy(inCallDigits = (it.inCallDigits + digit).takeLast(18))
        }
    }

    fun endActiveCall() {
        finishLocalCall(updateRemote = true, statusOverride = null)
    }

    private fun finishLocalCall(updateRemote: Boolean, statusOverride: CallSessionStatus?) {
        timerJob?.cancel()
        timerJob = null
        val ended = _activeCall.value ?: return
        _activeCall.value = null

        val direction = when {
            statusOverride == CallSessionStatus.MISSED -> CallDirection.MISSED
            ended.isOutgoing -> CallDirection.OUTGOING
            else -> CallDirection.INCOMING
        }
        val finalStatus = statusOverride ?: if (
            ended.isOutgoing && !ended.isConnected && ended.peerUserId.isNotBlank()
        ) {
            CallSessionStatus.MISSED
        } else {
            CallSessionStatus.ENDED
        }

        viewModelScope.launch {
            if (updateRemote && ended.cloudCallId.isNotBlank()) {
                cloudRepository.updateCallStatus(ended.cloudCallId, finalStatus)
            }
            cloudRepository.logCall(
                displayName = ended.displayName,
                phone = ended.phone,
                peerUserId = ended.peerUserId,
                avatarColor = ended.avatarColor,
                callType = ended.callType,
                direction = direction,
                durationSeconds = ended.elapsedSeconds,
                roomCode = ended.roomCode,
            )
        }
    }

    fun setDisplayName(name: String) {
        val clean = name.trim().ifBlank { "Varta User" }
        _accountState.update { it.copy(displayName = clean) }
        preferencesStore.setDisplayName(clean)
        persistProfile()
    }

    fun setCallHandle(handle: String) {
        _accountState.update { it.copy(callHandle = handle.trim().take(40)) }
        persistProfile()
    }

    fun setDiscoverable(discoverable: Boolean) {
        _accountState.update { it.copy(discoverable = discoverable) }
        persistProfile()
    }

    fun setThemeMode(mode: ThemeMode) {
        _accountState.update { it.copy(themeMode = mode) }
        preferencesStore.setThemeMode(mode)
        persistProfile()
    }

    fun setCallTonesEnabled(enabled: Boolean) {
        _accountState.update { it.copy(callTonesEnabled = enabled) }
        preferencesStore.setCallTonesEnabled(enabled)
        persistProfile()
    }

    private fun persistProfile() {
        val s = _accountState.value
        viewModelScope.launch {
            cloudRepository.updateProfilePreferences(
                displayName = s.displayName,
                callHandle = s.callHandle,
                themeMode = s.themeMode,
                callTonesEnabled = s.callTonesEnabled,
                discoverable = s.discoverable,
            )
        }
    }

    companion object {
        private const val TAG = "VartaVM"

        fun generateRoomCode(): String = "varta-${Random.nextInt(1000, 9999)}"

        fun colorForLabel(label: String): Long {
            val index = (label.hashCode() and Int.MAX_VALUE) % AvatarPalette.size
            return AvatarPalette[index]
        }

        fun factory(
            cloudRepository: VartaCloudRepository,
            preferencesStore: PreferencesStore,
            currentUserId: String,
            initialDisplayName: String,
            initialEmail: String?,
            initialPhotoUrl: String?,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return VartaViewModel(
                    cloudRepository = cloudRepository,
                    preferencesStore = preferencesStore,
                    currentUserId = currentUserId,
                    initialDisplayName = initialDisplayName,
                    initialEmail = initialEmail,
                    initialPhotoUrl = initialPhotoUrl,
                ) as T
            }
        }
    }
}
