package xbar.desktop.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FlagsTest {

    @Test
    fun readsEmojiFlag() {
        assertEquals("FI", flagCode("🇫🇮 Finland"))
        assertEquals("RU", flagCode("TEST 🇷🇺 🚀 Основные 🚀"))
        assertEquals("SE", flagCode("🇸🇪 Sweden"))
    }

    @Test
    fun readsWordCode() {
        assertEquals("PL", flagCode("PL"))
        assertEquals(null, flagCode("TEST"))
    }

    @Test
    fun stripsOnlyFlagEmoji() {
        assertEquals("Finland", stripFlagEmoji("🇫🇮 Finland"))
        assertEquals("TEST 🚀 Основные 🚀", stripFlagEmoji("TEST 🇷🇺 🚀 Основные 🚀"))
    }

    @Test
    fun stripeFlagsUseRealDirection() {
        val nl = assertIs<Stripes>(flagSpec("NL"))
        assertEquals(listOf(0xAE1C28, 0xFFFFFF, 0x21468B), nl.colors)
        assertEquals(false, nl.vertical)
        val fr = assertIs<Stripes>(flagSpec("FR"))
        assertTrue(fr.vertical)
        assertEquals(listOf(0x002395, 0xFFFFFF, 0xED2939), fr.colors)
    }

    @Test
    fun nordicFlagsAreCrosses() {
        val fi = assertIs<Nordic>(flagSpec("FI"))
        assertEquals(0xFFFFFF, fi.bg)
        assertEquals(0x002F6C, fi.cross)
        val se = assertIs<Nordic>(flagSpec("SE"))
        assertEquals(0x006AA7, se.bg)
        assertEquals(0xFECC02, se.cross)
        assertEquals(0x00205B, assertIs<Nordic>(flagSpec("NO")).inner)
    }

    @Test
    fun specialFlagsHaveOwnLayout() {
        assertIs<Usa>(flagSpec("US"))
        assertIs<Czech>(flagSpec("CZ"))
        assertIs<Swiss>(flagSpec("CH"))
        assertIs<UnionJack>(flagSpec("GB"))
        assertIs<Turkey>(flagSpec("TR"))
    }

    @Test
    fun everyListedCodeHasRealLayout() {
        FLAGS.keys.forEach { code ->
            assertNotNull(FLAGS[code], code)
        }
        assertIs<Stripes>(flagSpec("XX")).also { assertEquals(listOf(GRAY_IN_TEST), it.colors) }
    }

    private companion object {
        const val GRAY_IN_TEST = 0x5A5470
    }
}
