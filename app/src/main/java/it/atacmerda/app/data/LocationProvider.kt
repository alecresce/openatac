package it.atacmerda.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Result of a one-shot device location request. */
sealed interface LocationOutcome {
    data class Success(val position: LatLng, val accuracyMeters: Float? = null) : LocationOutcome
    data object PermissionDenied : LocationOutcome
    data object ServicesDisabled : LocationOutcome
    data object Unavailable : LocationOutcome
}

/**
 * Minimal platform location helper (no Google Play Services). Used only on explicit user request
 * or when the user has already granted the permission.
 *
 * It listens on both GPS and network providers at once and accepts the first fix, so indoors the
 * network/cell location is returned even when GPS is enabled but has no satellite fix yet.
 */
object LocationProvider {
    private val permissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    /** Permissions requested by the UI when the user taps "Usa la mia posizione". */
    val requestedPermissions: Array<String> = permissions

    fun hasPermission(context: Context): Boolean = permissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun errorMessage(outcome: LocationOutcome): String? = when (outcome) {
        is LocationOutcome.Success -> null
        LocationOutcome.PermissionDenied ->
            "Permesso posizione negato: puoi concederlo dalle impostazioni di Android."
        LocationOutcome.ServicesDisabled ->
            "Localizzazione disattivata: attiva il GPS o la posizione nelle impostazioni di Android."
        LocationOutcome.Unavailable ->
            "Posizione non disponibile: riprova tra qualche secondo o cerca per nome."
    }

    @SuppressLint("MissingPermission")
    suspend fun currentLocation(context: Context): LocationOutcome {
        if (!hasPermission(context)) return LocationOutcome.PermissionDenied
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return LocationOutcome.Unavailable
        val locationEnabled = runCatching { LocationManagerCompat.isLocationEnabled(manager) }.getOrDefault(true)
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        ).filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
        if (!locationEnabled || providers.isEmpty()) return LocationOutcome.ServicesDisabled

        return withContext(Dispatchers.IO) {
            val lastKnown: Location? = providers
                .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                .maxByOrNull { it.time }

            // A recent cached fix is good enough and avoids waiting for a cold satellite lock.
            if (lastKnown != null && System.currentTimeMillis() - lastKnown.time <= 2 * 60_000L) {
                return@withContext LocationOutcome.Success(
                    position = LatLng(lastKnown.latitude, lastKnown.longitude),
                    accuracyMeters = lastKnown.accuracy,
                )
            }

            val result = CompletableDeferred<Location>()
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (!result.isCompleted) result.complete(location)
                }

                @Deprecated("Deprecated in API 29")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }

            try {
                var registered = 0
                providers.forEach { provider ->
                    try {
                        manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                        registered++
                    } catch (_: SecurityException) {
                        // For example approximate-only permission on Android 12+: skip that provider.
                    } catch (_: IllegalArgumentException) {
                        // Provider disappeared between the check and the request.
                    }
                }
                if (registered == 0) {
                    return@withContext lastKnown?.let {
                        LocationOutcome.Success(LatLng(it.latitude, it.longitude), it.accuracy)
                    } ?: LocationOutcome.Unavailable
                }
                val location = withTimeoutOrNull(12_000L) { result.await() } ?: lastKnown
                location?.let {
                    LocationOutcome.Success(LatLng(it.latitude, it.longitude), it.accuracy)
                } ?: LocationOutcome.Unavailable
            } finally {
                runCatching { manager.removeUpdates(listener) }
            }
        }
    }
}
