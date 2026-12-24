package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.CallAudioController
import com.example.data.CallType
import com.example.data.ContactEntity
import com.example.data.PreferencesStore
import com.example.data.ThemeMode
import com.example.firebase.VartaCloudRepository
import com.example.firebase.signOutUser
import com.example.ui.components.LocalModeInfoDialog
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ContactEditorSheet
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.IncomingCallOverlay
import com.example.ui.screens.KeypadScreen
import com.example.ui.screens.SettingsSheet
import com.example.ui.theme.VartaTheme
import com.example.viewmodel.NavTab
import com.example.viewmodel.VartaViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {

    private lateinit var audioController: CallAudioController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val preferencesStore = PreferencesStore(applicationContext)
        audioController = CallAudioController(applicationContext)
        val databaseId = getString(R.string.firestore_database_id)
        val firestore = FirebaseFirestore.getInstance(databaseId)
        val cloudRepository = VartaCloudRepository(firestore)

        setContent {
            val prefs by preferencesStore.preferences.collectAsStateWithLifecycle()
            val darkTheme = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            VartaTheme(darkTheme = darkTheme) {
                AppAuthGate(
                    cloudRepository = cloudRepository,
                    preferencesStore = preferencesStore,
                    audioController = audioController,
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::audioController.isInitialized) {
            audioController.release()
        }
    }
}

@Composable
private fun AppAuthGate(
    cloudRepository: VartaCloudRepository,
    preferencesStore: PreferencesStore,
    audioController: CallAudioController,
) {
    var currentUser: FirebaseUser? by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
        )
    } else {
        key(user.uid) {
            val viewModel: VartaViewModel = viewModel(
                key = user.uid,
                factory = VartaViewModel.factory(
                    cloudRepository = cloudRepository,
                    preferencesStore = preferencesStore,
                    currentUserId = user.uid,
                    initialDisplayName = user.displayName.orEmpty().ifBlank {
                        user.email?.substringBefore("@").orEmpty().ifBlank { "Varta User" }
                    },
                    initialEmail = user.email,
                    initialPhotoUrl = user.photoUrl?.toString(),
                ),
            )
            val accountState by viewModel.accountState.collectAsStateWithLifecycle()
            val darkTheme = when (accountState.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            VartaTheme(darkTheme = darkTheme) {
                VartaApp(
                    viewModel = viewModel,
                    audioController = audioController,
                    onSignedOut = { currentUser = null },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VartaApp(
    viewModel: VartaViewModel,
    audioController: CallAudioController,
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val callFilter by viewModel.callFilter.collectAsStateWithLifecycle()
    val callLogs by viewModel.filteredCallLogs.collectAsStateWithLifecycle()
    val contacts by viewModel.filteredContacts.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val directoryUsers by viewModel.directoryUsers.collectAsStateWithLifecycle()
    val contactQuery by viewModel.contactQuery.collectAsStateWithLifecycle()
    val dialDigits by viewModel.dialDigits.collectAsStateWithLifecycle()
    val matchingDialContact by viewModel.matchingDialContact.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val incomingCall by viewModel.incomingCall.collectAsStateWithLifecycle()
    val accountState by viewModel.accountState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val micLevel by audioController.micLevel.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var showLocalInfo by remember { mutableStateOf(false) }
    var showContactEditor by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<ContactEntity?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    val overlayState = when {
        activeCall != null -> "ACTIVE"
        incomingCall != null -> "INCOMING"
        else -> "HOME"
    }

    AnimatedContent(
        targetState = overlayState,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "call_transition",
    ) { state ->
        when (state) {
            "ACTIVE" -> {
                activeCall?.let { session ->
                    ActiveCallScreen(
                        session = session,
                        micLevel = micLevel,
                        hostName = accountState.displayName,
                        tonesEnabled = accountState.callTonesEnabled,
                        audioController = audioController,
                        onToggleMute = viewModel::toggleMute,
                        onToggleSpeaker = viewModel::toggleSpeaker,
                        onToggleCamera = viewModel::toggleCamera,
                        onFlipCamera = viewModel::flipCamera,
                        onSwitchCallType = viewModel::switchCallType,
                        onToggleKeypad = viewModel::toggleInCallKeypad,
                        onInCallDigit = viewModel::appendInCallDigit,
                        onEndCall = viewModel::endActiveCall,
                        onShowLocalModeInfo = { showLocalInfo = true },
                    )
                }
            }

            "INCOMING" -> {
                incomingCall?.let { incoming ->
                    IncomingCallOverlay(
                        incoming = incoming,
                        onAccept = { viewModel.acceptIncomingCall(incoming) },
                        onDecline = { viewModel.declineIncomingCall(incoming) },
                    )
                }
            }

            else -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 840.dp

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (useRail) {
                            NavigationRail(
                                windowInsets = WindowInsets.safeDrawing,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                NavTab.entries.forEach { tab ->
                                    val selected = selectedTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { NavTabIcon(tab, selected) },
                                        label = { Text(stringResource(navTabLabel(tab))) },
                                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                    )
                                }
                            }
                        }

                        Scaffold(
                            modifier = Modifier.weight(1f),
                            contentWindowInsets = WindowInsets.safeDrawing,
                            containerColor = MaterialTheme.colorScheme.background,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            topBar = {
                                CenterAlignedTopAppBar(
                                    title = {
                                        Text(
                                            text = when (selectedTab) {
                                                NavTab.CALLS -> stringResource(R.string.app_name)
                                                NavTab.CONTACTS -> stringResource(R.string.nav_contacts)
                                                NavTab.KEYPAD -> stringResource(R.string.nav_keypad)
                                            },
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                            ),
                                        )
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = { showSettings = true },
                                            modifier = Modifier.testTag("open_settings_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Settings,
                                                contentDescription = stringResource(R.string.cd_settings),
                                            )
                                        }
                                    },
                                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.background,
                                    ),
                                )
                            },
                            floatingActionButton = {
                                if (selectedTab == NavTab.CONTACTS) {
                                    ExtendedFloatingActionButton(
                                        onClick = {
                                            editingContact = null
                                            showContactEditor = true
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Rounded.PersonAdd,
                                                contentDescription = null,
                                            )
                                        },
                                        text = { Text(stringResource(R.string.action_add_contact)) },
                                        modifier = Modifier.testTag("fab_add_contact"),
                                    )
                                }
                            },
                            bottomBar = {
                                if (!useRail) {
                                    NavigationBar(
                                        windowInsets = WindowInsets.navigationBars,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ) {
                                        NavTab.entries.forEach { tab ->
                                            val selected = selectedTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { viewModel.selectTab(tab) },
                                                icon = { NavTabIcon(tab, selected) },
                                                label = { Text(stringResource(navTabLabel(tab))) },
                                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                            )
                                        }
                                    }
                                }
                            },
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding),
                            ) {
                                when (selectedTab) {
                                    NavTab.CALLS -> CallsScreen(
                                        callLogs = callLogs,
                                        selectedFilter = callFilter,
                                        hostName = accountState.displayName,
                                        onFilterSelected = viewModel::selectCallFilter,
                                        onStartQuickCall = { type ->
                                            viewModel.startRoomCall(
                                                roomCode = VartaViewModel.generateRoomCode(),
                                                callType = type,
                                            )
                                        },
                                        onJoinRoom = { code, type ->
                                            viewModel.startRoomCall(code, type)
                                        },
                                        onRedial = viewModel::redialCallLog,
                                        onDeleteLog = {},
                                        onClearHistory = viewModel::clearCallLogs,
                                        onShowLocalModeInfo = { showLocalInfo = true },
                                    )

                                    NavTab.CONTACTS -> ContactsScreen(
                                        contacts = contacts,
                                        favorites = favorites,
                                        directoryUsers = directoryUsers,
                                        searchQuery = contactQuery,
                                        onSearchQueryChange = viewModel::updateContactQuery,
                                        onCallContact = viewModel::startCallFromContact,
                                        onCallDirectoryUser = viewModel::startCallFromDirectory,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onEditContact = { contact ->
                                            editingContact = contact
                                            showContactEditor = true
                                        },
                                        onAddContact = {
                                            editingContact = null
                                            showContactEditor = true
                                        },
                                        onSystemDial = { contact ->
                                            viewModel.logSystemDial(contact.name, contact.phone)
                                        },
                                    )

                                    NavTab.KEYPAD -> KeypadScreen(
                                        digits = dialDigits,
                                        matchingContact = matchingDialContact,
                                        onDigitPress = { digit ->
                                            audioController.playDtmf(digit, accountState.callTonesEnabled)
                                            viewModel.appendDigit(digit)
                                        },
                                        onBackspace = viewModel::backspaceDigit,
                                        onClear = viewModel::clearDigits,
                                        onStartVoiceCall = { number ->
                                            viewModel.startCallFromNumber(number, CallType.VOICE)
                                        },
                                        onStartVideoCall = { number ->
                                            viewModel.startCallFromNumber(number, CallType.VIDEO)
                                        },
                                        onDialSystem = { name, phone ->
                                            viewModel.logSystemDial(name, phone)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            accountState = accountState,
            onDisplayNameChange = viewModel::setDisplayName,
            onCallHandleChange = viewModel::setCallHandle,
            onDiscoverableChange = viewModel::setDiscoverable,
            onThemeModeChange = viewModel::setThemeMode,
            onCallTonesChange = viewModel::setCallTonesEnabled,
            onSignOut = {
                signOutUser(
                    credentialManager = credentialManager,
                    scope = scope,
                    onSignOutComplete = onSignedOut,
                )
            },
            onDismiss = { showSettings = false },
        )
    }

    if (showContactEditor) {
        ContactEditorSheet(
            editing = editingContact,
            onDismiss = { showContactEditor = false },
            onSave = { id, name, phone, handle, avatarUri, color, isFavorite ->
                viewModel.saveContact(id, name, phone, handle, avatarUri, color, isFavorite)
            },
            onDelete = viewModel::deleteContact,
        )
    }

    if (showLocalInfo) {
        LocalModeInfoDialog(onDismiss = { showLocalInfo = false })
    }
}

@Composable
private fun NavTabIcon(tab: NavTab, selected: Boolean) {
    val icon = when (tab) {
        NavTab.CALLS -> if (selected) Icons.Rounded.Call else Icons.Outlined.Call
        NavTab.CONTACTS -> if (selected) Icons.Rounded.People else Icons.Outlined.PeopleOutline
        NavTab.KEYPAD -> if (selected) Icons.Rounded.Dialpad else Icons.Outlined.Dialpad
    }
    Icon(imageVector = icon, contentDescription = stringResource(navTabLabel(tab)))
}

private fun navTabLabel(tab: NavTab): Int = when (tab) {
    NavTab.CALLS -> R.string.nav_calls
    NavTab.CONTACTS -> R.string.nav_contacts
    NavTab.KEYPAD -> R.string.nav_keypad
}
