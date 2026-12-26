package at.rueckgr.android.baumkatasterwien

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RegistryViewModelTest {
    private val a = Municipality("A", "A", measurementsEstimated = false)
    private val b = Municipality("B", "B", measurementsEstimated = true)
    private val bounds = Viewport(1.0, 2.0, 3.0, 4.0)
    private val prefs = object : MapPreferences {
        override var lastUsedMillis = 0L
        override var permissionRequested = false
        override var last: SavedMap? = null
    }
    private val fake = object : RegistryRepository {
        var list: suspend () -> List<Municipality> = { listOf(a, b) }
        override suspend fun municipalities() = list()
        override suspend fun municipality(id: String): Municipality = error("No city selection required")
        override suspend fun markers(viewport: Viewport) = emptyList<TreeMarker>()
        override suspend fun tree(id: Long): TreeDetails = error("No tree selected")
    }

    @Before fun setup() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun reset() = Dispatchers.resetMain()

    @Test fun listFailureRetryAndEmpty() = runTest {
        fake.list = { throw RegistryException(Failure.NETWORK) }
        val model = RegistryViewModel(fake)
        assertEquals(Load.Loading, model.municipalities.value)
        runCurrent()
        assertEquals(Load.Error(Failure.NETWORK), model.municipalities.value)
        fake.list = { listOf(b) }
        model.refresh()
        assertEquals(Load.Loading, model.municipalities.value)
        runCurrent()
        assertEquals(Load.Content(listOf(b)), model.municipalities.value)
        fake.list = { emptyList() }
        model.refresh()
        runCurrent()
        assertEquals(Load.Empty, model.municipalities.value)
    }

    @Test fun mapRestoresBeforeMetadataAndWorksAfterFailure() = runTest {
        val camera = MapCamera(48.208, 16.373, 16.0)
        prefs.last = SavedMap("HYBRID", camera)
        fake.list = { throw RegistryException(Failure.NETWORK) }
        val model = RegistryViewModel(fake, prefs)
        assertEquals(camera, model.map.camera)
        assertEquals(MapBackground.HYBRID, model.map.state.value.background)
        model.map.idle(camera, bounds)
        advanceUntilIdle()
        assertEquals(Load.Error(Failure.NETWORK), model.municipalities.value)
        assertEquals(Load.Empty, model.map.state.value.markers)
        fake.list = { listOf(a) }
        model.refresh()
        advanceUntilIdle()
        assertEquals(camera, model.map.camera)
        assertEquals(Load.Content(listOf(a)), model.municipalities.value)
    }

    @Test fun resetRestoresOverviewAndKeepsPermissionHistory() = runTest {
        val model = RegistryViewModel(fake, prefs)
        prefs.permissionRequested = true
        model.map.background(MapBackground.HYBRID)
        model.map.idle(MapCamera(47.0, 16.0, 17.0), bounds)
        assertEquals("HYBRID", prefs.last?.style)
        model.map.reset()
        assertEquals(MapBackground.OSM, model.map.state.value.background)
        assertNull(model.map.camera)
        assertNull(prefs.last)
        assertTrue(prefs.permissionRequested)
    }

    @Test fun overviewFitsAgainOnRestartAndInvalidSettingsAreIgnored() = runTest {
        prefs.last = SavedMap("obsolete", MapCamera(999.0, 0.0, -1.0))
        val map = RegistryViewModel(fake, prefs).map
        assertEquals(MapBackground.OSM, map.state.value.background)
        assertNull(map.camera)
        map.background(MapBackground.PHOTO)
        map.idle(MapCamera(47.0, 14.0, 4.7), bounds, overview = true)
        assertEquals(SavedMap("PHOTO"), prefs.last)
        map.idle(MapCamera(47.0, 14.0, 4.7), bounds)
        assertEquals(4.7, prefs.last!!.validCamera!!.zoom, 0.01)
    }

    @Test fun denialIsRememberedAndManualRequestCanAskAgain() {
        val first = MapLocation(prefs)
        assertTrue(first.begin(granted = false, automatic = true))
        first.permission(false)
        assertEquals(LocationPhase.DENIED, first.phase)
        val next = MapLocation(prefs)
        assertFalse(next.begin(granted = false, automatic = true))
        assertEquals(LocationPhase.IDLE, next.phase)
        assertTrue(next.begin(granted = false, automatic = false))
        next.permission(true)
        assertEquals(LocationPhase.LOCATING, next.phase)
    }

    @Test fun denialBeforePreferenceMigrationSkipsAutomaticPrompt() {
        val location = MapLocation(prefs)
        assertFalse(location.begin(granted = false, automatic = true, previouslyDenied = true))
        assertEquals(LocationPhase.IDLE, location.phase)
        assertTrue(prefs.permissionRequested)
    }

    @Test fun recentForceStopPreservesViewAndManualLocationStillWorks() {
        var moves = 0
        val first = MapLocation(prefs)
        assertFalse(first.begin(granted = true, automatic = true))
        val fix = LocationFix(47.07, 15.44)
        first.finish(fix) { moves++ }
        first.cancel() // Browsing the map keeps the last successful fix.
        assertEquals(fix, first.fix)
        first.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.IDLE, first.phase)
        val next = MapLocation(prefs)
        next.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.IDLE, next.phase)
        next.begin(granted = true, automatic = false)
        assertEquals(LocationPhase.LOCATING, next.phase)
        next.cancel()
        next.finish(fix) { moves++ }
        assertNull(next.fix)
        assertEquals(1, moves)
    }

    @Test fun sixHoursAreMeasuredFromLastUseAcrossWarmAndColdStarts() {
        var now = 1_000L
        val sixHours = 6 * 60 * 60 * 1000L
        val location = MapLocation(prefs) { now }
        location.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.LOCATING, location.phase)
        location.finish(LocationFix(47.07, 15.44)) {}
        now += sixHours
        location.stop()
        now += sixHours - 1
        val restored = MapLocation(prefs) { now }
        restored.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.IDLE, restored.phase)
        restored.stop()
        now += sixHours
        restored.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.LOCATING, restored.phase)
        restored.stop()
        now += sixHours
        val reopened = MapLocation(prefs) { now }
        reopened.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.LOCATING, reopened.phase)
    }

    @Test fun upgradeKeepsSavedViewWithoutTimestamp() {
        prefs.last = SavedMap("OSM", MapCamera(47.0, 15.0, 15.0))
        val location = MapLocation(prefs)
        location.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.IDLE, location.phase)
    }

    @Test fun failuresKeepSavedCameraAndAllowRetry() = runTest {
        val camera = MapCamera(47.0, 15.0, 15.0)
        prefs.last = SavedMap("OSM", camera)
        val store = RegistryViewModel(fake, prefs).map
        for (error in listOf(LocationPhase.DISABLED, LocationPhase.UNAVAILABLE, LocationPhase.DENIED)) {
            store.location.begin(granted = true, automatic = false)
            store.location.fail(error)
            assertNull(store.location.fix)
            assertEquals(error, store.location.phase)
            assertEquals(camera, store.camera)
        }
    }
}
