package pk.shakeel.budget

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.Locale

/**
 * App language. English texts are the keys. Urdu lives in Urdu.kt, the others in assets/lang/<code>.txt (see [read]).
 * New users pick one when they first open the app; until then the phone's language is used.
 * Data is stored in English where the app depends on it (built-in categories, statuses) and only shown translated.
 */
object Lang {
    class L(val code: String, val name: String, val english: String, val locale: Locale)
    val ALL = listOf(
        L("en", "English", "English", Locale.ENGLISH), L("ur", "اردو", "Urdu", Locale("ur", "PK")),
        L("hi", "हिन्दी", "Hindi", Locale("hi", "IN")), L("ar", "العربية", "Arabic", Locale("ar")),
        L("es", "Español", "Spanish", Locale("es")), L("fr", "Français", "French", Locale.FRENCH),
        L("pt", "Português", "Portuguese", Locale("pt", "BR")), L("id", "Indonesia", "Indonesian", Locale("id")),
        L("tr", "Türkçe", "Turkish", Locale("tr")), L("bn", "বাংলা", "Bengali", Locale("bn", "BD"))
    )

    @Volatile var code = "en"
        private set
    @Volatile var texts: Map<String, String> = emptyMap()
        private set
    val rtl get() = code == "ur" || code == "ar"
    val current get() = ALL.first { it.code == code }
    val locale: Locale get() = current.locale

    fun load(ctx: Context) {
        val db = Db.get(ctx)
        val saved = db.setting("lang")
        val phone = ctx.resources.configuration.locales[0].language.let { if (it == "in") "id" else it }
        val c = when {
            ALL.any { it.code == saved } -> saved
            // people who used the app before it had these languages keep what they had
            db.setting("setup_done").isNotEmpty() -> if (phone == "ur") "ur" else "en"
            ALL.any { it.code == phone } -> phone
            else -> "en"
        }
        if (c != code || (c != "en" && texts.isEmpty())) {
            texts = when (c) { "en" -> emptyMap(); "ur" -> URDU; else -> read(ctx, c) }
            code = c
        }
        Cur.load(ctx)
    }

    /** One text per line: English, a tab, the translation. A line break inside a text is written as \n. */
    fun read(ctx: Context, c: String): Map<String, String> = try {
        ctx.assets.open("lang/$c.txt").bufferedReader().useLines { lines ->
            lines.filter { '\t' in it }.associate { it.replace("\\n", "\n").split('\t').let { p -> p[0] to p[1] } }
        }
    } catch (e: Exception) { emptyMap() }

    /** Context in the app's language, so system dialogs and the layout direction follow it. */
    fun wrap(base: Context): Context {
        load(base)
        val c = Configuration(base.resources.configuration)
        c.setLocale(locale); c.setLayoutDirection(locale)
        return base.createConfigurationContext(c)
    }

    fun set(a: MainActivity, c: String) {
        a.db.setSetting("lang", c)
        if (c != code) a.recreate()
    }

    fun choose(a: MainActivity) {
        val sv = ScrollView(a)
        val d = AlertDialog.Builder(a).setTitle(title()).setView(sv).setNegativeButton(tr("Cancel"), null).create()
        val g = grid(a, Ui.BG) { d.dismiss(); set(a, it) }
        g.setPaddingRelative(a.dp(14), a.dp(12), a.dp(14), 0)
        sv.addView(g)
        d.show()
    }

    /** "Language", also in English so it can be found again after a wrong choice. */
    fun title() = if (code == "en") "Language" else tr("Language") + " / Language"

    /** All languages, two in a row, each in its own script. */
    fun grid(a: MainActivity, color: Int, picked: (String) -> Unit): LinearLayout {
        val box = a.vbox()
        for (pair in ALL.chunked(2)) {
            val r = a.hbox()
            pair.forEachIndexed { i, l ->
                val on = l.code == code
                val c = a.hbox()
                c.background = choiceBack(a, on, color)
                c.setPaddingRelative(a.dp(12), a.dp(9), a.dp(12), a.dp(9))
                val t = a.vbox()
                // every name starts on the same side as the English one under it, whatever its script
                t.add(a.tv(l.name, 16f, Ui.TEXT, true).ellipsize1().also { it.textAlignment = View.TEXT_ALIGNMENT_VIEW_START; it.gravity = Gravity.START })
                t.add(a.tv(l.english, 12f, Ui.MUTED).also { it.text = l.english }.ellipsize1())
                c.add(t, w = 0, weight = 1f)
                c.add(dot(a, on), w = a.dp(20), h = a.dp(20), l = 6)
                c.isSelected = on
                c.setOnClickListener { picked(l.code) }
                r.add(c, w = 0, weight = 1f, l = if (i > 0) 4 else 0, r = if (i == 0) 4 else 0)
            }
            box.add(r, b = 8)
        }
        return box
    }

    fun choiceBack(a: Context, on: Boolean, color: Int) =
        if (on) rounded(0xFFEEF8F5.toInt(), a.dpf(14f), a.dp(2), Ui.PRIMARY) else rounded(color, a.dpf(14f))

    fun dot(a: Context, on: Boolean): View = View(a).also {
        it.background = rounded(if (on) Color.WHITE else Color.TRANSPARENT, a.dpf(10f), a.dp(if (on) 6 else 2), if (on) Ui.PRIMARY else 0xFF9CA3AF.toInt())
    }

    /** Keeps an amount or number reading left to right inside right-to-left text. */
    fun ltr(s: String) = if (rtl) "\u2066$s\u2069" else s

    /** Removes the invisible direction marks, for text that is saved or edited. */
    fun plain(s: String) = s.replace(Regex("[\u200F\u2066-\u2069]"), "")
}

/**
 * Translates a text; {0}, {1}… are replaced with [args]. Texts without a translation are returned unchanged.
 * English builds plurals from an "s" or "ies" argument; a translation writes both forms as "one||many" instead.
 * "Rs" in the label of an amount field becomes the user's currency sign.
 */
fun tr(en: String, vararg args: Any?): String {
    val found = Lang.texts[en]
    var s = found ?: en
    if ("||" in s) s = s.split("||").let { if (args.any { x -> x == "s" || x == "ies" }) it[1] else it[0] }
    if (Cur.code != "PKR" && ("(Rs" in en || ", Rs)" in en)) s = s.replace(Regex("\\bRs\\b"), Regex.escapeReplacement(Cur.sign))
    if (args.isNotEmpty()) s = Regex("\\{(\\d)\\}").replace(s) { m ->
        val v = args[m.groupValues[1].toInt()].toString()
        // names and amounts in Latin letters keep their own order inside right-to-left text
        if (Lang.rtl && v.firstOrNull() !in '\u2066'..'\u2067' && v.any(::latin)) Lang.ltr(v) else v
    }
    // a right-to-left sentence that starts with a Latin word (PDF, a name) still reads right to left
    return if (Lang.rtl && found != null && s.firstOrNull { it.isLetter() }?.let(::latin) == true) "\u200F$s" else s
}

private operator fun CharRange.contains(c: Char?): Boolean = c != null && c >= first && c <= last

private fun latin(c: Char) = c in 'A'..'Z' || c in 'a'..'z'
