package com.thor.romvault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoversTest {
    @Test fun buildsEncodedLibretroUrl() {
        val urls = Covers.libretro("ps2", "Gran Turismo 4 (Europe, Australia) (En,Fr,De,Es,It)")
        assertEquals(
            "https://thumbnails.libretro.com/Sony%20-%20PlayStation%202/Named_Boxarts/Gran%20Turismo%204%20(Europe,%20Australia)%20(En,Fr,De,Es,It).png",
            urls.first(),
        )
    }

    @Test fun replacesForbiddenCharsAndDropsDiscTag() {
        val urls = Covers.libretro("psx", "Game: Part 1 (Europe) (Disc 1)")
        assertTrue(urls[0].contains("Game_%20Part%201%20(Europe)%20(Disc%201).png"))
        assertTrue(urls[1].endsWith("Game_%20Part%201%20(Europe).png"))
    }

    @Test fun manifestCoverComesFirst() {
        val urls = Covers.candidates("http://nas/c.png", "gba", "X (France)")
        assertEquals("http://nas/c.png", urls.first())
    }

    @Test fun unknownPlatformHasNoLibretroCover() {
        assertTrue(Covers.libretro("pico8", "X").isEmpty())
    }
}
