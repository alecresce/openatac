package it.atacmerda.app.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

object Formatters {
    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun formatClock(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).format(clockFormatter)

    /** ETA used on arrival boards. */
    fun formatEta(seconds: Int): String = when {
        seconds <= 25 -> "In arrivo"
        seconds < 3600 -> "${(ceil(seconds / 60.0).toInt()).coerceAtLeast(1)} min"
        else -> {
            val totalMinutes = (seconds / 60.0).roundToInt()
            "${totalMinutes / 60}h ${String.format(Locale.ITALY, "%02d", totalMinutes % 60)}"
        }
    }

    data class EtaParts(val value: String, val suffix: String)

    /**
     * Splits an ETA into the animated numeric value and the static unit suffix,
     * so that the "min" label never moves while the number rolls.
     */
    fun etaParts(seconds: Int, compact: Boolean): EtaParts {
        if (compact) {
            return when {
                seconds <= 25 -> EtaParts("Ora", "")
                seconds < 3600 -> EtaParts(ceil(seconds / 60.0).toInt().toString(), " min")
                else -> EtaParts((seconds / 3600.0).roundToInt().toString(), "h")
            }
        }
        return when {
            seconds <= 25 -> EtaParts("In arrivo", "")
            seconds < 3600 -> EtaParts(ceil(seconds / 60.0).toInt().coerceAtLeast(1).toString(), " min")
            else -> {
                val totalMinutes = (seconds / 60.0).roundToInt()
                EtaParts("${totalMinutes / 60}h ${String.format(Locale.ITALY, "%02d", totalMinutes % 60)}", "")
            }
        }
    }

    /** Very short ETA for compact rows and map cards. */
    fun formatEtaCompact(seconds: Int): String = when {
        seconds <= 25 -> "Ora"
        seconds < 3600 -> "${ceil(seconds / 60.0).toInt()} min"
        else -> "${(seconds / 3600.0).roundToInt()}h"
    }

    fun formatDuration(seconds: Int): String {
        val minutes = (seconds / 60.0).roundToInt().coerceAtLeast(1)
        return if (minutes < 60) "$minutes min" else "${minutes / 60}h ${String.format(Locale.ITALY, "%02d", minutes % 60)}"
    }

    fun formatDistance(meters: Int): String = when {
        meters < 1000 -> "$meters m"
        else -> String.format(Locale.ITALY, "%.1f km", meters / 1000.0)
    }

    fun formatDelay(seconds: Int): String = when {
        seconds <= 15 -> "In orario"
        seconds < 60 -> "+${seconds}s"
        else -> "+${(seconds / 60.0).roundToInt()} min"
    }

    fun formatUpdatedAgo(seconds: Int): String = when {
        seconds <= 0 -> "orario"
        seconds < 60 -> "${seconds}s fa"
        else -> "${seconds / 60} min fa"
    }

    fun relativeWalkTime(meters: Int): String {
        val minutes = ceil(meters / 1.3 / 60.0).toInt().coerceAtLeast(1)
        return "$minutes min"
    }
}
