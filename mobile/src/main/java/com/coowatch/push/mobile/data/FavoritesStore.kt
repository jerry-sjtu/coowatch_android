package com.coowatch.push.mobile.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Source of a saved watch face entry in the user's "My Watch Faces" collection.
 */
@Serializable
enum class FavoriteSource {
    CATALOG,
    AI_CUSTOM,
}

/**
 * A watch face saved in the user's local collection.
 *
 * Because Wear OS Watch Face Push limits each companion app to **1 installed slot**
 * (`1/1`), this collection lets users keep any number of favorite watch faces and
 * one-tap switch/overwrite the active slot on their watch.
 */
@Serializable
data class FavoriteWatchFace(
    val id: String,
    val displayName: String,
    val designer: String = "",
    val previewUrl: String? = null,
    val source: FavoriteSource = FavoriteSource.CATALOG,
    val listingId: String? = null,
    val aiJobId: String? = null,
    val packageName: String? = null,
    val versionCode: Int? = null,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
    val lastPushedAtEpochMs: Long? = null,
    val isActiveOnWatch: Boolean = false,
)

/**
 * Minimal string key-value backing store interface so [FavoritesStore] can be unit-tested
 * without Robolectric or an Android runtime.
 */
interface FavoritesKeyValueStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

class SharedPrefsFavoritesStorage(context: Context) : FavoritesKeyValueStorage {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    companion object {
        const val PREFS_NAME = "coowatch_favorites"
    }
}

/**
 * Persistent store for the user's "My Watch Faces" collection (add, remove, reorder,
 * and mark which face currently occupies the single Watch Face Push slot).
 */
class FavoritesStore(
    private val storage: FavoritesKeyValueStorage,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    constructor(context: Context) : this(SharedPrefsFavoritesStorage(context))

    private val _items = MutableStateFlow(loadPersisted())
    val items: StateFlow<List<FavoriteWatchFace>> = _items.asStateFlow()

    private val lock = Any()

    /**
     * Adds a watch face to favorites or updates it in place if an entry with the same [id]
     * already exists (preserving its list position and active flag unless overridden).
     */
    fun addOrUpdate(item: FavoriteWatchFace) {
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val index = current.indexOfFirst { it.id == item.id }
            if (index >= 0) {
                val existing = current[index]
                current[index] = item.copy(
                    addedAtEpochMs = existing.addedAtEpochMs,
                    lastPushedAtEpochMs = item.lastPushedAtEpochMs ?: existing.lastPushedAtEpochMs,
                    isActiveOnWatch = existing.isActiveOnWatch || item.isActiveOnWatch,
                )
            } else {
                current.add(
                    0,
                    item.copy(
                        addedAtEpochMs = if (item.addedAtEpochMs > 0L) item.addedAtEpochMs else clock(),
                    ),
                )
            }
            commit(current)
        }
    }

    /** Removes a watch face by its favorite ID. Returns true if an entry was removed. */
    fun remove(favoriteId: String): Boolean {
        synchronized(lock) {
            val current = _items.value
            val updated = current.filterNot { it.id == favoriteId }
            if (updated.size == current.size) return false
            commit(updated)
            return true
        }
    }

    /** Returns true if the given ID is saved in favorites. */
    fun contains(favoriteId: String): Boolean = _items.value.any { it.id == favoriteId }

    /** Moves an item from [fromIndex] to [toIndex]. No-op if either index is out of bounds. */
    fun reorder(fromIndex: Int, toIndex: Int) {
        synchronized(lock) {
            val current = _items.value.toMutableList()
            if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
                return
            }
            val moved = current.removeAt(fromIndex)
            current.add(toIndex, moved)
            commit(current)
        }
    }

    /**
     * Marks a single watch face as occupying the 1-slot Watch Face Push slot on the watch.
     * Clears `isActiveOnWatch` on all other saved faces.
     */
    fun markActive(
        favoriteId: String? = null,
        packageName: String? = null,
        pushedAtEpochMs: Long = clock(),
    ) {
        synchronized(lock) {
            val updated = _items.value.map { face ->
                val matchesById = favoriteId != null && face.id == favoriteId
                val matchesByPkg = favoriteId == null && packageName != null && face.packageName == packageName
                val isNowActive = matchesById || matchesByPkg
                face.copy(
                    isActiveOnWatch = isNowActive,
                    lastPushedAtEpochMs = if (isNowActive) pushedAtEpochMs else face.lastPushedAtEpochMs,
                )
            }
            commit(updated)
        }
    }

    /** Returns the favorite currently marked active on the watch, if any. */
    fun activeFavorite(): FavoriteWatchFace? = _items.value.firstOrNull { it.isActiveOnWatch }

    /** Clears all saved favorites (e.g., on explicit user reset). */
    fun clear() {
        synchronized(lock) {
            storage.remove(KEY_FAVORITES_JSON)
            _items.value = emptyList()
        }
    }

    private fun commit(list: List<FavoriteWatchFace>) {
        val encoded = json.encodeToString(list)
        storage.putString(KEY_FAVORITES_JSON, encoded)
        _items.value = list
    }

    private fun loadPersisted(): List<FavoriteWatchFace> {
        val raw = storage.getString(KEY_FAVORITES_JSON) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<FavoriteWatchFace>>(raw)
        }.getOrDefault(emptyList())
    }

    companion object {
        const val KEY_FAVORITES_JSON = "favorites_v1"

        fun catalogFavoriteId(listingId: String): String = "catalog:$listingId"
        fun aiCustomFavoriteId(jobId: String): String = "ai:$jobId"
    }
}
