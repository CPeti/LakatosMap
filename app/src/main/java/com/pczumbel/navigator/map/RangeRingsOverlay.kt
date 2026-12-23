package com.pczumbel.navigator.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Typeface
import com.pczumbel.navigator.Strings
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.Projection
import org.osmdroid.views.overlay.Overlay
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/** Rings a round distance apart on the screen at this zoom; at least this far, so they stay readable. */
private const val MIN_GAP_DP = 64

fun ringSpacing(metresPerPixel: Double, density: Float): Double =
    roundDistanceFrom(MIN_GAP_DP * density * metresPerPixel)

/** Circles of equal distance round the user's position, labelled like contours. */
class RangeRingsOverlay(context: Context, private val position: () -> GeoPoint?) : Overlay() {

    private val density = context.resources.displayMetrics.density

    // Forest on a pale edge, like the cave markers: readable on every base map, satellite included.
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Color.parseColor("#1B4332")
    }
    private val edge = Paint(line).apply {
        strokeWidth = 4f * density
        color = Color.parseColor("#99FFFFFF")
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * density
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = Color.parseColor("#1B4332")
    }
    private val textEdge = Paint(text).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
    private val onMap = Point()
    private val onScreen = Point()

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val at = position() ?: return
        val projection = map.projection
        projection.toPixels(at, onMap)
        projection.rotateAndScalePoint(onMap.x, onMap.y, onScreen)

        val metresPerPixel = metresPerPixel(at.latitude, projection.zoomLevel)
        val spacing = ringSpacing(metresPerPixel, density)
        val gap = (spacing / metresPerPixel).toFloat()
        val w = map.width.toFloat()
        val h = map.height.toFloat()
        val sx = onScreen.x.toFloat()
        val sy = onScreen.y.toFloat()

        // Only the rings that cross the screen. With the position far outside it they would be
        // near-straight lines that say nothing, so past MAX_RING there are none.
        val nearest = hypot(maxOf(-sx, 0f, sx - w), maxOf(-sy, 0f, sy - h))
        val farthest = hypot(maxOf(sx, w - sx), maxOf(sy, h - sy))
        val first = ceil(nearest / gap).toInt().coerceAtLeast(1)
        val last = floor(farthest / gap).toInt().coerceAtMost(MAX_RING)

        val x = onMap.x.toFloat()
        val y = onMap.y.toFloat()
        for (i in first..last) {
            canvas.drawCircle(x, y, i * gap, edge)
            canvas.drawCircle(x, y, i * gap, line)
        }

        // The canvas turns with the map; turned back, the labels stay upright.
        canvas.save()
        canvas.rotate(-map.mapOrientation, x, y)
        val baseline = -(text.ascent() + text.descent()) / 2
        val margin = 24 * density
        for (i in first..last) {
            val r = i * gap
            // Straight up if that is in view, else whichever side is.
            val (dx, dy) = SIDES.firstOrNull { (dx, dy) ->
                sx + dx * r in margin..w - margin && sy + dy * r in margin + TOP_BAR_DP * density..h - margin
            } ?: continue
            val label = roundDistanceLabelOf(i * spacing)
            canvas.drawText(label, x + dx * r, y + dy * r + baseline, textEdge)
            canvas.drawText(label, x + dx * r, y + dy * r + baseline, text)
        }
        canvas.restore()
    }

    /** Multiples of a round distance may need a decimal: 1.5 km. */
    private fun roundDistanceLabelOf(metres: Double) =
        if (metres >= 1000 && metres % 1000 != 0.0) "%.1f km".format(Strings.locale, metres / 1000) else roundDistanceLabel(metres)

    private companion object {
        const val MAX_RING = 30
        const val TOP_BAR_DP = 110
        val SIDES = listOf(0 to -1, 0 to 1, -1 to 0, 1 to 0)
    }
}
