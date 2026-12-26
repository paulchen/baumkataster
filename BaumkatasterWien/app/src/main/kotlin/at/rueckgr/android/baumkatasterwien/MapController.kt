package at.rueckgr.android.baumkatasterwien

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PointF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.createBitmap
import androidx.core.view.doOnLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.tile.TileOperation
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private val tileClient by lazy {
    OkHttpClient.Builder().addInterceptor { chain ->
        val agent = "Baumkataster/${BuildConfig.VERSION_NAME} (+https://github.com/paulchen/baumkataster)"
        chain.proceed(chain.request().newBuilder().header("User-Agent", agent).build())
    }.build()
}

internal val AUSTRIA_BOUNDS = Extent(9.5, 46.3, 17.2, 49.1)

internal fun Municipality.initialBounds(): Extent {
    val e = extent ?: return when (id) {
        "WIEN" -> Extent(16.12, 48.12, 16.58, 48.33)
        "GRAZ" -> Extent(15.37, 47.01, 15.51, 47.14)
        "LINZ" -> Extent(14.23, 48.21, 14.40, 48.36)
        "INNSBRUCK" -> Extent(11.32, 47.22, 11.46, 47.30)
        else -> AUSTRIA_BOUNDS
    }
    val dx = if (e.west == e.east) 0.001 else 0.0
    val dy = if (e.south == e.north) 0.001 else 0.0
    return Extent(e.west - dx, e.south - dy, e.east + dx, e.north + dy)
}

internal class MapController(private val store: TreeMapStore) : DefaultLifecycleObserver {
    private var view: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var requested: MapBackground? = null
    private var features: FeatureCollection? = null
    private var municipalities = emptyList<Municipality>()
    private var pendingBounds: Extent? = null
    private var overview = false
    var ready by mutableStateOf(false)
        private set
    private var selected: Long? = null
    private var owner: LifecycleOwner? = null
    private var started = false
    private var resumed = false
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set

