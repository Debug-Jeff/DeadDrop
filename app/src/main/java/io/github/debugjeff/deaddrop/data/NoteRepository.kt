package io.github.debugjeff.deaddrop.data

import io.github.debugjeff.deaddrop.crypto.BackupNoteRecord
import io.github.debugjeff.deaddrop.crypto.NoteCipher
import io.github.debugjeff.deaddrop.crypto.TagCodec
import io.github.debugjeff.deaddrop.crypto.VaultBackupCodec
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

data class BackupExportSummary(
    val exportedStandard: Int,
    val exportedVault: Int,
    val skippedLockedVault: Int,
)

data class BackupImportSummary(
    val importedStandard: Int,
    val importedVault: Int,
    val skippedLockedVault: Int,
)

/**
 * In-memory projection of a stored [NoteEntity]. Vault-tier notes stay redacted
 * as [VaultLocked] whenever the vault key is not unlocked in memory — including
 * their tags, which are encrypted under the same tier key.
 */
sealed interface NoteListItem {
    val id: Long
    val requiresProximity: Boolean
    val createdAt: Long
    val updatedAt: Long

    data class Unlocked(
        override val id: Long,
        val title: String,
        val content: String,
        val tags: List<String> = emptyList(),
        override val requiresProximity: Boolean,
        override val createdAt: Long,
        override val updatedAt: Long,
    ) : NoteListItem

    data class VaultLocked(
        override val id: Long,
        override val createdAt: Long,
        override val updatedAt: Long,
    ) : NoteListItem {
        override val requiresProximity: Boolean = true
    }
}

