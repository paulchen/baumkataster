package at.rueckgr.android.baumkatasterwien

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class SavedMap(val cityId: String, val style: String, val camera: MapCamera? = null) {
    val background get() = MapBackground.entries.find { it.name == style } ?: MapBackground.OSM
    val validCamera get() = camera?.takeIf {
        it.latitude in -85.051129..85.051129 && it.longitude in -180.0..180.0 && it.zoom in 6.0..21.0
    }
}

internal interface MapPreferences {
    var last: SavedMap?
}

// One replaceable record. Neither previous views nor location fixes are logged.
internal class LocalMapPreferences(private val storage: SharedPreferences) : MapPreferences {
    override var last: SavedMap?
        get() {
            val encoded = storage.all[KEY] as? String ?: return null
            return try {
                Json.decodeFromString<SavedMap>(encoded)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        set(value) {
            storage.edit {
                if (value == null) remove(KEY) else putString(KEY, Json.encodeToString(value))
            }
        }

    private companion object {
        const val KEY = "lastMap"
    }
}
