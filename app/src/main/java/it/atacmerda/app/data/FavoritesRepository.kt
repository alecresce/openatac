package it.atacmerda.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.favoritesDataStore by preferencesDataStore(name = "favorites")

data class Favorites(
    val stopIds: Set<String> = emptySet(),
    val lineIds: Set<String> = emptySet(),
) {
    fun isStopFavorite(stopId: String): Boolean = stopId in stopIds
    fun isLineFavorite(lineId: String): Boolean = lineId in lineIds
}

class FavoritesRepository(private val context: Context) {
    private val stopKey = stringSetPreferencesKey("favorite_stops")
    private val lineKey = stringSetPreferencesKey("favorite_lines")

    val favorites: Flow<Favorites> = context.favoritesDataStore.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
        }
        .map { prefs ->
            Favorites(
                stopIds = prefs[stopKey] ?: emptySet(),
                lineIds = prefs[lineKey] ?: emptySet(),
            )
        }

    suspend fun toggleStop(stopId: String) {
        context.favoritesDataStore.edit { prefs ->
            val current = prefs[stopKey] ?: emptySet()
            prefs[stopKey] = if (stopId in current) current - stopId else current + stopId
        }
    }

    suspend fun toggleLine(lineId: String) {
        context.favoritesDataStore.edit { prefs ->
            val current = prefs[lineKey] ?: emptySet()
            prefs[lineKey] = if (lineId in current) current - lineId else current + lineId
        }
    }
}
