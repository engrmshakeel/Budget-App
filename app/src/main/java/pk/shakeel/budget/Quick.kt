package pk.shakeel.budget

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.time.LocalDate

/** One-tap expenses: buttons on Home that save a fixed amount as today's expense. */
object Quick {
    /** method is "Cash", "Bank", "Wallet" or "card:<id>", as in the expense form. */
    const val DDL = "CREATE TABLE IF NOT EXISTS quick(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, icon TEXT, amount REAL, category_id INTEGER, method TEXT DEFAULT 'Cash')"

    private class Preset(val name: String, val icon: String, val amount: Double, val category: String)

    /** Starter buttons. Names are stored in English and shown in the app's language. */
    private val STARTERS = listOf(
        Preset("Tea", "☕", 100.0, "Food & Dining"), Preset("Meal", "🍛", 350.0, "Food & Dining"),
        Preset("Fare", "🛺", 150.0, "Fuel / Transport"), Preset("Petrol", "⛽", 500.0, "Fuel / Transport"),
        Preset("Mobile load", "📱", 200.0, "Mobile")
    )

    /** Creates the table with the starter buttons. Categories must exist already. */
    fun create(db: SQLiteDatabase) { db.execSQL(DDL); seed(db) }

    fun seed(db: SQLiteDatabase) {
        for (p in STARTERS) db.execSQL(
            "INSERT INTO quick(name, icon, amount, category_id, method) VALUES(?,?,?,IFNULL((SELECT id FROM category WHERE name=?),0),'Cash')",
            arrayOf<Any>(p.name, p.icon, p.amount, p.category))
    }

    /** Names, icons and prices that fit the chosen currency. Without known prices the buttons go; the user can add their own. */
    fun localizeStarters(db: Db, southAsia: Boolean, prices: List<Double>?) {
        db.exec("DELETE FROM quick")
        val names = if (southAsia) STARTERS.map { it.name to it.icon } else
            listOf("Coffee" to "☕", "Meal" to "🍽️", "Bus fare" to "🚌", "Fuel" to "⛽", "Mobile top-up" to "📱")
        prices?.forEachIndexed { i, p ->
            val cat = db.categories().firstOrNull { it.s("name") == STARTERS[i].category }?.l("id") ?: 0L
            db.insert("quick", "name" to names[i].first, "icon" to names[i].second, "amount" to p, "category_id" to cat, "method" to "Cash")
        }
    }

    private fun list(db: Db) = db.q("SELECT * FROM quick ORDER BY id")

    // ---------------- Home card ----------------
    fun homeCard(a: MainActivity): View {
        val c = a.card()
        val items = list(a.db)
        c.addView(a.titleRow("One-tap expense", if (items.isEmpty()) null else "Edit ›") { pickToEdit(a) })
        c.add(a.tv("Tap a button to save the expense. Hold it to change the amount.", 12f, Ui.MUTED), t = 2)
        val tiles = items.mapIndexed { i, x -> tile(a, x, i) } + newTile(a)
        for (group in tiles.chunked(3)) {
            val r = a.hbox()
            for (i in 0..2) r.add(group.getOrNull(i) ?: a.spacer(), w = 0, h = if (i < group.size) MATCH else 0, weight = 1f,
                l = if (i > 0) 5 else 0, r = if (i < 2) 5 else 0)
            c.add(r, t = 10)
        }
        val today = a.db.num("SELECT SUM(amount) FROM expense WHERE date=?", LocalDate.now().toString())
        val t = a.hbox()
        t.add(a.tv("Spent today", 12f, Ui.MUTED), w = 0, weight = 1f)
        t.add(a.tv(Ui.money(today), 14f, if (today > 0) Ui.RED else Ui.MUTED, true), w = WRAP)
        c.add(t, t = 12)
        return c
    }

    private fun box(a: MainActivity): LinearLayout {
        val b = a.vbox(); b.gravity = Gravity.CENTER
        b.setPadding(a.dp(4), a.dp(10), a.dp(4), a.dp(9))
        return b
    }

    private fun tile(a: MainActivity, x: Row, i: Int): View {
        val b = box(a)
        b.background = RippleDrawable(ColorStateList.valueOf(Ui.tint(Ui.PRIMARY)), rounded(Ui.BG, a.dpf(14f)), null)
        b.add(a.iconBox(x.s("icon"), a.db.category(x.l("category_id"))?.i("color") ?: Ui.PALETTE[i % Ui.PALETTE.size], 42), w = WRAP)
        b.add(a.tv(x.s("name"), a.fitSize(listOf(x.s("name")), 13f, 10.5f, (a.resources.displayMetrics.widthPixels - a.dp(78)) / 3 - a.dp(10)), Ui.TEXT, true).also { it.gravity = Gravity.CENTER }.ellipsize1(), t = 5)
        b.add(a.tv(Ui.money(x.d("amount")), 12.5f, Ui.GREEN, true).also { it.gravity = Gravity.CENTER }.ellipsize1(), t = 1)
        b.setOnClickListener { tap(a, x) }
        b.setOnLongClickListener { askAmount(a, x); true }
        return b
    }

