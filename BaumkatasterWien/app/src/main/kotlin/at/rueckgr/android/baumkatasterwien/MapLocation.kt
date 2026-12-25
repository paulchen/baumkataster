package at.rueckgr.android.baumkatasterwien

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

@Composable
internal fun rememberLocate(
    controller: MapController,
    notify: (Int) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    var requesting by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { granted -> granted }) requesting = true else notify(R.string.location_denied)
    }
    LifecycleStartEffect(Unit) {
        onStopOrDispose {
            if (requesting) notify(0)
            requesting = false
        }
    }
    if (requesting) {
        LaunchedEffect(Unit) {
            val manager = context.getSystemService(LocationManager::class.java)
            try {
                if (!LocationManagerCompat.isLocationEnabled(manager)) {
                    notify(R.string.location_disabled)
                } else {
                    notify(R.string.location_loading)
                    val point = withTimeoutOrNull(15_000) { locate(context, manager) }
                    if (point == null) notify(R.string.location_unavailable)
                    else {
                        notify(0)
                        controller.center(point.latitude, point.longitude)
                    }
                }
            } catch (_: SecurityException) {
                notify(R.string.location_denied)
            } catch (_: IllegalArgumentException) {
                notify(R.string.location_unavailable)
            } finally {
                requesting = false
            }
        }
    }
    return {
        if (context.checkSelfPermission(ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED) {
            requesting = true
        } else permission.launch(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION))
    }
}

private suspend fun locate(context: Context, manager: LocationManager): Location? {
    val precise = context.checkSelfPermission(ACCESS_FINE_LOCATION) == PERMISSION_GRANTED
    val enabled = manager.getProviders(true)
    val provider = when {
        Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in enabled -> LocationManager.FUSED_PROVIDER
        precise && LocationManager.GPS_PROVIDER in enabled -> LocationManager.GPS_PROVIDER
        LocationManager.NETWORK_PROVIDER in enabled -> LocationManager.NETWORK_PROVIDER
        else -> return null
    }
    return suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
            continuation.resume(it)
        }
    }
}
