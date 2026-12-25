package at.rueckgr.android.baumkatasterwien

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-rAT-w480dp-h960dp")
class LocalActivityTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun liveMunicipalitiesAndCreditsSurviveRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            awaitText("Graz")
            for (city in listOf("Graz", "Innsbruck", "Linz", "Wien")) {
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(city))
                compose.onNodeWithText(city).assertIsDisplayed()
            }
            compose.onNodeWithContentDescription("Über die App").performClick()
            awaitText("Datenquellen")
            activity.recreate()
            awaitText("Datenquellen")
        }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