    private fun newTile(a: MainActivity): View {
        val b = box(a)
        val g = rounded(Color.TRANSPARENT, a.dpf(14f))
        g.setStroke(a.dp(1), 0xFFB9C2C9.toInt(), a.dpf(4f), a.dpf(3f))
        b.background = RippleDrawable(ColorStateList.valueOf(Ui.tint(Ui.PRIMARY)), g, rounded(Color.WHITE, a.dpf(14f)))
        b.add(a.tv("+", 26f, Ui.PRIMARY).also { it.gravity = Gravity.CENTER })
        b.add(a.tv("New button", 13f, Ui.PRIMARY, true).also { it.gravity = Gravity.CENTER }.ellipsize1())
        b.setOnClickListener { edit(a, null) }
        return b
    }

    // ---------------- saving an expense ----------------
    private var lastTap = 0L

    /** A shaky double tap must not save the expense twice. */
    private fun tap(a: MainActivity, x: Row) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastTap < 600) return
        lastTap = now
        save(a, x, x.d("amount"))
    }

    private fun save(a: MainActivity, x: Row, amount: Double) {
        val db = a.db
        val name = Lang.plain(tr(x.s("name")))
        val date = LocalDate.now().toString()
        val cat = x.l("category_id")
        // the card may have been deleted since the button was made
        val card = x.s("method").takeIf { it.startsWith("card:") }?.removePrefix("card:")?.toLongOrNull()
            ?.takeIf { id -> db.cards().any { it.l("id") == id } } ?: 0L
        val method = if (card > 0) "Credit card" else x.s("method").takeIf { !it.startsWith("card:") && it.isNotEmpty() } ?: "Cash"
        val id = db.insert("expense", "amount" to amount, "category_id" to cat, "date" to date, "note" to name, "method" to method, "card_id" to card)
        a.snack(tr("{0} · {1} added ✓", name, Ui.money(amount)), "Undo") {
            db.delete("expense", id); CardBill.onExpenseDeleted(db, id); a.refresh()
        }
        Screens.checkBudget(a, cat, date)
        CardBill.afterExpenseSaved(a, id, cat, amount, date) { a.refresh() }
    }

    /** Same button, different amount, this time only. */
    private fun askAmount(a: MainActivity, x: Row) {
        Form(a, x.s("name")).text("amount", "Amount (Rs)", Ui.num(x.d("amount")), number = true)
            .note("Only for this expense. The button keeps its own amount.")
            .show(saveLabel = "Add") { v ->
                val amt = positive(a, v["amount"]) ?: return@show false
                save(a, x, amt); true
            }
    }

    fun positive(a: MainActivity, v: String?): Double? {
        val amt = Form.amount(a, v) ?: return null
        if (amt == 0.0) { toast(a, "Amount can't be zero"); return null }
        return amt
    }

    // ---------------- editing the buttons ----------------
    private fun pickToEdit(a: MainActivity) {
        val items = list(a.db)
        AlertDialog.Builder(a).setTitle(tr("Which button do you want to change?"))
            .setItems(items.map { it.s("icon") + "  " + tr(it.s("name")) + " · " + Ui.money(it.d("amount")) }.toTypedArray()) { _, i -> edit(a, items[i]) }
            .setNegativeButton(tr("Cancel"), null).show()
    }

    fun edit(a: MainActivity, x: Row?) {
        val db = a.db
        val cats = db.categories()
        val food = cats.firstOrNull { it.s("name") == "Food & Dining" }?.s("id") ?: ""
        val methods = mutableListOf("Cash" to "Cash", "Bank" to "Bank / Debit card", "Wallet" to Cur.walletName)
        for (cd in db.cards()) methods.add("card:" + cd.s("id") to "💳 " + cd.s("name"))
        Form(a, if (x == null) "New button" else "Edit button")
            .text("name", "Name", tr(x?.s("name") ?: ""), hint = "e.g. Tea")
            .icon("icon", x?.s("icon") ?: "☕", Form.ICONS)
            .text("amount", "Amount (Rs)", x?.let { Ui.num(it.d("amount")) } ?: "", number = true)
            .more { Form.summary("Category" to tr(cats.firstOrNull { it.s("id") == value("cat") }?.s("name") ?: ""),
                "Payment" to tr(methods.firstOrNull { it.first == value("method") }?.second ?: "")) }
            .choice("cat", "Category", cats.map { it.s("id") to (it.s("icon") + " " + tr(it.s("name"))) }, x?.s("category_id") ?: food)
            .choice("method", "Paid with", methods, x?.s("method") ?: "Cash")
            .show(onDelete = if (x == null) null else ({ db.delete("quick", x.l("id")); a.refresh() })) { v ->
                if (!Form.required(a, v["name"], "a name")) return@show false
                val amt = positive(a, v["amount"]) ?: return@show false
                val name = if (x != null && v["name"] == Lang.plain(tr(x.s("name")))) x.s("name") else v["name"]
                val p = arrayOf<Pair<String, Any?>>("name" to name, "icon" to v["icon"]!!.ifEmpty { "💸" }, "amount" to amt,
                    "category_id" to (v["cat"]?.toLongOrNull() ?: 0L), "method" to v["method"])
                if (x == null) db.insert("quick", *p) else db.update("quick", x.l("id"), *p)
                a.refresh(); true
            }
    }
}
