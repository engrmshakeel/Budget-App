package pk.shakeel.budget

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.DialogInterface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate

/** Small builder for add/edit dialogs. */
class Form(private val a: Activity, private val title: String) {
    private val root = a.vbox()
    /** Where the next field goes: [root], or the folded part after [more]. */
    private var into: LinearLayout = root
    private val getters = LinkedHashMap<String, () -> String>()
    private val setters = HashMap<String, (String) -> Unit>()
    private var updateSummary: () -> Unit = {}

    /** The current value of a field, also while it is folded away under "More". */
    fun value(key: String): String = getters[key]?.invoke() ?: ""

    /** Picks an option of a [choice] field from code. */
    fun select(key: String, value: String) { setters[key]?.invoke(value); updateSummary() }

    /** Calls [f] whenever the user types in the text field [key]. */
    fun onChange(key: String, f: (String) -> Unit): Form { listeners[key] = f; return this }
    private val listeners = HashMap<String, (String) -> Unit>()

    /**
     * Folds every field added after this one under a "More" box. The box shows [summary], which says what those fields
     * are set to, so the user can save without opening it.
     */
    fun more(summary: Form.() -> String): Form {
        val box = a.vbox()
        box.background = rounded(0xFFF3FAF8.toInt(), a.dpf(14f), a.dp(1), 0xFFCFE3DD.toInt())
        box.setPaddingRelative(a.dp(14), a.dp(10), a.dp(14), a.dp(10))
        val head = a.hbox()
        head.add(a.tv("More", 15f, Ui.PRIMARY, true), w = 0, weight = 1f)
        val arrow = a.tv("▾", 16f, Ui.PRIMARY, true)
        head.add(arrow, w = WRAP)
        box.add(head)
        val sum = a.tv("", 12.5f, Ui.MUTED)
        box.add(sum, t = 2)
        val hidden = a.vbox(); hidden.visibility = View.GONE
        updateSummary = { sum.text = summary() }
        box.setOnClickListener {
            val open = hidden.visibility == View.GONE
            hidden.visibility = if (open) View.VISIBLE else View.GONE
            sum.visibility = if (open) View.GONE else View.VISIBLE
            arrow.text = if (open) "▴" else "▾"
            updateSummary()
        }
        root.add(box, t = 16); root.add(hidden)
        into = hidden
        return this
    }

    /** Ends a summary with the note, or with the word "Note" while there is none. */
    fun noteHint() = " · " + value("note").ifEmpty { tr("Note") }

    /** A grid of ready-made icons to tap. "+" lets the user type any other emoji. */
    fun icon(key: String, value: String, choices: List<String>): Form {
        label("Choose an icon")
        var cur = value
        val grid = a.vbox()
        fun draw() {
            grid.removeAllViews()
            // an icon that isn't in the list (typed by the user) comes first
            val items = (if (cur.isEmpty() || cur in choices) choices else listOf(cur) + choices) + "+"
            for (group in items.chunked(6)) {
                val r = a.hbox()
                for (i in 0..5) {
                    val x = group.getOrNull(i)
                    if (x == null) { r.add(a.spacer(), w = 0, weight = 1f, l = 3, r = 3); continue }
                    val t = a.tv(x, 22f, if (x == "+") Ui.PRIMARY else Ui.TEXT)
                    t.gravity = Gravity.CENTER
                    t.background = if (x == cur) rounded(0xFFE0F1EC.toInt(), a.dpf(12f), a.dp(2), Ui.PRIMARY) else rounded(Ui.BG, a.dpf(12f))
                    t.contentDescription = if (x == "+") tr("Another emoji") else x
                    t.isSelected = x == cur
                    t.setOnClickListener { if (x == "+") typeIcon { cur = it; draw() } else { cur = x; draw() } }
                    r.add(t, w = 0, h = a.dp(44), weight = 1f, l = 3, r = 3)
                }
                grid.add(r, t = 6)
            }
        }
        draw()
        into.add(grid)
        getters[key] = { cur }
        return this
    }

    private fun typeIcon(done: (String) -> Unit) {
        Form(a, "Another emoji").text("e", "Emoji icon").show(saveLabel = "OK") { v ->
            val e = v["e"] ?: ""
            if (e.isEmpty()) return@show false
            done(e); true
        }
    }

