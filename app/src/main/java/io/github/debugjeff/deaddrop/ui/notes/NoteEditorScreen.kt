package io.github.debugjeff.deaddrop.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.data.NoteListItem
import io.github.debugjeff.deaddrop.data.NoteRepository
import io.github.debugjeff.deaddrop.security.VaultSessionState
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun NoteEditorScreen(
    noteId: Long?,
    noteRepository: NoteRepository,
    session: VaultSessionState,
    onRequestVaultUnlock: () -> Unit,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var requiresProximity by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(noteId) {
        if (noteId != null) {
            when (val loaded = noteRepository.getNote(noteId)) {
                is NoteListItem.Unlocked -> {
                    title = loaded.title
                    content = loaded.content
                    requiresProximity = loaded.requiresProximity
                }
                is NoteListItem.VaultLocked -> {
                    errorMessage = "Unlock the vault first to edit this note."
                    requiresProximity = true
                }
                null -> Unit
            }
        }
    }

    AmbientBackground(glowAlignment = Alignment.TopEnd) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.clickable(onClick = onDone),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val badgeColor = if (requiresProximity) StatusSuccess else TextSecondary
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (requiresProximity) AccentBlue.copy(alpha = 0.22f) else SurfaceCard)
                            .clickable {
                                if (!requiresProximity && !session.vaultUnlocked) {
                                    onRequestVaultUnlock()
                                } else {
                                    requiresProximity = !requiresProximity
                                    errorMessage = null
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (requiresProximity) Icons.Rounded.Shield else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (requiresProximity) "Vault · BLE" else "Standard",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (requiresProximity) StatusSuccess else TextSecondary,
                            )
                        }
                    }

                    if (noteId != null) {
                        GlassCard(
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.clickable { confirmDelete = true },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete note",
                                tint = StatusError,
                                modifier = Modifier.padding(10.dp).size(20.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusError,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }

            GlassCard(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (title.isEmpty()) {
                            Text(
                                text = "Title",
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextSecondary.copy(alpha = 0.5f),
                            )
                        }
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.headlineMedium.copy(color = TextPrimary),
                            cursorBrush = SolidColor(AccentBlue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (content.isEmpty()) {
                            Text(
                                text = "Write encrypted note...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextSecondary.copy(alpha = 0.5f),
                            )
                        }
                        BasicTextField(
                            value = content,
                            onValueChange = { content = it },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                            cursorBrush = SolidColor(AccentBlue),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            PrimaryButton(
                text = if (isSaving) "Encrypting..." else "Save note",
                enabled = !isSaving && (title.isNotBlank() || content.isNotBlank()),
                onClick = {
                    if (requiresProximity && !session.vaultUnlocked) {
                        onRequestVaultUnlock()
                        return@PrimaryButton
                    }
                    isSaving = true
                    scope.launch {
                        val savedId = noteRepository.saveNote(
                            id = noteId,
                            title = title,
                            content = content,
                            requiresProximity = requiresProximity,
                        )
                        isSaving = false
                        if (savedId != null) {
                            onDone()
                        } else {
                            errorMessage = "Could not encrypt note — unlock vault and try again."
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (confirmDelete && noteId != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = SurfaceCard,
            title = { Text("Delete note?", color = TextPrimary) },
            text = {
                Text(
                    "This permanently removes the encrypted note from this device.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        scope.launch {
                            noteRepository.deleteNote(noteId)
                            onDone()
                        }
                    },
                ) {
                    Text("Delete", color = StatusError)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
        )
    }
}
