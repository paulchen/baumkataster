package at.rueckgr.android.baumkatasterwien

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-rAT-w420dp-h840dp")
class RegistryScreenTest {
    @get:Rule val compose = createComposeRule()
    private val graz = Municipality("GRAZ", "Graz", lastSuccessfulImportAt = Instant.EPOCH,
        measurementsEstimated = true, attribution = "Quelle Graz", license = "CC BY 4.0")
    private val fake = object : RegistryRepository {
        var offline = false
        var treeFailure: Failure? = null
        override suspend fun municipalities(): List<Municipality> {
            if (offline) throw RegistryException(Failure.NETWORK)
            return listOf(graz, Municipality("WIEN", "Wien", measurementsEstimated = false))
        }
        override suspend fun municipality(id: String) = municipalities().first { it.id == id }
        override suspend fun markers(viewport: Viewport) = listOf(TreeMarker(123, graz.id, 15.44, 47.07))
        override suspend fun tree(id: Long): TreeDetails {
            treeFailure?.let { throw RegistryException(it) }
            return TreeDetails(id, graz.id, 15.44, 47.07, treeNumber = "007",
                commonName = "Ahorn", scientificName = "Acer", plantingYearText = "ca. 1910",
                heightMinM = "5.5".toBigDecimal(), trunkCircumferenceCm = "125.5".toBigDecimal(),
                measurementsEstimated = true, updatedAt = Instant.EPOCH)
        }
    }

    private fun await(text: String) {
        compose.waitUntil(8000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    @Config(qualifiers = "en-rUS-w420dp-h840dp")
    fun unavailableCityFallsBackToKeyboardAccessiblePicker() {
        val prefs = object : MapPreferences {
            override var last: SavedMap? = SavedMap("gone", "OSM")
        }
        val model = RegistryViewModel(fake, prefs)
        compose.setContent { MaterialTheme { RegistryRoute(model) {} } }
        compose.onNodeWithText("This municipality is no longer available.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Graz")
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithContentDescription("Map of Graz").assertExists()
        compose.onNodeWithContentDescription("Zoom in to see trees").assertHasClickAction()
        assertEquals(graz.id, prefs.last?.cityId)
    }

    @Test fun connectionErrorRetryThenInspectTree() {
        fake.offline = true
        fake.treeFailure = Failure.NETWORK
        val model = RegistryViewModel(fake)
        compose.setContent {
            MaterialTheme {
                RegistryRoute(model) {
                    // Simulate the native camera's idle callback only. Use the actual store and UI.
                    LaunchedEffect(Unit) {
                        model.map.idle(MapCamera(47.07, 15.44, 16.0), exampleBounds("GRAZ"))
                    }
                }
            }
        }
        compose.onNodeWithText("Keine Verbindung", substring = true).assertIsDisplayed()
        compose.runOnIdle { fake.offline = false }
        compose.onNodeWithText("Erneut versuchen").performClick()
        compose.onNodeWithText("Erster Import ausständig").assertIsDisplayed()
        compose.onNodeWithText("Graz").performClick()
        await("Liste öffnen")
        compose.onNodeWithText("Liste öffnen").performClick()
        await("Baum-ID 123")
        compose.onNodeWithText("Baum-ID 123").performClick()
        await("Erneut versuchen")
        compose.runOnIdle { fake.treeFailure = null }
        compose.onNodeWithText("Erneut versuchen").performClick()
        await("Ahorn")
        for (text in listOf("Ahorn", "Acer", "007", "ca. 1910", "Nicht angegeben", "Größenangaben sind Schätzwerte.")) {
            compose.onNodeWithText(text).assertExists()
        }
        compose.onNodeWithContentDescription("Schließen").performClick()
        compose.onNodeWithText("Baumdetails").assertDoesNotExist()
        compose.onNodeWithText("Baum-ID 123").assertIsDisplayed()
    }

    @Test fun relaunchRestoresCameraAndStyleThenResetReturnsToPicker() {
        val storage = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test-map", 0)
        val prefs = LocalMapPreferences(storage)
        val camera = MapCamera(47.07, 15.44, 16.0)
        val original = RegistryViewModel(fake, prefs)
        original.select(graz.id)
        original.map.idle(camera, exampleBounds("GRAZ"))
        original.map.background(MapBackground.HYBRID)
        original.map.close()
        val restored = RegistryViewModel(fake, LocalMapPreferences(storage))
        compose.setContent { MaterialTheme { RegistryRoute(restored) {} } }
        await("basemap.at · Hybrid")
        assertEquals(camera, restored.map.camera)
        compose.onNodeWithContentDescription("Zurück").performClick()
        compose.onNodeWithText("Gespeicherte Ansicht löschen").performClick()
        compose.onNodeWithText("Löschen").performClick()
        compose.waitForIdle()
        assertNull(prefs.last)
        compose.onNodeWithText("Gemeinde wählen").assertIsDisplayed()
    }

    @Test fun aboutShowsMunicipalCreditsAndMissingSourceDate() {
        val model = RegistryViewModel(fake)
        compose.setContent { MaterialTheme { RegistryRoute(model) {} } }
        compose.onNodeWithContentDescription("Über die App").performClick()
        await("Quelle Graz")
        for (text in listOf("Quelle Graz", "Datenstand", "Letzter erfolgreicher Import", "CC BY 4.0")) {
            compose.onAllNodesWithText(text).onFirst().assertExists()
        }
        compose.onNodeWithContentDescription("Zurück").performClick()
        compose.onNodeWithText("Gemeinde wählen").assertIsDisplayed()
    }
}
