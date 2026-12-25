package pk.shakeel.budget

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * App language: English or Urdu. English texts are the keys; Urdu texts live in Urdu.kt.
 * Until the user picks one (More → Language), a phone set to Urdu gets Urdu and any other phone gets English.
 * Data is stored in English where the app depends on it (built-in categories, statuses) and only shown in Urdu.
 */
object Lang {
    @Volatile var urdu = false
        private set
    val locale: Locale get() = if (urdu) Locale("ur", "PK") else Locale.ENGLISH
    val UR get() = URDU

    fun load(ctx: Context) {
        urdu = when (Db.get(ctx).setting("lang")) {
            "ur" -> true
            "en" -> false
            else -> ctx.resources.configuration.locales[0].language == "ur"
        }
    }

    /** Context in the app's language, so system dialogs and the layout direction follow it. */
    fun wrap(base: Context): Context {
        load(base)
        val c = Configuration(base.resources.configuration)
        c.setLocale(locale); c.setLayoutDirection(locale)
        return base.createConfigurationContext(c)
    }

    fun choose(a: MainActivity) {
        AlertDialog.Builder(a).setTitle("Language / زبان")
            .setSingleChoiceItems(arrayOf("English", "اردو"), if (urdu) 1 else 0) { d, w ->
                d.dismiss()
                if ((w == 1) != urdu) { a.db.setSetting("lang", if (w == 1) "ur" else "en"); a.recreate() }
            }.setNegativeButton(tr("Cancel"), null).show()
    }

    /** Keeps an amount or number reading left to right inside Urdu text. */
    fun ltr(s: String) = if (urdu) "\u2066$s\u2069" else s

    /** Removes the invisible direction marks, for text that is saved or edited. */
    fun plain(s: String) = s.replace(Regex("[\u200F\u2066-\u2069]"), "")
}

/** Translates a text; {0}, {1}… are replaced with [args]. Texts without a translation are returned unchanged. */
fun tr(en: String, vararg args: Any?): String {
    val urdu = if (Lang.urdu) URDU[en] else null
    var s = urdu ?: en
    if (args.isNotEmpty()) s = Regex("\\{(\\d)\\}").replace(s) { m ->
        val v = args[m.groupValues[1].toInt()].toString()
        // names and amounts in Latin letters keep their own order inside Urdu text
        if (Lang.urdu && !v.startsWith("\u2066") && v.any(::latin)) Lang.ltr(v) else v
    }
    // an Urdu sentence that starts with a Latin word (PDF, a name) still reads right to left
    return if (urdu != null && s.firstOrNull { it.isLetter() }?.let(::latin) == true) "\u200F$s" else s
}

private fun latin(c: Char) = c in 'A'..'Z' || c in 'a'..'z'
