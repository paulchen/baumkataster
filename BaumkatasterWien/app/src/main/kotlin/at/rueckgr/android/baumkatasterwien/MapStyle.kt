package at.rueckgr.android.baumkatasterwien

import java.math.BigDecimal
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val WMTS = "https://maps.wien.gv.at/basemap"

internal enum class TileSet(val template: String, val maxZoom: Int) {
    OSM("https://tile.openstreetmap.org/{z}/{x}/{y}.png", 19),
    STREETS("$WMTS/geolandbasemap/normal/google3857/{z}/{y}/{x}.png", 20),
    AERIAL("$WMTS/bmaporthofoto30cm/normal/google3857/{z}/{y}/{x}.jpeg", 20),
    LABELS("$WMTS/bmapoverlay/normal/google3857/{z}/{y}/{x}.png", 20),
    RELIEF("$WMTS/bmapgelaende/grau/google3857/{z}/{y}/{x}.jpeg", 17),
}

internal enum class MapBackground(val title: Int, vararg val tiles: TileSet) {
    OSM(R.string.osm, TileSet.OSM),
    AUSTRIA(R.string.basemap, TileSet.STREETS),
    PHOTO(R.string.orthophoto, TileSet.AERIAL),
    HYBRID(R.string.hybrid, TileSet.AERIAL, TileSet.LABELS),
    TERRAIN(R.string.terrain, TileSet.RELIEF, TileSet.LABELS);

    val credit get() = if (this == OSM) R.string.osm_credit else R.string.basemap_credit
    val link get() = if (this == OSM) "https://www.openstreetmap.org/copyright" else "https://basemap.at/"
}

internal enum class HeightClass(val color: String, val label: Int) {
    SHORT("#99D448", R.string.short_tree),
    MEDIUM("#149657", R.string.medium_tree),
    TALL("#004431", R.string.tall_tree),
    UNKNOWN("#737A89", R.string.unknown_height),
}

// A closed range uses its midpoint. For an open range use the known bound.
internal fun TreeMarker.heightClass(): HeightClass {
    val height = when {
        heightMinM != null && heightMaxM != null -> (heightMinM + heightMaxM) * BigDecimal("0.5")
        else -> heightMinM ?: heightMaxM ?: return HeightClass.UNKNOWN
    }
    return when {
        height <= BigDecimal(5) -> HeightClass.SHORT
        height <= BigDecimal(15) -> HeightClass.MEDIUM
        else -> HeightClass.TALL
    }
}

internal fun treeFeatures(markers: List<TreeMarker>): FeatureCollection =
    FeatureCollection.fromFeatures(markers.map { marker ->
        Feature.fromGeometry(Point.fromLngLat(marker.longitude, marker.latitude)).apply {
            // GeoJSON number properties can lose precision above 2^53.
            addStringProperty("treeId", marker.id.toString())
            addStringProperty("color", marker.heightClass().color)
        }
    })

internal fun cityFeatures(cities: List<Municipality>): FeatureCollection =
    FeatureCollection.fromFeatures(cities.mapNotNull { city ->
        val bounds = city.extent ?: return@mapNotNull null
        val center = Point.fromLngLat((bounds.west + bounds.east) / 2, (bounds.south + bounds.north) / 2)
        Feature.fromGeometry(center).apply {
            addStringProperty("cityId", city.id)
            addStringProperty("icon", "city-${city.id}")
        }
    })

internal const val CLUSTER_MAX_ZOOM = 16

internal val clusterLabels = listOf(2, 3, 4, 5, 6, 7, 8, 9, 10, 25, 50, 100, 250, 500, 1000)

// Labels for the base map are baked into the raster tiles. Local cluster images
// allow the style to run without a glyph server, sprite service or access token.
internal fun MapBackground.styleJson(): String {
    val sources = tiles.joinToString { tile ->
        """"${tile.name}":{"type":"raster","tiles":["${tile.template}"],"tileSize":256,"maxzoom":${tile.maxZoom}}"""
    }
    val layers = tiles.joinToString { tile ->
        """{"id":"${tile.name}","type":"raster","source":"${tile.name}","paint":{"raster-fade-duration":0}}"""
    }
    val steps = clusterLabels.drop(1).joinToString { """$it,"group-$it"""" }
    return """
        {
          "version":8,
          "sources":{
            $sources,
            "location":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
            "municipalities":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
            "trees":{"type":"geojson","data":{"type":"FeatureCollection","features":[]},
                     "cluster":true,"clusterRadius":26,"clusterMaxZoom":$CLUSTER_MAX_ZOOM}
          },
          "layers":[
            {"id":"paper","type":"background","paint":{"background-color":"#e7eae3"}},
            $layers,
            {"id":"cities","type":"symbol","source":"municipalities","maxzoom":$TREE_ZOOM,
             "layout":{"icon-image":["get","icon"],"icon-allow-overlap":true,"icon-ignore-placement":true}},
            {"id":"tree","type":"circle","source":"trees","filter":["!has","point_count"],
             "paint":{"circle-radius":6,"circle-color":["get","color"],
                      "circle-stroke-width":1.5,"circle-stroke-color":"#ffffff"}},
            {"id":"groups","type":"symbol","source":"trees","filter":["has","point_count"],
             "layout":{"icon-image":["step",["get","point_count"],"group-2",$steps],
                       "icon-allow-overlap":true,"icon-ignore-placement":true}},
            {"id":"selected","type":"circle","source":"trees","filter":["==","treeId",""],
             "paint":{"circle-radius":10,"circle-opacity":0,"circle-stroke-opacity":1,
                      "circle-stroke-width":3,"circle-stroke-color":"#ff7625"}},
            {"id":"location","type":"circle","source":"location",
             "paint":{"circle-radius":7,"circle-color":"#1a73e8",
                      "circle-stroke-width":2.5,"circle-stroke-color":"#ffffff"}}
          ]
        }
    """.trimIndent()
}
