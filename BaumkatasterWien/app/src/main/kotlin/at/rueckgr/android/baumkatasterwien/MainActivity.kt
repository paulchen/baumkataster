package at.rueckgr.android.baumkatasterwien

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.ZoneId

class RegistryApplication : Application() {
    val registry by lazy {
        HttpRegistryRepository(BuildConfig.API_URL, registryClient(cacheDir.resolve("registry")))
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<RegistryViewModel> {
        viewModelFactory {
            initializer {
                RegistryViewModel(
                    (application as RegistryApplication).registry,
                    LocalMapPreferences(application.getSharedPreferences("map", MODE_PRIVATE)),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) {
                darkColorScheme(
                    primary = Color(0xFF92D6AD), onPrimary = Color(0xFF093A24), surface = Color(0xFF101511),
                    secondaryContainer = Color(0xFF204D39), onSecondaryContainer = Color(0xFFCEEFDA),
                    surfaceContainerLow = Color(0xFF1C241F), surfaceContainer = Color(0xFF222D26),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF146343), onPrimary = Color.White, surface = Color(0xFFF4F8F3),
                    secondaryContainer = Color(0xFFD8EFE2), onSecondaryContainer = Color(0xFF11472F),
                    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFF7FAF6),
                )
            }
            MaterialTheme(colorScheme = colors) {
                RegistryRoute(model)
            }
        }
    }
}

@Composable
internal fun RegistryRoute(
    model: RegistryViewModel,
    mapContent: @Composable (MapController) -> Unit = { NativeMap(it) },
) {
    val cities by model.municipalities.collectAsStateWithLifecycle()
    val selected by model.selection.collectAsStateWithLifecycle()
    val lastCity by model.lastCity.collectAsStateWithLifecycle()
    val map by model.map.state.collectAsStateWithLifecycle()
    var about by rememberSaveable { mutableStateOf(false) }
    val openMap = map
    if (openMap != null) {
        key(openMap.city.id) {
            TreeMapScreen(openMap, model.map, { about = true }, mapContent)
        }
    } else {
        RegistryScreen(cities, selected, lastCity, model::refresh, model::select, model::reset) { about = true }
    }
    if (about) {
        val listed = (cities as? Load.Content)?.value.orEmpty()
        AboutScreen(listed.sortedByDescending { it.id == openMap?.city?.id }) { about = false }
    }
}

@Composable
private fun RegistryScreen(
    cities: Load<List<Municipality>>,
    selected: CityRequest?,
    lastCity: String?,
    refresh: () -> Unit,
    select: (String) -> Unit,
    reset: () -> Unit,
    about: () -> Unit,
) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(310.dp),
                modifier = Modifier.widthIn(max = 920.dp).fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_tree), null, Modifier.size(30.dp),
                                tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.title_activity_main), Modifier.weight(1f).padding(start = 8.dp),
                                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            MapButton(R.drawable.ic_refresh, R.string.refresh, refresh)
                            MapButton(R.drawable.ic_about, R.string.about, about)
                        }
                        Text(stringResource(R.string.municipalities),
                            Modifier.padding(top = 20.dp, bottom = 10.dp).semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium)
                        selected?.failure?.let {
                            ErrorMessage(it, if (it == Failure.MISSING) refresh else ({ select(selected.id) }))
                        }
                    }
                }
                when (cities) {
                    Load.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    Load.Empty -> item {
                        Column {
                            Text(stringResource(R.string.no_cities))
                            Retry(refresh)
                        }
                    }
                    is Load.Error -> item { Column { ErrorMessage(cities.failure, refresh) } }
                    is Load.Content -> items(cities.value, key = { it.id }) { city ->
                        CityCard(city, city.id == lastCity, selected == CityRequest(city.id)) { select(city.id) }
                    }
                }
                if (lastCity != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.map_reset)) }
                    }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.map_reset)) },
            text = { Text(stringResource(R.string.map_reset_message)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; reset() }) { Text(stringResource(R.string.reset_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun CityCard(city: Municipality, remembered: Boolean, loading: Boolean, open: () -> Unit) {
    val action = stringResource(R.string.open_city, city.name)
    ElevatedCard(
        onClick = open,
        modifier = Modifier.fillMaxWidth().semantics { onClick(label = action, action = null) },
        shape = MaterialTheme.shapes.large,
    ) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(painterResource(R.drawable.ic_map), null, Modifier.padding(12.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (remembered) Text(stringResource(R.string.last_city),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                Text(city.name, style = MaterialTheme.typography.titleLarge)
                val timestamp = city.lastSuccessfulImportAt
                Text(
                    when {
                        loading -> stringResource(R.string.loading_city)
                        timestamp == null -> stringResource(R.string.pending)
                        else -> stringResource(R.string.last_import, timestamp.atZone(ZoneId.systemDefault()).toLocalDate().display(displayLocale()))
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

internal fun Failure.message(missing: Int): Int = when (this) {
    Failure.NETWORK -> R.string.network_error
    Failure.INVALID_DATA -> R.string.data_error
    Failure.BAD_REQUEST -> R.string.request_error
    Failure.MISSING -> missing
    Failure.TOO_MANY -> R.string.zoom
    Failure.SERVER -> R.string.server_error
}

@Composable
internal fun ErrorMessage(failure: Failure, retry: () -> Unit) {
    Text(stringResource(failure.message(R.string.city_missing)),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
    Retry(retry)
}

@Composable
internal fun Retry(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Text(stringResource(R.string.retry)) }
}
