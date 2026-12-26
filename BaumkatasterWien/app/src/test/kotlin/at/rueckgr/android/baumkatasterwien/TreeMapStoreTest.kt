package at.rueckgr.android.baumkatasterwien

import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TreeMapStoreTest {
    private val city = Municipality("WIEN", "Wien", measurementsEstimated = false)
    private val a = Viewport(16.369, 48.207, 16.377, 48.211)
    private val b = Viewport(16.369, 48.207, 16.376, 48.211)
    private val camera = MapCamera(48.208, 16.373, TREE_ZOOM)
    private val marker = TreeMarker(Long.MAX_VALUE, city.id, a.west, a.south)
    private val requests = mutableListOf<Viewport>()
    private val details = mutableListOf<Long>()
    private val registry = object : RegistryRepository {
        override suspend fun municipalities() = listOf(city)
        override suspend fun municipality(id: String) = city
        var respond: suspend (Viewport) -> List<TreeMarker> = { listOf(marker) }
        var origin = city.id
        var missing = false
        override suspend fun markers(viewport: Viewport): List<TreeMarker> {
            requests.add(viewport)
            return respond(viewport)
        }
        override suspend fun tree(id: Long): TreeDetails {
            details.add(id)
            if (missing) throw RegistryException(Failure.MISSING)
            if (id == 1L) withContext(NonCancellable) { delay(1000) }
            return TreeDetails(id, origin, a.west, a.south, measurementsEstimated = false, updatedAt = Instant.EPOCH)
        }
    }

    @Test fun debounceZoomAndCancellation() = runTest {
        val store = TreeMapStore(this, registry)
        store.idle(camera.copy(zoom = TREE_ZOOM - 0.1), a)
        advanceUntilIdle()
        assertTrue(requests.isEmpty())
        store.idle(camera, a)
        advanceTimeBy(200)
        store.moving()
        store.idle(camera, b)
        advanceUntilIdle()
        store.idle(camera, b)
        advanceUntilIdle()
        assertEquals(listOf(b), requests)
        store.idle(camera, null)
        assertNull(store.state.value.markers)
    }

    @Test fun panKeepsMapMarkersUntilReplacementEvenAcrossCancelledRequests() = runTest {
        val store = TreeMapStore(this, registry)
        store.idle(camera, a)
        advanceUntilIdle()
        val original = store.state.value.mapMarkers
        assertEquals(listOf(marker), original)

        val replacement = marker.copy(id = 42)
        registry.respond = { delay(500); listOf(replacement) }
        store.idle(camera, b)
        assertEquals(Load.Loading, store.state.value.markers)
        assertSame(original, store.state.value.mapMarkers)
        advanceTimeBy(300)
        store.moving()
        store.idle(camera, a)
        advanceTimeBy(300)
        assertSame(original, store.state.value.mapMarkers)
        advanceUntilIdle()
        assertEquals(listOf(replacement), store.state.value.mapMarkers)

        registry.respond = { emptyList() }
        store.idle(camera, b)
        advanceUntilIdle()
        assertNull(store.state.value.mapMarkers)
    }

    @Test fun lateResponsesAreDiscardedAndAllMunicipalitiesRemainVisible() = runTest {
        val other = marker.copy(id = 42, municipalityId = "GRAZ")
        registry.respond = {
            if (it == a) withContext(NonCancellable) { delay(1000); emptyList() }
            else listOf(marker, other)
        }
        val store = TreeMapStore(this, registry)
        store.idle(camera, a)
        advanceTimeBy(300)
        store.moving()
        store.idle(camera, b)
        advanceUntilIdle()
        assertEquals(listOf(a, b), requests)
        assertEquals(Load.Content(listOf(marker, other)), store.state.value.markers)
        assertEquals(2, treeFeatures(listOf(marker, other)).features()!!.size)
        store.select(other)
        advanceUntilIdle()
        assertEquals(Load.Error(Failure.INVALID_DATA), store.state.value.selection!!.details)
        registry.origin = "GRAZ"
        store.retrySelection()
        advanceUntilIdle()
        val tree = (store.state.value.selection!!.details as Load.Content).value
        assertEquals(other.municipalityId, tree.municipalityId)
        assertEquals(other.id, tree.id)
    }

    @Test fun overviewLabelsUseRealExtentsAndSkipPendingImports() {
        val imported = city.copy(extent = Extent(16.0, 48.0, 16.4, 48.8))
        val label = cityFeatures(listOf(imported, city.copy(id = "GRAZ"))).features()!!.single()
        assertEquals("WIEN", label.getStringProperty("cityId"))
        val point = label.geometry() as org.maplibre.geojson.Point
        assertEquals(16.2, point.longitude(), 0.00001)
        assertEquals(48.4, point.latitude(), 0.00001)
    }

    @Test fun oversizedViewportAndRetry() = runTest {
        val store = TreeMapStore(this, registry)
        registry.respond = { throw RegistryException(Failure.TOO_MANY) }
        store.idle(camera, a)
        advanceUntilIdle()
        assertEquals(Load.Error(Failure.TOO_MANY), store.state.value.markers)
        registry.respond = { throw RegistryException(Failure.NETWORK) }
        store.idle(camera, b)
        advanceUntilIdle()
        assertEquals(Load.Error(Failure.NETWORK), store.state.value.markers)
        registry.respond = { emptyList() }
        store.retry()
        advanceUntilIdle()
        assertEquals(Load.Empty, store.state.value.markers)
    }

    @Test fun selectionSurvivesStyleAndViewportChangesWithoutExtraDetailCall() = runTest {
        val store = TreeMapStore(this, registry)
        store.idle(camera, a)
        advanceUntilIdle()
        store.select(marker.copy(id = 1L))
        runCurrent()
        store.select(marker)
        store.select(marker)
        store.background(MapBackground.HYBRID)
        advanceUntilIdle()
        assertEquals(listOf(a), requests)
        store.idle(camera, b)
        advanceUntilIdle()
        assertEquals(listOf(1L, marker.id), details)
        val state = store.state.value
        assertEquals(MapBackground.HYBRID, state.background)
        assertEquals(marker.id, (state.selection!!.details as Load.Content).value.id)
        store.reset()
        assertNull(store.state.value.selection)
    }

    @Test fun missingTreeRefreshesMarkersOnce() = runTest {
        val store = TreeMapStore(this, registry)
        store.idle(camera, a)
        advanceUntilIdle()
        registry.missing = true
        registry.respond = { emptyList() }
        store.select(marker)
        advanceUntilIdle()
        assertEquals(Load.Error(Failure.MISSING), store.state.value.selection!!.details)
        assertEquals(Load.Empty, store.state.value.markers)
        assertEquals(2, requests.size)
        assertEquals(listOf(marker.id), details)
    }

    @Test fun heightBoundariesAndMissingValues() {
        fun height(min: String?, max: String?) = marker.copy(
            heightMinM = min?.toBigDecimal(), heightMaxM = max?.toBigDecimal(),
        ).heightClass()
        assertEquals(HeightClass.UNKNOWN, height(null, null))
        assertEquals(HeightClass.SHORT, height("5.00", "5"))
        assertEquals(HeightClass.MEDIUM, height("5.1", null))
        assertEquals(HeightClass.MEDIUM, height("14", "16"))
        assertEquals(HeightClass.TALL, height("14.5", "16"))
        assertEquals(HeightClass.TALL, height("16", null))
    }

    @Test fun geoJsonRetainsIdsCoordinatesAndDenseViewport() {
        val points = treeFeatures(List(5000) { marker.copy(id = marker.id - it) }).features()!!
        assertEquals(5000, points.size)
        assertEquals(Long.MAX_VALUE.toString(), points.first().getStringProperty("treeId"))
        val point = points.first().geometry() as org.maplibre.geojson.Point
        assertEquals(a.west, point.longitude(), 0.0)
        assertEquals(a.south, point.latitude(), 0.0)
    }

    @Test fun singlePointAndMissingCityBounds() {
        val padded = city.copy(extent = Extent(a.west, a.south, a.west, a.south)).initialBounds()
        assertTrue(padded.west < a.west && padded.east > a.west)
        assertTrue(padded.south < a.south && padded.north > a.south)
        for (id in listOf("WIEN", "GRAZ", "LINZ", "INNSBRUCK")) {
            val area = city.copy(id = id).initialBounds()
            val sample = exampleBounds(id)!!
            assertTrue(area.west < sample.west && area.east > sample.east)
            assertTrue(area.south < sample.south && area.north > sample.north)
        }
    }

    @Test fun styleUsesCorrectTileOrderAndLayerStack() {
        for (style in MapBackground.entries) {
            val json = Json.parseToJsonElement(style.styleJson()).jsonObject
            val layers = json.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
            assertEquals(style.tiles.map { it.name }, layers.drop(1).dropLast(5))
            assertEquals(listOf("cities", "tree", "groups", "selected", "location"), layers.takeLast(5))
            val trees = json.getValue("sources").jsonObject.getValue("trees").jsonObject
            assertTrue(trees.getValue("cluster").jsonPrimitive.boolean)
            assertEquals(16, trees.getValue("clusterMaxZoom").jsonPrimitive.int)
            val location = json.getValue("sources").jsonObject.getValue("location").jsonObject
            assertTrue(location.getValue("data").jsonObject.getValue("features").jsonArray.isEmpty())
            for (tile in style.tiles) {
                val template = json.getValue("sources").jsonObject.getValue(tile.name)
                    .jsonObject.getValue("tiles").jsonArray.first().jsonPrimitive.content
                assertTrue(template.startsWith("https://"))
                assertTrue(template.contains(if (style == MapBackground.OSM) "{z}/{x}/{y}" else "{z}/{y}/{x}"))
            }
        }
        assertEquals(listOf(TileSet.AERIAL, TileSet.LABELS), MapBackground.HYBRID.tiles.toList())
    }
}
