package pk.shakeel.budget

import android.app.AlertDialog
import android.database.sqlite.SQLiteDatabase

/**
 * Credit card bill as an expense. An expense in the "Credit card bill" category is linked to a
 * payment on a card (card_payment.expense_id), so the card's outstanding balance goes down too.
 */
object CardBill {
    const val CATEGORY = "Credit card bill"

    fun migrateV8(db: SQLiteDatabase) {
        try { db.execSQL("ALTER TABLE card_payment ADD COLUMN expense_id INTEGER DEFAULT 0") } catch (e: Exception) { }
        ensureCategory(db)
    }

    fun ensureCategory(db: SQLiteDatabase) {
        val exists = db.rawQuery("SELECT COUNT(*) FROM category WHERE name=?", arrayOf(CATEGORY)).use { it.moveToFirst() && it.getInt(0) > 0 }
        if (!exists) {
            val n = db.rawQuery("SELECT COUNT(*) FROM category", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            val cv = android.content.ContentValues()
            cv.put("name", CATEGORY); cv.put("icon", "💳"); cv.put("color", Ui.PALETTE[n % Ui.PALETTE.size]); cv.put("budget", 0.0)
            db.insert("category", null, cv)
        }
    }

    fun categoryId(db: Db): Long = db.q("SELECT id FROM category WHERE name=?", CATEGORY).firstOrNull()?.l("id") ?: 0L

    /** Called after an expense is saved: keep its linked card payment in step. */
    fun afterExpenseSaved(a: MainActivity, expenseId: Long, catId: Long, amount: Double, date: String, done: () -> Unit) {
        val db = a.db
        val linked = db.q("SELECT * FROM card_payment WHERE expense_id=?", expenseId).firstOrNull()
        if (catId != categoryId(db)) {
            if (linked != null) db.delete("card_payment", linked.l("id"))
            done(); return
        }
        if (linked != null) { db.update("card_payment", linked.l("id"), "amount" to amount, "date" to date); done(); return }
        val cards = db.cards()
        when {
            cards.isEmpty() -> done()
            cards.size == 1 -> { pay(db, cards[0].l("id"), expenseId, amount, date); toast(a, "${cards[0].s("name")} balance reduced"); done() }
            else -> AlertDialog.Builder(a).setTitle("Which card did you pay?")
                .setItems(cards.map { it.s("name") }.toTypedArray()) { _, i -> pay(db, cards[i].l("id"), expenseId, amount, date); toast(a, "${cards[i].s("name")} balance reduced"); done() }
                .setNegativeButton("None") { _, _ -> done() }.setOnCancelListener { done() }.show()
        }
    }

    private fun pay(db: Db, cardId: Long, expenseId: Long, amount: Double, date: String) {
        db.insert("card_payment", "card_id" to cardId, "amount" to amount, "date" to date, "note" to "Credit card bill", "expense_id" to expenseId)
    }

    fun onExpenseDeleted(db: Db, expenseId: Long) { db.exec("DELETE FROM card_payment WHERE expense_id=?", expenseId) }
}

/** What's new, per version; shown once after an update and from About. */
object Changelog {
    val NOTES = linkedMapOf(
        "1.9" to listOf("Credit card bill: record paying your card bill as an expense. The card's balance goes down automatically.",
            "What's new: see what changed after every update (also in About)."),
        "1.8" to listOf("Project description is now a dropdown, with Other for your own text.", "PDF reports include your name and WhatsApp."),
        "1.7" to listOf("Projects are simply Paid or Not Paid."),
        "1.6" to listOf("Projects have a description."),
        "1.5" to listOf("Companies and website projects with totals and PDF reports."),
        "1.4" to listOf("Freelance work and PDF reports on WhatsApp."),
        "1.3" to listOf("Add loan payments to your to-do list."),
        "1.2" to listOf("Separate Electric, Gas and WiFi bills."),
        "1.1" to listOf("Next month expense plan and in-app updates.")
    )

    fun text(version: String): String = (NOTES[version] ?: emptyList()).joinToString("\n\n") { "• $it" }

    fun show(a: MainActivity, version: String) {
        val t = text(version); if (t.isEmpty()) return
        AlertDialog.Builder(a).setTitle("What's new in v$version").setMessage(t).setPositiveButton("OK", null).show()
    }

    fun showAll(a: MainActivity) {
        val all = NOTES.entries.joinToString("\n\n") { (v, l) -> "v$v\n" + l.joinToString("\n") { "• $it" } }
        AlertDialog.Builder(a).setTitle("What's new").setMessage(all).setPositiveButton("OK", null).show()
    }

    /** Once per new version, after the app has been set up. */
    fun maybeShow(a: MainActivity) {
        val cur = Updater.installedName(a)
        val seen = a.db.setting("seen_version")
        if (seen == cur) return
        a.db.setSetting("seen_version", cur)
        if (seen.isNotEmpty() || a.db.setting("setup_done").isNotEmpty()) show(a, cur)
    }
}
