package com.green.note.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryHeroHeaderTest {
    private val bounds = Rect(12f, -50f, 312f, 250f)
    private val visible = Rect(12f, 10f, 312f, 250f)
    private val bar = Rect(0f, 10f, 400f, 100f)
    private val viewport = Rect(0f, 10f, 400f, 810f)

    @Test fun halfHiddenPhotoKeepsTheOriginalImagePlaneAndRoundedFrame() {
        val anchor = requireNotNull(galleryHeroAnchor(bounds, visible, bar))
        assertEquals(bounds, anchor.bounds)
        assertEquals(Rect(12f, 100f, 312f, 250f), anchor.visible)
        assertEquals(90f, anchor.obscured, 0f)
        assertEquals(anchor.visible, anchor.clipTo(viewport, 0f))
        assertEquals(100f, anchor.clipTo(viewport, .5f).top, 0f)
        assertTrue(anchor.clipTo(viewport, .75f).top in 10f..100f)
        assertEquals(viewport, anchor.clipTo(viewport, 1f))
        assertEquals(visible, anchor.inWindow)
        assertEquals(visible, anchor.hostedClipTo(viewport, 0f))
        assertEquals(viewport, anchor.hostedClipTo(viewport, 1f))
    }

    @Test fun immersionUsesThePlacedBarAndRespectsAncestorClipping() {
        val clear = GalleryHeroAnchor(bounds, visible)
        assertEquals(clear, galleryHeroAnchor(bounds, visible, null))
        assertEquals(clear, galleryHeroAnchor(bounds, visible, bar.translate(Offset(0f, -90f))))
        assertEquals(clear, galleryHeroAnchor(bounds, visible, bar.translate(Offset(312f, 0f))))
        val moving = requireNotNull(galleryHeroAnchor(bounds, visible, bar.translate(Offset(0f, -45f))))
        assertEquals(55f, moving.visible.top, 0f)
        assertEquals(bounds, moving.bounds)
    }

    @Test fun productTabsMaskThePhotoOnlyOnceTheyCoverItsTop() {
        val photo = Rect(0f, 150f, 400f, 390f)
        val below = Rect(0f, 390f, 400f, 456f)
        assertEquals(photo, requireNotNull(galleryHeroAnchor(photo, photo, below)).visible)
        val pinned = Rect(0f, 120f, 400f, 186f)
        val anchor = requireNotNull(galleryHeroAnchor(photo, photo, pinned))
        assertEquals(186f, anchor.visible.top, 0f)
        assertEquals(photo, anchor.bounds)
    }

    @Test fun swappedPhotoRequiresOneVisibleSourceOnTheOpeningPage() {
        val feed = Any()
        val detail = Any()
        val feedPhoto = feed to true
        val detailPhoto = detail to true
        val clipped = detail to false
        fun pick(page: Any?, vararg candidates: Pair<Any, Boolean>) =
            candidates.asSequence().singleGallerySource(page, { it.first }, { it.second })
        assertEquals(detailPhoto, pick(detail, detailPhoto, feedPhoto))
        assertEquals(detailPhoto, pick(detail, clipped, detailPhoto))
        assertNull(pick(detail, feedPhoto))
        assertNull(pick(detail, feedPhoto, clipped))
        assertNull(pick(detail, detailPhoto, detailPhoto))
        assertNull(pick(null, feedPhoto))
    }

    @Test fun fullyCoveredOrDetachedPhotosFallBackToThePageTransition() {
        assertNull(galleryHeroAnchor(bounds, visible, Rect(0f, 0f, 400f, 250f)))
        assertNull(galleryHeroAnchor(bounds, Rect.Zero, bar))
        assertNull(GalleryHeroPlacement(null).anchor())
        val lastPixel = requireNotNull(galleryHeroAnchor(bounds, visible, Rect(0f, 0f, 400f, 249f)))
        assertEquals(1f, lastPixel.visible.height, 0f)
    }
}
