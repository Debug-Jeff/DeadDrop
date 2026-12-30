package io.github.debugjeff.deaddrop.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.DeadDropContainer
import io.github.debugjeff.deaddrop.InMemoryNoteDraft
import io.github.debugjeff.deaddrop.crypto.TagCodec
import io.github.debugjeff.deaddrop.data.NoteListItem
import io.github.debugjeff.deaddrop.security.VaultSessionState
import io.github.debugjeff.deaddrop.ui.components.DeadDropSheet
import io.github.debugjeff.deaddrop.ui.components.DestructiveButton
import io.github.debugjeff.deaddrop.ui.components.VaultBadge
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.AmbientBackground
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.SecondaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class EditorLoadState { Loading, Ready, Locked, NotFound }

@Composable
fun NoteEditorScreen(
    noteId: Long?,
    container: DeadDropContainer,
    session: VaultSessionState,
    availableTags: List<String> = emptyList(),
    onRequestVaultUnlock: () -> Unit,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val matchingDraft = remember(noteId) {
        container.activeEditorDraft?.takeIf { it.noteId == noteId }
    }

    var loadState by remember(noteId) {
        mutableStateOf(
            when {
                matchingDraft != null -> EditorLoadState.Ready
                noteId == null -> EditorLoadState.Ready
                else -> EditorLoadState.Loading
            },
        )
    }
    var title by remember(noteId) { mutableStateOf(matchingDraft?.title.orEmpty()) }
    var content by remember(noteId) { mutableStateOf(matchingDraft?.content.orEmpty()) }
    var tags by remember(noteId) { mutableStateOf(matchingDraft?.tags.orEmpty()) }
    var showTagInput by remember(noteId) { mutableStateOf(false) }
    var tagInput by remember(noteId) { mutableStateOf("") }
    var requiresProximity by remember(noteId) { mutableStateOf(matchingDraft?.requiresProximity ?: false) }
    var isDirty by remember(noteId) { mutableStateOf(matchingDraft != null) }
    var isSaving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun syncDraft(
        nextTitle: String = title,
        nextContent: String = content,
        nextTags: List<String> = tags,
        nextVault: Boolean = requiresProximity,
    ) {
        if (loadState == EditorLoadState.Ready) {
            isDirty = true
            container.activeEditorDraft = InMemoryNoteDraft(
                noteId = noteId,
                title = nextTitle,
                content = nextContent,
                tags = nextTags,
                requiresProximity = nextVault,
            )
        }
    }

    fun addTag(raw: String) {
        if (loadState != EditorLoadState.Ready || isSaving) return
        val normalized = TagCodec.normalizeTag(raw) ?: return
        val updated = TagCodec.normalizeTags(tags + normalized)
        if (updated != tags) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            tags = updated
            syncDraft(nextTags = updated)
        }
        tagInput = ""
    }

    fun removeTag(tag: String) {
        if (loadState != EditorLoadState.Ready || isSaving) return
        val updated = tags.filterNot { it == tag }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        tags = updated
        syncDraft(nextTags = updated)
    }

    fun appendSnippet(snippet: String) {
        if (loadState != EditorLoadState.Ready || isSaving) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val prefix = if (content.isNotEmpty() && !content.endsWith("\n")) "\n" else ""
        content += prefix + snippet
        syncDraft(nextContent = content)
    }

    LaunchedEffect(noteId, session.vaultUnlocked) {
        if (noteId == null) return@LaunchedEffect
        if (loadState == EditorLoadState.Ready) return@LaunchedEffect

        loadState = EditorLoadState.Loading
        when (val loaded = container.noteRepository.getNote(noteId)) {
            is NoteListItem.Unlocked -> {
                title = loaded.title
                content = loaded.content
                tags = loaded.tags
                requiresProximity = loaded.requiresProximity
                isDirty = false
                errorMessage = null
                loadState = EditorLoadState.Ready
            }
            is NoteListItem.VaultLocked -> {
                requiresProximity = true
                errorMessage = "Unlock the vault first to view or edit this note."
                loadState = EditorLoadState.Locked
            }
            null -> {
                errorMessage = "This note could not be found."
                loadState = EditorLoadState.NotFound
            }
        }
    }

    val editable = loadState == EditorLoadState.Ready && !isSaving
    val wordCount = remember(content) {
        content.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    }
    val suggestedTags = remember(availableTags, tags) {
        TagCodec.normalizeTags(availableTags + TagCodec.SUGGESTED_TAGS)
            .filterNot { it in tags }
            .take(8)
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
                    modifier = Modifier.clickable {
                        container.clearEditorDraft()
                        onDone()
                    },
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
                            .clickable(enabled = editable) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (!requiresProximity && !session.vaultUnlocked) {
                                    onRequestVaultUnlock()
                                } else {
                                    requiresProximity = !requiresProximity
                                    errorMessage = null
                                    syncDraft(nextVault = requiresProximity)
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

            Spacer(modifier = Modifier.height(12.dp))

            // Metadata & encryption status row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VaultBadge(
                    text = if (isDirty) "UNSAVED DRAFT · RAM ONLY" else "AES-256-GCM",
                    accentColor = if (isDirty) AccentBlue else StatusSuccess,
                )
                Text(
                    text = "$wordCount ${if (wordCount == 1) "word" else "words"} · ${content.length} chars",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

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
                    if (loadState == EditorLoadState.Loading) {
                        Text("Decrypting note...", style = MaterialTheme.typography.bodyMedium)
                    } else if (loadState == EditorLoadState.Locked) {
                        Text(
                            text = "This vault-tier note is locked. Unlock your vault to edit it.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        PrimaryButton(
                            text = "Unlock vault",
                            onClick = onRequestVaultUnlock,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (title.isEmpty()) {
                                Text(
                                    text = "Title",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = TextSecondary.copy(alpha = 0.45f),
                                )
                            }
                            BasicTextField(
                                value = title,
                                onValueChange = {
                                    title = it
                                    syncDraft(nextTitle = it)
                                },
                                enabled = editable,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.headlineMedium.copy(color = TextPrimary),
                                cursorBrush = SolidColor(AccentBlue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Encrypted tag pills + inline "+ Tag" composer
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            tags.forEach { tag ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(StatusSuccess.copy(alpha = 0.16f))
                                        .clickable(enabled = editable) { removeTag(tag) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusSuccess,
                                    )
                                    if (editable) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove tag $tag",
                                            tint = StatusSuccess.copy(alpha = 0.8f),
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }

                            if (editable && tags.size < TagCodec.MAX_TAGS_PER_NOTE) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (showTagInput) AccentBlue.copy(alpha = 0.24f) else SurfaceCard)
                                        .clickable { showTagInput = !showTagInput }
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (showTagInput) Icons.Rounded.Tag else Icons.Rounded.Add,
                                        contentDescription = "Add tag",
                                        tint = if (showTagInput) TextPrimary else TextSecondary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = if (tags.isEmpty()) "Add tag" else "Tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (showTagInput) TextPrimary else TextSecondary,
                                    )
                                }
                            }
                        }

                        if (editable && showTagInput && tags.size < TagCodec.MAX_TAGS_PER_NOTE) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceCard)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tag,
                                    contentDescription = null,
                                    tint = StatusSuccess,
                                    modifier = Modifier.size(15.dp),
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    if (tagInput.isEmpty()) {
                                        Text(
                                            text = "Type tag name (e.g. keys, work)...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary.copy(alpha = 0.6f),
                                        )
                                    }
                                    BasicTextField(
                                        value = tagInput,
                                        onValueChange = { raw ->
                                            if (raw.contains(',') || raw.contains('\n')) {
                                                raw.split(',', '\n').forEach(::addTag)
                                            } else {
                                                tagInput = raw.take(TagCodec.MAX_TAG_LENGTH)
                                            }
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { addTag(tagInput) }),
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                                        cursorBrush = SolidColor(StatusSuccess),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (tagInput.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(StatusSuccess.copy(alpha = 0.22f))
                                            .clickable { addTag(tagInput) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "Add",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StatusSuccess,
                                        )
                                    }
                                }
                            }

                            if (suggestedTags.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    suggestedTags.forEach { suggestion ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(SurfaceCard.copy(alpha = 0.85f))
                                                .clickable { addTag(suggestion) }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = "+ #$suggestion",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (content.isEmpty()) {
                                Text(
                                    text = "Write encrypted note...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = TextSecondary.copy(alpha = 0.45f),
                                )
                            }
                            BasicTextField(
                                value = content,
                                onValueChange = {
                                    content = it
                                    syncDraft(nextContent = it)
                                },
                                enabled = editable,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                                cursorBrush = SolidColor(AccentBlue),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            // Quick formatting toolbar above Save CTA
            if (editable) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EditorToolbarChip(icon = Icons.Rounded.Title, label = "Heading") {
                        appendSnippet("# ")
                    }
                    EditorToolbarChip(icon = Icons.AutoMirrored.Rounded.FormatListBulleted, label = "Bullet") {
                        appendSnippet("• ")
                    }
                    EditorToolbarChip(icon = Icons.Rounded.CheckBox, label = "Checklist") {
                        appendSnippet("☐ ")
                    }
                    EditorToolbarChip(icon = Icons.Rounded.Schedule, label = "Stamp") {
                        val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
                        appendSnippet("[$stamp] ")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            PrimaryButton(
                text = if (isSaving) "Encrypting..." else "Save & encrypt",
                enabled = editable && (title.isNotBlank() || content.isNotBlank()),
                onClick = {
                    if (requiresProximity && !session.vaultUnlocked) {
                        onRequestVaultUnlock()
                        return@PrimaryButton
                    }
                    // Commit any pending typed tag before encrypting
                    val finalTags = if (tagInput.isNotBlank()) {
                        TagCodec.normalizeTags(tags + tagInput)
                    } else {
                        tags
                    }
                    isSaving = true
                    scope.launch {
                        val savedId = container.noteRepository.saveNote(
                            id = noteId,
                            title = title,
                            content = content,
                            requiresProximity = requiresProximity,
                            tags = finalTags,
                        )
                        isSaving = false
                        if (savedId != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            container.clearEditorDraft()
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
        DeadDropSheet(
            title = "Delete note?",
            subtitle = "This permanently removes the encrypted note from this device. There is no cloud backup.",
            titleColor = StatusError,
            onDismiss = { confirmDelete = false },
        ) {
            DestructiveButton(
                text = "Delete permanently",
                onClick = {
                    confirmDelete = false
                    scope.launch {
                        container.noteRepository.deleteNote(noteId)
                        container.clearEditorDraft()
                        onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            SecondaryButton(
                text = "Keep note",
                onClick = { confirmDelete = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun EditorToolbarChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    GlassCard(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = StatusSuccess,
                modifier = Modifier.size(15.dp),
            )
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
        }
    }
}
