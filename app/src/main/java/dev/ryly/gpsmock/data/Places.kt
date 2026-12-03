package dev.ryly.gpsmock.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.abs

@Serializable
data class LatLng(val lat: Double, val lng: Double) {
    fun format(): String = String.format(Locale.US, "%.6f, %.6f", lat, lng)

    /** Two points closer than ~1 m are treated as the same place. */
    fun sameAs(other: LatLng) = abs(lat - other.lat) < 1e-5 && abs(lng - other.lng) < 1e-5

    companion object {
        private val pattern = Regex("""^\s*\(?\s*(-?\d+(?:\.\d+)?)\s*[,\s]\s*(-?\d+(?:\.\d+)?)\s*\)?\s*$""")

        /** Parses "lat, lng" (also accepts a space separator or surrounding parentheses). */
        fun parse(text: String): LatLng? {
            val m = pattern.matchEntire(text) ?: return null
            val lat = m.groupValues[1].toDoubleOrNull() ?: return null
            val lng = m.groupValues[2].toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
            return LatLng(lat, lng)
        }
    }
}

@Serializable
data class Place(
    val id: Long,
    val location: LatLng,
    val label: String? = null,
    val favorite: Boolean = false,
    /** Epoch millis of the last time this place was mocked; 0 if never (favourite only). */
    val lastUsed: Long = 0,
)

private val Context.dataStore by preferencesDataStore("places")
private val PLACES = stringPreferencesKey("places")
private const val HISTORY_LIMIT = 5

class PlacesRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    val places: Flow<List<Place>> = context.dataStore.data.map { prefs ->
        prefs[PLACES]?.let { runCatching { json.decodeFromString<List<Place>>(it) }.getOrNull() } ?: emptyList()
    }

    private suspend fun update(transform: (List<Place>) -> List<Place>) {
        context.dataStore.edit { prefs ->
            val current = prefs[PLACES]?.let { runCatching { json.decodeFromString<List<Place>>(it) }.getOrNull() } ?: emptyList()
            prefs[PLACES] = json.encodeToString(transform(current))
        }
    }

    /** Records [location] as just used, keeping at most [HISTORY_LIMIT] non-favourite entries. */
    suspend fun recordUse(location: LatLng) = update { list ->
        val now = System.currentTimeMillis()
        val existing = list.find { it.location.sameAs(location) }
        val updated = if (existing != null) {
            list.map { if (it.id == existing.id) it.copy(lastUsed = now) else it }
        } else {
            list + Place(id = now, location = location, lastUsed = now)
        }
        prune(updated)
    }

    /** Stars a place (by [id], else by location, else a new entry) and names it. */
    suspend fun saveFavorite(id: Long?, location: LatLng, label: String) = update { list ->
        val target = list.find { it.id == id } ?: list.find { it.location.sameAs(location) }
        val name = label.trim().ifEmpty { null }
        if (target != null) {
            list.map { if (it.id == target.id) it.copy(favorite = true, label = name) else it }
        } else {
            list + Place(id = System.currentTimeMillis(), location = location, label = name, favorite = true)
        }
    }

    /** Unstars a place; it stays as a recent entry (dated from when it was starred if never mocked). */
    suspend fun unfavorite(id: Long) = update { list ->
        prune(list.map { if (it.id != id) it else it.copy(favorite = false, lastUsed = it.recency) })
    }

    suspend fun delete(id: Long) = update { list -> list.filter { it.id != id } }

    private fun prune(list: List<Place>): List<Place> {
        val keep = list.filter { !it.favorite }.sortedByDescending { it.lastUsed }.take(HISTORY_LIMIT).map { it.id }.toSet()
        return list.filter { it.favorite || it.id in keep }
    }
}

/** The place mocked most recently, if any. */
fun List<Place>.lastMocked(): Place? = filter { it.lastUsed > 0 }.maxByOrNull { it.lastUsed }

/** The saved name for [location], preferring a starred place's. */
fun List<Place>.nameAt(location: LatLng): String? =
    filter { it.label != null && it.location.sameAs(location) }.maxByOrNull { it.favorite }?.label

/** Short coordinates for tight spaces such as the Quick Settings tile. */
fun LatLng.formatShort(): String = String.format(Locale.US, "%.4f, %.4f", lat, lng)

/** Most recently used (or, for never-used favourites, most recently starred) first. */
val Place.recency: Long get() = if (lastUsed > 0) lastUsed else id
