package at.rueckgr.android.baumkatasterwien

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TreeDetailsSheet(
    selection: TreeSelection,
    city: Municipality?,
    background: MapBackground,
    retry: () -> Unit,
    dismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tree_details), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                MapButton(R.drawable.ic_close, R.string.map_close, dismiss)
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (val result = selection.details) {
                    Load.Loading -> {
                        Text(stringResource(R.string.tree_loading))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is Load.Content -> {
                        TreeFields(result.value, city?.name ?: result.value.municipalityId)
                        city?.attribution?.let { LabeledValue(R.string.source, it) }
                        city?.license?.let { LabeledValue(R.string.licence, it) }
                    }
                    is Load.Error -> {
                        Text(stringResource(result.failure.message(R.string.tree_missing)),
                            color = MaterialTheme.colorScheme.error)
                        if (result.failure != Failure.MISSING) Retry(retry)
                    }
                    Load.Empty -> Text(stringResource(R.string.tree_missing))
                }
            }
            HorizontalDivider()
            MapCredit(background)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreeFields(tree: TreeDetails, city: String) {
    val locale = displayLocale()
    val planting = tree.plantingYearText?.takeIf { it.isNotBlank() } ?: tree.plantingYear?.toString()
    val fields = listOf(
        R.string.tree_common to tree.commonName,
        R.string.tree_scientific to tree.scientificName,
        R.string.municipality to city,
        R.string.tree_number to tree.treeNumber,
        R.string.tree_year to planting,
        R.string.tree_height to measurement(tree.heightMinM, tree.heightMaxM, "m", locale),
        R.string.crown_diameter to measurement(tree.crownDiameterMinM, tree.crownDiameterMaxM, "m", locale),
        R.string.trunk_circumference to measurement(tree.trunkCircumferenceCm, tree.trunkCircumferenceCm, "cm", locale),
    )
    Text(stringResource(R.string.tree_id, tree.id), color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium)
    val columnWidth = 148.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        maxItemsInEachRow = 2,
    ) {
        for ((key, value) in fields) {
            Box(Modifier.widthIn(min = columnWidth).weight(1f)) { LabeledValue(key, value) }
        }
    }
    if (tree.measurementsEstimated) {
        Text(stringResource(R.string.tree_estimate), style = MaterialTheme.typography.bodyMedium)
    }
}
