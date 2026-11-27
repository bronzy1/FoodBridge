package org.foodbridge.app.core.location

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class PlaceSuggestion(
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val source: String = "nominatim"
)

object GeocoderService {
    private val gson = Gson()

    val DEFAULT_KOCHI_CENTER = PlaceSuggestion(
        displayName = "Marine Drive, Kochi, Kerala 682011",
        latitude = 9.9816,
        longitude = 76.2798,
        source = "default"
    )

    val KERALA_LANDMARKS = listOf(
        PlaceSuggestion("Marine Drive, Ernakulam, Kochi 682011", 9.9816, 76.2798, "local"),
        PlaceSuggestion("Panampilly Nagar, Kochi 682036", 9.9635, 76.2940, "local"),
        PlaceSuggestion("Kaloor Junction, Kochi 682017", 9.9984, 76.2921, "local"),
        PlaceSuggestion("Ravipuram, MG Road, Kochi 682016", 9.9620, 76.2890, "local"),
        PlaceSuggestion("Edappally Toll Junction, Kochi 682024", 10.0240, 76.3080, "local"),
        PlaceSuggestion("Fort Kochi Beach Road, Kochi 682001", 9.9658, 76.2421, "local"),
        PlaceSuggestion("Kakkanad Infopark Hub, Kochi 682030", 10.0100, 76.3600, "local"),
        PlaceSuggestion("Aluva Metro Station, Ernakulam 683101", 10.1095, 76.3495, "local"),
        PlaceSuggestion("Vyttila Mobility Hub, Kochi 682019", 9.9682, 76.3183, "local"),
        PlaceSuggestion("Thevara Ferry Road, Kochi 682013", 9.9320, 76.2990, "local")
    )

    /**
     * Searches addresses via OpenStreetMap Nominatim with a graceful fallback to local Kerala landmarks
     * when network access is restricted, rate-limited, or offline.
     */
    suspend fun searchPlaces(query: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()

        val localMatches = matchLocalLandmarks(clean)
        try {
            val encoded = URLEncoder.encode("$clean, Kerala, India", "UTF-8")
            val endpoint = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=5&addressdetails=1"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "FoodBridgeAndroid/1.0")
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val remote = parseNominatimSearchJson(body)
                if (remote.isNotEmpty()) return@withContext remote
            }
        } catch (_: Exception) {
            // Fall back smoothly to local landmarks
        }
        return@withContext localMatches
    }

    suspend fun reverseGeocode(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        try {
            val endpoint = "https://nominatim.openstreetmap.org/reverse?lat=$lat&lon=$lon&format=json"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("User-Agent", "FoodBridgeAndroid/1.0")
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = gson.fromJson(body, JsonObject::class.java)
                val name = obj?.get("display_name")?.asString.orEmpty()
                if (name.isNotBlank()) return@withContext formatShortNominatimLabel(name)
            }
        } catch (_: Exception) {
            // Offline fallback below
        }
        nearestLocalLandmark(lat, lon)?.displayName
            ?: "Pinned Location (${String.format("%.4f", lat)}, ${String.format("%.4f", lon)})"
    }

    fun matchLocalLandmarks(query: String): List<PlaceSuggestion> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return KERALA_LANDMARKS.take(5)
        return KERALA_LANDMARKS.filter { it.displayName.lowercase().contains(q) }
    }

    fun nearestLocalLandmark(lat: Double, lon: Double): PlaceSuggestion? {
        return KERALA_LANDMARKS.minByOrNull { haversineKm(lat, lon, it.latitude, it.longitude) }
            ?.takeIf { haversineKm(lat, lon, it.latitude, it.longitude) <= 5.0 }
    }

    fun parseNominatimSearchJson(jsonString: String): List<PlaceSuggestion> {
        if (jsonString.isBlank()) return emptyList()
        val arr = gson.fromJson(jsonString, JsonArray::class.java) ?: return emptyList()
        val out = mutableListOf<PlaceSuggestion>()
        for (elem in arr) {
            if (!elem.isJsonObject) continue
            val item = elem.asJsonObject
            val lat = item.get("lat")?.asString?.toDoubleOrNull() ?: continue
            val lon = item.get("lon")?.asString?.toDoubleOrNull() ?: continue
            val rawName = item.get("display_name")?.asString.orEmpty()
            if (rawName.isNotBlank()) {
                out.add(PlaceSuggestion(formatShortNominatimLabel(rawName), lat, lon, "nominatim"))
            }
        }
        return out
    }

    fun formatShortNominatimLabel(raw: String): String {
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
        return parts.take(3).joinToString(", ").ifBlank { raw }
    }

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return r * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    }

    fun openExternalNavigation(context: Context, lat: Double, lon: Double, label: String): Boolean {
        return try {
            val encodedLabel = Uri.encode(label)
            val geoUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon($encodedLabel)")
            val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            try {
                val webUri = Uri.parse("https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=16/$lat/$lon")
                val fallback = Intent(Intent.ACTION_VIEW, webUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
