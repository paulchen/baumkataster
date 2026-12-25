package at.rueckgr.android.baumkatasterwien

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun NativeMap(controller: MapController) {
    val owner = LocalLifecycleOwner.current
    AndroidView(
        factory = { controller.create(it, owner) },
        modifier = Modifier.fillMaxSize(),
        onRelease = { controller.release() },
    )
}

@Composable
internal fun TreeMapScreen(
    state: TreeMapState,
    store: TreeMapStore,
    about: () -> Unit,
    mapContent: @Composable (MapController) -> Unit,
) {
    val controller = remember(store) { MapController(store) }
    var notice by remember { mutableIntStateOf(0) }
    var showList by rememberSaveable { mutableStateOf(false) }
    val locate = rememberLocate(controller) { notice = it }
    LaunchedEffect(notice) {
        if (notice != 0 && notice != R.string.location_loading) {
            delay(4500)
            notice = 0
        }
    }
    val back: () -> Unit = {
        when {
            state.selection != null -> store.select(null)
            showList -> showList = false
            else -> store.close()
        }
    }
    BackHandler(onBack = back)
    LaunchedEffect(state.background) { controller.background(state.background) }
    LaunchedEffect(state.markers) {
        if (state.markers == Load.Empty || state.markers is Load.Error) showList = false
        val trees = (state.markers as? Load.Content)?.value
        controller.render(trees?.let { withContext(Dispatchers.Default) { treeFeatures(it) } })
    }
    LaunchedEffect(state.selection) {
        controller.highlight(state.selection?.takeUnless { it.details is Load.Error }?.id)
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MapButton(R.drawable.ic_back, R.string.map_back, back)
                Text(state.city.name, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!showList) BackgroundPicker(state.background, store::background)
                MapButton(R.drawable.ic_about, R.string.about, about)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val rows = (state.markers as? Load.Content)?.value
                val center = store.camera
                val inList = showList && rows != null && center != null
                val label = stringResource(R.string.map_description, state.city.name)
                val directions = listOf(
                    R.string.move_north to (0f to -1f), R.string.move_south to (0f to 1f),
                    R.string.move_west to (-1f to 0f), R.string.move_east to (1f to 0f),
                ).map { (title, offset) ->
                    CustomAccessibilityAction(stringResource(title)) { controller.pan(offset.first, offset.second) }
                }
                Box(
                    Modifier.fillMaxSize().clearAndSetSemantics {
                        if (!inList) {
                            contentDescription = label
                            customActions = directions
                        }
                    }.onKeyEvent {
                        if (it.type != KeyEventType.KeyDown) false
                        else when (it.key) {
                            Key.DirectionLeft -> controller.pan(-1f, 0f)
                            Key.DirectionRight -> controller.pan(1f, 0f)
                            Key.DirectionUp -> controller.pan(0f, -1f)
                            Key.DirectionDown -> controller.pan(0f, 1f)
                            else -> false
                        }
                    }.focusable(!inList)
                ) { mapContent(controller) }
                if (inList) {
                    NearbyTrees(rows, center, store::select)
                } else {
                    if (controller.loading || state.markers == Load.Loading || state.refreshing) {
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
                            Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState())
                                .semantics { liveRegion = LiveRegionMode.Polite }) {
                                if (notice != 0) Text(stringResource(notice))
                                if (controller.failed) {
                                    Text(stringResource(R.string.map_error))
                                    Retry { controller.background(state.background, force = true) }
                                }
                            }
                        }
                    }
                }
            }
            MapFooter(state, store, showList, { showList = !showList }, controller::zoomToTrees)
        }
    }
    state.selection?.let { selection ->
        TreeDetailsSheet(selection, state.city, state.background, store::retrySelection) { store.select(null) }
    }
}

@Composable
internal fun MapButton(icon: Int, label: Int, onClick: () -> Unit) {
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
        val description = stringResource(R.string.map_styles, stringResource(active.title))
        val labelFits = windowWidth() / LocalDensity.current.fontScale >= 395
        TextButton(onClick = { expanded = true }, modifier = Modifier.semantics {
            contentDescription = description
        }) {
            Icon(painterResource(R.drawable.ic_layers), null)
            if (labelFits) {
                Spacer(Modifier.width(6.dp))
                Text(stringResource(active.title), maxLines = 1)
            }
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
private fun MapFooter(
    state: TreeMapState,
    store: TreeMapStore,
    showList: Boolean,
    toggle: () -> Unit,
    zoom: () -> Unit,
) {
    val result = state.markers
    val pending = state.city.lastSuccessfulImportAt == null && result !is Load.Content
    val issue = state.cityFailure
    val message = when {
        state.refreshing -> stringResource(R.string.loading_city)
        issue != null -> stringResource(issue.message(R.string.city_missing))
        pending -> stringResource(R.string.pending)
        result == null -> stringResource(R.string.zoom_closer)
        result is Load.Content -> pluralStringResource(R.plurals.map_count, result.value.size, result.value.size)
        result is Load.Empty -> stringResource(R.string.no_markers)
        result is Load.Error -> stringResource(if (result.failure == Failure.NETWORK) R.string.map_connection_error
            else result.failure.message(R.string.city_missing))
        else -> stringResource(R.string.map_loading)
    }
    // Reserve identical space for all states so a load cannot resize the map and trigger a new request.
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            when {
                state.refreshing -> CircularProgressIndicator(Modifier.size(24.dp))
                issue != null || pending -> MapButton(R.drawable.ic_refresh, R.string.refresh, store::refreshCity)
                result is Load.Content -> {
                    val action = stringResource(if (showList) R.string.show_map else R.string.show_list)
                    val icon = if (showList) R.drawable.ic_map else R.drawable.ic_list
                    if (LocalDensity.current.fontScale > 1.25f || windowWidth() < 360) {
                        IconButton(onClick = toggle) { Icon(painterResource(icon), action) }
                    } else {
                        TextButton(onClick = toggle) {
                            Icon(painterResource(icon), null)
                            Spacer(Modifier.width(6.dp))
                            Text(action)
                        }
                    }
                }
                result == null || result == Load.Error(Failure.TOO_MANY) ->
                    MapButton(R.drawable.ic_plus, R.string.zoom_action, zoom)
                result is Load.Error -> MapButton(R.drawable.ic_refresh, R.string.retry) { store.retry() }
                else -> Spacer(Modifier.width(48.dp))
            }
        }
        MapCredit(state.background)
    }
}

@Composable
internal fun MapCredit(background: MapBackground) {
    val open = LocalUriHandler.current
    Box(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { open.openUri(background.link) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(stringResource(background.credit), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun windowWidth(): Float = LocalWindowInfo.current.containerSize.width / LocalDensity.current.density
