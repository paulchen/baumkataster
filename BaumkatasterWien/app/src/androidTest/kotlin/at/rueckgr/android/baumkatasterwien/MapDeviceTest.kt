package at.rueckgr.android.baumkatasterwien

import android.content.Context
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.maps.MapView
import java.util.concurrent.atomic.AtomicBoolean

class MapDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun mapStylesAndAboutSurviveRecreationWithoutLocation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Model the second launch after denying location. Avoid a system dialog over the map.
        val preferences = context.getSharedPreferences("map", Context.MODE_PRIVATE)
        val original = preferences.all
        val settings = LocalMapPreferences(preferences)
        settings.permissionRequested = true
        settings.last = null
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun styleButton(style: MapBackground) = compose.onNodeWithContentDescription(
                    context.getString(R.string.map_styles, context.getString(style.title)),
                )
                fun awaitStyle(expected: MapBackground) {
                    val loaded = AtomicBoolean()
                    compose.waitUntil(20_000) {
                        scenario.onActivity { activity ->
                            val view = (activity.window.decorView as ViewGroup).descendants.filterIsInstance<MapView>().firstOrNull()
                            view?.getMapAsync { map ->
                                val style = map.style
                                if (style != null && style.isFullyLoaded &&
                                    expected.tiles.all { style.getSource(it.name) != null } &&
                                    style.getLayer("tree") != null
                                ) loaded.set(true)
                            }
                        }
                        loaded.get()
                    }
                }
                var current = MapBackground.OSM
                awaitStyle(current)
                compose.onNodeWithContentDescription(context.getString(R.string.map_description)).assertIsDisplayed()
                for (next in MapBackground.entries.drop(1)) {
                    styleButton(current).performClick()
                    compose.onNodeWithText(context.getString(next.title)).performClick()
                    styleButton(next).assertIsDisplayed()
                    awaitStyle(next)
                    current = next
                }
                compose.onNodeWithContentDescription(context.getString(R.string.about)).performClick()
                val title = context.getString(R.string.about_title)
                compose.onNodeWithText(title).assertIsDisplayed()
                scenario.recreate()
                compose.onNodeWithText(title).assertIsDisplayed()
                compose.onNodeWithContentDescription(context.getString(R.string.map_back)).performClick()
                styleButton(current).assertIsDisplayed()
                awaitStyle(current)
            }
        } finally {
            val editor = preferences.edit().remove("permissionRequested").remove("lastMap")
            (original["permissionRequested"] as? Boolean)?.let { editor.putBoolean("permissionRequested", it) }
            (original["lastMap"] as? String)?.let { editor.putString("lastMap", it) }
            editor.apply()
        }
    }
}
