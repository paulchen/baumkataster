package at.rueckgr.android.baumkatasterwien

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// MapLibre uses 512-pixel zooms. Level 15 corresponds to a 256-pixel XYZ level 16.
internal const val TREE_ZOOM = 15.0
internal data class MapCamera(val latitude: Double, val longitude: Double, val zoom: Double)
internal data class TreeSelection(val id: Long, val details: Load<TreeDetails> = Load.Loading)
internal data class TreeMapState(
    val city: Municipality,
    val background: MapBackground = MapBackground.OSM,
    val markers: Load<List<TreeMarker>>? = null,
    val selection: TreeSelection? = null,
)

// Scoped to the registry ViewModel. Keep SDK objects and permission requests in the view.
internal class TreeMapStore(private val scope: CoroutineScope, private val registry: RegistryRepository) {
    private val current = MutableStateFlow<TreeMapState?>(null)
    val state = current.asStateFlow()
    var camera: MapCamera? = null
        private set
    private var viewport: Viewport? = null
    private var markerJob: Job? = null
    private var detailJob: Job? = null

    fun open(city: Municipality) {
        close()
        current.value = TreeMapState(city)
    }

    fun close() {
        markerJob?.cancel()
        detailJob?.cancel()
        current.value = null
        camera = null
        viewport = null
    }

    fun background(value: MapBackground) {
        current.update { it?.copy(background = value) }
    }

    fun moving() {
        if (markerJob?.isActive == true) {
            markerJob?.cancel()
            viewport = null
        }
    }

    fun idle(position: MapCamera, bounds: Viewport?) {
        camera = position
        if (position.zoom < TREE_ZOOM || bounds == null) {
            markerJob?.cancel()
            viewport = null
            current.update { it?.copy(markers = null) }
            return
        }
        if (viewport == bounds) return
        request(bounds)
    }

    fun retry() = viewport?.let(::request)

    private fun request(bounds: Viewport) {
        val cityId = current.value?.city?.id ?: return
        markerJob?.cancel()
        viewport = bounds
        current.update { it?.copy(markers = Load.Loading) }
        markerJob = scope.launch {
            delay(250)
            val result = try {
                val trees = registry.markers(bounds).filter { it.municipalityId == cityId }
                if (trees.isEmpty()) Load.Empty else Load.Content(trees)
            } catch (e: RegistryException) {
                Load.Error(e.failure)
            }
            ensureActive()
            current.update { it?.copy(markers = result) }
        }
    }

    fun select(id: Long?) {
        val cityId = current.value?.city?.id ?: return
        if (id != null && id == current.value?.selection?.id) return
        detailJob?.cancel()
        current.update { it?.copy(selection = id?.let(::TreeSelection)) }
        if (id == null) return
        detailJob = scope.launch {
            val result = try {
                val tree = registry.tree(id)
                if (tree.id != id || tree.municipalityId != cityId) Load.Error(Failure.INVALID_DATA)
                else Load.Content(tree)
            } catch (e: RegistryException) {
                Load.Error(e.failure)
            }
            ensureActive()
            current.update { it?.copy(selection = TreeSelection(id, result)) }
            if (result == Load.Error(Failure.MISSING)) retry()
        }
    }

    fun retrySelection() {
        val id = current.value?.selection?.id ?: return
        select(null)
        select(id)
    }
}
