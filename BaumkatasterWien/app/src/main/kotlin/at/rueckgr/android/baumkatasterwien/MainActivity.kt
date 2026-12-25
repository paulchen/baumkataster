package at.rueckgr.android.baumkatasterwien

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class RegistryApplication : Application() {
    val registry by lazy {
        HttpRegistryRepository(BuildConfig.API_URL, registryClient(cacheDir.resolve("registry")))
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<RegistryViewModel> {
        viewModelFactory {
            initializer {
                RegistryViewModel((application as RegistryApplication).registry)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) {
                darkColorScheme(
                    primary = Color(0xFF92D6AD), surface = Color(0xFF101511),
                    secondaryContainer = Color(0xFF204D39), onSecondaryContainer = Color(0xFFCEEFDA),
                    surfaceContainerLow = Color(0xFF1C241F), surfaceContainer = Color(0xFF222D26),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF146343), surface = Color(0xFFF4F8F3),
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
internal fun RegistryRoute(model: RegistryViewModel) {
    val cities by model.municipalities.collectAsStateWithLifecycle()
    val selected by model.selection.collectAsStateWithLifecycle()
    val map by model.map.state.collectAsStateWithLifecycle()
    val openMap = map
    if (openMap != null) {
        TreeMapScreen(openMap, model.map)
    } else {
        RegistryScreen(cities, selected, model::refresh, model::select, model::inspect, model.map::open)
    }
}

@Composable
private fun RegistryScreen(
    cities: Load<List<Municipality>>,
    selected: Selection?,
    refresh: () -> Unit,
    select: (String?) -> Unit,
    inspect: (Viewport) -> Unit,
    openMap: (Municipality) -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(stringResource(R.string.title_activity_main), color = MaterialTheme.colorScheme.primary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.municipalities), Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineMedium)
                        if (cities is Load.Content) {
                            TextButton(onClick = refresh) { Text(stringResource(R.string.refresh)) }
                        }
                    }
                }
                when (cities) {
                    Load.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    Load.Empty -> item {
                        Text(stringResource(R.string.no_cities))
                        Retry(refresh)
                    }
                    is Load.Error -> item { ErrorMessage(cities.failure, refresh) }
                    is Load.Content -> items(cities.value, key = { it.id }) { city ->
                        val selection = selected?.takeIf { it.id == city.id }
                        ElevatedCard(onClick = { select(if (selection == null) city.id else null) }) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val current = (selection?.metadata as? Load.Content)?.value ?: city
                                val timestamp = current.lastSuccessfulImportAt
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(city.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                    FilledTonalButton(onClick = { openMap(current) }) {
                                        Icon(painterResource(R.drawable.ic_map), null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.open_map))
                                    }
                                }
                                Text(
                                    if (timestamp == null) stringResource(R.string.pending)
                                    else stringResource(R.string.last_import,
                                        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                                            .withZone(ZoneId.systemDefault()).format(timestamp)),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (selection != null) {
                                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                                    CityDetails(selection, { select(city.id) }, refresh, inspect)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CityDetails(selection: Selection, retry: () -> Unit, refresh: () -> Unit, inspect: (Viewport) -> Unit) {
    when (val state = selection.metadata) {
        Load.Loading -> LinearProgressIndicator()
        Load.Empty -> Text(stringResource(R.string.no_cities))
        is Load.Error -> ErrorMessage(state.failure, if (state.failure == Failure.MISSING) refresh else retry)
        is Load.Content -> {
            val city = state.value
            city.sourceDate?.let {
                Text(stringResource(R.string.source_date, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(it)))
            }
            city.attribution?.let { Text(it) }
            city.license?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            if (BuildConfig.DEBUG && city.lastSuccessfulImportAt != null) {
                exampleBounds(city.id)?.let { bounds ->
                    SampleDetails(selection.sample) { inspect(bounds) }
                }
            }
        }
    }
}

internal fun exampleBounds(id: String) = when (id) {
    "WIEN" -> Viewport(16.369, 48.207, 16.377, 48.211)
    "GRAZ" -> Viewport(15.436, 47.068, 15.442, 47.073)
    "LINZ" -> Viewport(14.286, 48.301, 14.295, 48.307)
    "INNSBRUCK" -> Viewport(11.39, 47.265, 11.4, 47.27)
    else -> null
}

@Composable
private fun SampleDetails(sample: Load<Sample>?, inspect: () -> Unit) {
    when (sample) {
        null -> Button(onClick = inspect) { Text(stringResource(R.string.inspect)) }
        Load.Loading -> LinearProgressIndicator()
        Load.Empty -> Text(stringResource(R.string.no_markers))
        is Load.Error -> ErrorMessage(sample.failure, inspect)
        is Load.Content -> {
            val tree = sample.value.tree
            Text(stringResource(R.string.marker_count, sample.value.count))
            (tree.commonName ?: tree.scientificName)?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            Text(stringResource(R.string.tree_id, tree.id))
        }
    }
}

@Composable
internal fun ErrorMessage(failure: Failure, retry: () -> Unit) {
    val message = when (failure) {
        Failure.NETWORK -> R.string.network_error
        Failure.INVALID_DATA -> R.string.data_error
        Failure.BAD_REQUEST -> R.string.request_error
        Failure.MISSING -> R.string.missing
        Failure.TOO_MANY -> R.string.zoom
        Failure.SERVER -> R.string.server_error
    }
    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
    if (failure != Failure.BAD_REQUEST && failure != Failure.TOO_MANY) Retry(retry)
}

@Composable
private fun Retry(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Text(stringResource(R.string.retry)) }
}
