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
        override var last: SavedMap? = null
    }
    private val fake = object : RegistryRepository {
        var list: suspend () -> List<Municipality> = { listOf(a, b) }
        var detail: suspend (String) -> Municipality = { b }
        override suspend fun municipalities() = list()
        override suspend fun municipality(id: String) = detail(id)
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

    @Test fun lateSelectionCannotOverwriteNewCity() = runTest {
        fake.detail = { id ->
            if (id == "A") withContext(NonCancellable) { delay(1000); a } else b
        }
        val model = RegistryViewModel(fake)
        model.select("A")
        runCurrent()
        model.select("B")
        advanceUntilIdle()
        assertEquals(b, model.map.state.value?.city)
        assertEquals(Load.Content(listOf(a, b)), model.municipalities.value)
    }

    @Test fun missingCityLeavesPickerUsable() = runTest {
        val model = RegistryViewModel(fake, prefs)
        fake.detail = { throw RegistryException(Failure.MISSING) }
        model.select("B")
        runCurrent()
        assertEquals(Failure.MISSING, model.selection.value?.failure)
        assertNull(model.map.state.value)
        assertEquals(Load.Content(listOf(a, b)), model.municipalities.value)
        fake.detail = { b }
        model.select("B")
        runCurrent()
        assertEquals(b, model.map.state.value?.city)
    }

    @Test fun restoresOnlyLastCameraAndResetClearsIt() = runTest {
        val position = MapCamera(48.208, 16.373, 16.0)
        val first = RegistryViewModel(fake, prefs)
        runCurrent()
        assertNull(first.map.state.value)
        first.select("B")
        runCurrent()
        first.map.idle(position, bounds)
        first.map.background(MapBackground.HYBRID)
        first.map.close()
        val second = RegistryViewModel(fake, prefs)
        runCurrent()
        assertEquals(position, second.map.camera)
        assertEquals(MapBackground.HYBRID, second.map.state.value?.background)
        assertEquals(b, second.map.state.value?.city)
        second.map.close()
        fake.detail = { a }
        second.select("A")
        runCurrent()
        assertNull(second.map.camera)
        assertEquals(SavedMap("A", "HYBRID"), prefs.last)
        second.reset()
        assertNull(prefs.last)
        val fresh = RegistryViewModel(fake, prefs)
        runCurrent()
        assertNull(fresh.map.state.value)
    }

    @Test fun missingSavedCityAndInvalidPreferencesFallBackSafely() = runTest {
        prefs.last = SavedMap("gone", "OSM")
        val missing = RegistryViewModel(fake, prefs)
        runCurrent()
        assertNull(missing.map.state.value)
        assertNull(prefs.last)
        assertEquals(Failure.MISSING, missing.selection.value?.failure)
        prefs.last = SavedMap("A", "obsolete", MapCamera(999.0, 0.0, -1.0))
        val invalid = RegistryViewModel(fake, prefs)
        runCurrent()
        assertEquals(MapBackground.OSM, invalid.map.state.value?.background)
        assertNull(invalid.map.camera)
    }

    @Test fun firstImportRefreshUpdatesPickerAndMapWithoutMovingCamera() = runTest {
        val model = RegistryViewModel(fake, prefs)
        runCurrent()
        model.select(b.id)
        runCurrent()
        val camera = MapCamera(48.208, 16.373, TREE_ZOOM)
        model.map.idle(camera, bounds)
        fake.detail = { throw RegistryException(Failure.NETWORK) }
        model.map.refreshCity()
        advanceUntilIdle()
        assertEquals(Failure.NETWORK, model.map.state.value?.cityFailure)
        val imported = b.copy(lastSuccessfulImportAt = java.time.Instant.EPOCH)
        fake.detail = { imported }
        model.map.refreshCity()
        advanceUntilIdle()
        assertNull(model.map.state.value?.cityFailure)
        assertEquals(imported, model.map.state.value?.city)
        assertEquals(camera, model.map.camera)
        assertEquals(Load.Content(listOf(a, imported)), model.municipalities.value)
    }

    @Test fun lateImportRefreshCannotChangeNewCity() = runTest {
        val model = RegistryViewModel(fake, prefs)
        runCurrent()
        model.select(b.id)
        runCurrent()
        fake.detail = { withContext(NonCancellable) { delay(1000); b } }
        model.map.refreshCity()
        runCurrent()
        model.map.close()
        fake.detail = { a }
        model.select(a.id)
        advanceUntilIdle()
        assertEquals(a, model.map.state.value?.city)
        assertEquals(a.id, prefs.last?.cityId)
    }

    @Test fun offlineRestartDoesNotForgetSavedMap() = runTest {
        prefs.last = SavedMap("B", "PHOTO")
        fake.list = { throw RegistryException(Failure.NETWORK) }
        val model = RegistryViewModel(fake, prefs)
        runCurrent()
        assertNull(model.map.state.value)
        fake.list = { listOf(b) }
        model.refresh()
        runCurrent()
        assertEquals(b, model.map.state.value?.city)
        assertEquals(MapBackground.PHOTO, model.map.state.value?.background)
    }
}
