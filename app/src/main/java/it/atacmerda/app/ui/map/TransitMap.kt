package it.atacmerda.app.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import it.atacmerda.app.data.Geo
import it.atacmerda.app.ui.theme.LocalDarkTheme
import it.atacmerda.app.data.LatLng
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Immutable
data class MapRoute(
    val id: String,
    val points: List<LatLng>,
    val color: Long,
    val showArrows: Boolean = true,
)

@Immutable
data class MapStopPoint(
    val id: String,
    val position: LatLng,
    val color: Long,
    val selected: Boolean = false,
)

@Immutable
data class MapVehiclePoint(
    val id: String,
    val position: LatLng,
    val color: Long,
    val labelColor: Long,
    val code: String,
    val selected: Boolean = false,
)

@Immutable
data class MapPin(
    val id: String,
    val position: LatLng,
    val color: Long,
    val label: String,
    val labelColor: Long = 0xFFFFFFFF,
)

@Immutable
data class MapCamera(
    val center: LatLng? = null,
    val zoom: Double? = null,
    val bounds: List<LatLng>? = null,
    val paddingTop: Int = 90,
    val paddingBottom: Int = 320,
)

@Immutable
data class TransitMapData(
    val routes: List<MapRoute> = emptyList(),
    val stops: List<MapStopPoint> = emptyList(),
    val vehicles: List<MapVehiclePoint> = emptyList(),
    val pins: List<MapPin> = emptyList(),
    val userPosition: LatLng? = null,
)

private const val ROUTE_SOURCE = "atac-route"
private const val ARROWS_SOURCE = "atac-route-arrows"
private const val STOPS_SOURCE = "atac-stops"
private const val VEHICLES_SOURCE = "atac-vehicles"
private const val PINS_SOURCE = "atac-pins"
private const val USER_SOURCE = "atac-user"

private const val ROUTE_CASING_LAYER = "atac-route-casing-layer"
private const val ROUTE_LAYER = "atac-route-layer"
private const val ROUTE_ARROWS_LAYER = "atac-route-arrows-layer"
private const val ARROW_ICON_ID = "atac-route-arrow"
private const val STOPS_HALO_LAYER = "atac-stops-halo-layer"
private const val STOPS_LAYER = "atac-stops-layer"
private const val VEHICLES_HALO_LAYER = "atac-vehicles-halo-layer"
private const val VEHICLES_LAYER = "atac-vehicles-layer"
private const val VEHICLE_LABELS_LAYER = "atac-vehicle-labels-layer"
private const val PINS_LAYER = "atac-pins-layer"
private const val PIN_LABELS_LAYER = "atac-pin-labels-layer"
private const val USER_HALO_LAYER = "atac-user-halo-layer"
private const val USER_LAYER = "atac-user-layer"

