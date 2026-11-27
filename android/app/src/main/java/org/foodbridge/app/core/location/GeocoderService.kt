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

    val DEFAULT_TRIVANDRUM_CENTER = PlaceSuggestion(
        displayName = "Palayam, Thiruvananthapuram, Kerala 695034",
        latitude = 8.5022,
        longitude = 76.9522,
        source = "default"
    )

    val DEFAULT_KOCHI_CENTER = DEFAULT_TRIVANDRUM_CENTER

    val KERALA_LANDMARKS = listOf(
        PlaceSuggestion("Kowdiar, Thiruvananthapuram 695003", 8.5241, 76.9602, "local"),
        PlaceSuggestion("Palayam, Thiruvananthapuram 695034", 8.5022, 76.9522, "local"),
        PlaceSuggestion("Pattom Junction, Thiruvananthapuram 695004", 8.5205, 76.9428, "local"),
        PlaceSuggestion("Vazhuthacaud, Thiruvananthapuram 695014", 8.4998, 76.9585, "local"),
        PlaceSuggestion("Technopark, Kazhakkoottam 695581", 8.5567, 76.8814, "local"),
        PlaceSuggestion("East Fort, Thiruvananthapuram 695023", 8.4832, 76.9477, "local"),
        PlaceSuggestion("Kesavadasapuram, Thiruvananthapuram 695004", 8.5284, 76.9372, "local"),
        PlaceSuggestion("Sasthamangalam, Thiruvananthapuram 695010", 8.5110, 76.9708, "local"),
        PlaceSuggestion("Medical College, Ulloor, Thiruvananthapuram 695011", 8.5226, 76.9285, "local"),
        PlaceSuggestion("Peroorkada, Thiruvananthapuram 695005", 8.5364, 76.9687, "local"),
        PlaceSuggestion("Chinnakada, Kollam 691001", 8.8879, 76.5955, "local"),
        PlaceSuggestion("Swaraj Round, Thrissur 680001", 10.5276, 76.2144, "local"),
        PlaceSuggestion("Mavoor Road, Kozhikode 673004", 11.2588, 75.7804, "local")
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
