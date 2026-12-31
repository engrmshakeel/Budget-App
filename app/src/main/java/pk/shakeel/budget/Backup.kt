package pk.shakeel.budget

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.security.MessageDigest

object Backup {
    private const val REQ_EXPORT = 101
    private const val REQ_IMPORT = 102
    private const val REQ_CSV = 103

    fun page(a: MainActivity): View {
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val c = a.card()
        c.addView(a.titleRow("Backup"))
        c.add(a.tv("Save a backup file of all your data to your phone.", 12.5f, Ui.MUTED), t = 6)
        val last = a.db.setting("last_backup")
        if (last.isNotEmpty()) c.add(a.tv(tr("Last backup: {0}", Ui.nice(last)), 12.5f, Ui.PRIMARY), t = 6)
        c.add(a.button("Create backup file") { exportJson(a) }, t = 10)
        body.addCard(c)

        val r = a.card()
        r.addView(a.titleRow("Restore"))
        r.add(a.tv("Load a backup file. This replaces all data currently in the app.", 12.5f, Ui.MUTED), t = 6)
        r.add(a.button("Restore from backup", false) {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.type = "*/*"
            a.startActivityForResult(i, REQ_IMPORT)
        }, t = 10)
        body.addCard(r)

        val e = a.card()
        e.addView(a.titleRow("Export to Excel"))
        e.add(a.tv("All expenses as a CSV file that opens in Excel or Google Sheets.", 12.5f, Ui.MUTED), t = 6)
        e.add(a.button("Export expenses (CSV)", false) { exportCsv(a) }, t = 10)
        body.addCard(e)
        return a.pageOf(a.subHeader("Backup & restore"), body)
    }

    fun exportJson(a: MainActivity) {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "application/json"; i.putExtra(Intent.EXTRA_TITLE, "BudgetApp-backup-${LocalDate.now()}.json")
        a.startActivityForResult(i, REQ_EXPORT)
    }

    fun exportCsv(a: MainActivity) {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "text/csv"; i.putExtra(Intent.EXTRA_TITLE, "BudgetApp-expenses-${LocalDate.now()}.csv")
        a.startActivityForResult(i, REQ_CSV)
    }

    fun onResult(a: MainActivity, req: Int, uri: Uri) {
        try {
            when (req) {
                REQ_EXPORT -> {
                    a.contentResolver.openOutputStream(uri)!!.use { it.write(toJson(a.db).toString(1).toByteArray()) }
                    a.db.setSetting("last_backup", LocalDate.now().toString())
                    toast(a, "Backup saved"); a.refresh()
                }
                REQ_CSV -> {
                    a.contentResolver.openOutputStream(uri)!!.use { it.write(csv(a.db).toByteArray()) }
                    toast(a, "Expenses exported")
                }
                REQ_IMPORT -> {
                    val text = a.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    val json = JSONObject(text)
                    if (json.optString("app") != "BudgetApp") { toast(a, "This is not a Budget App backup file"); return }
                    AlertDialog.Builder(a).setTitle(tr("Restore backup?"))
                        .setMessage(tr("This replaces all current data with the backup from {0}.", json.optString("created")))
                        .setPositiveButton(tr("Restore")) { _, _ ->
                            try { fromJson(a.db, json); toast(a, "Backup restored"); a.recreate() }
                            catch (e: Exception) { toast(a, tr("Restore failed: {0}", e.message)) }
                        }.setNegativeButton(tr("Cancel"), null).show()
                }
            }
        } catch (e: Exception) { toast(a, tr("Something went wrong: {0}", e.message)) }
    }

    fun toJson(db: Db): JSONObject {
        val root = JSONObject()
        root.put("app", "BudgetApp"); root.put("version", 1); root.put("created", LocalDate.now().toString())
        val data = JSONObject()
        for (t in Db.TABLES) {
            val arr = JSONArray()
            for (r in db.q("SELECT * FROM $t")) {
                if (t == "settings" && r.s("k").startsWith("drive_")) continue  // this phone's cloud link stays out of backups
                val o = JSONObject()
                for ((k, v) in r.m) o.put(k, v ?: JSONObject.NULL)
                arr.put(o)
            }
            data.put(t, arr)
        }
        root.put("data", data)
        return root
    }

    fun fromJson(db: Db, root: JSONObject) {
        val data = root.getJSONObject("data")
        val keep = listOf("drive_uri", "drive_last", "drive_error").associateWith { db.setting(it) }
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            for (t in Db.TABLES) {
                w.delete(t, null, null)
                val arr = data.optJSONArray(t) ?: continue
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cv = android.content.ContentValues()
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        when (val v = o.get(k)) {
                            JSONObject.NULL -> cv.putNull(k)
                            is Int -> cv.put(k, v.toLong())
                            is Long -> cv.put(k, v)
                            is Double -> cv.put(k, v)
                            is Number -> cv.put(k, v.toDouble())
                            else -> cv.put(k, v.toString())
                        }
                    }
                    w.insert(t, null, cv)
                }
            }
            // Backups made before v1.16 have no Water category.
            if (!data.has("lent")) CardBill.ensureCategory(w, "Water", "💧")
            // Backups made before v1.19 have no one-tap buttons.
            if (!data.has("quick")) Quick.seed(w)
            Db.fillDueMonths(w)
            w.setTransactionSuccessful()
        } finally { w.endTransaction() }
        keep.forEach { (k, v) -> db.setSetting(k, v) }
    }

    private fun esc(s: String) = if (s.contains(',') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun csv(db: Db): String {
        val sb = StringBuilder("Date,Category,Amount (${if (Cur.code == "PKR") "Rs" else Cur.code}),Paid with,Note\n")
        val rows = db.q("SELECT e.*, c.name AS cat FROM expense e LEFT JOIN category c ON c.id=e.category_id ORDER BY e.date, e.id")
        for (r in rows) sb.append(r.s("date")).append(',').append(esc(r.s("cat"))).append(',').append(Ui.num(r.d("amount")))
            .append(',').append(esc(r.s("method"))).append(',').append(esc(r.s("note"))).append('\n')
        return sb.toString()
    }
}

object Security {
    fun hash(pin: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(("budgetapp:" + pin).toByteArray())
        return d.joinToString("") { String.format("%02x", it) }
    }

    fun setup(a: MainActivity) {
        val has = a.db.setting("pin").isNotEmpty()
        val f = Form(a, if (has) "Change or remove PIN" else "Set app PIN")
        f.note("The app will ask for this PIN when you open it. If you forget it, you'll need to clear the app's data, so keep a backup.")
        f.pin("p1", "New PIN (4-8 digits)").pin("p2", "Repeat PIN")
        f.show(deleteLabel = "Remove PIN", onDelete = if (has) ({ a.db.setSetting("pin", ""); toast(a, "PIN removed") }) else null) { v ->
            val p1 = v["p1"] ?: ""
            if (p1.length !in 4..8) { toast(a, "PIN must be 4 to 8 digits"); return@show false }
            if (p1 != v["p2"]) { toast(a, "PINs don't match"); return@show false }
            a.db.setSetting("pin", hash(p1)); toast(a, "PIN set"); true
        }
    }
}
