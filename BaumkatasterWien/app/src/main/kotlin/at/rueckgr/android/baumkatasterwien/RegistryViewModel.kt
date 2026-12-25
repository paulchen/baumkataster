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

internal data class CityRequest(val id: String, val failure: Failure? = null)

internal class RegistryViewModel(
    private val registry: RegistryRepository,
    private val preferences: MapPreferences? = null,
) : ViewModel() {
    val map = TreeMapStore(viewModelScope, registry, preferences, ::updateCity)
    private val cities = MutableStateFlow<Load<List<Municipality>>>(Load.Loading)
    val municipalities = cities.asStateFlow()
    private val request = MutableStateFlow<CityRequest?>(null)
    val selection = request.asStateFlow()
    private val remembered = MutableStateFlow(preferences?.last?.cityId)
    val lastCity = remembered.asStateFlow()
    private var restoreOnLoad = remembered.value != null
    private var listJob: Job? = null
    private var selectionJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        listJob?.cancel()
        selectionJob?.cancel()
        request.value = null
        cities.value = Load.Loading
        listJob = viewModelScope.launch {
            val result = try {
                registry.municipalities()
            } catch (e: RegistryException) {
                ensureActive()
                cities.value = Load.Error(e.failure)
                return@launch
            }
            ensureActive()
            cities.value = if (result.isEmpty()) Load.Empty else Load.Content(result)
            val previous = remembered.value ?: return@launch
            val city = result.find { it.id == previous }
            if (city == null) {
                reset()
                request.value = CityRequest(previous, Failure.MISSING)
            } else if (restoreOnLoad) {
                restoreOnLoad = false
                map.open(city)
            }
        }
    }

    fun select(id: String) {
        selectionJob?.cancel()
        request.value = CityRequest(id)
        selectionJob = viewModelScope.launch {
            val city = try {
                registry.municipality(id)
            } catch (e: RegistryException) {
                ensureActive()
                request.value = CityRequest(id, e.failure)
                return@launch
            }
            ensureActive()
            if (city.id != id) {
                request.value = CityRequest(id, Failure.INVALID_DATA)
                return@launch
            }
            request.value = null
            updateCity(city)
            remembered.value = id
            map.open(city)
        }
    }

    private fun updateCity(city: Municipality) {
        val listed = (cities.value as? Load.Content)?.value ?: return
        cities.value = Load.Content(listed.map { if (it.id == city.id) city else it })
    }

    fun reset() {
        selectionJob?.cancel()
        restoreOnLoad = false
        remembered.value = null
        request.value = null
        map.reset()
    }
}
