package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CallType
import com.example.data.ContactEntity
import com.example.ui.components.ContactAvatar
import com.example.ui.components.copyAvatarToInternalStorage
import com.example.ui.components.openSystemDialer
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.FavoriteAmber

@Composable
fun ContactsScreen(
    contacts: List<ContactEntity>,
    favorites: List<ContactEntity>,
    directoryUsers: List<com.example.firebase.DirectoryEntry>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCallContact: (ContactEntity, CallType) -> Unit,
    onCallDirectoryUser: (com.example.firebase.DirectoryEntry, CallType) -> Unit,
    onToggleFavorite: (ContactEntity) -> Unit,
    onEditContact: (ContactEntity) -> Unit,
    onAddContact: () -> Unit,
    onSystemDial: (ContactEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "search_bar") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.search_contacts_hint)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_search_input"),
                )
            }

            val matchingDirectory = if (searchQuery.isBlank()) {
                directoryUsers
            } else {
                directoryUsers.filter {
                    it.displayName.contains(searchQuery.trim(), ignoreCase = true) ||
                        it.callHandle.contains(searchQuery.trim(), ignoreCase = true)
                }
            }

            if (matchingDirectory.isNotEmpty()) {
                item(key = "directory_header") {
                    Text(
                        text = "On Varta (${matchingDirectory.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(matchingDirectory, key = { "dir_${it.userId}" }) { entry ->
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("directory_user_${entry.userId}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ContactAvatar(
                                name = entry.displayName,
                                avatarUri = entry.photoUrl.ifBlank { null },
                                colorValue = com.example.viewmodel.VartaViewModel.colorForLabel(entry.displayName),
                                size = 46.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (entry.callHandle.isNotBlank()) "@${entry.callHandle}" else "Ready for live call",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onCallDirectoryUser(entry, CallType.VOICE) },
                                modifier = Modifier.testTag("dir_voice_${entry.userId}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = stringResource(R.string.action_voice_call),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { onCallDirectoryUser(entry, CallType.VIDEO) },
                                modifier = Modifier.testTag("dir_video_${entry.userId}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = stringResource(R.string.action_video_call),
                                )
                            }
                        }
                    }
                }
            }

            if (favorites.isNotEmpty() && searchQuery.isBlank()) {
                item(key = "favorites_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Favorites",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(favorites, key = { "fav_${it.id}" }) { contact ->
                                FavoriteChipCard(
                                    contact = contact,
                                    onVoiceCall = { onCallContact(contact, CallType.VOICE) },
                                    onVideoCall = { onCallContact(contact, CallType.VIDEO) },
                                )
                            }
                        }
                    }
                }
            }

            if (contacts.isEmpty() && matchingDirectory.isEmpty()) {
                item(key = "empty_contacts") {
                    EmptyContactsCard(
                        isSearching = searchQuery.isNotBlank(),
                        onAddContact = onAddContact,
                    )
                }
            } else if (contacts.isNotEmpty()) {
                item(key = "all_header") {
                    Text(
                        text = if (searchQuery.isBlank()) "All Contacts (${contacts.size})" else "Matches (${contacts.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(contacts, key = { it.id }) { contact ->
                    ContactCard(
                        contact = contact,
                        onEdit = { onEditContact(contact) },
                        onToggleFavorite = { onToggleFavorite(contact) },
                        onVoiceCall = { onCallContact(contact, CallType.VOICE) },
                        onVideoCall = { onCallContact(contact, CallType.VIDEO) },
                        onDialSystem = {
                            if (contact.phone.isNotBlank()) {
                                onSystemDial(contact)
                                openSystemDialer(context, contact.phone)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteChipCard(
    contact: ContactEntity,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier
            .width(120.dp)
            .clickable { onVideoCall() }
            .testTag("favorite_card_${contact.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box {
                ContactAvatar(
                    name = contact.name,
                    avatarUri = contact.avatarUri,
                    colorValue = contact.avatarColor,
                    size = 56.dp,
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = FavoriteAmber,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Text(
                text = contact.name.substringBefore(" "),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onVoiceCall) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = stringResource(R.string.action_voice_call),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(onClick = onVideoCall) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = stringResource(R.string.action_video_call),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactCard(
    contact: ContactEntity,
    onEdit: () -> Unit,
    onToggleFavorite: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    onDialSystem: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() }
            .testTag("contact_card_${contact.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContactAvatar(
                    name = contact.name,
                    avatarUri = contact.avatarUri,
                    colorValue = contact.avatarColor,
                    size = 48.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOf(contact.phone, contact.handle)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("favorite_toggle_${contact.id}"),
                ) {
                    Icon(
                        imageVector = if (contact.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = stringResource(
                            if (contact.isFavorite) R.string.cd_unfavorite else R.string.cd_favorite,
                        ),
                        tint = if (contact.isFavorite) FavoriteAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onVoiceCall,
                    modifier = Modifier.testTag("contact_voice_${contact.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = stringResource(R.string.action_voice_call),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                FilledTonalIconButton(
                    onClick = onVideoCall,
                    modifier = Modifier.testTag("contact_video_${contact.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = stringResource(R.string.action_video_call),
                    )
                }
            }
            if (contact.phone.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 74.dp, end = 14.dp, bottom = 10.dp),
                ) {
                    TextButton(
                        onClick = onDialSystem,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dialpad,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_dial_system))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyContactsCard(
    isSearching: Boolean,
    onAddContact: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PeopleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp),
                )
            }
            Text(
                text = if (isSearching) "No matching contacts" else stringResource(R.string.empty_contacts_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = if (isSearching) "Try another name, phone number, or handle." else stringResource(R.string.empty_contacts_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (!isSearching) {
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onAddContact,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("empty_add_contact_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_add_contact))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactEditorSheet(
    editing: ContactEntity?,
    onDismiss: () -> Unit,
    onSave: (id: Long, name: String, phone: String, handle: String, avatarUri: String?, color: Long, isFavorite: Boolean) -> Unit,
    onDelete: (ContactEntity) -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var phone by remember(editing) { mutableStateOf(editing?.phone.orEmpty()) }
    var handle by remember(editing) { mutableStateOf(editing?.handle.orEmpty()) }
    var avatarUri by remember(editing) { mutableStateOf(editing?.avatarUri) }
    var selectedColor by remember(editing) { mutableLongStateOf(editing?.avatarColor ?: AvatarPalette.first()) }
    var isFavorite by remember(editing) { mutableStateOf(editing?.isFavorite ?: false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            avatarUri = copyAvatarToInternalStorage(context, uri) ?: uri.toString()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(if (editing == null) R.string.action_add_contact else R.string.action_edit_contact),
                style = MaterialTheme.typography.headlineSmall,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ContactAvatar(
                    name = name.ifBlank { "V" },
                    avatarUri = avatarUri,
                    colorValue = selectedColor,
                    size = 68.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("pick_avatar_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddAPhoto,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_pick_photo))
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AvatarPalette) { swatch ->
                            val isSelected = selectedColor == swatch
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(swatch))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape,
                                    )
                                    .clickable {
                                        selectedColor = swatch
                                        avatarUri = null
                                    },
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text(stringResource(R.string.label_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_name_input"),
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.take(24) },
                label = { Text(stringResource(R.string.label_phone)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_phone_input"),
            )
            OutlinedTextField(
                value = handle,
                onValueChange = { handle = it.take(40) },
                label = { Text(stringResource(R.string.label_handle)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_handle_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.label_favorite),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(
                    checked = isFavorite,
                    onCheckedChange = { isFavorite = it },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (editing != null) {
                    OutlinedButton(
                        onClick = {
                            onDelete(editing)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("delete_contact_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Button(
                    onClick = {
                        onSave(editing?.id ?: 0L, name, phone, handle, avatarUri, selectedColor, isFavorite)
                        onDismiss()
                    },
                    enabled = name.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_contact_button"),
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}
