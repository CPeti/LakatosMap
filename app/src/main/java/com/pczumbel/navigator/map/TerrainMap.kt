package com.pczumbel.navigator.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.drawable.toBitmap
import com.pczumbel.navigator.R
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.TileStore
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.TileSystem
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.log2

/** The 2D map's zoom for a ground resolution at the equator; the other way is [metresPerPixel]. */
fun zoomForMetresPerPixel(metres: Double): Double =
    log2(2 * Math.PI * 6378137.0 / (metres * TileSystem.getTileSize()))

/** Something with a place, an icon (see [TerrainMap.drawIcon]) and perhaps a name to show. */
class TerrainPoint(val id: String, val lat: Double, val lon: Double, val icon: String, val name: String? = null)

/**
 * The 3D map: MapLibre GL (assets/terrain) in a WebView, since osmdroid is flat only.
 *
 * The page lives at a made-up address and everything it asks for is answered here; anything
 * else is refused, so it can't reach the network and never sees the Mapy.com key.
 */
@SuppressLint("SetJavaScriptEnabled")
class TerrainMap(context: Context, camera: CameraState, orientation: Float, private val listener: Listener) {

    /** All on the main thread. */
    interface Listener {
        /** The first view is drawn. */
        fun onShown()
        fun onMoved(camera: CameraState)
        /** Degrees as osmdroid counts them. */
        fun onRotated(orientation: Float, byHand: Boolean)
        fun onDragged()
        fun onTapped(id: String)
        fun onFailed(reason: String)
    }

    private val assets = context.applicationContext.assets
    private val density = context.resources.displayMetrics.density
    // Its own factory: icons are drawn on WebView's threads.
    private val icons = CaveIconFactory(context.applicationContext)
    private val data = ConcurrentHashMap<String, ByteArray>()
    private var version = 0
    private var ready = false
    private var destroyed = false
    private val waiting = mutableListOf<String>()

    @Volatile
    private var offlineOnly = false

    val view = WebView(context).apply {
        // Without a full-size layout the page sees every percentage height as zero.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        webViewClient = Client()
        addJavascriptInterface(Bridge(), "App")
    }

    init {
        call(
            "start",
            JSONObject().put("lat", camera.lat).put("lon", camera.lon)
                .put("mpp", metresPerPixel(0.0, camera.zoom)).put("bearing", -orientation.toDouble()),
        )
        view.loadUrl("$ORIGIN/index.html")
    }

    // ---- to the page -----------------------------------------------------------------------

    fun setLayers(base: LayerSource, overlays: List<LayerSource>, offlineOnly: Boolean, mapyKey: String) {
        this.offlineOnly = offlineOnly
        val list = JSONArray()
        (listOf(base) + overlays).forEach {
            list.put(
                JSONObject().put("id", it.id)
                    .put("min", it.tileSource.minimumZoomLevel).put("max", it.tileSource.maximumZoomLevel),
            )
        }
        // A new address after a change of key or connection, so tiles that failed are asked for again.
        call("layers", JSONObject().put("list", list).put("version", (mapyKey to offlineOnly).hashCode()))
    }

    /** [layer] is one of caves, points, selected, pins. */
    fun setPoints(layer: String, points: List<TerrainPoint>) {
        val features = JSONArray()
        points.forEach { p ->
            features.put(
                feature("Point", JSONArray().put(p.lon).put(p.lat)).put(
                    "properties",
                    JSONObject().put("id", p.id).put("icon", p.icon).put("name", p.name ?: ""),
                ),
            )
        }
        setData(layer, features)
    }

    fun setRoute(points: List<Pair<Double, Double>>) {
        val coordinates = JSONArray()
        points.forEach { (lat, lon) -> coordinates.put(JSONArray().put(lon).put(lat)) }
        val features = JSONArray()
        if (points.size > 1) features.put(feature("LineString", coordinates).put("properties", JSONObject()))
        setData("route", features)
    }

    private fun feature(type: String, coordinates: JSONArray) = JSONObject().put("type", "Feature")
        .put("geometry", JSONObject().put("type", type).put("coordinates", coordinates))

    private fun setData(id: String, features: JSONArray) {
        data[id] = JSONObject().put("type", "FeatureCollection").put("features", features).toString().toByteArray()
        call("data", JSONObject().put("id", id).put("version", ++version))
    }

    fun setPosition(lat: Double, lon: Double, heading: Float?) =
        call("me", JSONObject().put("lat", lat).put("lon", lon).putOpt("heading", heading?.toDouble()))

    fun move(lat: Double, lon: Double, minZoom: Double?) = call(
        "move",
        JSONObject().put("lat", lat).put("lon", lon).putOpt("minMpp", minZoom?.let { metresPerPixel(0.0, it) }),
    )

    fun frame(box: BoundingBox) = call(
        "frame",
        JSONObject().put("west", box.lonWest).put("south", box.latSouth).put("east", box.lonEast).put("north", box.latNorth),
    )

    fun follow(lat: Double, lon: Double, bearing: Float?) =
        call("follow", JSONObject().put("lat", lat).put("lon", lon).putOpt("bearing", bearing?.toDouble()))