    fun create(context: Context, lifecycleOwner: LifecycleOwner): MapView {
        MapLibre.getInstance(context.applicationContext)
        HttpRequestUtil.setOkHttpClient(tileClient)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true).attributionEnabled(false).logoEnabled(false)
            .compassEnabled(false).rotateGesturesEnabled(false).tiltGesturesEnabled(false)
            .setPrefetchZoomDelta(0).minZoomPreference(MIN_ZOOM).maxZoomPreference(21.0)
        val widget = MapView(context, options)
        view = widget
        widget.onCreate(null)
        widget.addOnLayoutChangeListener { _, _, _, right, bottom, _, _, oldRight, oldBottom ->
            // Revealing or dismissing the details changes the viewport without a camera gesture.
            if (right != oldRight || bottom != oldBottom) widget.postOnAnimation {
                if (view === widget) map?.let(::idle)
            }
        }
        widget.addOnDidFailLoadingMapListener {
            if (view === widget) {
                failed = true
                loading = false
            }
        }
        widget.addOnTileActionListener { action, _, _, _, _, _, source ->
            if (action == TileOperation.Error) widget.post {
                if (view === widget && requested?.tiles?.any { it.name == source } == true) failed = true
            }
        }
        widget.getMapAsync { ready ->
            widget.doOnLayout {
                if (view !== widget) return@doOnLayout
                map = ready
                val camera = store.camera
                val bounds = pendingBounds
                when {
                    bounds != null -> fit(bounds)
                    camera == null -> fit(AUSTRIA_BOUNDS)
                    else -> center(camera.latitude, camera.longitude, camera.zoom)
                }
                ready.addOnCameraMoveStartedListener { reason ->
                    if (view === widget) {
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) manualMove()
                        store.moving()
                    }
                }
                ready.addOnCameraIdleListener { if (view === widget) idle(ready) }
                ready.addOnMapClickListener { point -> tap(ready, point) }
                background(store.state.value.background)
                idle(ready)
                this.ready = true
            }
        }
        owner = lifecycleOwner
        lifecycleOwner.lifecycle.addObserver(this)
        return widget
    }

    private fun idle(map: MapLibreMap) {
        val camera = map.cameraPosition
        val target = camera.target ?: return
        val box = map.projection.visibleRegion.latLngBounds
        val bounds = runCatching {
            Viewport(box.longitudeWest, box.latitudeSouth, box.longitudeEast, box.latitudeNorth)
        }.getOrNull()
        store.idle(MapCamera(target.latitude, target.longitude, camera.zoom), bounds, overview)
    }

    fun background(value: MapBackground, force: Boolean = false) {
        val ready = map ?: return
        if (!force && requested == value) return
        requested = value
        failed = false
        loading = true
        style = null
        ready.setStyle(Style.Builder().fromJson(value.styleJson())) { loaded ->
            if (map !== ready || requested != value || !loaded.isFullyLoaded) return@setStyle
            style = loaded
            clusterLabels.forEach { loaded.addImage("group-$it", clusterImage(it)) }
            showMunicipalities(municipalities)
            render(features)
            highlight(selected)
            renderLocation()
            loading = false
        }
    }

    fun showMunicipalities(cities: List<Municipality>) {
        municipalities = cities
        val loaded = style ?: return
        for (city in cities) {
            if (city.extent != null) loaded.addImage("city-${city.id}", cityImage(city.name))
        }
        loaded.getSourceAs<GeoJsonSource>("municipalities")?.setGeoJson(cityFeatures(cities))
    }

    fun render(points: FeatureCollection?) {
        features = points
        style?.getSourceAs<GeoJsonSource>("trees")?.setGeoJson(points ?: FeatureCollection.fromFeatures(emptyList()))
    }

    fun renderLocation() {
        val source = style?.getSourceAs<GeoJsonSource>("location") ?: return
        val fix = store.location.fix
        if (fix == null) source.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        else source.setGeoJson(Point.fromLngLat(fix.longitude, fix.latitude))
    }

    fun highlight(id: Long?) {
        selected = id
        style?.getLayerAs<CircleLayer>("selected")?.setFilter(
            Expression.eq(Expression.get("treeId"), Expression.literal(id?.toString().orEmpty()))
        )
    }

    private fun tap(ready: MapLibreMap, point: LatLng): Boolean {
        if (style == null || ready !== map) return false
        val pos = ready.projection.toScreenLocation(point)
        val radius = 10f * (view?.resources?.displayMetrics?.density ?: 1f)
        val area = RectF(pos.x - radius, pos.y - radius, pos.x + radius, pos.y + radius)
        if (ready.cameraPosition.zoom < TREE_ZOOM) {
            val cityId = ready.queryRenderedFeatures(area, "cities").firstOrNull()?.getStringProperty("cityId")
            val city = municipalities.find { it.id == cityId } ?: return false
            manualMove()
            fit(city.initialBounds(), fromLabel = true)
            return true
        }
        val hits = ready.queryRenderedFeatures(area, "tree", "groups")
        val hit = hits.minByOrNull {
            val p = it.geometry() as Point
            val pixel = ready.projection.toScreenLocation(LatLng(p.latitude(), p.longitude()))
            kotlin.math.hypot(pixel.x - pos.x, pixel.y - pos.y)
        }
        if (hit != null && hit.hasProperty("point_count")) {
            manualMove()
            val p = hit.geometry() as Point
            ready.easeCamera(CameraUpdateFactory.newLatLngZoom(
                LatLng(p.latitude(), p.longitude()), (ready.cameraPosition.zoom + 1.5).coerceAtMost(21.0)
            ))
        } else {
            val id = hit?.getStringProperty("treeId")?.toLongOrNull()
            val trees = (store.state.value.markers as? Load.Content)?.value
            store.select(trees?.find { it.id == id })
        }
        return true
    }

    private fun manualMove() {
        store.location.cancel()
        overview = false
    }

    fun home() {
        manualMove()
        fit(AUSTRIA_BOUNDS)
    }

    fun goTo(city: Municipality) {
        manualMove()
        fit(city.initialBounds())
    }

    private fun fit(bounds: Extent, fromLabel: Boolean = false) {
        val widget = view
        val target = map
        if (widget == null || target == null) {
            pendingBounds = bounds
            return
        }
        pendingBounds = null
        overview = bounds == AUSTRIA_BOUNDS
        val padding = (32 * widget.resources.displayMetrics.density).toInt()
            .coerceAtMost(minOf(widget.height, widget.width) / 5)
        val frame = CameraUpdateFactory.newLatLngBounds(
            LatLngBounds.from(bounds.north, bounds.east, bounds.south, bounds.west), padding
        )
        // At city scale a second label tap goes directly to the trees.
        val cityZoom = if (fromLabel) frame.getCameraPosition(target)?.zoom else null
        if (cityZoom != null && target.cameraPosition.zoom + 0.01 >= cityZoom) {
            center((bounds.south + bounds.north) / 2, (bounds.west + bounds.east) / 2, TREE_ZOOM)
        } else target.moveCamera(frame)
    }

    fun showTree(tree: TreeDetails) {
        manualMove()
        // At level 18 MapLibre renders individual trees, including those previously clustered.
        center(tree.latitude, tree.longitude, maxOf(18.0, store.camera?.zoom ?: TREE_ZOOM))
    }

    fun center(latitude: Double, longitude: Double, zoom: Double = 16.0) {
        overview = false
        map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(latitude, longitude), zoom))
    }

    fun pan(dx: Float, dy: Float): Boolean {
        val widget = view ?: return false
        val ready = map ?: return false
        manualMove()
        val target = ready.projection.fromScreenLocation(
            PointF(widget.width * (0.5f + dx * 0.4f), widget.height * (0.5f + dy * 0.4f))
        )
        ready.easeCamera(CameraUpdateFactory.newLatLng(target))
        return true
    }

    fun zoomToTrees() {
        manualMove()
        val ready = map ?: return
        ready.easeCamera(CameraUpdateFactory.zoomTo(maxOf(TREE_ZOOM, ready.cameraPosition.zoom + 1)))
    }

    fun zoom(delta: Double) {
        manualMove()
        map?.easeCamera(CameraUpdateFactory.zoomBy(delta))
    }

    override fun onStart(owner: LifecycleOwner) {
        view?.onStart()
        started = true
    }

    override fun onResume(owner: LifecycleOwner) {
        view?.onResume()
        resumed = true
    }

    override fun onPause(owner: LifecycleOwner) {
        view?.onPause()
        resumed = false
    }

    override fun onStop(owner: LifecycleOwner) {
        view?.onStop()
        started = false
    }

    override fun onDestroy(owner: LifecycleOwner) = release()

    fun release() {
        val widget = view ?: return
        owner?.lifecycle?.removeObserver(this)
        owner = null
        ready = false
        view = null
        map = null
        style = null
        if (resumed) widget.onPause()
        if (started) widget.onStop()
        widget.onDestroy()
    }
}

