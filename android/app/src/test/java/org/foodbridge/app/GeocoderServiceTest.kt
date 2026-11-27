package org.foodbridge.app

import org.foodbridge.app.core.location.GeocoderService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeocoderServiceTest {

    @Test
    fun parseNominatimSearchJsonExtractsPlaceSuggestions() {
        val sampleJson = """
            [
              {
                "lat": "8.5241",
                "lon": "76.9602",
                "display_name": "Kowdiar, Thiruvananthapuram, Kerala, India"
              }
            ]
        """.trimIndent()
        val parsed = GeocoderService.parseNominatimSearchJson(sampleJson)
        assertEquals(1, parsed.size)
        assertEquals("Kowdiar, Thiruvananthapuram, Kerala", parsed.first().displayName)
        assertEquals(8.5241, parsed.first().latitude, 0.0001)
        assertEquals(76.9602, parsed.first().longitude, 0.0001)
    }

    @Test
    fun localLandmarksFallbackMatchesKeralaNeighborhoods() {
        val matches = GeocoderService.matchLocalLandmarks("Kowdiar")
        assertTrue(matches.isNotEmpty())
        assertTrue(matches.first().displayName.contains("Kowdiar"))

        val nearest = GeocoderService.nearestLocalLandmark(8.5023, 76.9523)
        assertNotNull(nearest)
        assertTrue(nearest!!.displayName.contains("Palayam"))
    }

    @Test
    fun haversineKmComputesReasonableTrivandrumDistance() {
        val dist = GeocoderService.haversineKm(8.5022, 76.9522, 8.5241, 76.9602)
        assertTrue(dist in 2.0..3.5)
    }
}
