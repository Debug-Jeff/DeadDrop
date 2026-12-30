package io.github.debugjeff.deaddrop.crypto

/**
 * Normalizes and encodes note tags before AES-256-GCM encryption.
 *
 * Tags are normalized to lowercase, trimmed, stripped of leading `#` prefixes,
 * deduplicated, and bounded so search/filtering stays predictable and tags are
 * always encrypted with the note's own tier key (standard or proximity vault).
 */
object TagCodec {
    const val MAX_TAGS_PER_NOTE = 8
    const val MAX_TAG_LENGTH = 24

    val SUGGESTED_TAGS: List<String> = listOf(
        "personal",
        "keys",
        "recovery",
        "work",
        "finance",
        "ideas",
    )

    fun normalizeTag(raw: String): String? {
        val cleaned = raw
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace(',', ' ')
            .trim()
            .trimStart('#')
            .trim()
            .replace(Regex("\\s+"), "-")
            .lowercase()
            .take(MAX_TAG_LENGTH)
            .trim('-')
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun normalizeTags(raw: Collection<String>): List<String> {
        val result = ArrayList<String>(MAX_TAGS_PER_NOTE)
        val seen = HashSet<String>()
        for (entry in raw) {
            val normalized = normalizeTag(entry) ?: continue
            if (seen.add(normalized)) {
                result.add(normalized)
                if (result.size >= MAX_TAGS_PER_NOTE) break
            }
        }
        return result
    }

    fun encode(tags: Collection<String>): String =
        normalizeTags(tags).joinToString(separator = "\n")

    fun decode(encoded: String): List<String> {
        if (encoded.isBlank()) return emptyList()
        return normalizeTags(encoded.split('\n'))
    }
}