class NoteRepository(
    private val noteDao: NoteDao,
    private val keyManager: VaultKeyManager,
) {
    fun observeNotes(): Flow<List<NoteListItem>> =
        combine(noteDao.observeAll(), keyManager.sessionState) { entities, session ->
            if (!session.appUnlocked) {
                emptyList()
            } else {
                val stdKey = keyManager.requireStandardKey()
                val vKey = if (session.vaultUnlocked) keyManager.requireVaultKey() else null
                try {
                    entities.mapNotNull { entity -> decryptEntity(entity, stdKey, vKey) }
                } finally {
                    NoteCipher.wipe(stdKey, vKey)
                }
            }
        }

    suspend fun getNote(id: Long): NoteListItem? = withContext(Dispatchers.IO) {
        val entity = noteDao.getById(id) ?: return@withContext null
        val stdKey = keyManager.requireStandardKey()
        val vKey = keyManager.requireVaultKey()
        try {
            decryptEntity(entity, stdKey, vKey)
        } finally {
            NoteCipher.wipe(stdKey, vKey)
        }
    }

    /**
     * Encrypts and persists a note. Returns null if the required key tier
     * (standard or proximity vault) is currently locked.
     */
    suspend fun saveNote(
        id: Long?,
        title: String,
        content: String,
        requiresProximity: Boolean,
        tags: List<String> = emptyList(),
        createdAtOverride: Long? = null,
        updatedAtOverride: Long? = null,
    ): Long? = withContext(Dispatchers.IO) {
        val key = if (requiresProximity) {
            keyManager.requireVaultKey()
        } else {
            keyManager.requireStandardKey()
        } ?: return@withContext null

        val now = System.currentTimeMillis()
        val normalizedTags = TagCodec.normalizeTags(tags)
        try {
            val encTitle = NoteCipher.encryptText(title.trim(), key, aad = AAD_TITLE)
            val encContent = NoteCipher.encryptText(content, key, aad = AAD_CONTENT)
            val encTags = if (normalizedTags.isNotEmpty()) {
                NoteCipher.encryptText(TagCodec.encode(normalizedTags), key, aad = AAD_TAGS)
            } else {
                null
            }
            val existing = id?.let { noteDao.getById(it) }
            if (existing != null) {
                val updated = existing.copy(
                    encryptedTitle = encTitle.ciphertext,
                    titleIv = encTitle.iv,
                    encryptedContent = encContent.ciphertext,
                    contentIv = encContent.iv,
                    encryptedTags = encTags?.ciphertext,
                    tagsIv = encTags?.iv,
                    requiresProximity = requiresProximity,
                    updatedAt = updatedAtOverride ?: now,
                )
                noteDao.update(updated)
                existing.id
            } else {
                noteDao.insert(
                    NoteEntity(
                        encryptedTitle = encTitle.ciphertext,
                        titleIv = encTitle.iv,
                        encryptedContent = encContent.ciphertext,
                        contentIv = encContent.iv,
                        encryptedTags = encTags?.ciphertext,
                        tagsIv = encTags?.iv,
                        requiresProximity = requiresProximity,
                        createdAt = createdAtOverride ?: now,
                        updatedAt = updatedAtOverride ?: now,
                    ),
                )
            }
        } finally {
            NoteCipher.wipe(key)
        }
    }

    /**
     * Builds an encrypted `.deaddrop` archive of every currently decrypted note.
     * Vault-tier notes are included only when the vault key is unlocked in RAM.
     */
    suspend fun exportBackup(passphrase: CharArray): Pair<ByteArray, BackupExportSummary> =
        withContext(Dispatchers.IO) {
            val entities = noteDao.getAllSnapshot()
            val stdKey = keyManager.requireStandardKey()
            val vKey = keyManager.requireVaultKey()
            val records = ArrayList<BackupNoteRecord>(entities.size)
            var exportedStandard = 0
            var exportedVault = 0
            var skippedLockedVault = 0
            try {
                for (entity in entities) {
                    when (val item = decryptEntity(entity, stdKey, vKey)) {
                        is NoteListItem.Unlocked -> {
                            records.add(
                                BackupNoteRecord(
                                    title = item.title,
                                    content = item.content,
                                    tags = item.tags,
                                    requiresProximity = item.requiresProximity,
                                    createdAt = item.createdAt,
                                    updatedAt = item.updatedAt,
                                ),
                            )
                            if (item.requiresProximity) exportedVault++ else exportedStandard++
                        }
                        is NoteListItem.VaultLocked -> skippedLockedVault++
                        null -> Unit
                    }
                }
            } finally {
                NoteCipher.wipe(stdKey, vKey)
            }
            val archive = VaultBackupCodec.encryptArchive(records, passphrase)
            archive to BackupExportSummary(exportedStandard, exportedVault, skippedLockedVault)
        }

    /**
     * Decrypts a `.deaddrop` archive and inserts each note into its matching tier.
     * Never silently downgrades a vault-tier note to standard if the vault is locked.
     */
    suspend fun importBackup(archiveBytes: ByteArray, passphrase: CharArray): BackupImportSummary =
        withContext(Dispatchers.IO) {
            val records = VaultBackupCodec.decryptArchive(archiveBytes, passphrase)
            var importedStandard = 0
            var importedVault = 0
            var skippedLockedVault = 0
            for (record in records) {
                val saved = saveNote(
                    id = null,
                    title = record.title,
                    content = record.content,
                    requiresProximity = record.requiresProximity,
                    tags = record.tags,
                    createdAtOverride = record.createdAt,
                    updatedAtOverride = record.updatedAt,
                )
                if (saved != null) {
                    if (record.requiresProximity) importedVault++ else importedStandard++
                } else if (record.requiresProximity) {
                    skippedLockedVault++
                }
            }
            BackupImportSummary(importedStandard, importedVault, skippedLockedVault)
        }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        noteDao.deleteById(id)
    }

    suspend fun wipeAllNotes() = withContext(Dispatchers.IO) {
        noteDao.deleteAll()
    }

    private fun decryptTags(entity: NoteEntity, key: ByteArray): List<String> {
        val ciphertext = entity.encryptedTags ?: return emptyList()
        val iv = entity.tagsIv ?: return emptyList()
        val raw = NoteCipher.decryptText(ciphertext, iv, key, aad = AAD_TAGS)
        return TagCodec.decode(raw)
    }

    private fun decryptEntity(
        entity: NoteEntity,
        standardKey: ByteArray?,
        vaultKey: ByteArray?,
    ): NoteListItem? {
        if (entity.requiresProximity) {
            if (vaultKey == null) {
                return NoteListItem.VaultLocked(
                    id = entity.id,
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt,
                )
            }
            return runCatching {
                NoteListItem.Unlocked(
                    id = entity.id,
                    title = NoteCipher.decryptText(entity.encryptedTitle, entity.titleIv, vaultKey, aad = AAD_TITLE),
                    content = NoteCipher.decryptText(entity.encryptedContent, entity.contentIv, vaultKey, aad = AAD_CONTENT),
                    tags = decryptTags(entity, vaultKey),
                    requiresProximity = true,
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt,
                )
            }.getOrElse {
                NoteListItem.VaultLocked(entity.id, entity.createdAt, entity.updatedAt)
            }
        }

        if (standardKey == null) return null
        return runCatching {
            NoteListItem.Unlocked(
                id = entity.id,
                title = NoteCipher.decryptText(entity.encryptedTitle, entity.titleIv, standardKey, aad = AAD_TITLE),
                content = NoteCipher.decryptText(entity.encryptedContent, entity.contentIv, standardKey, aad = AAD_CONTENT),
                tags = decryptTags(entity, standardKey),
                requiresProximity = false,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
            )
        }.getOrNull()
    }

    private companion object {
        const val AAD_TITLE = "deaddrop-note-title"
        const val AAD_CONTENT = "deaddrop-note-content"
        const val AAD_TAGS = "deaddrop-note-tags"
    }
}
