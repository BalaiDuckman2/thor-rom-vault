package com.thor.romvault.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** La clé doit être identique à title_key() de roms_server.py pour que les deux index concordent. */
class LaunchBoxTest {
    @Test fun movesTrailingArticleAndDropsTags() {
        assertEquals("legendofzeldaalinktothepast", LaunchBox.titleKey("Legend of Zelda, The - A Link to the Past (Europe)"))
        assertEquals("legendofzeldaalinktothepast", LaunchBox.titleKey("The Legend of Zelda: A Link to the Past"))
    }

    @Test fun ignoresAccentsPunctuationAndRegionTags() {
        assertEquals(LaunchBox.titleKey("Pokémon: Version Rubis"), LaunchBox.titleKey("Pokemon - Version Rubis (France)"))
        assertEquals("supermarioworld", LaunchBox.titleKey("Super Mario World (Europe) (Rev 1) [!]"))
        assertEquals("ratchetandclank", LaunchBox.titleKey("Ratchet & Clank (Europe, Australia) (En,Fr,De,Es,It)"))
    }
}
