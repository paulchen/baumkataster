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

internal class RegistryViewModel(
    private val registry: RegistryRepository,
    preferences: MapPreferences? = null,
) : ViewModel() {
    val map = TreeMapStore(viewModelScope, registry, preferences)
    private val cities = MutableStateFlow<Load<List<Municipality>>>(Load.Loading)
    val municipalities = cities.asStateFlow()
    private var listJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        listJob?.cancel()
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
        }
    }
}
