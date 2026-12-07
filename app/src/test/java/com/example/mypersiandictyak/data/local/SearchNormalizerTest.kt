package com.example.mypersiandictyak.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

// Те же примеры должна давать normalize() в tools/export_dictionary.py
class SearchNormalizerTest {
    @Test
    fun pairs_lose_hyphen() {
        assertEquals("abu hava", SearchNormalizer.normalize("âb-u havâ"))
        assertEquals("tiravu tar", SearchNormalizer.normalize("tirá-vu târ"))
    }

    @Test
    fun ain_is_dropped() {
        assertEquals("eshq", SearchNormalizer.normalize("‘éšq"))
        assertEquals("ajibu gharib", SearchNormalizer.normalize("‘ajib-u ğarib"))
    }

    @Test
    fun existing_rules_stay() {
        assertEquals("ketab", SearchNormalizer.normalize("Kétâb"))
        assertEquals("shumar", SearchNormalizer.normalize("šumâr"))
        assertEquals("کتاب", SearchNormalizer.normalize("كتاب"))
    }
}
