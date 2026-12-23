package com.pczumbel.navigator

import android.content.Context
import com.pczumbel.navigator.data.AppSettings
import com.pczumbel.navigator.data.CaveCatalogue
import com.pczumbel.navigator.data.CaveRegister
import com.pczumbel.navigator.data.CaveRepository
import com.pczumbel.navigator.data.EventRepository
import com.pczumbel.navigator.data.ExpeditionCaves
import com.pczumbel.navigator.data.LayerPreferences
import com.pczumbel.navigator.data.LogbookRepository
import com.pczumbel.navigator.tiles.TilePackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The app's single instances, created once by [NavigatorApp]. Plain manual DI. */
class AppContainer(context: Context) {
    /** For work and shared state that outlives any one screen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = AppSettings(context)
    val layerPrefs = LayerPreferences(context)
    val expedition by lazy { ExpeditionCaves(context.applicationContext, settings.expeditionCaves.flow, scope) }
    val caves by lazy { CaveRepository(context, expedition) }
    val events by lazy { EventRepository(context) }
    val register by lazy { CaveRegister(context) }
    val logbook by lazy { LogbookRepository(context.applicationContext) }
    val catalogue by lazy { CaveCatalogue(register, caves, logbook, scope) }
    val tilePacks by lazy { TilePackRepository(context) }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as NavigatorApp).container
