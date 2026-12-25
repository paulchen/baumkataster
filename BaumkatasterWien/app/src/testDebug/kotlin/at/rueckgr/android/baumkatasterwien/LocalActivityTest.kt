package at.rueckgr.android.baumkatasterwien

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-rAT-w480dp-h960dp")
class LocalActivityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun liveMunicipalitiesAndCreditsSurviveRecreation() {
        val app = ApplicationProvider.getApplicationContext<RegistryApplication>()
        val model = RegistryViewModel(app.registry)
        val restoration = StateRestorationTester(compose)
        // MapLibre requires a device. Exercise the live registry and saveable UI around it.
        restoration.setContent { MaterialTheme { RegistryRoute(model) {} } }
        compose.onNodeWithContentDescription("Gemeinde wählen").performClick()
        awaitText("Graz")
        for (city in listOf("Graz", "Innsbruck", "Linz", "Wien")) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(city))
            compose.onNodeWithText(city).assertIsDisplayed()
        }
        compose.onNodeWithContentDescription("Zurück").performClick()
        compose.onNodeWithContentDescription("Über die App").performClick()
        awaitText("Datenquellen")
        restoration.emulateSavedInstanceStateRestore()
        awaitText("Datenquellen")
    }

    private fun awaitText(text: String) {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