// Local labels keep all map backgrounds independent of external glyph services.
private fun cityImage(name: String): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 39f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    val width = paint.measureText(name).toInt() + 66
    val bitmap = createBitmap(width, 92)
    bitmap.density = 480
    val canvas = Canvas(bitmap)
    paint.color = Color.WHITE
    canvas.drawRoundRect(0f, 0f, width.toFloat(), 92f, 46f, 46f, paint)
    paint.color = Color.rgb(15, 87, 60)
    canvas.drawRoundRect(6f, 6f, width - 6f, 86f, 40f, 40f, paint)
    paint.color = Color.WHITE
    canvas.drawText(name, width / 2f, 46f - (paint.ascent() + paint.descent()) / 2, paint)
    return bitmap
}

private fun clusterImage(count: Int): Bitmap {
    val bitmap = createBitmap(96, 96)
    bitmap.density = 480
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = Color.WHITE
    canvas.drawCircle(48f, 48f, 48f, paint)
    paint.color = Color.rgb(13, 69, 82)
    canvas.drawCircle(48f, 48f, 42f, paint)
    paint.color = Color.WHITE
    paint.textAlign = Paint.Align.CENTER
    paint.isFakeBoldText = true
    paint.textSize = when {
        count >= 1000 -> 24f
        count >= 100 -> 29f
        else -> 36f
    }
    val label = if (count < 10) count.toString() else "$count+"
    canvas.drawText(label, 48f, 48f - (paint.ascent() + paint.descent()) / 2, paint)
    return bitmap
}
