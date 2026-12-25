package com.filmsim.studio.app.camera

import com.filmsim.studio.app.data.CapturedPhoto
import com.filmsim.studio.app.ui.camera.formatViewerMediaLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryMediaDeletionTest {

    private fun photo(id: Int, dateMs: Long, isVideo: Boolean = false, film: String = "PROVIA"): CapturedPhoto {
        return CapturedPhoto(
            uriString = "content://media/external/images/media/$id",
            displayName = "FILMSIM_FULL_$id.jpg",
            dateTakenMs = dateMs,
            filmName = film,
            isHalfFrame = false,
            isVideo = isVideo,
            durationMs = if (isVideo) 8500L else 0L
        )
    }

    @Test
    fun mergeNewestFirst_placesJustCapturedAtIndexZeroAndSuppressesDeleted() {
        val oldest = photo(1, 1_000L)
        val middle = photo(2, 2_000L)
        val deleted = photo(3, 3_000L)
        val justCaptured = photo(4, 4_500L, film = "ARRI LogC3")

        // Simulate MediaStore still returning deleted item and missing just-captured item
        val merged = GalleryMediaListUtils.mergeNewestFirst(
            inMemory = listOf(justCaptured, middle),
            fromMediaStore = listOf(deleted, middle, oldest),
            deletedUris = setOf(deleted.uriString)
        )

        assertEquals(3, merged.size)
        assertEquals(justCaptured.uriString, merged[0].uriString)
        assertEquals(middle.uriString, merged[1].uriString)
        assertEquals(oldest.uriString, merged[2].uriString)
        assertFalse(merged.any { it.uriString == deleted.uriString })
    }

    @Test
    fun removeAndComputeNextIndex_handlesFirstMiddleLastAndSingleItemCleanly() {
        val p0 = photo(10, 3_000L)
        val p1 = photo(11, 2_000L)
        val p2 = photo(12, 1_000L)
        val all = listOf(p0, p1, p2)

        // Delete first item -> stays at index 0 (which is now p1, updating camera thumbnail)
        val (afterFirst, nextAfterFirst) = GalleryMediaListUtils.removeAndComputeNextIndex(all, p0.uriString, 0)
        assertEquals(listOf(p1, p2), afterFirst)
        assertEquals(0, nextAfterFirst)

        // Delete last item at index 2 -> clamps cleanly to index 1 (never out of bounds)
        val (afterLast, nextAfterLast) = GalleryMediaListUtils.removeAndComputeNextIndex(all, p2.uriString, 2)
        assertEquals(listOf(p0, p1), afterLast)
        assertEquals(1, nextAfterLast)

        // Delete only remaining item -> returns empty list and null index (auto-close viewer)
        val (afterOnly, nextAfterOnly) = GalleryMediaListUtils.removeAndComputeNextIndex(listOf(p0), p0.uriString, 0)
        assertTrue(afterOnly.isEmpty())
        assertNull(nextAfterOnly)
    }

    @Test
    fun formatViewerMediaLabel_stripsVerboseTechnicalAndFilenameSuffixes() {
        val rawTechnical = "ARRI_LogC3-to-HLG_v2_FILMSIM_FULL_20261225_034000"
        val clean = formatViewerMediaLabel(rawTechnical, isVideo = false)
        assertEquals("ARRI LogC3", clean)
        assertFalse(clean.contains("FILMSIM"))
        assertFalse(clean.contains("HLG"))

        val cleanVideo = formatViewerMediaLabel("Kodak_2383_D65_Rec709.cube", isVideo = true)
        assertEquals("Kodak 2383", cleanVideo)
    }
}
