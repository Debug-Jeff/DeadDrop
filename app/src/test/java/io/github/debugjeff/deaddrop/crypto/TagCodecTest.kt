package io.github.debugjeff.deaddrop.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagCodecTest {

    @Test
    fun `normalizeTag trims strips hash collapses whitespace and lowercases`() {
        assertEquals("secret-keys", TagCodec.normalizeTag("  ###Secret   Keys  "))
        assertEquals("work", TagCodec.normalizeTag("#WORK"))
        assertNull(TagCodec.normalizeTag("   ###   "))
        assertNull(TagCodec.normalizeTag(",,,\n\r"))
    }

    @Test
    fun `normalizeTags deduplicates case-insensitively and enforces limit`() {
        val raw = listOf("#Work", "work", "PERSONAL", "a", "b", "c", "d", "e", "f", "g", "h")
        val normalized = TagCodec.normalizeTags(raw)
        assertEquals(TagCodec.MAX_TAGS_PER_NOTE, normalized.size)
        assertEquals(listOf("work", "personal", "a", "b", "c", "d", "e", "f"), normalized)
    }

    @Test
    fun `encode and decode round-trip preserves normalized tags`() {
        val encoded = TagCodec.encode(listOf("#Keys", "Recovery Phrase", "keys"))
        val decoded = TagCodec.decode(encoded)
        assertEquals(listOf("keys", "recovery-phrase"), decoded)
    }

    @Test
    fun `decode blank string returns empty list`() {
        assertEquals(emptyList<String>(), TagCodec.decode(""))
        assertEquals(emptyList<String>(), TagCodec.decode("   \n  "))
    }
}