    fun setOrientation(orientation: Float) = call("bearing", -orientation)

    /** Back to looking straight down, for handing over to the 2D map. */
    fun flatten() = call("flatten", 0)

    fun destroy() {
        destroyed = true
        view.destroy()
    }

    private fun call(name: String, argument: Any) {
        if (destroyed) return
        val script = "N.call('$name', $argument)"
        if (ready) view.evaluateJavascript(script, null) else waiting += script
    }

    // ---- from the page ---------------------------------------------------------------------

    private fun onMain(action: () -> Unit) {
        view.post { if (!destroyed) action() }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun ready() = onMain {
            ready = true
            waiting.forEach { view.evaluateJavascript(it, null) }
            waiting.clear()
        }

        @JavascriptInterface
        fun shown() = onMain { listener.onShown() }

        @JavascriptInterface
        fun moved(lat: Double, lon: Double, mpp: Double) =
            onMain { listener.onMoved(CameraState(lat, lon, zoomForMetresPerPixel(mpp))) }

        @JavascriptInterface
        fun rotated(bearing: Double, byHand: Boolean) = onMain { listener.onRotated(-bearing.toFloat(), byHand) }

        @JavascriptInterface
        fun dragged() = onMain { listener.onDragged() }

        @JavascriptInterface
        fun tapped(id: String) = onMain { listener.onTapped(id) }

        @JavascriptInterface
        fun failed(reason: String) {
            // Technical and in English, so for the log only.
            Log.w("TerrainMap", reason)
            onMain { listener.onFailed(str(R.string.terrain_stopped)) }
        }
    }

    // ---- what the page asks for ------------------------------------------------------------

    private inner class Client : WebViewClient() {

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url
            val path = url.pathSegments
            val found = if (url.scheme + "://" + url.host != ORIGIN) null else runCatching {
                when (path.firstOrNull()) {
                    "tiles" -> tile(path[1], path[2].toInt(), path[3].toInt(), path[4].toInt())?.let { "image/png" to it }
                    "icon" -> drawIcon(path[1])?.let { "image/png" to it }
                    "data" -> data[path[1]]?.let { "application/json" to it }
                    else -> path.single().let { file ->
                        val type = when (file.substringAfterLast('.')) {
                            "html" -> "text/html"
                            "css" -> "text/css"
                            else -> "text/javascript"
                        }
                        type to assets.open("terrain/$file").use { it.readBytes() }
                    }
                }
            }.getOrNull()
            return if (found == null) {
                WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArray(0).inputStream())
            } else {
                WebResourceResponse(found.first, "utf-8", 200, str(R.string.ok), mapOf("Cache-Control" to "no-store"), found.second.inputStream())
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onGone()
            return true
        }
    }

    // Not through onMain's view.post: the view is dead, but it is already the main thread.
    private fun onGone() {
        if (!destroyed) listener.onFailed(str(R.string.terrain_stopped))
    }

    private fun tile(id: String, z: Int, x: Int, y: Int): ByteArray? {
        val layer = if (id == MapLayers.TERRAIN.id) MapLayers.TERRAIN
        else (MapLayers.bases + MapLayers.overlays).firstOrNull { it.id == id } ?: return null
        val commercial = layer === MapLayers.TERRAIN || id == MapLayers.MAPY_OUTDOOR.id
        return TileStore.tile(layer.tileSource, z, x, y, offlineOnly, busyServer = !commercial)
    }

    @Synchronized
    private fun drawIcon(id: String): ByteArray? {
        val part = id.split('|')
        val bitmap = when (part[0]) {
            "cave" -> icons.icon(null, selected = part[1] == "selected", visited = part[1] == "visited").drawable.toBitmap()
            "cluster" -> icons.cluster(part[1].toInt()).toBitmap()
            "pin" -> icons.waypoint(part[1]).toBitmap()
            "event" -> icons.eventPoint(part[1].toBoolean(), part[2].toBoolean(), part[3].toBoolean()).toBitmap()
            "dot" -> dot()
            "beam" -> beam()
            else -> return null
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun Drawable.toBitmap() = toBitmap(intrinsicWidth, intrinsicHeight)

    // The same dot and beam as HeadingLocationOverlay draws.
    private fun dot() = square(24f) { canvas, c ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawCircle(c, c + density, 11f * density, paint.apply { color = Color.parseColor("#40000000") })
        canvas.drawCircle(c, c, 11f * density, paint.apply { color = Color.WHITE })
        canvas.drawCircle(c, c, 8f * density, paint.apply { color = Color.parseColor("#1A73E8") })
    }

    private fun beam() = square(116f) { canvas, c ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(
            c, c, c, intArrayOf(Color.parseColor("#E61A73E8"), Color.parseColor("#001A73E8")),
            floatArrayOf(0.15f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawArc(0f, 0f, c * 2, c * 2, -122f, 64f, true, paint)
    }

    private fun square(sizeDp: Float, draw: (Canvas, Float) -> Unit): Bitmap {
        val size = (sizeDp * density).toInt()
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), size / 2f) }
    }

    private companion object {
        const val ORIGIN = "https://terrain.invalid"
    }
}
