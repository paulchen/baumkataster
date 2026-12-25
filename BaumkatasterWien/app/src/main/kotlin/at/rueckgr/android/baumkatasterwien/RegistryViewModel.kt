package at.rueckgr.android.baumkatasterwien

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Empty : Load<Nothing>
    data class Content<T>(val value: T) : Load<T>
    data class Error(val failure: Failure) : Load<Nothing>
}

data class Selection(
    val id: String,
    val metadata: Load<Municipality> = Load.Loading,
    val sample: Load<Sample>? = null,
)

data class Sample(val count: Int, val marker: TreeMarker, val tree: TreeDetails)

class RegistryViewModel(private val registry: RegistryRepository) : ViewModel() {
    internal val map = TreeMapStore(viewModelScope, registry)
    private val cities = MutableStateFlow<Load<List<Municipality>>>(Load.Loading)
    val municipalities = cities.asStateFlow()
    private val selected = MutableStateFlow<Selection?>(null)
    val selection = selected.asStateFlow()
    private var listJob: Job? = null
    private var selectionJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        listJob?.cancel()
        select(null)
        cities.value = Load.Loading
        listJob = load(
            fetch = { registry.municipalities().ifEmpty { null } },
            publish = { cities.value = it },
        )
    }

    fun select(id: String?) {
        selectionJob?.cancel()
        selected.value = id?.let { Selection(it) }
        if (id == null) return
        selectionJob = load(
            fetch = { registry.municipality(id) },
            publish = { selected.value = Selection(id, it) },
        )
    }

    fun inspect(viewport: Viewport) {
        val city = selected.value ?: return
        if (city.metadata !is Load.Content) return
        selectionJob?.cancel()
        selected.value = city.copy(sample = Load.Loading)
        selectionJob = load(
            fetch = {
                val markers = registry.markers(viewport)
                val marker = markers.firstOrNull { it.municipalityId == city.id } ?: return@load null
                val tree = registry.tree(marker.id)
                if (tree.id != marker.id || tree.municipalityId != city.id ||
                    tree.latitude != marker.latitude || tree.longitude != marker.longitude
                ) throw RegistryException(Failure.INVALID_DATA)
                Sample(markers.size, marker, tree)
            },
            publish = { selected.value = city.copy(sample = it) },
        )
    }

    private fun <T : Any> load(fetch: suspend () -> T?, publish: (Load<T>) -> Unit) =
        viewModelScope.launch {
            val result = try {
                fetch()?.let { Load.Content(it) } ?: Load.Empty
            } catch (e: RegistryException) {
                Load.Error(e.failure)
            }
            ensureActive()
            publish(result)
        }
}
