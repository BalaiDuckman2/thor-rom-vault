package com.thor.romvault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionsTest {
    private fun best(vararg titles: String) = titles.maxBy { Versions.score(it) }

    @Test fun groupsRegionsAndRevisionsTogether() {
        val k = Versions.groupKey("snes", "Super Mario World (Europe)")
        assertEquals(k, Versions.groupKey("snes", "Super Mario World (USA)"))
        assertEquals(k, Versions.groupKey("snes", "Super Mario World (Europe) (Rev 1)"))
        assertEquals(k, Versions.groupKey("snes", "Super Mario World (France) [!]"))
    }

    @Test fun keepsDiscsAndPlatformsApart() {
        assertNotEquals(Versions.groupKey("psx", "Final Fantasy VII (Europe) (Disc 1)"), Versions.groupKey("psx", "Final Fantasy VII (Europe) (Disc 2)"))
        assertEquals(Versions.groupKey("psx", "Final Fantasy VII (Europe) (Disc 1)"), Versions.groupKey("psx", "Final Fantasy VII (France) (Disc 1)"))
        assertNotEquals(Versions.groupKey("gb", "Tetris (World)"), Versions.groupKey("nes", "Tetris (Europe)"))
    }

    @Test fun prefersFrenchThenEurope() {
        assertEquals("Jeu (France)", best("Jeu (USA)", "Jeu (Europe)", "Jeu (France)", "Jeu (Japan)"))
        assertEquals("Jeu (Europe) (En,Fr,De)", best("Jeu (Europe)", "Jeu (Europe) (En,Fr,De)", "Jeu (USA) (En,Fr)"))
        assertEquals("Jeu (USA) (En,Fr)", best("Jeu (USA)", "Jeu (USA) (En,Fr)", "Jeu (Japan)"))
        assertEquals("Jeu (Europe)", best("Jeu (USA)", "Jeu (Europe)"))
    }

    @Test fun prefersLatestRevisionAndAvoidsBetas() {
        assertEquals("Jeu (Europe) (Rev 2)", best("Jeu (Europe)", "Jeu (Europe) (Rev 1)", "Jeu (Europe) (Rev 2)"))
        assertEquals("Jeu (USA)", best("Jeu (Europe) (Beta)", "Jeu (USA)"))
        assertTrue(Versions.score("Jeu (France) (Proto)") < Versions.score("Jeu (Japan)"))
    }

    @Test fun showsTags() {
        assertEquals("(Europe) (Rev 1)", Versions.tagsOf("Super Mario World (Europe) (Rev 1)"))
        assertEquals("(version de base)", Versions.tagsOf("Tickets"))
    }
}
