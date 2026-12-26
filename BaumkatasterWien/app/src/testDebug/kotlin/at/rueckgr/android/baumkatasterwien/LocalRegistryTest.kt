package at.rueckgr.android.baumkatasterwien

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Optional check against the local Compose stack, including the real HTTP cache. */
class LocalRegistryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun liveRegistry() = runBlocking {
        val client = registryClient(folder.newFolder())
        try {
            val api = HttpRegistryRepository("http://127.0.0.1:8080/api/v1/", client)
            val cities = api.municipalities()
            assertEquals(setOf("WIEN", "GRAZ", "LINZ", "INNSBRUCK"), cities.map { it.id }.toSet())
            assertEquals(cities, api.municipalities())
            assertTrue(client.cache!!.hitCount() > 0)
            var found = 0
            for (city in cities) {
                val detail = api.municipality(city.id)
                assertEquals(city.id, detail.id)
                if (detail.lastSuccessfulImportAt == null) continue
                val markers = api.markers(checkNotNull(exampleBounds(city.id)))
                val marker = markers.first { it.municipalityId == city.id }
                val tree = api.tree(marker.id)
                assertEquals(marker.id, tree.id)
                assertEquals(tree.commonName, marker.commonName)
                assertEquals(city.id, tree.municipalityId)
                assertEquals(marker.longitude, tree.longitude, 0.0)
                assertEquals(marker.latitude, tree.latitude, 0.0)
                println("${city.id}: ${markers.size} markers, tree ${tree.id}")
                found++
            }
            assertTrue("Import at least one municipality", found > 0)
        } finally {
            client.cache?.close()
        }
    }
}
