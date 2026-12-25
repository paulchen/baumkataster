package at.rueckgr.android.baumkatasterwien

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun AboutScreen(cities: List<Municipality>, close: () -> Unit) {
    var notice by rememberSaveable { mutableStateOf<Int?>(null) }
    val back = { if (notice == null) close() else notice = null }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.safeDrawingPadding().fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.widthIn(max = 680.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MapButton(R.drawable.ic_back, R.string.map_back, back)
                    Text(stringResource(notice?.let { R.string.libraries } ?: R.string.about_title),
                        Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                }
                val license = notice
                if (license != null) {
                    val resources = LocalResources.current
                    val text = remember(license, resources) {
                        resources.openRawResource(license).bufferedReader().use { it.readText() }
                    }
                    LazyColumn(Modifier.widthIn(max = 680.dp), contentPadding = PaddingValues(20.dp)) {
                        item { SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) } }
                    }
                } else {
                    val links = LocalUriHandler.current
                    LazyColumn(
                        Modifier.widthIn(max = 680.dp),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item {
                            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(R.string.about_description))
                        }
                        if (cities.isNotEmpty()) item { SectionTitle(R.string.sources) }
                        items(cities, key = { it.id }) { city ->
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(city.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                                    LabeledValue(R.string.source, city.attribution)
                                    LabeledValue(R.string.licence, city.license)
                                    val locale = displayLocale()
                                    LabeledValue(R.string.snapshot, city.sourceDate?.display(locale))
                                    LabeledValue(R.string.imported, city.lastSuccessfulImportAt?.display(locale)
                                        ?: stringResource(R.string.pending))
                                }
                            }
                        }
                        item {
                            SectionTitle(R.string.maps_credit)
                            TextButton(onClick = { links.openUri(MapBackground.OSM.link) }) {
                                Text(stringResource(R.string.osm_credit))
                            }
                            Text(stringResource(R.string.osm_details))
                            TextButton(onClick = { links.openUri(MapBackground.AUSTRIA.link) }) {
                                Text(stringResource(R.string.basemap_credit))
                            }
                            Text(stringResource(R.string.basemap_details))
                        }
                        item {
                            SectionTitle(R.string.privacy)
                            Text(stringResource(R.string.privacy_details))
                        }
                        item {
                            SectionTitle(R.string.libraries)
                            Text(stringResource(R.string.library_apache))
                            for ((label, file) in listOf(
                                R.string.apache_notice to R.raw.apache_license,
                                R.string.native_notice to R.raw.maplibre_native,
                                R.string.gesture_notice to R.raw.maplibre_gestures,
                            )) {
                                TextButton(onClick = { notice = file }) { Text(stringResource(label)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(label: Int) {
    Text(stringResource(label), Modifier.padding(vertical = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun LabeledValue(label: Int, value: String?) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown),
            style = MaterialTheme.typography.bodyLarge)
    }
}
