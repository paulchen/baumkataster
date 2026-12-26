package at.rueckgr.android.baumkatasterwien

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MapLocationTest {
    @Test fun recentViewSurvivesReopeningPreferencesWithoutStopCallback() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val storage = app.getSharedPreferences("recent-map", 0)
        val prefs = LocalMapPreferences(storage)
        val first = MapLocation(prefs) { 1_000L }
        first.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.LOCATING, first.phase)
        first.cancel()
        val view = SavedMap("HYBRID", MapCamera(47.07, 15.44, 16.0))
        prefs.last = view

        val reopened = LocalMapPreferences(storage)
        assertEquals(1_000L, reopened.lastUsedMillis)
        val location = MapLocation(reopened) { 2_000L }
        location.begin(granted = true, automatic = true)
        assertEquals(LocationPhase.IDLE, location.phase)
        assertEquals(view, reopened.last)
    }

    @Test fun acceptsApproximateForegroundFixWithoutFinePermission() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION)
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        val manager = app.getSystemService(LocationManager::class.java)
        val provider = LocationManager.FUSED_PROVIDER
        shadowOf(manager).setProviderEnabled(provider, true)
        val fix = async(start = CoroutineStart.UNDISPATCHED) { locate(app, manager) }
        shadowOf(manager).simulateLocation(Location(provider).apply {
            latitude = 47.07
            longitude = 15.44
            accuracy = 1000f
        })
        shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()
        assertTrue(fix.isCompleted)
        val point = requireNotNull(fix.await())
        assertEquals(47.07, point.latitude, 0.00001)
        assertEquals(15.44, point.longitude, 0.00001)
    }
}
