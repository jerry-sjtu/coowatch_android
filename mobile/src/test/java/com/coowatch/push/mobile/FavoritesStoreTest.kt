package com.coowatch.push.mobile

import com.coowatch.push.mobile.data.FavoriteSource
import com.coowatch.push.mobile.data.FavoriteWatchFace
import com.coowatch.push.mobile.data.FavoritesKeyValueStorage
import com.coowatch.push.mobile.data.FavoritesStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FavoritesStoreTest {

    private class InMemoryStorage : FavoritesKeyValueStorage {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            map[key] = value
        }
        override fun remove(key: String) {
            map.remove(key)
        }
    }

    private var fakeNow = 1_700_000_000_000L
    private lateinit var storage: InMemoryStorage
    private lateinit var store: FavoritesStore

    @Before
    fun setUp() {
        storage = InMemoryStorage()
        store = FavoritesStore(storage = storage, clock = { fakeNow })
    }

    @Test
    fun `addOrUpdate inserts new items at head and persists across reloads`() {
        val first = FavoriteWatchFace(
            id = FavoritesStore.catalogFavoriteId("listing-1"),
            displayName = "Ocean Tide",
            listingId = "listing-1",
            packageName = "com.coowatch.watchface.ocean",
        )
        fakeNow += 1_000L
        val second = FavoriteWatchFace(
            id = FavoritesStore.aiCustomFavoriteId("job-99"),
            displayName = "Ember Chrono",
            source = FavoriteSource.AI_CUSTOM,
            aiJobId = "job-99",
            packageName = "com.coowatch.watchface.ember",
        )

        store.addOrUpdate(first)
        store.addOrUpdate(second)

        assertEquals(listOf(second.id, first.id), store.items.value.map { it.id })
        assertTrue(store.contains(first.id))
        assertTrue(store.contains(second.id))

        val reloaded = FavoritesStore(storage = storage, clock = { fakeNow })
        assertEquals(2, reloaded.items.value.size)
        assertEquals("Ember Chrono", reloaded.items.value.first().displayName)
    }

    @Test
    fun `markActive enforces single active watch face slot`() {
        val a = FavoriteWatchFace(
            id = FavoritesStore.catalogFavoriteId("a"),
            displayName = "Face A",
            packageName = "com.coowatch.watchface.a",
        )
        val b = FavoriteWatchFace(
            id = FavoritesStore.catalogFavoriteId("b"),
            displayName = "Face B",
            packageName = "com.coowatch.watchface.b",
        )
        store.addOrUpdate(a)
        store.addOrUpdate(b)

        store.markActive(favoriteId = a.id, pushedAtEpochMs = 100L)
        assertEquals(a.id, store.activeFavorite()?.id)
        assertEquals(100L, store.items.value.first { it.id == a.id }.lastPushedAtEpochMs)

        // Switching to B clears A's active flag (1-slot constraint) while keeping A's lastPushedAt
        store.markActive(favoriteId = b.id, pushedAtEpochMs = 200L)
        assertEquals(b.id, store.activeFavorite()?.id)
        assertFalse(store.items.value.first { it.id == a.id }.isActiveOnWatch)
        assertEquals(100L, store.items.value.first { it.id == a.id }.lastPushedAtEpochMs)
        assertEquals(200L, store.items.value.first { it.id == b.id }.lastPushedAtEpochMs)
    }

    @Test
    fun `reorder moves item and persists new order`() {
        val items = (1..3).map { i ->
            FavoriteWatchFace(id = "catalog:$i", displayName = "Face $i")
        }
        items.forEach { store.addOrUpdate(it) }
        // Added at head => [3, 2, 1]
        assertEquals(listOf("catalog:3", "catalog:2", "catalog:1"), store.items.value.map { it.id })

        store.reorder(fromIndex = 2, toIndex = 0)
        assertEquals(listOf("catalog:1", "catalog:3", "catalog:2"), store.items.value.map { it.id })

        // Out-of-bounds reorder is a safe no-op
        store.reorder(fromIndex = -1, toIndex = 1)
        store.reorder(fromIndex = 0, toIndex = 99)
        assertEquals(listOf("catalog:1", "catalog:3", "catalog:2"), store.items.value.map { it.id })
    }

    @Test
    fun `remove deletes item and returns false when absent`() {
        val item = FavoriteWatchFace(id = "catalog:x", displayName = "Temp Face")
        store.addOrUpdate(item)

        assertTrue(store.remove("catalog:x"))
        assertFalse(store.remove("catalog:x"))
        assertNull(store.activeFavorite())
        assertTrue(store.items.value.isEmpty())
    }

    @Test
    fun `addOrUpdate preserves active flag when updating existing entry`() {
        val item = FavoriteWatchFace(
            id = "catalog:hero",
            displayName = "Hero v1",
            versionCode = 1,
        )
        store.addOrUpdate(item)
        store.markActive(favoriteId = item.id, pushedAtEpochMs = 500L)

        store.addOrUpdate(item.copy(displayName = "Hero v2", versionCode = 2, isActiveOnWatch = false))
        val updated = store.items.value.firstOrNull { it.id == item.id }
        assertNotNull(updated)
        assertEquals("Hero v2", updated?.displayName)
        assertEquals(2, updated?.versionCode)
        assertTrue(updated?.isActiveOnWatch == true)
        assertEquals(500L, updated?.lastPushedAtEpochMs)
    }

    @Test
    fun `corrupt persisted JSON falls back safely to empty list`() {
        storage.putString(FavoritesStore.KEY_FAVORITES_JSON, "{not-valid-json")
        val recovered = FavoritesStore(storage = storage)
        assertTrue(recovered.items.value.isEmpty())
    }
}
