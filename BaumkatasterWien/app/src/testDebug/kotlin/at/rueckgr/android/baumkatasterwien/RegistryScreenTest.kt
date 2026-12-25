package at.rueckgr.android.baumkatasterwien

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RegistryScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun connectionErrorRetryThenInspectTree() {
        val graz = Municipality("GRAZ", "Graz", lastSuccessfulImportAt = Instant.EPOCH,
            measurementsEstimated = true, attribution = "Quelle Graz")
        val fake = object : RegistryRepository {
            var offline = true
            override suspend fun municipalities(): List<Municipality> {
                if (offline) throw RegistryException(Failure.NETWORK)
                return listOf(graz, Municipality("WIEN", "Wien", measurementsEstimated = false))
            }
            override suspend fun municipality(id: String) = graz
            override suspend fun markers(viewport: Viewport) = listOf(TreeMarker(123, graz.id, 15.44, 47.07))
            override suspend fun tree(id: Long) = TreeDetails(id, graz.id, 15.44, 47.07,
                commonName = "Ahorn", measurementsEstimated = true, updatedAt = Instant.EPOCH)
        }
        val model = RegistryViewModel(fake)
        compose.setContent { MaterialTheme { RegistryRoute(model) } }
        compose.onNodeWithText("Keine Verbindung", substring = true).assertIsDisplayed()
        compose.runOnIdle { fake.offline = false }
        compose.onNodeWithText("Erneut versuchen").performClick()
        compose.onNodeWithText("Erster Import ausständig").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Graz").performScrollTo().performClick()
        compose.onNodeWithText("Quelle Graz").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Beispielbaum laden").performScrollTo().performClick()
        compose.onNodeWithText("Ahorn").performScrollTo().assertIsDisplayed()
    }
}
