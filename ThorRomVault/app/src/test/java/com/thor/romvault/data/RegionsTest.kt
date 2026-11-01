package com.thor.romvault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionsTest {
    @Test fun europeanVersionsAreKept() {
        assertTrue(Regions.isEuropeOrFrench("Gran Turismo 4 (Europe, Australia) (En,Fr,De,Es,It)"))
        assertTrue(Regions.isEuropeOrFrench("Super Mario World (Europe) (Rev 1)"))
        assertTrue(Regions.isEuropeOrFrench("Pokemon - Version Rubis (France)"))
        assertTrue(Regions.isEuropeOrFrench("Tetris (World)"))
        assertTrue(Regions.isEuropeOrFrench("Sonic The Hedgehog (USA, Europe)"))
    }

    @Test fun nonEuropeanWithFrenchIsKept() {
        assertTrue(Regions.isEuropeOrFrench("Some Game (USA) (En,Fr,Es)"))
        assertTrue(Regions.isEuropeOrFrench("Jeu (Canada) (Fr)"))
    }

    @Test fun nonEuropeanWithoutFrenchIsHidden() {
        assertFalse(Regions.isEuropeOrFrench("_summer Double Sharp (Japan)"))
        assertFalse(Regions.isEuropeOrFrench("Final Fantasy VII (USA) (Disc 1)"))
        assertFalse(Regions.isEuropeOrFrench("Some Game (USA) (En,Es)"))
        assertFalse(Regions.isEuropeOrFrench("Game (Korea)"))
    }

    @Test fun untaggedTitlesAreKept() {
        assertTrue(Regions.isEuropeOrFrench("Tickets"))
        assertTrue(Regions.isEuropeOrFrench("Celeste Classic GBA"))
        assertTrue(Regions.isEuropeOrFrench("Homebrew (v1.2)"))
    }

    @Test fun parsesTags() {
        val t = Regions.parse("Game (USA, Europe) (En,Fr,De) (Rev 1)")
        assertEquals(setOf("usa", "europe"), t.regions)
        assertEquals(setOf("en", "fr", "de"), t.languages)
    }
}
