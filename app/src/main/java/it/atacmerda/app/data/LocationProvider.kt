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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Minimal platform location helper (no Google Play Services). Used only on explicit user request. */
object LocationProvider {
    private val permissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    fun hasPermission(context: Context): Boolean = permissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun currentLocation(context: Context): LatLng? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return withContext(Dispatchers.IO) {
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
            ).filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }

            val lastKnown = providers.mapNotNull { provider ->
                runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            }.maxByOrNull { it.time }

            val fresh = lastKnown?.takeIf { System.currentTimeMillis() - it.time <= 2 * 60_000L }
            if (fresh != null) return@withContext LatLng(fresh.latitude, fresh.longitude)

            val requestProvider = when {
                providers.contains(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                providers.contains(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> null
            }
            if (requestProvider == null) {
                return@withContext lastKnown?.let { LatLng(it.latitude, it.longitude) }
            }

            val result = CompletableDeferred<Location?>()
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
                manager.requestSingleUpdate(requestProvider, listener, Looper.getMainLooper())
                val location = withTimeoutOrNull(8_000L) { result.await() }
                location?.let { LatLng(it.latitude, it.longitude) }
                    ?: lastKnown?.let { LatLng(it.latitude, it.longitude) }
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                lastKnown?.let { LatLng(it.latitude, it.longitude) }
            } finally {
                runCatching { manager.removeUpdates(listener) }
            }
        }
    }
}