@Composable
fun TransitMap(
    data: TransitMapData,
    camera: MapCamera?,
    cameraKey: Any?,
    modifier: Modifier = Modifier,
    attributionTopPadding: Dp = 8.dp,
    onStopClick: ((String) -> Unit)? = null,
    onVehicleClick: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dark = LocalDarkTheme.current
    val options = remember {
        MapLibreMapOptions()
            .attributionEnabled(false)
            .logoEnabled(false)
            .compassEnabled(false)
            .tiltGesturesEnabled(false)
            .rotateGesturesEnabled(true)
            .minZoomPreference(10.5)
            .maxZoomPreference(18.5)
    }
    val mapView = remember(dark) { MapView(context, options) }
    val controller = remember(mapView) { TransitMapController(context, mapView, dark) }
    controller.onStopClick = onStopClick
    controller.onVehicleClick = onVehicleClick

    DisposableEffect(controller) {
        mapView.onCreate(null)
        mapView.onStart()
        mapView.onResume()
        controller.attach()
        onDispose {
            controller.detach()
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (dark) Color(0xFF141312) else Color(0xFFF1ECE4)),
    ) {
        AndroidView(
            factory = { mapView },
            update = { controller.submit(data, camera, cameraKey) },
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            text = "© OpenStreetMap · OpenFreeMap",
            color = (if (dark) Color(0xFFD6CEC5) else Color(0xFF51483F)).copy(alpha = 0.62f),
            fontSize = 8.sp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = attributionTopPadding, end = 6.dp)
                .clip(RoundedCornerShape(50))
                .background((if (dark) Color(0x591B1715) else Color(0x73FFFBF8)))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

private class TransitMapController(
    private val context: Context,
    private val mapView: MapView,
    private val dark: Boolean,
) {
    var onStopClick: ((String) -> Unit)? = null
    var onVehicleClick: ((String) -> Unit)? = null

    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var styleInstalled = false
    private var currentData: TransitMapData = TransitMapData()
    private var pendingCamera: MapCamera? = null
    private var pendingCameraKey: Any? = null
    private var appliedCameraKey: Any? = null
    private val density = context.resources.displayMetrics.density
    private val reducedMotion = android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f

    fun attach() {
        mapView.getMapAsync { readyMap ->
            map = readyMap
            readyMap.addOnMapClickListener { clicked -> handleClick(clicked) }
            val styleJson = context.assets.open(if (dark) "style_dark.json" else "style_light.json")
                .bufferedReader().use { it.readText() }
            readyMap.setStyle(Style.Builder().fromJson(styleJson)) { loadedStyle ->
                style = loadedStyle
                installOverlays(loadedStyle)
                styleInstalled = true
                applyData(currentData)
                applyCameraIfNeeded()
            }
        }
    }

    fun detach() {
        map = null
        style = null
        styleInstalled = false
    }

    fun submit(data: TransitMapData, camera: MapCamera?, cameraKey: Any?) {
        currentData = data
        pendingCamera = camera
        pendingCameraKey = cameraKey
        if (styleInstalled) {
            applyData(data)
            applyCameraIfNeeded()
        }
    }

    private fun handleClick(clicked: org.maplibre.android.geometry.LatLng): Boolean {
        val readyMap = map ?: return false
        val clickPoint = readyMap.projection.toScreenLocation(clicked)
        val vehicle = currentData.vehicles.minByOrNull { vehicle ->
            val p = readyMap.projection.toScreenLocation(org.maplibre.android.geometry.LatLng(vehicle.position.lat, vehicle.position.lon))
            hypot((p.x - clickPoint.x).toDouble(), (p.y - clickPoint.y).toDouble())
        }
        if (vehicle != null) {
            val p = readyMap.projection.toScreenLocation(org.maplibre.android.geometry.LatLng(vehicle.position.lat, vehicle.position.lon))
            if (hypot((p.x - clickPoint.x).toDouble(), (p.y - clickPoint.y).toDouble()) <= 34f * density) {
                onVehicleClick?.invoke(vehicle.id)
                return true
            }
        }
        val stop = currentData.stops.minByOrNull { stop ->
            val p = readyMap.projection.toScreenLocation(org.maplibre.android.geometry.LatLng(stop.position.lat, stop.position.lon))
            hypot((p.x - clickPoint.x).toDouble(), (p.y - clickPoint.y).toDouble())
        }
        if (stop != null) {
            val p = readyMap.projection.toScreenLocation(org.maplibre.android.geometry.LatLng(stop.position.lat, stop.position.lon))
            if (hypot((p.x - clickPoint.x).toDouble(), (p.y - clickPoint.y).toDouble()) <= 30f * density) {
                onStopClick?.invoke(stop.id)
                return true
            }
        }
        return false
    }

    private fun installOverlays(target: Style) {
        target.addSource(GeoJsonSource(ROUTE_SOURCE, emptyFeatureCollection()))
        target.addSource(GeoJsonSource(ARROWS_SOURCE, emptyFeatureCollection()))
        target.addSource(GeoJsonSource(STOPS_SOURCE, emptyFeatureCollection()))
        target.addSource(GeoJsonSource(VEHICLES_SOURCE, emptyFeatureCollection()))
        target.addSource(GeoJsonSource(PINS_SOURCE, emptyFeatureCollection()))
        target.addSource(GeoJsonSource(USER_SOURCE, emptyFeatureCollection()))

        target.addLayer(
            LineLayer(ROUTE_CASING_LAYER, ROUTE_SOURCE).withProperties(
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor(if (dark) "#1B1715" else "#FFFFFF"),
                PropertyFactory.lineWidth(9.5f),
                PropertyFactory.lineOpacity(0.92f),
            ),
        )
        target.addLayer(
            LineLayer(ROUTE_LAYER, ROUTE_SOURCE).withProperties(
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor(Expression.toColor(Expression.coalesce(Expression.get("color"), Expression.literal("#D9480F")))),
                PropertyFactory.lineWidth(5.5f),
            ),
        )
        target.addImage(ARROW_ICON_ID, createArrowBitmap())
        target.addLayer(
            SymbolLayer(ROUTE_ARROWS_LAYER, ARROWS_SOURCE).withProperties(
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_POINT),
                PropertyFactory.iconImage(ARROW_ICON_ID),
                PropertyFactory.iconSize(0.72f),
                PropertyFactory.iconRotate(Expression.get("bearing")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            ),
        )
        target.addLayer(
            CircleLayer(STOPS_HALO_LAYER, STOPS_SOURCE)
                .withFilter(Expression.eq(Expression.get("selected"), true))
                .withProperties(
                    PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
                    PropertyFactory.circleOpacity(0.22f),
                    PropertyFactory.circleRadius(17f),
                    PropertyFactory.circleStrokeWidth(0f),
                ),
        )
        target.addLayer(
            CircleLayer(STOPS_LAYER, STOPS_SOURCE).withProperties(
                PropertyFactory.circleColor("#FFFFFF"),
                PropertyFactory.circleRadius(
                    Expression.switchCase(
                        Expression.eq(Expression.get("selected"), true), Expression.literal(7.5f),
                        Expression.literal(4.5f),
                    ),
                ),
                PropertyFactory.circleStrokeColor(Expression.toColor(Expression.get("color"))),
                PropertyFactory.circleStrokeWidth(2.6f),
            ),
        )
        target.addLayer(
            CircleLayer(VEHICLES_HALO_LAYER, VEHICLES_SOURCE)
                .withFilter(Expression.eq(Expression.get("selected"), true))
                .withProperties(
                    PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
                    PropertyFactory.circleOpacity(0.2f),
                    PropertyFactory.circleRadius(24f),
                    PropertyFactory.circleStrokeWidth(0f),
                ),
        )
        target.addLayer(
            CircleLayer(VEHICLES_LAYER, VEHICLES_SOURCE).withProperties(
                PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
                PropertyFactory.circleRadius(
                    Expression.switchCase(
                        Expression.eq(Expression.get("selected"), true), Expression.literal(13f),
                        Expression.literal(11f),
                    ),
                ),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(2.6f),
            ),
        )
        target.addLayer(
            SymbolLayer(VEHICLE_LABELS_LAYER, VEHICLES_SOURCE).withProperties(
                PropertyFactory.textField(Expression.get("code")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(9.5f),
                PropertyFactory.textColor(Expression.toColor(Expression.get("labelColor"))),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
            ),
        )
        target.addLayer(
            CircleLayer(PINS_LAYER, PINS_SOURCE).withProperties(
                PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
                PropertyFactory.circleRadius(12f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(3f),
            ),
        )
        target.addLayer(
            SymbolLayer(PIN_LABELS_LAYER, PINS_SOURCE).withProperties(
                PropertyFactory.textField(Expression.get("label")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(12f),
                PropertyFactory.textColor("#FFFFFF"),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
            ),
        )
        target.addLayer(
            CircleLayer(USER_HALO_LAYER, USER_SOURCE).withProperties(
                PropertyFactory.circleColor("#2563EB"),
                PropertyFactory.circleOpacity(0.16f),
                PropertyFactory.circleRadius(22f),
                PropertyFactory.circleStrokeWidth(0f),
            ),
        )
        target.addLayer(
            CircleLayer(USER_LAYER, USER_SOURCE).withProperties(
                PropertyFactory.circleColor("#2563EB"),
                PropertyFactory.circleRadius(7f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(3f),
            ),
        )
    }

    private fun applyData(data: TransitMapData) {
        val readyStyle = style ?: return
        (readyStyle.getSourceAs<GeoJsonSource>(ROUTE_SOURCE))?.setGeoJson(routeJson(data.routes))
        (readyStyle.getSourceAs<GeoJsonSource>(ARROWS_SOURCE))?.setGeoJson(arrowJson(data.routes))
        (readyStyle.getSourceAs<GeoJsonSource>(STOPS_SOURCE))?.setGeoJson(stopsJson(data.stops))
        (readyStyle.getSourceAs<GeoJsonSource>(VEHICLES_SOURCE))?.setGeoJson(vehiclesJson(data.vehicles))
        (readyStyle.getSourceAs<GeoJsonSource>(PINS_SOURCE))?.setGeoJson(pinsJson(data.pins))
        (readyStyle.getSourceAs<GeoJsonSource>(USER_SOURCE))?.setGeoJson(userJson(data.userPosition))
    }

    private fun applyCameraIfNeeded() {
        val readyMap = map ?: return
        if (!styleInstalled) return
        val camera = pendingCamera ?: return
        if (pendingCameraKey != null && pendingCameraKey == appliedCameraKey) return
        appliedCameraKey = pendingCameraKey
        val boundsPoints = camera.bounds?.takeIf { it.size >= 2 }
        if (boundsPoints != null) {
            var north = Double.NEGATIVE_INFINITY
            var south = Double.POSITIVE_INFINITY
            var east = Double.NEGATIVE_INFINITY
            var west = Double.POSITIVE_INFINITY
            boundsPoints.forEach {
                north = max(north, it.lat)
                south = min(south, it.lat)
                east = max(east, it.lon)
                west = min(west, it.lon)
            }
            // Add a small margin so markers on the edges are not clipped.
            val latPad = max((north - south) * 0.08, 0.002)
            val lonPad = max((east - west) * 0.08, 0.002)
            val latLngBounds = LatLngBounds.from(north + latPad, east + lonPad, south - latPad, west - lonPad)
            val boundsUpdate = CameraUpdateFactory.newLatLngBounds(
                latLngBounds,
                0,
                camera.paddingTop,
                0,
                camera.paddingBottom,
            )
            if (reducedMotion) readyMap.moveCamera(boundsUpdate)
            else readyMap.animateCamera(boundsUpdate, 480)
        } else {
            val center = camera.center ?: return
            val zoom = camera.zoom ?: 14.0
            val positionUpdate = CameraUpdateFactory.newLatLngZoom(
                org.maplibre.android.geometry.LatLng(center.lat, center.lon),
                zoom,
            )
            if (reducedMotion) readyMap.moveCamera(positionUpdate)
            else readyMap.animateCamera(positionUpdate, 420)
        }
    }

    // ------------------------------------------------------------------ GeoJSON builders

    /** Small north-pointing chevron: MapLibre rotates it along the line direction. */
    private fun createArrowBitmap(): Bitmap {
        val size = (24f * density).toInt().coerceAtLeast(24)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        fun drawArrow(color: Int, strokeFraction: Float) {
            paint.color = color
            paint.strokeWidth = size * strokeFraction
            val path = android.graphics.Path()
            // Stem + head, pointing up (north) before MapLibre rotates it with the line.
            path.moveTo(c, size * 0.80f)
            path.lineTo(c, size * 0.24f)
            path.moveTo(size * 0.28f, size * 0.47f)
            path.lineTo(c, size * 0.21f)
            path.lineTo(size * 0.72f, size * 0.47f)
            canvas.drawPath(path, paint)
        }
        drawArrow(0x66000000, 0.19f)
        drawArrow(0xFFFFFFFF.toInt(), 0.11f)
        return bitmap
    }

    private fun emptyFeatureCollection(): String = """{"type":"FeatureCollection","features":[]}"""

    private fun hex(color: Long): String = String.format("#%06X", color and 0xFFFFFF)

    private fun routeJson(routes: List<MapRoute>): String {
        val features = JSONArray()
        routes.forEach { route ->
            if (route.points.size < 2) return@forEach
            val coords = JSONArray()
            route.points.forEach { point -> coords.put(JSONArray().put(point.lon).put(point.lat)) }
            val geometry = JSONObject().put("type", "LineString").put("coordinates", coords)
            val properties = JSONObject()
                .put("color", hex(route.color))
                .put("arrows", route.showArrows)
            features.put(JSONObject().put("type", "Feature").put("id", route.id).put("properties", properties).put("geometry", geometry))
        }
        return JSONObject().put("type", "FeatureCollection").put("features", features).toString()
    }

    /** Points spaced along each route, each carrying the local bearing in degrees (0 = north). */
    private fun arrowJson(routes: List<MapRoute>): String {
        val features = JSONArray()
        routes.forEach { route ->
            if (!route.showArrows || route.points.size < 2) return@forEach
            val pts = route.points
            val cumulative = DoubleArray(pts.size)
            var total = 0.0
            for (i in 1 until pts.size) {
                total += routeMeters(pts[i - 1], pts[i])
                cumulative[i] = total
            }
            if (total < 200.0) return@forEach
            // Keep a handful of evenly spaced arrows whatever the line length.
            val count = (total / 1100.0).roundToInt().coerceIn(3, 8)
            for (k in 1..count) {
                val target = total * k / (count + 1.0)
                var idx = cumulative.indexOfFirst { it >= target }
                if (idx < 1) idx = 1
                val segStart = cumulative[idx - 1]
                val segLen = (cumulative[idx] - segStart).coerceAtLeast(1e-6)
                val f = ((target - segStart) / segLen).coerceIn(0.0, 1.0)
                val a = pts[idx - 1]
                val b = pts[idx]
                val lat = a.lat + (b.lat - a.lat) * f
                val lon = a.lon + (b.lon - a.lon) * f
                val dLat = b.lat - a.lat
                val dLon = (b.lon - a.lon) * cos(Math.toRadians(lat))
                val bearing = (Math.toDegrees(atan2(dLon, dLat)) + 360.0) % 360.0
                val geometry = JSONObject()
                    .put("type", "Point")
                    .put("coordinates", JSONArray().put(lon).put(lat))
                val properties = JSONObject().put("bearing", bearing)
                features.put(JSONObject().put("type", "Feature").put("properties", properties).put("geometry", geometry))
            }
        }
        return JSONObject().put("type", "FeatureCollection").put("features", features).toString()
    }

    private fun routeMeters(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val h = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            cos(lat1) * cos(lat2) * kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
        return 6371000.0 * 2.0 * kotlin.math.asin(min(1.0, kotlin.math.sqrt(h)))
    }

    private fun stopsJson(stops: List<MapStopPoint>): String {
        val features = JSONArray()
        stops.forEach { stop ->
            val geometry = JSONObject()
                .put("type", "Point")
                .put("coordinates", JSONArray().put(stop.position.lon).put(stop.position.lat))
            val properties = JSONObject()
                .put("id", stop.id)
                .put("color", hex(stop.color))
                .put("selected", stop.selected)
            features.put(JSONObject().put("type", "Feature").put("properties", properties).put("geometry", geometry))
        }
        return JSONObject().put("type", "FeatureCollection").put("features", features).toString()
    }

    private fun vehiclesJson(vehicles: List<MapVehiclePoint>): String {
        val features = JSONArray()
        vehicles.forEach { vehicle ->
            val geometry = JSONObject()
                .put("type", "Point")
                .put("coordinates", JSONArray().put(vehicle.position.lon).put(vehicle.position.lat))
            val properties = JSONObject()
                .put("id", vehicle.id)
                .put("color", hex(vehicle.color))
                .put("labelColor", hex(vehicle.labelColor))
                .put("code", vehicle.code)
                .put("selected", vehicle.selected)
            features.put(JSONObject().put("type", "Feature").put("properties", properties).put("geometry", geometry))
        }
        return JSONObject().put("type", "FeatureCollection").put("features", features).toString()
    }

    private fun pinsJson(pins: List<MapPin>): String {
        val features = JSONArray()
        pins.forEach { pin ->
            val geometry = JSONObject()
                .put("type", "Point")
                .put("coordinates", JSONArray().put(pin.position.lon).put(pin.position.lat))
            val properties = JSONObject()
                .put("color", hex(pin.color))
                .put("label", pin.label)
            features.put(JSONObject().put("type", "Feature").put("properties", properties).put("geometry", geometry))
        }
        return JSONObject().put("type", "FeatureCollection").put("features", features).toString()
    }

    private fun userJson(position: LatLng?): String {
        if (position == null) return emptyFeatureCollection()
        val geometry = JSONObject()
            .put("type", "Point")
            .put("coordinates", JSONArray().put(position.lon).put(position.lat))
        val feature = JSONObject().put("type", "Feature").put("properties", JSONObject()).put("geometry", geometry)
        return JSONObject().put("type", "FeatureCollection").put("features", JSONArray().put(feature)).toString()
    }
}