    init { root.setPaddingRelative(a.dp(20), a.dp(8), a.dp(20), a.dp(4)) }

    private fun label(text: String) { into.add(a.tv(text, 12f, Ui.MUTED), t = 10) }

    fun text(key: String, label: String, value: String = "", number: Boolean = false, hint: String = ""): Form {
        label(label)
        val e = EditText(a)
        e.hint = tr(hint); e.textSize = 16f
        val type = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        e.inputType = type
        // accept a comma, a point and local digits whatever the language, or "4.5" would lose its point in Spanish
        if (number) { e.keyListener = DigitsKeyListener.getInstance("0123456789.,٫٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹०१२३४५६७८९০১২৩৪৫৬৭৮৯"); e.setRawInputType(type) }
        e.setText(Lang.plain(value))
        into.add(e)
        getters[key] = { e.text.toString().trim() }
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { listeners[key]?.invoke(value(key)); updateSummary() }
        })
        return this
    }

    fun pin(key: String, label: String): Form {
        label(label)
        val e = EditText(a)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        into.add(e)
        getters[key] = { e.text.toString().trim() }
        return this
    }

    fun date(key: String, label: String, value: String = LocalDate.now().toString(), optional: Boolean = false): Form {
        label(label)
        var cur = value
        val t = a.tv(if (cur.isEmpty()) "Not set" else Ui.nice(cur), 16f, Ui.TEXT)
        t.setPaddingRelative(a.dp(4), a.dp(12), a.dp(4), a.dp(12))
        t.background = a.getDrawable(android.R.drawable.edit_text)
        t.setOnClickListener {
            val d = Ui.parse(cur) ?: LocalDate.now()
            val dlg = DatePickerDialog(a, { _, y, m, day ->
                cur = LocalDate.of(y, m + 1, day).toString(); t.text = Ui.nice(cur)
            }, d.year, d.monthValue - 1, d.dayOfMonth)
            if (optional) dlg.setButton(DialogInterface.BUTTON_NEUTRAL, tr("Clear")) { _, _ -> cur = ""; t.text = tr("Not set") }
            dlg.show()
        }
        into.add(t)
        getters[key] = { cur }
        return this
    }

    /** options: value to label */
    fun choice(key: String, label: String, options: List<Pair<String, String>>, value: String = ""): Form {
        label(label)
        val sp = Spinner(a)
        val ad = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, options.map { tr(it.second) })
        sp.adapter = ad
        val idx = options.indexOfFirst { it.first == value }
        if (idx >= 0) sp.setSelection(idx)
        into.add(sp)
        setters[key] = { v -> options.indexOfFirst { it.first == v }.takeIf { it >= 0 }?.let { sp.setSelection(it) } }
        getters[key] = { options.getOrNull(sp.selectedItemPosition)?.first ?: "" }
        return this
    }

    /** Dropdown of [options] plus "Other" as the last item, which shows a text field. */
    fun choiceOther(key: String, label: String, options: List<String>, value: String): Form {
        label(label)
        val all = options + "Other"
        val sp = Spinner(a)
        sp.adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, all.map { tr(it) })
        val e = EditText(a)
        e.hint = tr("Type the description"); e.textSize = 16f
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val idx = options.indexOf(value)
        if (idx >= 0) sp.setSelection(idx)
        else if (value.isNotEmpty()) { sp.setSelection(all.size - 1); e.setText(value) }
        e.visibility = if (sp.selectedItemPosition == all.size - 1) android.view.View.VISIBLE else android.view.View.GONE
        sp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                e.visibility = if (pos == all.size - 1) android.view.View.VISIBLE else android.view.View.GONE
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        into.add(sp); into.add(e)
        getters[key] = { if (sp.selectedItemPosition == all.size - 1) e.text.toString().trim() else all[sp.selectedItemPosition] }
        return this
    }

    fun check(key: String, label: String, value: Boolean): Form {
        val c = CheckBox(a); c.text = tr(label); c.isChecked = value
        into.add(c, t = 8)
        getters[key] = { if (c.isChecked) "1" else "0" }
        return this
    }

    fun note(text: String): Form { into.add(a.tv(text, 12f, Ui.MUTED), t = 10); return this }

    /** The fields without a dialog, for a full-screen page. */
    fun view(): View { updateSummary(); return root }
    fun values(): Map<String, String> = getters.mapValues { it.value() }

    fun show(deleteLabel: String? = null, onDelete: (() -> Unit)? = null, saveLabel: String = "Save", onSave: (Map<String, String>) -> Boolean) {
        updateSummary()
        val sv = ScrollView(a); sv.addView(root)
        val b = AlertDialog.Builder(a).setTitle(tr(title)).setView(sv)
            .setPositiveButton(tr(saveLabel), null).setNegativeButton(tr("Cancel"), null)
        if (onDelete != null) b.setNeutralButton(tr(deleteLabel ?: "Delete"), null)
        val d = b.create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val vals = getters.mapValues { it.value() }
                if (onSave(vals)) d.dismiss()
            }
            if (onDelete != null) d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                confirm(a, "Delete this item?") { onDelete(); d.dismiss() }
            }
        }
        d.show()
    }

    companion object {
        /** Icons offered for expense buttons and categories. */
        val ICONS = listOf("☕", "🍛", "🍞", "🥛", "🍎", "🛒", "🛺", "🚌", "⛽", "🏍️", "📱", "📶",
            "💡", "🔥", "💧", "🏠", "💊", "🏫", "👕", "✂️", "🎁", "🤲", "📦")
        /** Icons offered for savings goals. */
        val GOAL_ICONS = listOf("🎯", "🏍️", "🚗", "🏠", "💻", "📱", "🕋", "✈️", "💍", "🎓", "👶", "🏥",
            "🛡️", "🛋️", "🐄", "🎁", "💰")

        /** "Date: Today · Paid with: Cash", leaving out empty values. */
        fun summary(vararg parts: Pair<String, String>): String =
            parts.filter { it.second.isNotEmpty() }.joinToString(" · ") { tr(it.first) + ": " + it.second }

        fun amount(a: Activity, v: String?): Double? {
            val x = v?.num()
            if (x == null || x < 0) { toast(a, "Please enter a valid amount"); return null }
            return x
        }
        fun required(a: Activity, v: String?, what: String): Boolean {
            if (v.isNullOrBlank()) { toast(a, tr("Please enter {0}", tr(what))); return false }
            return true
        }
    }
}

