package com.green.note.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryFlightProgressTest {
    @Test fun usesFlutterHeroCurveAndFlippedReverseCurve() {
        val opened = galleryHeroProgress(.5f, false, 1f)
        assertTrue(opened > .5f)
        assertEquals(1f - opened, galleryHeroProgress(.5f, true, 1f), .0001f)
        assertEquals(1f, galleryHeroProgress(1f, true, 1f), 0f)
        assertEquals(0f, galleryHeroProgress(0f, true, 1f), 0f)
    }

    @Test fun interruptedOpeningReversesFromCurrentHeroBounds() {
        val progress = .37f
        assertEquals(galleryHeroProgress(progress, false, 1f), galleryHeroProgress(progress, true, progress), .0001f)
        assertEquals(0f, galleryHeroProgress(0f, true, progress), 0f)
    }

    @Test fun chromeAlphaFadesSymmetricallyFromZeroToSixtyPercent() {
        assertEquals(1f, galleryChromeAlpha(0f), 0f)
        assertEquals(0.5f, galleryChromeAlpha(0.3f), 0.001f)
        assertEquals(0f, galleryChromeAlpha(0.6f), 0f)
        assertEquals(0f, galleryChromeAlpha(1f), 0f)
        assertTrue(galleryChromeAlpha(0.15f) > galleryChromeAlpha(0.3f))
        assertTrue(galleryChromeAlpha(0.3f) > galleryChromeAlpha(0.45f))
    }
}
