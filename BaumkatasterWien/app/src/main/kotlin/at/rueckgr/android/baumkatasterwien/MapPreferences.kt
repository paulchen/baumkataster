package at.rueckgr.android.baumkatasterwien

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class SavedMap(val style: String, val camera: MapCamera? = null) {
    val background get() = MapBackground.entries.find { it.name == style } ?: MapBackground.OSM
    val validCamera get() = camera?.takeIf {
        it.latitude in -85.051129..85.051129 && it.longitude in -180.0..180.0 && it.zoom in MIN_ZOOM..21.0
    }
}

internal interface MapPreferences {
    var lastUsedMillis: Long
    var permissionRequested: Boolean
    var last: SavedMap?
}

// One replaceable record. Neither previous views nor location fixes are logged.
internal class LocalMapPreferences(private val storage: SharedPreferences) : MapPreferences {
    // M6 stored a cityId alongside the same camera and style. Drop it on the next save.
    private val json = Json { ignoreUnknownKeys = true }

    override var lastUsedMillis: Long
        get() = storage.getLong("lastUsedMillis", 0L)
        set(value) { storage.edit { putLong("lastUsedMillis", value) } }

    override var permissionRequested: Boolean
        get() = storage.getBoolean("permissionRequested", false)
        set(value) { storage.edit { putBoolean("permissionRequested", value) } }

    override var last: SavedMap?
        get() {
            val encoded = storage.all[KEY] as? String ?: return null
            return try {
                json.decodeFromString<SavedMap>(encoded)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        set(value) {
            storage.edit {
                if (value == null) remove(KEY) else putString(KEY, json.encodeToString(value))
            }
        }

    private companion object {
        const val KEY = "lastMap"
    }
}
