package com.pczumbel.navigator

import android.content.Context
import com.pczumbel.navigator.data.AppSettings
import com.pczumbel.navigator.data.CaveRepository
import com.pczumbel.navigator.data.EventRepository
import com.pczumbel.navigator.data.LayerPreferences
import com.pczumbel.navigator.tiles.TilePackRepository

/** The app's single instances, created once by [NavigatorApp]. Plain manual DI. */
class AppContainer(context: Context) {
    val settings = AppSettings(context)
    val layerPrefs = LayerPreferences(context)
    val caves by lazy { CaveRepository(context) }
    val events by lazy { EventRepository(context) }
    val tilePacks by lazy { TilePackRepository(context) }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as NavigatorApp).container
