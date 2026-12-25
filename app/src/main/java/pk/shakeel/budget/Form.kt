package pk.shakeel.budget

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.DialogInterface
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate

/** Small builder for add/edit dialogs. */
class Form(private val a: Activity, private val title: String) {
    private val root = a.vbox()
    private val getters = LinkedHashMap<String, () -> String>()

    init { root.setPaddingRelative(a.dp(20), a.dp(8), a.dp(20), a.dp(4)) }

    private fun label(text: String) { root.add(a.tv(text, 12f, Ui.MUTED), t = 10) }

    fun text(key: String, label: String, value: String = "", number: Boolean = false, hint: String = ""): Form {
        label(label)
        val e = EditText(a)
        e.setText(Lang.plain(value)); e.hint = tr(hint); e.textSize = 16f
        e.inputType = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        root.add(e)
        getters[key] = { e.text.toString().trim() }
        return this
    }

    fun pin(key: String, label: String): Form {
        label(label)
        val e = EditText(a)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        root.add(e)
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
        root.add(t)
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
        root.add(sp)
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
        root.add(sp); root.add(e)
        getters[key] = { if (sp.selectedItemPosition == all.size - 1) e.text.toString().trim() else all[sp.selectedItemPosition] }
        return this
    }

    fun check(key: String, label: String, value: Boolean): Form {
        val c = CheckBox(a); c.text = tr(label); c.isChecked = value
        root.add(c, t = 8)
        getters[key] = { if (c.isChecked) "1" else "0" }
        return this
    }

    fun note(text: String): Form { root.add(a.tv(text, 12f, Ui.MUTED), t = 10); return this }

    fun show(deleteLabel: String? = null, onDelete: (() -> Unit)? = null, saveLabel: String = "Save", onSave: (Map<String, String>) -> Boolean) {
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
        fun amount(a: Activity, v: String?): Double? {
            val x = v?.replace(",", "")?.toDoubleOrNull()
            if (x == null || x < 0) { toast(a, "Please enter a valid amount"); return null }
            return x
        }
        fun required(a: Activity, v: String?, what: String): Boolean {
            if (v.isNullOrBlank()) { toast(a, tr("Please enter {0}", tr(what))); return false }
            return true
        }
    }
}

fun toast(a: Activity, msg: String) = Toast.makeText(a, tr(msg), Toast.LENGTH_SHORT).show()

fun confirm(a: Activity, msg: String, yes: () -> Unit) {
    AlertDialog.Builder(a).setMessage(tr(msg)).setPositiveButton(tr("Yes")) { _, _ -> yes() }.setNegativeButton(tr("No"), null).show()
}

fun TextView.clickable(f: () -> Unit): TextView { setOnClickListener { f() }; return this }
