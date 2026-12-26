package at.rueckgr.android.baumkatasterwien

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.hours

internal enum class LocationPhase {
    START, ASKING, LOCATING, IDLE, DENIED, DISABLED, UNAVAILABLE
}

internal data class LocationFix(val latitude: Double, val longitude: Double)

internal class MapLocation(
    private val preferences: MapPreferences?,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    var phase by mutableStateOf(LocationPhase.START)
        private set

    var fix by mutableStateOf<LocationFix?>(null)
        private set

    private fun shouldLocateOnStart(): Boolean {
        val prefs = preferences ?: return phase == LocationPhase.START
        val lastUsed = prefs.lastUsedMillis
        val now = nowMillis()
        // Record startup too, since a force-stop can skip the stop callback.
        prefs.lastUsedMillis = now
        if (lastUsed == 0L) {
            // Preserve the view on upgrade from versions without a timestamp.
            return phase == LocationPhase.START && !prefs.permissionRequested && prefs.last == null
        }
        return now - lastUsed >= 6.hours.inWholeMilliseconds
    }

    fun stop() {
        preferences?.lastUsedMillis = nowMillis()
        if (phase == LocationPhase.LOCATING) cancel()
    }

    fun begin(granted: Boolean, automatic: Boolean, previouslyDenied: Boolean = false): Boolean {
        if (!granted) fix = null
        if (automatic && !shouldLocateOnStart()) {
            if (phase == LocationPhase.START) phase = LocationPhase.IDLE
            return false
        }
        if (phase == LocationPhase.ASKING || phase == LocationPhase.LOCATING) return false
        fix = null
        phase = when {
            granted -> LocationPhase.LOCATING
            automatic && (previouslyDenied || preferences?.permissionRequested == true) -> LocationPhase.IDLE
            else -> LocationPhase.ASKING
        }
        if (preferences?.permissionRequested == false) preferences.permissionRequested = true
        return phase == LocationPhase.ASKING
    }

    fun permission(granted: Boolean) {
        if (phase == LocationPhase.ASKING) phase = if (granted) LocationPhase.LOCATING else LocationPhase.DENIED
    }

    fun finish(point: LocationFix, move: (LocationFix) -> Unit) {
        if (phase != LocationPhase.LOCATING) return
        phase = LocationPhase.IDLE
        fix = point
        move(point)
    }

    fun fail(error: LocationPhase) {
        if (phase == LocationPhase.LOCATING) phase = error
    }

    fun reset() {
        cancel()
        fix = null
    }

    fun cancel() {
        phase = LocationPhase.IDLE
    }
}

@Composable
internal fun rememberLocate(controller: MapController, location: MapLocation): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var explain by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        location.permission(it.values.any { granted -> granted })
    }
    fun begin(automatic: Boolean) {
        val granted = context.checkSelfPermission(ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED
        // An older version may have requested access before we recorded prompt history.
        val denied = activity?.shouldShowRequestPermissionRationale(ACCESS_COARSE_LOCATION) == true
        if (location.begin(granted, automatic, denied)) explain = true
    }

    if (explain && location.phase == LocationPhase.ASKING) {
        val skip = { explain = false; location.cancel() }
        AlertDialog(
            onDismissRequest = skip,
            title = { Text(stringResource(R.string.map_location)) },
            text = { Text(stringResource(R.string.location_explanation), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    permission.launch(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION))
                }) { Text(stringResource(R.string.location_continue)) }
            },
            dismissButton = { TextButton(onClick = skip) { Text(stringResource(R.string.location_skip)) } },
        )
    }

    LaunchedEffect(controller, location.fix) { controller.renderLocation() }
    LifecycleStartEffect(controller.ready) {
        val ready = controller.ready
        if (ready) begin(automatic = true)
        onStopOrDispose { if (ready) location.stop() }
    }
    if (controller.ready && location.phase == LocationPhase.LOCATING) {
        LaunchedEffect(controller) {
            val manager = context.getSystemService(LocationManager::class.java)
            try {
                if (!LocationManagerCompat.isLocationEnabled(manager)) {
                    location.fail(LocationPhase.DISABLED)
                } else {
                    val point = withTimeoutOrNull(15_000) { locate(context, manager) }
                    if (point == null) location.fail(LocationPhase.UNAVAILABLE)
                    else location.finish(LocationFix(point.latitude, point.longitude)) {
                        controller.center(it.latitude, it.longitude)
                    }
                }
            } catch (_: SecurityException) {
                location.fail(LocationPhase.DENIED)
            } catch (_: IllegalArgumentException) {
                location.fail(LocationPhase.UNAVAILABLE)
            }
        }
    }
    return { begin(automatic = false) }
}

internal suspend fun locate(context: Context, manager: LocationManager): Location? {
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
        val executor = ContextCompat.getMainExecutor(context)
        if (Build.VERSION.SDK_INT >= 31 && precise) {
            // A balanced fused request may never activate GPS without a network provider.
            val request = LocationRequest.Builder(0).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
            manager.getCurrentLocation(provider, request, signal, executor) { continuation.resume(it) }
        } else {
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, executor) { continuation.resume(it) }
        }
    }
}
