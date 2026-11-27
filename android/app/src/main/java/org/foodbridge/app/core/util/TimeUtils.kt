package org.foodbridge.app.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeUtils {
    private val utcPatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss"
    )

    fun parseIsoTimestampMillis(isoString: String?): Long? {
        if (isoString.isNullOrBlank()) return null
        val normalized = isoString.trim()
            .replace("+00:00", "Z")
        for (pattern in utcPatterns) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = fmt.parse(normalized)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun hoursRemainingFromNow(isoTimestamp: String?, nowMillis: Long = System.currentTimeMillis()): Double {
        val targetMillis = parseIsoTimestampMillis(isoTimestamp) ?: return 2.0
        val diffHours = (targetMillis - nowMillis) / (1000.0 * 3600.0)
        return diffHours.coerceAtLeast(0.0)
    }

    fun formatShortDisplay(isoTimestamp: String?): String {
        if (isoTimestamp.isNullOrBlank()) return "N/A"
        val millis = parseIsoTimestampMillis(isoTimestamp)
        if (millis != null) {
            val outFmt = SimpleDateFormat("dd MMM, HH:mm", Locale.US)
            return outFmt.format(Date(millis))
        }
        return isoTimestamp.take(16).replace("T", " ")
    }
}