/**
 * Reads a typed number in any usual style: "1,500", "4.50", "4,50", "1.234,50" and local digits. With both signs, the last
 * one is the decimal sign. A single sign before three last digits separates thousands, as in "1.500" or "1,500".
 */
fun String.num(): Double? {
    val s = map { c -> val d = Character.digit(c, 10); if (d >= 0) '0' + d else if (c == '٫') '.' else c }.filter { !it.isWhitespace() }.joinToString("")
    val dot = s.lastIndexOf('.'); val comma = s.lastIndexOf(',')
    if (dot >= 0 && comma >= 0) {
        val decimal = if (dot > comma) '.' else ','
        return s.replace(if (decimal == '.') "," else ".", "").replace(decimal, '.').toDoubleOrNull()
    }
    val at = maxOf(dot, comma)
    if (at < 0) return s.toDoubleOrNull()
    val head = s.substring(0, at); val tail = s.length - at - 1
    val thousands = when {
        s.count { it == s[at] } > 1 -> true
        tail == 3 && head.trimStart('0').isNotEmpty() -> comma >= 0 || (Cur.digits < 3 && head.length <= 3)
        else -> comma >= 0 && tail !in 1..3
    }
    return (if (thousands) s.replace(s[at].toString(), "") else s.replace(',', '.')).toDoubleOrNull()
}

fun toast(a: Activity, msg: String) = Toast.makeText(a, tr(msg), Toast.LENGTH_SHORT).show()

fun confirm(a: Activity, msg: String, yes: () -> Unit) {
    AlertDialog.Builder(a).setMessage(tr(msg)).setPositiveButton(tr("Yes")) { _, _ -> yes() }.setNegativeButton(tr("No"), null).show()
}

fun TextView.clickable(f: () -> Unit): TextView { setOnClickListener { f() }; return this }
