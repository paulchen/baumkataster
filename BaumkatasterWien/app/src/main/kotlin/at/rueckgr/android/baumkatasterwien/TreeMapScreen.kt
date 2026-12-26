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
    controller: MapController,
    cities: List<Municipality>,
    chooseCity: () -> Unit,
    about: () -> Unit,
    mapContent: @Composable (MapController) -> Unit,
) {
    var showList by rememberSaveable { mutableStateOf(false) }
    var showSelectedTree by rememberSaveable(state.selection?.marker?.id) { mutableStateOf(false) }
    val focused = showSelectedTree && state.selection != null
    val location = store.location
    val locate = rememberLocate(controller, location)
    val back: () -> Unit = {
        if (state.selection != null) store.select(null) else showList = false
    }
    BackHandler(enabled = state.selection != null || showList, onBack = back)
    LaunchedEffect(cities) { controller.showMunicipalities(cities) }
    LaunchedEffect(state.background) { controller.background(state.background) }
    LaunchedEffect(state.markers, focused) {
        if (state.markers == Load.Empty || state.markers is Load.Error) showList = false
        // Keep the selected marker visible while the closer viewport loads.
        val trees = (state.markers as? Load.Content)?.value
            ?: state.selection?.marker?.takeIf { focused }?.let { listOf(it) }
        controller.render(trees?.let { withContext(Dispatchers.Default) { treeFeatures(it) } })
    }
    LaunchedEffect(state.selection) {
        controller.highlight(state.selection?.takeUnless { it.details is Load.Error }?.marker?.id)
    }

    Surface(Modifier.fillMaxSize()) {
        // Reserve the bottom half for details. The camera target stays centred in the visible map.
        Column(Modifier.wrapContentHeight(Alignment.Top).fillMaxHeight(if (focused) 0.5f else 1f).safeDrawingPadding()) {
            if (!focused) Row(
                Modifier.fillMaxWidth().padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showList) MapButton(R.drawable.ic_back, R.string.map_back, back)
                else MapButton(R.drawable.ic_map, R.string.municipalities, chooseCity)
                Text(stringResource(R.string.title_activity_main), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!showList) BackgroundPicker(state.background, store::background)
                MapButton(R.drawable.ic_about, R.string.about, about)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val rows = (state.markers as? Load.Content)?.value
                val center = store.camera
                val inList = showList && rows != null && center != null
                val label = stringResource(R.string.map_description)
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
                } else if (!focused) {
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
                    MapNotices(controller, state.background, location, locate, chooseCity)
                }
            }
            if (!focused) MapFooter(state, store, showList, {
                location.cancel()
                showList = !showList
            }, controller::zoomToTrees, chooseCity)
        }
    }
    state.selection?.let { selection ->
        val city = cities.find { it.id == selection.marker.municipalityId }
        TreeDetailsSheet(
            selection, city, state.background, store::retrySelection, focused,
            showOnMap = { tree ->
                showList = false
                showSelectedTree = true
                controller.showTree(tree)
            },
            dismiss = { store.select(null) },
        )
    }
}

@Composable
private fun BoxScope.MapNotices(
    controller: MapController,
    background: MapBackground,
    location: MapLocation,
    locate: () -> Unit,
    chooseCity: () -> Unit,
) {
    val notice = when (location.phase) {
        LocationPhase.LOCATING -> R.string.location_loading
        LocationPhase.DENIED -> R.string.location_denied
        LocationPhase.DISABLED -> R.string.location_disabled
        LocationPhase.UNAVAILABLE -> R.string.location_unavailable
        else -> null
    }
    if (notice == null && !controller.failed) return
    Surface(
        Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 12.dp, end = 72.dp),
        shape = MaterialTheme.shapes.medium, shadowElevation = 3.dp,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).verticalScroll(rememberScrollState())
            .semantics { liveRegion = LiveRegionMode.Polite }) {
            if (notice != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(notice), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    MapButton(R.drawable.ic_close, R.string.map_close, location::cancel)
                }
                if (location.phase != LocationPhase.LOCATING) {
                    FlowRow {
                        TextButton(onClick = chooseCity) { Text(stringResource(R.string.municipalities)) }
                        if (location.phase != LocationPhase.DENIED) {
                            TextButton(onClick = locate) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            }
            if (controller.failed) {
                Text(stringResource(R.string.map_error))
                Retry { controller.background(background, force = true) }
            }
        }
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
    chooseCity: () -> Unit,
) {
    val result = state.markers
    val message = when {
        result == null -> stringResource(R.string.zoom_closer)
        result is Load.Content -> pluralStringResource(R.plurals.map_count, result.value.size, result.value.size)
        result is Load.Empty -> stringResource(R.string.no_markers)
        result is Load.Error -> stringResource(if (result.failure == Failure.NETWORK) R.string.map_connection_error
            else result.failure.message(R.string.no_markers))
        else -> stringResource(R.string.map_loading)
    }
    // Reserve two lines on the row so short messages stay centered and loading cannot resize the map.
    val messageStyle = MaterialTheme.typography.bodyMedium
    val twoLines = with(LocalDensity.current) { messageStyle.lineHeight.toDp() * 2 }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = maxOf(48.dp, twoLines)), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = messageStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            when {
                result == Load.Empty || result is Load.Content -> {
                    val empty = result == Load.Empty
                    val action = stringResource(when {
                        empty -> R.string.choose_from_empty
                        showList -> R.string.show_map
                        else -> R.string.show_list
                    })
                    val onClick = if (empty) chooseCity else toggle
                    val icon = if (empty || showList) R.drawable.ic_map else R.drawable.ic_list
                    if (LocalDensity.current.fontScale > 1.25f || windowWidth() < 360) {
                        IconButton(onClick = onClick) { Icon(painterResource(icon), action) }
                    } else {
                        TextButton(onClick = onClick) {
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
