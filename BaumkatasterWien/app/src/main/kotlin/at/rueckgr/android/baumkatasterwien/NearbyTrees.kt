package at.rueckgr.android.baumkatasterwien

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class NearbyTree(val tree: TreeMarker, val metres: Int)

// Great-circle distance from the viewport centre, independent of location permission.
internal fun nearby(markers: List<TreeMarker>, center: MapCamera): List<NearbyTree> {
    val lat = Math.toRadians(center.latitude)
    return markers.map { tree ->
        val other = Math.toRadians(tree.latitude)
        val north = sin((other - lat) / 2)
        val east = sin(Math.toRadians(tree.longitude - center.longitude) / 2)
        val h = north * north + cos(lat) * cos(other) * east * east
        NearbyTree(tree, (12_742_000 * asin(sqrt(h.coerceIn(0.0, 1.0)))).roundToInt())
    }.sortedBy { it.metres }
}

@Composable
internal fun NearbyTrees(markers: List<TreeMarker>, center: MapCamera, select: (TreeMarker) -> Unit) {
    val sorted by produceState<List<NearbyTree>?>(null, markers, center) {
        value = withContext(Dispatchers.Default) { nearby(markers, center) }
    }
    val locale = displayLocale()
    val format = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    Surface(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
            item {
                Text(stringResource(R.string.nearby), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.nearby_description), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                if (sorted == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            items(sorted.orEmpty(), key = { it.tree.id }) { row ->
                val tree = row.tree
                val height = measurement(tree.heightMinM, tree.heightMaxM, "m", locale)
                    ?: stringResource(R.string.unknown)
                Surface(onClick = { select(tree) }, modifier = Modifier.fillMaxWidth()) {
                    ListItem(
                        headlineContent = {
                            Text(tree.commonName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_tree))
                        },
                        supportingContent = {
                            Text(stringResource(R.string.marker_description,
                                stringResource(R.string.distance, format.format(row.metres)), height))
                        },
                        trailingContent = { Icon(painterResource(R.drawable.ic_next), null) },
                    )
                }
                HorizontalDivider()
            }
        }
    }
}
