package com.nuvio.tv.data.trailer

import com.nuvio.tv.data.remote.api.TmdbRecommendationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailerTitleSearchMatchTest {

    private fun result(
        id: Int,
        title: String?,
        year: String? = null,
        votes: Int? = null,
        originalTitle: String? = null
    ) = TmdbRecommendationResult(
        id = id,
        title = title,
        originalTitle = originalTitle,
        releaseDate = year?.let { "$it-01-01" },
        voteCount = votes
    )

    @Test
    fun `exact title and year win over a more popular same-name title`() {
        val results = listOf(
            result(1, "Dune", "1984", votes = 5000),
            result(2, "Dune", "2021", votes = 9000),
            result(3, "Dune: Part Two", "2024", votes = 8000)
        )
        assertEquals(2, pickTmdbSearchMatch(results, "Dune", 2021))
        assertEquals(1, pickTmdbSearchMatch(results, "dune", 1984))
    }

    @Test
    fun `diacritics and punctuation do not block a match`() {
        val results = listOf(result(7, "Amélie", "2001"))
        assertEquals(7, pickTmdbSearchMatch(results, "Amelie", 2001))
    }

    @Test
    fun `no exact title means no guessed trailer`() {
        val results = listOf(result(9, "Something Else", "2020"))
        assertNull(pickTmdbSearchMatch(results, "Missing Title", 2020))
        assertNull(pickTmdbSearchMatch(emptyList(), "Missing Title", null))
    }
}
