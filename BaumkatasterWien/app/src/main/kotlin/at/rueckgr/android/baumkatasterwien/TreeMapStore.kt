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
internal const val MIN_ZOOM = 3.0
internal const val TREE_ZOOM = 15.0
@kotlinx.serialization.Serializable
internal data class MapCamera(val latitude: Double, val longitude: Double, val zoom: Double)
internal data class TreeSelection(val marker: TreeMarker, val details: Load<TreeDetails> = Load.Loading)
internal data class TreeMapState(
    val background: MapBackground = MapBackground.OSM,
    val markers: Load<List<TreeMarker>>? = null,
    val selection: TreeSelection? = null,
    private val previousMarkers: List<TreeMarker>? = null,
) {
    // Only the map and hit testing can use the previous viewport during a refresh.
    val mapMarkers: List<TreeMarker>?
        get() = (markers as? Load.Content)?.value ?: previousMarkers

    fun withMarkers(result: Load<List<TreeMarker>>?) =
        copy(markers = result, previousMarkers = if (result == Load.Loading) mapMarkers else null)
}

// Scoped to the registry ViewModel. Keep SDK objects and permission requests in the view.
internal class TreeMapStore(
    private val scope: CoroutineScope,
    private val registry: RegistryRepository,
    private val preferences: MapPreferences? = null,
) {
    private val saved = preferences?.last
    private val current = MutableStateFlow(TreeMapState(background = saved?.background ?: MapBackground.OSM))
    val state = current.asStateFlow()
    val location = MapLocation(preferences)
    var camera: MapCamera? = saved?.validCamera
        private set
    private var viewport: Viewport? = null
    private var markerJob: Job? = null
    private var detailJob: Job? = null

    private fun save() {
        val style = current.value.background
        preferences?.last = if (camera == null && style == MapBackground.OSM) null else SavedMap(style.name, camera)
    }

    fun reset() {
        markerJob?.cancel()
        detailJob?.cancel()
        location.reset()
        viewport = null
        camera = null
        current.value = TreeMapState()
        save()
    }

    fun background(value: MapBackground) {
        current.update { it.copy(background = value) }
        save()
    }

    fun moving() {
        if (markerJob?.isActive == true) {
            markerJob?.cancel()
            viewport = null
        }
    }

    fun idle(position: MapCamera, bounds: Viewport?, overview: Boolean = false) {
        // Fit the whole country again after screen size changes.
        val next = position.takeUnless { overview }
        if (camera != next) {
            camera = next
            save()
        }
        if (position.zoom < TREE_ZOOM || bounds == null) {
            markerJob?.cancel()
            viewport = null
            current.update { it.withMarkers(null) }
            return
        }
        if (viewport == bounds) return
        request(bounds)
    }

    fun retry() = viewport?.let(::request)

    private fun request(bounds: Viewport) {
        markerJob?.cancel()
        viewport = bounds
        current.update { it.withMarkers(Load.Loading) }
        markerJob = scope.launch {
            delay(250)
            val result = try {
                val trees = registry.markers(bounds)
                if (trees.isEmpty()) Load.Empty else Load.Content(trees)
            } catch (e: RegistryException) {
                Load.Error(e.failure)
            }
            ensureActive()
            current.update { it.withMarkers(result) }
        }
    }

    fun select(marker: TreeMarker?) {
        if (current.value.selection?.marker == marker) return
        detailJob?.cancel()
        current.update { it.copy(selection = marker?.let(::TreeSelection)) }
        if (marker == null) return
        location.cancel()
        detailJob = scope.launch {
            val result = try {
                val tree = registry.tree(marker.id)
                if (tree.id != marker.id || tree.municipalityId != marker.municipalityId) Load.Error(Failure.INVALID_DATA)
                else Load.Content(tree)
            } catch (e: RegistryException) {
                Load.Error(e.failure)
            }
            ensureActive()
            current.update { it.copy(selection = TreeSelection(marker, result)) }
            if (result == Load.Error(Failure.MISSING)) retry()
        }
    }

    fun retrySelection() {
        val marker = current.value.selection?.marker ?: return
        select(null)
        select(marker)
    }
}
