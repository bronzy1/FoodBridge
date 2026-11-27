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
                "lat": "9.9635",
                "lon": "76.2940",
                "display_name": "Panampilly Nagar, Ernakulam, Kochi, Kerala, India"
              }
            ]
        """.trimIndent()
        val parsed = GeocoderService.parseNominatimSearchJson(sampleJson)
        assertEquals(1, parsed.size)
        assertEquals("Panampilly Nagar, Ernakulam, Kochi", parsed.first().displayName)
        assertEquals(9.9635, parsed.first().latitude, 0.0001)
        assertEquals(76.2940, parsed.first().longitude, 0.0001)
    }

    @Test
    fun localLandmarksFallbackMatchesKochiNeighborhoods() {
        val matches = GeocoderService.matchLocalLandmarks("Panampilly")
        assertTrue(matches.isNotEmpty())
        assertTrue(matches.first().displayName.contains("Panampilly"))

        val nearest = GeocoderService.nearestLocalLandmark(9.9817, 76.2799)
        assertNotNull(nearest)
        assertTrue(nearest!!.displayName.contains("Marine Drive"))
    }

    @Test
    fun haversineKmComputesReasonableKochiDistance() {
        val dist = GeocoderService.haversineKm(9.9816, 76.2798, 9.9984, 76.2921)
        assertTrue(dist in 1.5..3.5)
    }
}
