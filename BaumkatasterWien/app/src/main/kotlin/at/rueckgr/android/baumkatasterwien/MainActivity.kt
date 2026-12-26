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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    val map by model.map.state.collectAsStateWithLifecycle()
    var about by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val listed = (cities as? Load.Content)?.value.orEmpty()
    val controller = remember(model) { MapController(model.map) }
    TreeMapScreen(
        map, model.map, controller, listed,
        chooseCity = { model.map.location.cancel(); picker = true },
        about = { about = true },
        mapContent = mapContent,
    )
    if (picker) {
        Dialog(onDismissRequest = { picker = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            MunicipalityPicker(
                cities, model::refresh,
                select = { controller.goTo(it); picker = false },
                reset = { model.map.reset(); controller.home(); picker = false },
                close = { picker = false },
            )
        }
    }
    if (about) AboutScreen(listed) { about = false }
}

@Composable
private fun MunicipalityPicker(
    cities: Load<List<Municipality>>,
    refresh: () -> Unit,
    select: (Municipality) -> Unit,
    reset: () -> Unit,
    close: () -> Unit,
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MapButton(R.drawable.ic_back, R.string.map_back, close)
                        Text(stringResource(R.string.municipalities),
                            Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleLarge)
                        MapButton(R.drawable.ic_refresh, R.string.refresh, refresh)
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
                        CityCard(city) { select(city) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.map_reset)) }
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
private fun CityCard(city: Municipality, open: () -> Unit) {
    val action = stringResource(R.string.open_city, city.name)
    ElevatedCard(
        onClick = open,
        modifier = Modifier.fillMaxWidth().semantics { onClick(label = action, action = null) },
        shape = MaterialTheme.shapes.large,
    ) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(painterResource(R.drawable.ic_tree), null, Modifier.padding(12.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(city.name, style = MaterialTheme.typography.titleLarge)
                val timestamp = city.lastSuccessfulImportAt
                Text(
                    when {
                        timestamp == null -> stringResource(R.string.pending)
                        else -> stringResource(R.string.last_import, timestamp.atZone(ZoneId.systemDefault()).toLocalDate().display(displayLocale()))
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.primary)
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
    Text(stringResource(failure.message(R.string.no_cities)),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
    Retry(retry)
}

@Composable
internal fun Retry(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Text(stringResource(R.string.retry)) }
}
