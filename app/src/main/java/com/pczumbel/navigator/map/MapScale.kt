package com.pczumbel.navigator.map

import androidx.annotation.StringRes
import com.pczumbel.navigator.R
import com.pczumbel.navigator.Strings
import com.pczumbel.navigator.str
import org.osmdroid.util.TileSystem
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

enum class ScaleMode(@StringRes private val labelRes: Int) {
    OFF(R.string.scale_off), RULER(R.string.scale_ruler), RINGS(R.string.scale_rings);

    val label: String get() = str(labelRes)
}

/** What one screen pixel covers. Follows the base layer's tile scale, which osmdroid keeps globally. */
fun metresPerPixel(lat: Double, zoom: Double): Double = TileSystem.GroundResolution(lat, zoom)

/** 1, 2 or 5 times a power of ten: the longest such distance within [metres]. */
fun roundDistanceWithin(metres: Double): Double {
    val power = 10.0.pow(floor(log10(metres.coerceAtLeast(1.0))))
    return power * listOf(5, 2, 1).first { it * power <= metres.coerceAtLeast(1.0) }
}

/** The shortest such distance that is at least [metres]. */
fun roundDistanceFrom(metres: Double): Double {
    val within = roundDistanceWithin(metres)
    // A little past the next step (at most 2.5 times) and rounded down again.
    return if (within >= metres) within else roundDistanceWithin(within * 2.5)
}

/** "200 m", "5 km": round distances need no decimals. */
fun roundDistanceLabel(metres: Double): String =
    if (metres >= 1000) "%.0f km".format(Strings.locale, metres / 1000) else "%.0f m".format(Strings.locale, metres)
