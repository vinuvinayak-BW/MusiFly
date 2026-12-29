package com.example.musifly.streaming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkMetadataTest {
    @Test fun upgradesSupportedArtworkSizes() {
        assertEquals("https://example.com/500x500.jpg", highResolutionArtwork("http://example.com/150x150.jpg"))
        assertEquals("https://example.com/500x500.jpg", highResolutionArtwork("https://example.com/50x50.jpg"))
        assertEquals("https://example.com/600x600bb.jpg", highResolutionArtwork("https://example.com/100x100bb.jpg"))
    }

    @Test fun rejectsMissingAndNonHttpArtwork() {
        assertNull(highResolutionArtwork(null))
        assertNull(highResolutionArtwork(" "))
        assertNull(highResolutionArtwork("file:///tmp/cover.jpg"))
    }
}
