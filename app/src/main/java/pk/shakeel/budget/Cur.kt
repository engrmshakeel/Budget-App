package pk.shakeel.budget

import android.app.AlertDialog
import android.content.Context
import android.telephony.TelephonyManager
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.Currency
import java.util.Locale

/**
 * The currency amounts are shown in. It is only a sign: changing it never converts amounts.
 * Names come from the phone (java.util.Currency), so they need no translation here.
 */
object Cur {
    /** Signs people know. A currency that isn't here shows its code, e.g. "CHF 20". */
    private val SIGNS = mapOf(
        "USD" to "$", "EUR" to "€", "GBP" to "£", "PKR" to "Rs", "INR" to "₹", "SAR" to "ر.س", "AED" to "د.إ", "BDT" to "৳",
        "TRY" to "₺", "IDR" to "Rp", "BRL" to "R$", "QAR" to "ر.ق", "KWD" to "د.ك", "OMR" to "ر.ع.", "BHD" to "د.ب", "EGP" to "ج.م",
        "JOD" to "د.أ", "IQD" to "د.ع", "LBP" to "ل.ل", "MAD" to "د.م.", "DZD" to "د.ج", "TND" to "د.ت", "LYD" to "د.ل", "YER" to "ر.ي",
        "SDG" to "ج.س", "SYP" to "ل.س", "AFN" to "؋", "MXN" to "MX$", "CAD" to "C$", "AUD" to "A$", "NZD" to "NZ$", "SGD" to "S$",
        "HKD" to "HK$", "TWD" to "NT$", "COP" to "COL$", "ARS" to "AR$", "CLP" to "CLP$", "PEN" to "S/", "JPY" to "¥", "CNY" to "CN¥",
        "KRW" to "₩", "MYR" to "RM", "THB" to "฿", "VND" to "₫", "PHP" to "₱", "LKR" to "LKR", "NPR" to "NPR", "NGN" to "₦",
        "GHS" to "GH₵", "KES" to "KSh", "ZAR" to "R", "TZS" to "TSh", "UGX" to "USh", "ILS" to "₪", "RUB" to "₽", "UAH" to "₴",
        "PLN" to "zł", "CZK" to "Kč", "SEK" to "SEK", "NOK" to "NOK", "DKK" to "DKK", "KZT" to "₸", "AZN" to "₼", "GEL" to "₾"
    )

    /** Shown first; any other currency is found by searching. */
    private val POPULAR = listOf("USD", "EUR", "GBP", "PKR", "INR", "SAR", "AED", "BDT", "TRY", "IDR", "BRL", "MXN")

    /** Currencies whose cents nobody uses day to day, besides those that have none officially. */
    private val WHOLE = setOf("PKR", "INR", "BDT", "IDR", "LKR", "NPR", "NGN", "IQD", "LBP", "YER", "SDG", "SYP", "AFN", "COP",
        "ARS", "TZS", "KES", "DZD", "KZT", "IRR", "MMK", "LAK", "RUB", "MNT", "UZS")

    /** Everyday prices (tea or coffee, meal, bus fare, fuel, mobile top-up) for the starter one-tap buttons. */
    private val PRICES = mapOf<String, List<Number>>(
        "PKR" to listOf(100, 350, 150, 500, 200), "INR" to listOf(15, 120, 30, 300, 200), "BDT" to listOf(15, 120, 30, 300, 100),
        "NPR" to listOf(30, 200, 30, 500, 100), "LKR" to listOf(100, 600, 100, 2000, 500),
        "USD" to listOf(4.5, 12, 2.75, 40, 15), "EUR" to listOf(1.6, 11.5, 1.5, 50, 10), "GBP" to listOf(3.5, 10, 2, 40, 10),
        "SAR" to listOf(8, 25, 4, 80, 30), "AED" to listOf(10, 30, 5, 100, 30), "QAR" to listOf(10, 25, 3, 80, 30),
        "TRY" to listOf(90, 250, 30, 1000, 200), "IDR" to listOf(15000, 25000, 5000, 50000, 50000), "BRL" to listOf(6, 30, 5, 100, 20),
        "MXN" to listOf(40, 120, 10, 400, 100), "CAD" to listOf(4, 16, 3.25, 60, 20), "AUD" to listOf(5, 18, 4, 60, 20),
        "MYR" to listOf(5, 12, 2, 50, 20), "EGP" to listOf(40, 150, 15, 400, 50), "MAD" to listOf(12, 50, 5, 200, 20)
    )
    private val SOUTH_ASIA = setOf("PKR", "INR", "BDT", "NPR", "LKR")

