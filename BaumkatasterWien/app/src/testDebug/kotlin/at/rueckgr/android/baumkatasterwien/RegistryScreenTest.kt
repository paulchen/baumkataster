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
        var detailCalls = 0
        var treeFailure: Failure? = null
        override suspend fun municipalities(): List<Municipality> {
            if (offline) throw RegistryException(Failure.NETWORK)
            return listOf(graz, Municipality("WIEN", "Wien", measurementsEstimated = false))
        }
        override suspend fun municipality(id: String) = municipalities().first { it.id == id }
        override suspend fun markers(viewport: Viewport) = listOf(
            TreeMarker(123, graz.id, 15.44, 47.07, commonName = "Ahorn"),
            TreeMarker(124, graz.id, 15.441, 47.07),
        )
        override suspend fun tree(id: Long): TreeDetails {
            detailCalls++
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
    fun keyboardPickerOpensOverMapAndClosesOnSelection() {
        val model = RegistryViewModel(fake)
        compose.setContent { MaterialTheme { RegistryRoute(model) {} } }
        compose.onNodeWithContentDescription("Tree map").assertExists()
        compose.onNodeWithText("Graz").assertDoesNotExist()
        compose.onNodeWithContentDescription("Choose a municipality").performClick()
        compose.onNodeWithText("Graz")
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithContentDescription("Tree map").assertExists()
        compose.onNodeWithContentDescription("Zoom in to see trees").assertHasClickAction()
        compose.onNodeWithText("Graz").assertDoesNotExist()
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
        compose.onNodeWithContentDescription("Gemeinde wählen").performClick()
        compose.onNodeWithText("Keine Verbindung", substring = true).assertIsDisplayed()
        compose.runOnIdle { fake.offline = false }
        compose.onNodeWithText("Erneut versuchen").performClick()
        compose.onNodeWithText("Erster Import ausständig").assertIsDisplayed()
        compose.onNodeWithText("Graz").performClick()
        await("Liste öffnen")
        compose.onNodeWithText("Liste öffnen").performClick()
        await("Ahorn")
        compose.onNodeWithText("Baum-ID 123").assertDoesNotExist()
        compose.onNodeWithText("Unbekannter Baum").assertIsDisplayed()
        assertEquals(0, fake.detailCalls)
        compose.onNodeWithText("Ahorn").performClick()
        await("Erneut versuchen")
        compose.runOnIdle { fake.treeFailure = null }
        compose.onNodeWithText("Erneut versuchen").performClick()
        await("Acer")
        for (text in listOf("Baum-ID 123", "Acer", "007", "ca. 1910", "Nicht angegeben", "Größenangaben sind Schätzwerte.")) {
            compose.onNodeWithText(text).assertExists()
        }
        compose.onNodeWithContentDescription("Schließen").performClick()
        compose.onNodeWithText("Baumdetails").assertDoesNotExist()
        compose.onNodeWithText("Ahorn").assertIsDisplayed()
    }

    @Test fun showOnMapKeepsTheSameDetailsOpenAndClosesTheList() {
        val model = RegistryViewModel(fake)
        model.map.idle(MapCamera(47.071, 15.441, 15.0), exampleBounds("GRAZ"))
        compose.setContent { MaterialTheme { RegistryRoute(model) {} } }
        await("Liste öffnen")
        compose.onNodeWithText("Liste öffnen").performClick()
        await("Ahorn")
        compose.onNodeWithText("Ahorn").performClick()
        await("Auf Karte zeigen")
        compose.onNodeWithText("Auf Karte zeigen").performClick()
        compose.onNodeWithText("Unbekannter Baum").assertDoesNotExist()
        compose.onNodeWithText("Baumdetails").assertIsDisplayed()
        compose.onNodeWithText("Baum-ID 123").assertIsDisplayed()
        assertEquals(1, fake.detailCalls)
        compose.onNodeWithContentDescription("Schließen").performClick()
        compose.onNodeWithContentDescription("Baumkarte").assertExists()
        compose.onNodeWithText("Liste öffnen").assertIsDisplayed()
        assertNull(model.map.state.value.selection)
    }

    @Test fun migratesM6CameraAndStyleThenResetReturnsToOverview() {
        val storage = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test-map", 0)
        val prefs = LocalMapPreferences(storage)
        val camera = MapCamera(47.07, 15.44, 16.0)
        storage.edit().putString("lastMap", """
            {"cityId":"GRAZ","style":"HYBRID","camera":{"latitude":47.07,"longitude":15.44,"zoom":16.0}}
        """.trimIndent()).apply()
        val restored = RegistryViewModel(fake, LocalMapPreferences(storage))
        compose.setContent { MaterialTheme { RegistryRoute(restored) {} } }
        await("basemap.at · Hybrid")
        assertEquals(camera, restored.map.camera)
        compose.onNodeWithContentDescription("Gemeinde wählen").performClick()
        compose.onNodeWithText("Gespeicherte Ansicht löschen").performClick()
        compose.onNodeWithText("Löschen").performClick()
        compose.waitForIdle()
        assertNull(prefs.last)
        compose.onNodeWithContentDescription("Baumkarte").assertExists()
    }

    @Test fun deniedLocationKeepsCameraAndOffersPicker() {
        val model = RegistryViewModel(fake)
        val camera = MapCamera(48.2, 16.3, 10.0)
        model.map.idle(camera, null)
        model.map.location.begin(granted = false, automatic = true)
        model.map.location.permission(false)
        compose.setContent { MaterialTheme { RegistryRoute(model) {} } }
        compose.onNodeWithText("Standortzugriff abgelehnt", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Gemeinde wählen").performClick()
        compose.onNodeWithText("Graz").assertIsDisplayed()
        compose.onNodeWithContentDescription("Zurück").performClick()
        assertEquals(camera, model.map.camera)
    }

    @Test fun detailsRemainUsableWhenMetadataIsUnavailable() {
        fake.offline = true
        val model = RegistryViewModel(fake)
        compose.setContent { MaterialTheme { RegistryRoute(model) {} } }
        compose.runOnIdle { model.map.select(TreeMarker(123, graz.id, 15.44, 47.07)) }
        await("Ahorn")
        compose.onNodeWithText("GRAZ").assertExists()
        compose.onNodeWithText("Quelle Graz").assertDoesNotExist()
    }

    @Test fun canSkipLocationBeforeTheSystemPromptAndAskAgain() {
        val model = RegistryViewModel(fake)
        compose.setContent { MaterialTheme { RegistryRoute(model) {} } }
        repeat(2) {
            compose.onNodeWithContentDescription("Mein Standort").performClick()
            compose.onNodeWithText("OpenStreetMap oder basemap.at", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Ohne Standort").performClick()
            compose.onNodeWithContentDescription("Baumkarte").assertIsDisplayed()
            compose.runOnIdle { assertEquals(LocationPhase.IDLE, model.map.location.phase) }
        }
    }

    @Test fun privacyAndSupportAvailableEvenWhenRegistryIsOffline() {
        compose.setContent { MaterialTheme { AboutScreen(emptyList()) {} } }
        compose.onNodeWithText("Datenschutzerklärung").assertHasClickAction()
        compose.onNodeWithText("Hilfe auf GitHub").assertHasClickAction()
        val notice = "desugar_jdk_libs · GPLv2 mit Classpath-Ausnahme"
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(notice))
        compose.onNodeWithText(notice).performClick()
        compose.onNodeWithText("The GNU General Public License", substring = true).assertIsDisplayed()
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
        compose.onNodeWithContentDescription("Baumkarte").assertExists()
    }
}
