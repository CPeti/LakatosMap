package com.pczumbel.navigator

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.Locale

/** [label] is in the language itself, so whoever needs it can read it. */
enum class Language(val code: String, val label: String) { ENGLISH("en", "English"), HUNGARIAN("hu", "Magyar") }

/**
 * The app's texts in the chosen language, from anywhere: screens, view models, error messages.
 *
 * Read when needed, never kept in a constant, as the language can change while the app runs; the
 * activity is recreated then, so nothing on screen has to watch for it.
 */
object Strings {

    private const val KEY = "language"
    private var resources: Resources? = null
    private val current = MutableStateFlow(Language.ENGLISH)
    val language: StateFlow<Language> = current

    /** For numbers and dates on screen. Anything another program reads needs Locale.ROOT. */
    var locale: Locale = Locale.ENGLISH
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun init(app: Context) {
        val system = Resources.getSystem().configuration.locales[0]
        val saved = prefs(app).getString(KEY, null)
        // Until one is chosen, the phone's language if the app has it.
        apply(app, Language.entries.firstOrNull { it.code == (saved ?: system.language) } ?: Language.ENGLISH)
    }

    fun choose(app: Context, language: Language) {
        prefs(app).edit().putString(KEY, language.code).apply()
        apply(app, language)
    }

    private fun apply(app: Context, language: Language) {
        // The phone's own variety where it is the same language: it decides how dates are written.
        val system = Resources.getSystem().configuration.locales[0]
        locale = if (system.language == language.code) system
        else if (language == Language.HUNGARIAN) Locale("hu", "HU") else Locale.UK
        resources = localised(app).resources
        current.value = language
    }

    /** [context] in the app's language, for what Android and Material draw themselves (the calendar). */
    fun localised(context: Context): Context = context.createConfigurationContext(
        // Zero means "not set"; the default of 1 would undo the phone's text size.
        Configuration().apply {
            fontScale = 0f
            setLocale(this@Strings.locale) // Configuration has a field of the same name.
        },
    )

    internal fun text(id: Int, args: Array<out Any>): String =
        // Without an app, in unit tests, there are no texts.
        resources?.let { if (args.isEmpty()) it.getString(id) else it.getString(id, *args) } ?: "#$id"

    internal fun counted(id: Int, count: Int, args: Array<out Any>): String =
        resources?.getQuantityString(id, count, count, *args) ?: "#$id"
}

fun str(@StringRes id: Int, vararg args: Any): String = Strings.text(id, args)

/** [count] picks the form and is the text's first argument. */
fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String = Strings.counted(id, count, args)

/** Why it failed, for the user. The system's own network messages are technical and always English. */
fun Throwable.reason(@StringRes otherwise: Int = R.string.unknown_error): String = when (this) {
    is UnknownHostException, is ConnectException, is NoRouteToHostException -> str(R.string.no_connection)
    is InterruptedIOException -> str(R.string.timed_out)
    else -> message ?: str(otherwise)
}

/** Always with decimal points, so they can be pasted into other apps. */
fun coordinates(lat: Double, lon: Double, decimals: Int = 6): String =
    "%.${decimals}f, %.${decimals}f".format(Locale.ROOT, lat, lon)