    @Volatile var code = "PKR"
        private set
    /** Decimals kept when an amount has them. */
    @Volatile var digits = 0
        private set
    val sign: String get() = signOf(code)
    /** For PDF and CSV files, which are in English and read left to right. */
    val fileSign: String get() = SIGNS[code]?.takeIf { !rtl(it) } ?: code
    /** Half the smallest amount shown: anything below it counts as zero. */
    val tiny: Double get() = 0.5 / Math.pow(10.0, digits.toDouble())

    private fun rtl(s: String) = s.any { it in '\u0600'..'\u06FF' }

    /** Arabic-script signs are used only in right-to-left languages; elsewhere they would jump around the number. */
    private fun signOf(c: String): String = SIGNS[c]?.takeIf { !rtl(it) || Lang.rtl } ?: c

    fun load(ctx: Context) = use(Db.get(ctx).setting("currency").ifEmpty { "PKR" })

    private fun use(c: String) {
        code = c
        digits = if (c in WHOLE) 0 else try { Currency.getInstance(c).defaultFractionDigits.coerceIn(0, 3) } catch (e: Exception) { 2 }
    }

    /** Smallest step for rounded suggestions, about the price of a meal. */
    val step: Double get() = when (code) { "PKR" -> 500.0; else -> PRICES[code]?.get(1)?.toDouble()?.let { p ->
        Math.pow(10.0, Math.floor(Math.log10(p))).coerceAtLeast(1.0) } ?: 1.0 }

    val walletName: String get() = if (code == "PKR") "JazzCash / Easypaisa" else "Mobile wallet"

    /** "$ 1,320" · "3,400 ر.س". [v] is not negative; [before] is "", "- " or "+ ". */
    fun format(v: Double, before: String = ""): String {
        val s = sign
        return if (rtl(s)) "\u2067\u2066$before${Ui.plain(v)}\u2069 $s\u2069" else Lang.ltr("$before$s ${Ui.plain(v)}")
    }

    /** Saves the user's choice. While the app is being set up, the starter one-tap buttons follow the currency. */
    fun set(db: Db, c: String, setup: Boolean = false) {
        db.setSetting("currency", c)
        use(c)
        if (setup) Quick.localizeStarters(db, c in SOUTH_ASIA, PRICES[c]?.map { it.toDouble() })
    }

    // ---------------- list and search ----------------
    private class Item(val code: String, val words: String)

    private fun name(c: String, l: Locale = Lang.locale): String =
        try { Currency.getInstance(c).getDisplayName(l).replaceFirstChar { it.uppercase(l) } } catch (e: Exception) { c }

    /** Every currency of a country, with the words it can be found by: country and currency names in English and the app's language. */
    private fun items(): List<Item> {
        val words = LinkedHashMap<String, StringBuilder>()
        for (cc in Locale.getISOCountries()) {
            val l = Locale("", cc)
            val c = try { Currency.getInstance(l)?.currencyCode } catch (e: Exception) { null } ?: continue
            words.getOrPut(c) { StringBuilder("$c ${SIGNS[c] ?: ""} ${name(c)} ${name(c, Locale.ENGLISH)}") }
                .append(' ').append(l.getDisplayCountry(Lang.locale)).append(' ').append(l.getDisplayCountry(Locale.ENGLISH))
        }
        return words.map { Item(it.key, it.value.toString().lowercase()) }
    }

