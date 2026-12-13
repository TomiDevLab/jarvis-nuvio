package com.nuvio.tv.ui.components

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterPreviewTest {

    private fun item(id: String) = MetaPreview(
        id = id,
        type = ContentType.MOVIE,
        name = "Title $id",
        poster = "https://example.invalid/poster.jpg",
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = "2026",
        imdbRating = null,
        genres = emptyList()
    )

    @Test
    fun plainCatalogTitleIsEligible() {
        assertTrue(isPosterPreviewEligible(item("tt1234567")))
    }

    @Test
    fun syntheticCardsKeepTheirNormalClick() {
        // Placeholders, On Demand and Downloaded/Recordings cards.
        listOf(
            "__placeholder_1", "nuviovod:abc", "nuviodl:abc", "nuviodlshow:abc",
            "nuviorec:abc", "nuviorecshow:abc", ""
        ).forEach { id ->
            assertFalse(id, isPosterPreviewEligible(item(id)))
        }
    }

    @Test
    fun showDismissAndLateTrailer() {
        val controller = PosterPreviewController()
        assertFalse(controller.show(item("nuviovod:abc"), "") {})
        assertNull(controller.request)

        assertTrue(controller.show(item("tt1"), "https://addon.example") {})
        assertEquals("tt1", controller.request?.item?.id)
        assertNull(controller.request?.trailerUrl)

        // A trailer resolved after opening joins only its own preview.
        controller.updateTrailer("tt2", "https://example.invalid/other.mp4", null)
        assertNull(controller.request?.trailerUrl)
        controller.updateTrailer("tt1", "https://example.invalid/trailer.mp4", null)
        assertEquals("https://example.invalid/trailer.mp4", controller.request?.trailerUrl)

        controller.dismiss()
        assertNull(controller.request)
    }
}
