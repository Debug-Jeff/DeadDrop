package io.github.debugjeff.deaddrop.ui.notes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.debugjeff.deaddrop.data.NoteListItem
import io.github.debugjeff.deaddrop.security.VaultSessionState
import io.github.debugjeff.deaddrop.security.VaultUnlockMethod
import io.github.debugjeff.deaddrop.ui.theme.AccentBlue
import io.github.debugjeff.deaddrop.ui.theme.BorderGlassTop
import io.github.debugjeff.deaddrop.ui.theme.GlassCard
import io.github.debugjeff.deaddrop.ui.theme.PrimaryButton
import io.github.debugjeff.deaddrop.ui.theme.StatusError
import io.github.debugjeff.deaddrop.ui.theme.StatusSuccess
import io.github.debugjeff.deaddrop.ui.theme.SurfaceCard
import io.github.debugjeff.deaddrop.ui.theme.TextPrimary
import io.github.debugjeff.deaddrop.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private enum class NoteFilter(val label: String) {
    All("All"),
    Standard("Standard"),
    Vault("Vault"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesListScreen(
    notes: List<NoteListItem>,
    session: VaultSessionState,
    onOpenNote: (Long) -> Unit,
    onNewNote: () -> Unit,
    onDeleteNote: (Long) -> Unit,
    onRequestVaultUnlock: () -> Unit,
    onLockVault: () -> Unit,
    onLockApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(NoteFilter.All) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var gridMode by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }

    // Commit deferred swipe-delete after 4 seconds unless the user taps Undo.
    LaunchedEffect(pendingDeleteId) {
        val target = pendingDeleteId ?: return@LaunchedEffect
        delay(4_000L)
        if (pendingDeleteId == target) {
            onDeleteNote(target)
            pendingDeleteId = null
        }
    }

    val visibleNotes = remember(notes, pendingDeleteId) {
        notes.filterNot { it.id == pendingDeleteId }
    }
    val standardCount = remember(visibleNotes) { visibleNotes.count { !it.requiresProximity } }
    val vaultCount = remember(visibleNotes) { visibleNotes.count { it.requiresProximity } }

    val tagCounts = remember(visibleNotes) {
        val counts = LinkedHashMap<String, Int>()
        visibleNotes.filterIsInstance<NoteListItem.Unlocked>().forEach { note ->
            note.tags.forEach { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
        }
        counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }
    }

    LaunchedEffect(tagCounts) {
        if (selectedTag != null && tagCounts.none { it.first == selectedTag }) {
            selectedTag = null
        }
    }

    val filteredNotes = remember(visibleNotes, query, filter, selectedTag) {
        val q = query.trim().lowercase().trimStart('#')
        val activeTag = selectedTag
        visibleNotes.filter { item ->
            val matchesFilter = when (filter) {
                NoteFilter.All -> true
                NoteFilter.Standard -> !item.requiresProximity
                NoteFilter.Vault -> item.requiresProximity
            }
            val matchesTag = if (activeTag == null) {
                true
            } else {
                item is NoteListItem.Unlocked && activeTag in item.tags
            }
            val matchesQuery = if (q.isEmpty()) {
                true
            } else {
                when (item) {
                    is NoteListItem.Unlocked ->
                        item.title.lowercase().contains(q) ||
                            item.content.lowercase().contains(q) ||
                            item.tags.any { it.contains(q) }
                    is NoteListItem.VaultLocked -> "vault locked proximity".contains(q)
                }
            }
            matchesFilter && matchesTag && matchesQuery
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(text = "DeadDrop", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "${visibleNotes.size} encrypted · $vaultCount vault",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VaultStatusPill(
                        session = session,
                        onClick = {
                            if (session.vaultUnlocked) onLockVault() else onRequestVaultUnlock()
                        },
                    )
                    GlassCard(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.clickable(onClick = onLockApp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Lock app",
                            tint = TextSecondary,
                            modifier = Modifier.padding(10.dp).size(18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Search bar + Grid/List view toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text("Search notes or #tags...", style = MaterialTheme.typography.bodyMedium)
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                                cursorBrush = SolidColor(AccentBlue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (query.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = TextSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { query = "" },
                            )
                        }
                    }
                }

                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.clickable { gridMode = !gridMode },
                ) {
                    Icon(
                        imageVector = if (gridMode) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                        contentDescription = if (gridMode) "List view" else "Grid view",
                        tint = TextPrimary,
                        modifier = Modifier.padding(13.dp).size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Animated tier filter pills with live counts
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NoteFilter.entries.forEach { tab ->
                    val selected = tab == filter
                    val count = when (tab) {
                        NoteFilter.All -> visibleNotes.size
                        NoteFilter.Standard -> standardCount
                        NoteFilter.Vault -> vaultCount
                    }
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) AccentBlue.copy(alpha = 0.26f) else SurfaceCard,
                        label = "filter-pill",
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(pillColor)
                            .clickable { filter = tab }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "${tab.label} · $count",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) TextPrimary else TextSecondary,
                        )
                    }
                }
            }

            // Encrypted tag filter strip (only shows tags from currently decrypted notes)
            if (tagCounts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val allSelected = selectedTag == null
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (allSelected) StatusSuccess.copy(alpha = 0.2f) else SurfaceCard)
                            .clickable { selectedTag = null }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tag,
                                contentDescription = null,
                                tint = if (allSelected) StatusSuccess else TextSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "All tags",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (allSelected) TextPrimary else TextSecondary,
                            )
                        }
                    }

                    tagCounts.forEach { (tag, count) ->
                        val active = selectedTag == tag
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) StatusSuccess.copy(alpha = 0.22f) else SurfaceCard)
                                .clickable { selectedTag = if (active) null else tag }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "#$tag · $count",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) StatusSuccess else TextSecondary,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (filteredNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = AccentBlue,
                                modifier = Modifier.size(34.dp),
                            )
                            Text(
                                text = if (visibleNotes.isEmpty()) "Your vault is empty" else "No matching notes",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (visibleNotes.isEmpty()) {
                                    "Every note is AES-256-GCM encrypted at rest. Mark sensitive notes as Vault to require a nearby paired device."
                                } else {
                                    "Try a different search term or filter."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (visibleNotes.isEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                PrimaryButton(text = "Create first note", onClick = onNewNote)
                            }
                        }
                    }
                }
            } else {
                AnimatedContent(
                    targetState = gridMode,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    modifier = Modifier.weight(1f),
                    label = "notes-layout-mode",
                ) { isGrid ->
                    if (isGrid) {
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalItemSpacing = 12.dp,
                            contentPadding = PaddingValues(bottom = 118.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            gridItems(filteredNotes, key = { it.id }) { item ->
                                NoteItemAnimatedCard(
                                    item = item,
                                    compact = true,
                                    onOpenNote = onOpenNote,
                                    onRequestVaultUnlock = onRequestVaultUnlock,
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 118.dp),
                        ) {
                            items(filteredNotes, key = { it.id }) { item ->
                                val dismissState = rememberSwipeToDismissBoxState()
                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = false,
                                    onDismiss = { direction ->
                                        if (direction == SwipeToDismissBoxValue.EndToStart) {
                                            pendingDeleteId?.let(onDeleteNote)
                                            pendingDeleteId = item.id
                                        }
                                    },
                                    backgroundContent = {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(StatusError.copy(alpha = 0.2f))
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = Alignment.CenterEnd,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete note",
                                                tint = StatusError,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    },
                                ) {
                                    NoteItemAnimatedCard(
                                        item = item,
                                        compact = false,
                                        onOpenNote = onOpenNote,
                                        onRequestVaultUnlock = onRequestVaultUnlock,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Frosted Undo toast sitting cleanly above the floating dock
        if (pendingDeleteId != null) {
            GlassCard(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 96.dp)
                    .fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Encrypted note deleted", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Text(
                        text = "UNDO",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusSuccess,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { pendingDeleteId = null }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteItemAnimatedCard(
    item: NoteListItem,
    compact: Boolean,
    onOpenNote: (Long) -> Unit,
    onRequestVaultUnlock: () -> Unit,
) {
    AnimatedContent(
        targetState = item,
        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
        label = "note-lock-morph-${item.id}",
    ) { current ->
        when (current) {
            is NoteListItem.Unlocked -> UnlockedNoteCard(
                note = current,
                compact = compact,
                onClick = { onOpenNote(current.id) },
            )
            is NoteListItem.VaultLocked -> LockedVaultNoteCard(
                note = current,
                compact = compact,
                onClick = onRequestVaultUnlock,
            )
        }
    }
}

@Composable
private fun VaultStatusPill(
    session: VaultSessionState,
    onClick: () -> Unit,
) {
    val label = when (val method = session.unlockMethod) {
        is VaultUnlockMethod.Proximity -> "Vault · ${method.deviceName.take(10)}"
        VaultUnlockMethod.Passphrase -> "Vault · Passphrase"
        null -> "Vault locked"
    }
    val tint = if (session.vaultUnlocked) StatusSuccess else TextSecondary
    GlassCard(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (session.vaultUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (session.vaultUnlocked) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun UnlockedNoteCard(
    note: NoteListItem.Unlocked,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val stripColor = if (note.requiresProximity) StatusSuccess else BorderGlassTop.copy(alpha = 0.45f)
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(if (compact) 112.dp else 94.dp)
                    .background(stripColor),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 15.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = note.title.ifBlank { "Untitled note" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = if (compact) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (note.requiresProximity) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Vault note",
                            tint = StatusSuccess,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                if (note.content.isNotBlank()) {
                    Text(
                        text = note.content,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (compact) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (note.tags.isNotEmpty()) {
                    val visibleTags = note.tags.take(if (compact) 2 else 3)
                    val overflow = note.tags.size - visibleTags.size
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        visibleTags.forEach { tag ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(StatusSuccess.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "#$tag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusSuccess,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (overflow > 0) {
                            Text(
                                text = "+$overflow",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                Text(
                    text = formatTimestamp(note.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.78f),
                )
            }
        }
    }
}

/**
 * Redacted ciphertext shimmer card for locked proximity-tier notes. Never shows
 * real title or content until the vault key is unlocked in memory.
 */
@Composable
private fun LockedVaultNoteCard(
    note: NoteListItem.VaultLocked,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val shimmerTransition = rememberInfiniteTransition(label = "ciphertext-shimmer")
    val shift by shimmerTransition.animateFloat(
        initialValue = -200f,
        targetValue = 700f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer-offset",
    )
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            AccentBlue.copy(alpha = 0.14f),
            StatusSuccess.copy(alpha = 0.34f),
            AccentBlue.copy(alpha = 0.14f),
        ),
        start = Offset(shift, 0f),
        end = Offset(shift + 220f, 80f),
    )

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(if (compact) 118.dp else 94.dp)
                    .background(AccentBlue),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 15.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Vault locked",
                        tint = StatusSuccess,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "AES-256 · VAULT LOCKED",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusSuccess,
                    )
                }

                // Redacted ciphertext shimmer bars
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmerBrush),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(shimmerBrush),
                )
                if (compact) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(shimmerBrush),
                    )
                }

                Text(
                    text = if (compact) "Tap to verify BLE" else "Tap to verify trusted device · ${formatTimestamp(note.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.78f),
                )
            }
        }
    }
}

private fun formatTimestamp(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