    /** Currency of the country the phone is in, from the SIM card or else the phone's region. Needs no permission. */
    fun guess(ctx: Context): String {
        val sim = try { (ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager)?.simCountryIso } catch (e: Exception) { null }
        for (cc in listOf(sim, ctx.applicationContext.resources.configuration.locales[0].country)) {
            if (cc.isNullOrEmpty()) continue
            try { Currency.getInstance(Locale("", cc.uppercase(Locale.ROOT)))?.let { return it.currencyCode } } catch (e: Exception) { }
        }
        return "USD"
    }

    /** Search box and list. [picked] is called with a code on every tap. */
    fun picker(a: MainActivity, current: String, rowColor: Int, picked: (String) -> Unit): LinearLayout {
        val box = a.vbox()
        val search = EditText(a)
        search.hint = "🔍 " + tr("Search country or currency"); search.textSize = 15f
        search.inputType = InputType.TYPE_CLASS_TEXT
        search.background = rounded(rowColor, a.dpf(14f))
        search.setPaddingRelative(a.dp(14), a.dp(10), a.dp(14), a.dp(10))
        if (Lang.rtl) search.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        box.add(search)
        val list = a.vbox()
        val sv = ScrollView(a); sv.addView(list)
        box.add(sv, h = 0, weight = 1f, t = 8)
        val all by lazy { items() }
        var cur = current
        fun draw() {
            list.removeAllViews()
            val q = search.text.toString().trim().lowercase()
            val codes = if (q.isEmpty()) (listOf(current) + POPULAR).distinct() else all.filter { it.words.contains(q) }.map { it.code }.take(40)
            for (c in codes) list.add(choiceRow(a, signOf(c), name(c), c, c == cur, rowColor) { cur = c; picked(c); draw() }, b = 7)
            if (codes.isEmpty()) list.add(a.emptyNote("No currency found"))
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = draw()
        })
        draw()
        return box
    }

    private fun choiceRow(a: MainActivity, sign: String, name: String, code: String, on: Boolean, color: Int, tap: () -> Unit): View {
        val r = a.hbox()
        r.background = Lang.choiceBack(a, on, color)
        r.setPaddingRelative(a.dp(12), a.dp(8), a.dp(14), a.dp(8))
        val s = a.tv(sign, if (sign.length > 3) 12f else 16f, Ui.DARK, true)
        s.gravity = Gravity.CENTER; s.background = rounded(0xFFE0F1EC.toInt(), a.dpf(10f))
        r.add(s, w = a.dp(46), h = a.dp(36), r = 12)
        r.add(a.tv(name, 14.5f, Ui.TEXT, true), w = 0, weight = 1f)
        if (sign != code) r.add(a.tv(code, 12f, Ui.MUTED), w = WRAP, l = 6)
        r.add(Lang.dot(a, on), w = a.dp(20), h = a.dp(20), l = 10)
        r.isSelected = on
        r.setOnClickListener { tap() }
        return r
    }

    /** More → Currency. */
    fun choose(a: MainActivity) {
        var pick = code
        val box = a.vbox()
        box.setPaddingRelative(a.dp(16), a.dp(12), a.dp(16), 0)
        val note = a.tv("", 12.5f, 0xFF7A4F0D.toInt())
        fun explain() {
            val old = code
            val before = format(500.0)
            use(pick); val after = format(500.0); use(old)
            note.text = tr("Only the sign changes. Your amounts stay the same.") + (if (pick == old) "" else "\n" + tr("{0} will show as {1}", before, after))
        }
        box.add(picker(a, code, Ui.BG) { pick = it; explain() }, h = a.dp(330))
        note.background = rounded(0xFFFDF2E1.toInt(), a.dpf(12f))
        note.setPaddingRelative(a.dp(12), a.dp(8), a.dp(12), a.dp(8))
        explain()
        box.add(note, t = 6)
        AlertDialog.Builder(a).setTitle(tr("Currency")).setView(box)
            .setPositiveButton(tr("Save")) { _, _ -> if (pick != code) { set(a.db, pick); a.refresh() } }
            .setNegativeButton(tr("Cancel"), null).show()
    }
}
