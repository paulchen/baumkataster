package at.rueckgr.android.baumkatasterwien

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.toColorInt
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun TreeMapScreen(state: TreeMapState, store: TreeMapStore) {
    val controller = remember(store) { MapController(store) }
    val owner = LocalLifecycleOwner.current
    var notice by remember { mutableIntStateOf(0) }
    val locate = rememberLocate(controller) { notice = it }
    LaunchedEffect(notice) {
        if (notice != 0 && notice != R.string.location_loading) {
            delay(4500)
            notice = 0
        }
    }
    BackHandler { if (state.selection != null) store.select(null) else store.close() }
    LaunchedEffect(state.background) { controller.background(state.background) }
    LaunchedEffect(state.markers) {
        val trees = (state.markers as? Load.Content)?.value
        controller.render(trees?.let { withContext(Dispatchers.Default) { treeFeatures(it) } })
    }
    LaunchedEffect(state.selection) {
        controller.highlight(state.selection?.takeUnless { it.details is Load.Error }?.id)
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MapButton(R.drawable.ic_back, R.string.map_back, store::close)
                Text(state.city.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                BackgroundPicker(state.background, store::background)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                AndroidView(
                    factory = { controller.create(it, owner) },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { controller.release() },
                )
                if (controller.loading || state.markers == Load.Loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Column(
                    Modifier.align(Alignment.TopEnd).padding(12.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ControlPanel {
                        MapButton(R.drawable.ic_plus, R.string.map_plus) { controller.zoom(1.0) }
                        MapButton(R.drawable.ic_minus, R.string.map_minus) { controller.zoom(-1.0) }
                    }
                    ControlPanel {
                        MapButton(R.drawable.ic_home, R.string.map_home, controller::home)
                        MapButton(R.drawable.ic_locate, R.string.map_location, locate)
                    }
                }
                if (notice != 0 || controller.failed) {
                    Surface(
                        Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 12.dp, end = 72.dp),
                        shape = MaterialTheme.shapes.medium, shadowElevation = 3.dp,
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            if (notice != 0) Text(stringResource(notice))
                            if (controller.failed) {
                                Text(stringResource(R.string.map_error))
                                TextButton(onClick = { controller.background(state.background, force = true) }) {
                                    Text(stringResource(R.string.retry))
                                }
                            }
                        }
                    }
                }
                state.selection?.let { selection ->
                    val landscape = LocalConfiguration.current.run { screenWidthDp > screenHeightDp }
                    Surface(
                        Modifier.align(if (landscape) Alignment.BottomStart else Alignment.BottomCenter)
                            .fillMaxWidth(if (landscape) 0.45f else 1f).padding(12.dp)
                            .heightIn(max = 180.dp),
                        shape = MaterialTheme.shapes.large, shadowElevation = 6.dp,
                    ) {
                        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                            Column(
                                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                when (val result = selection.details) {
                                    Load.Loading -> LinearProgressIndicator()
                                    is Load.Content -> TreeSummary(result.value)
                                    is Load.Error -> ErrorMessage(result.failure, store::retrySelection)
                                    Load.Empty -> Text(stringResource(R.string.missing))
                                }
                            }
                            MapButton(R.drawable.ic_close, R.string.map_close) { store.select(null) }
                        }
                    }
                }
            }
            MapFooter(state) { store.retry() }
        }
    }
}

@Composable
private fun MapButton(icon: Int, label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), stringResource(label), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ControlPanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, shadowElevation = 4.dp) {
        Column(content = content)
    }
}

@Composable
private fun BackgroundPicker(active: MapBackground, change: (MapBackground) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_layers), null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(active.title))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            MapBackground.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.title)) },
                    leadingIcon = { RadioButton(selected = option == active, onClick = null) },
                    onClick = {
                        expanded = false
                        change(option)
                    },
                )
            }
            HorizontalDivider()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(stringResource(R.string.legend), style = MaterialTheme.typography.titleSmall)
                HeightClass.entries.forEach {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(12.dp).background(Color(it.color.toColorInt()), CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(it.label), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MapFooter(state: TreeMapState, retry: () -> Unit) {
    val open = LocalUriHandler.current
    // Keep a constant height during loads. Changing map dimensions would cause another viewport request.
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            val result = state.markers
            val message = when (result) {
                null -> stringResource(R.string.zoom_closer)
                Load.Loading -> stringResource(R.string.map_loading)
                Load.Empty -> stringResource(if (state.city.lastSuccessfulImportAt == null) R.string.pending else R.string.no_markers)
                is Load.Content -> pluralStringResource(R.plurals.map_count, result.value.size, result.value.size)
                is Load.Error -> stringResource(when (result.failure) {
                    Failure.TOO_MANY -> R.string.zoom
                    Failure.INVALID_DATA -> R.string.data_error
                    Failure.BAD_REQUEST -> R.string.request_error
                    Failure.MISSING -> R.string.missing
                    Failure.NETWORK -> R.string.map_connection_error
                    Failure.SERVER -> R.string.server_error
                })
            }
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (result is Load.Error && result.failure != Failure.TOO_MANY) {
                TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
            }
        }
        Text(
            stringResource(state.background.credit),
            Modifier.clickable { open.openUri(state.background.link) }.padding(bottom = 6.dp),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun TreeSummary(tree: TreeDetails) {
    Text(tree.commonName ?: tree.scientificName ?: stringResource(R.string.tree_id, tree.id),
        style = MaterialTheme.typography.titleLarge)
    if (tree.commonName != null && tree.scientificName != null) Text(tree.scientificName)
    tree.treeNumber?.let { Text(stringResource(R.string.tree_number, it)) }
    (tree.plantingYearText ?: tree.plantingYear?.toString())?.let { Text(stringResource(R.string.tree_year, it)) }
    val format = java.text.NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = maxOf(tree.heightMinM?.scale() ?: 0, tree.heightMaxM?.scale() ?: 0)
    }
    val min = tree.heightMinM?.let(format::format)
    val max = tree.heightMaxM?.let(format::format)
    val height = when {
        min == null && max == null -> null
        min == null -> "≤ $max m"
        max == null -> "≥ $min m"
        min == max -> "$min m"
        else -> "$min–$max m"
    }
    height?.let { Text(stringResource(R.string.tree_height, it)) }
    if (tree.measurementsEstimated) Text(stringResource(R.string.tree_estimate))
}
