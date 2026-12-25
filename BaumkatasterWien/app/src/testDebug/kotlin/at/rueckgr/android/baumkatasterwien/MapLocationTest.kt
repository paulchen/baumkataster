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
