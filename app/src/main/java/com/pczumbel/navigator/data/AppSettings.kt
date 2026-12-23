package com.pczumbel.navigator.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** App-wide switches, observable so a change on the More tab shows on the map immediately. */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    inner class Toggle(private val key: String, default: Boolean) {
        private val state = MutableStateFlow(prefs.getBoolean(key, default))
        val flow: StateFlow<Boolean> get() = state
        val value: Boolean get() = state.value
        fun set(on: Boolean) {
            state.value = on
            prefs.edit().putBoolean(key, on).apply()
        }
    }

    /** Orienteering events: the flag button, event mode and "Add to event". Off = none of it shows. */
    val competitionMode = Toggle("competition_mode", false)
    val offlineOnly = Toggle("offline_only", false)
    /** The caves of [ExpeditionCaves], everywhere caves are shown. */
    val expeditionCaves = Toggle("expedition_caves", false)
    val showCaveNames = Toggle("show_cave_names", false)
}
