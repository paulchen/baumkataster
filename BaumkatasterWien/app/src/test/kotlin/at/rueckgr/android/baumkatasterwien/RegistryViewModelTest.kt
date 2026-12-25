package at.rueckgr.android.baumkatasterwien

import java.time.Instant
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
    private val marker = TreeMarker(3000000000, "B", 2.0, 3.0)
    private val fake = object : RegistryRepository {
        var list: suspend () -> List<Municipality> = { listOf(a, b) }
        var detail: suspend (String) -> Municipality = { b }
        var markers = emptyList<TreeMarker>()
        var requested: Long? = null
        override suspend fun municipalities() = list()
        override suspend fun municipality(id: String) = detail(id)
        override suspend fun markers(viewport: Viewport) = markers
        override suspend fun tree(id: Long): TreeDetails {
            requested = id
            return TreeDetails(id, "B", 2.0, 3.0, measurementsEstimated = true, updatedAt = Instant.EPOCH)
        }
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
        assertEquals(Selection("B", Load.Content(b)), model.selection.value)
        assertEquals(Load.Content(listOf(a, b)), model.municipalities.value)
    }

    @Test fun detailFailureLeavesListUsableAndSampleUsesServerId() = runTest {
        val model = RegistryViewModel(fake)
        fake.detail = { throw RegistryException(Failure.MISSING) }
        model.select("B")
        runCurrent()
        assertEquals(Load.Error(Failure.MISSING), model.selection.value?.metadata)
        assertEquals(Load.Content(listOf(a, b)), model.municipalities.value)
        fake.detail = { b }
        model.select("B")
        runCurrent()
        model.inspect(bounds)
        runCurrent()
        assertEquals(Load.Empty, model.selection.value?.sample)
        assertNull(fake.requested)
        fake.markers = listOf(marker.copy(id = 1, municipalityId = "A"), marker)
        model.inspect(bounds)
        runCurrent()
        assertEquals(marker.id, fake.requested)
        val sample = model.selection.value?.sample as Load.Content
        assertEquals(marker.id, sample.value.tree.id)
        model.refresh()
        assertNull(model.selection.value)
    }
}
