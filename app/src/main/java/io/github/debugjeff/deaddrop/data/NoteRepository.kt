package io.github.debugjeff.deaddrop.data

import io.github.debugjeff.deaddrop.crypto.NoteCipher
import io.github.debugjeff.deaddrop.security.VaultKeyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

/**
 * In-memory projection of a stored [NoteEntity]. Vault-tier notes stay redacted
 * as [VaultLocked] whenever the vault key is not unlocked in memory.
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
    ): Long? = withContext(Dispatchers.IO) {
        val key = if (requiresProximity) {
            keyManager.requireVaultKey()
        } else {
            keyManager.requireStandardKey()
        } ?: return@withContext null

        val now = System.currentTimeMillis()
        try {
            val encTitle = NoteCipher.encryptText(title.trim(), key, aad = AAD_TITLE)
            val encContent = NoteCipher.encryptText(content, key, aad = AAD_CONTENT)
            val existing = id?.let { noteDao.getById(it) }
            if (existing != null) {
                val updated = existing.copy(
                    encryptedTitle = encTitle.ciphertext,
                    titleIv = encTitle.iv,
                    encryptedContent = encContent.ciphertext,
                    contentIv = encContent.iv,
                    requiresProximity = requiresProximity,
                    updatedAt = now,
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
                        requiresProximity = requiresProximity,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }
        } finally {
            NoteCipher.wipe(key)
        }
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        noteDao.deleteById(id)
    }

    suspend fun wipeAllNotes() = withContext(Dispatchers.IO) {
        noteDao.deleteAll()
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
                requiresProximity = false,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
            )
        }.getOrNull()
    }

    private companion object {
        const val AAD_TITLE = "deaddrop-note-title"
        const val AAD_CONTENT = "deaddrop-note-content"
    }
}
