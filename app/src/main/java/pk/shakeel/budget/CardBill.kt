package pk.shakeel.budget

import android.app.AlertDialog
import android.database.sqlite.SQLiteDatabase

/**
 * Credit card bill as an expense. An expense in the "Credit card bill" category is linked to a
 * payment on a card (card_payment.expense_id), so the card's outstanding balance goes down too.
 */
object CardBill {
    const val CATEGORY = "Credit card bill"
    const val SPENDING = "Credit card spending"

    /** v1.10: a card's outstanding balance becomes an expense on that card, so it shows in Expenses. */
    fun migrateV9(db: SQLiteDatabase) {
        try { db.execSQL("ALTER TABLE card ADD COLUMN opening_expense_id INTEGER DEFAULT 0") } catch (e: Exception) { }
        ensureCategory(db, SPENDING, "🛍️")
        val catId = db.rawQuery("SELECT id FROM category WHERE name=?", arrayOf(SPENDING)).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        val today = java.time.LocalDate.now().toString()
        val rows = db.rawQuery("SELECT id, name, opening FROM card WHERE opening > 0", null).use { c ->
            val l = mutableListOf<Triple<Long, String, Double>>()
            while (c.moveToNext()) l.add(Triple(c.getLong(0), c.getString(1) ?: "Card", c.getDouble(2)))
            l
        }
        for ((id, name, amt) in rows) {
            val cv = android.content.ContentValues()
            cv.put("amount", amt); cv.put("category_id", catId); cv.put("date", today)
            cv.put("note", "$name balance"); cv.put("method", "Credit card"); cv.put("card_id", id)
            val expId = db.insert("expense", null, cv)
            db.execSQL("UPDATE card SET opening=0, opening_expense_id=? WHERE id=?", arrayOf<Any>(expId, id))
        }
    }

    /** Saves the balance typed on the card form as an expense on that card (added, changed or removed). */
    fun saveBalance(db: Db, cardId: Long, name: String, amount: Double) {
        val linkedId = db.q("SELECT opening_expense_id FROM card WHERE id=?", cardId).firstOrNull()?.l("opening_expense_id") ?: 0L
        val linked = if (linkedId > 0) db.q("SELECT * FROM expense WHERE id=?", linkedId).firstOrNull() else null
        when {
            amount <= 0.0 -> { if (linked != null) db.delete("expense", linkedId); db.exec("UPDATE card SET opening=0, opening_expense_id=0 WHERE id=?", cardId) }
            linked != null -> db.update("expense", linkedId, "amount" to amount, "card_id" to cardId)
            else -> {
                val catId = db.q("SELECT id FROM category WHERE name=?", SPENDING).firstOrNull()?.l("id") ?: 0L
                val id = db.insert("expense", "amount" to amount, "category_id" to catId, "date" to java.time.LocalDate.now().toString(),
                    "note" to Lang.plain(tr("{0} balance", name)), "method" to "Credit card", "card_id" to cardId)
                db.exec("UPDATE card SET opening=0, opening_expense_id=? WHERE id=?", id, cardId)
            }
        }
    }

    /** The balance shown on the card form: its linked expense, or an old opening amount. */
    fun balanceOf(db: Db, cd: Row): Double {
        val id = cd.l("opening_expense_id")
        val e = if (id > 0) db.q("SELECT amount FROM expense WHERE id=?", id).firstOrNull() else null
        return e?.d("amount") ?: cd.d("opening")
    }

    fun migrateV8(db: SQLiteDatabase) {
        try { db.execSQL("ALTER TABLE card_payment ADD COLUMN expense_id INTEGER DEFAULT 0") } catch (e: Exception) { }
        ensureCategory(db)
    }

    fun ensureCategory(db: SQLiteDatabase, name: String = CATEGORY, icon: String = "💳") {
        val exists = db.rawQuery("SELECT COUNT(*) FROM category WHERE name=?", arrayOf(name)).use { it.moveToFirst() && it.getInt(0) > 0 }
        if (!exists) {
            val n = db.rawQuery("SELECT COUNT(*) FROM category", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            val cv = android.content.ContentValues()
            cv.put("name", name); cv.put("icon", icon); cv.put("color", Ui.PALETTE[n % Ui.PALETTE.size]); cv.put("budget", 0.0)
            db.insert("category", null, cv)
        }
    }

    fun spendingId(db: Db): Long = db.q("SELECT id FROM category WHERE name=?", SPENDING).firstOrNull()?.l("id") ?: 0L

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
            cards.size == 1 -> { pay(db, cards[0].l("id"), expenseId, amount, date); toast(a, tr("{0} balance reduced", cards[0].s("name"))); done() }
            else -> AlertDialog.Builder(a).setTitle(tr("Which card did you pay?"))
                .setItems(cards.map { it.s("name") }.toTypedArray()) { _, i -> pay(db, cards[i].l("id"), expenseId, amount, date); toast(a, tr("{0} balance reduced", cards[i].s("name"))); done() }
                .setNegativeButton(tr("None")) { _, _ -> done() }.setOnCancelListener { done() }.show()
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
        "1.23" to listOf("Fixed: the keyboard no longer closes by itself during the first setup.",
            "Use the app in 10 languages: English, Urdu, Hindi, Arabic, Spanish, French, Portuguese, Indonesian, Turkish and Bengali (More → Language).",
            "Choose your own currency (More → Currency). Only the sign changes; your amounts stay the same.",
            "Amounts can have cents, like 4.50, in currencies that use them.",
            "New app icon.",
            "Contact us from More → About: chat on WhatsApp or send an email."),
        "1.20" to listOf("Home is shorter: the quick buttons are one small row, and cards with nothing in them stay hidden until you use them.",
            "Forms ask only for what is needed. Tap More for the date, payment method, note and other details.",
            "Choose an icon by tapping it. No need to search for an emoji on the keyboard.",
            "Pay a bill from Home with one tap on Mark paid. Hold the button if the amount is different this time."),
        "1.19" to listOf("One-tap expenses on Home: tap Tea, Meal or Fare and the amount is saved for today. Tap Undo if it was a mistake.",
            "Make your own one-tap buttons with your own name, amount and category. Hold a button to use a different amount once."),
        "1.18" to listOf("Recurring bills: pick the month a bill is due, so December's bill can be due in January.",
            "An unpaid bill now stays on your list as overdue until you mark it paid, even after the month ends.",
            "Budgets: spending exactly your limit no longer shows as over budget.",
            "Savings goals: set how much you'll add each month and see how many months are left, for example a laptop for Rs 150,000 at Rs 10,000 a month."),
        "1.17" to listOf("Six quick buttons on Home: add an expense, income, savings, loan, bill or project in one tap.",
            "Home now shows your income, spending and savings for the month under the remaining amount."),
        "1.16" to listOf("The app is now available in Urdu: More → Language.",
            "Loans: you can now also add money someone borrowed from you, and record what they pay back.",
            "Water bill added to the quick-add bills, with its own Water category.",
            "PDF reports now show your own name (set it in More → Salary & profile)."),
        "1.15" to listOf("Updated for Android 15 and 16: screens now fit neatly around the status bar, navigation bar and keyboard on new phones."),
        "1.14" to listOf("Google Drive backup has been removed. Save backups as a file on your phone (More → Backup)."),
        "1.12" to listOf("Every company project now counts as income as soon as you add it, in the month of its date. Paid / Not Paid is only for your record in Company work.",
            "What's new has moved to the More menu, right after Check for updates."),
        "1.11" to listOf("Company projects you mark Paid are added to your income automatically, in the month you mark them.",
            "Income now lists each paid project by company and name, and you get a message when a project's amount is added."),
        "1.10" to listOf("Credit card spending now goes to Expenses automatically, including your card's current balance.",
            "New \"+ Add spending\" button on each credit card.",
            "Paying the card bill no longer counts as an expense by default, so nothing is counted twice."),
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

    fun text(version: String): String = (NOTES[version] ?: emptyList()).joinToString("\n\n") { "• " + tr(it) }

    fun show(a: MainActivity, version: String) {
        val t = text(version); if (t.isEmpty()) return
        AlertDialog.Builder(a).setTitle(tr("What's new in v{0}", version)).setMessage(t).setPositiveButton(tr("OK"), null).show()
    }

    fun showAll(a: MainActivity) {
        val all = NOTES.entries.filter { (_, l) -> Lang.code in listOf("en", "ur") || l.all { it in Lang.texts } }.joinToString("\n\n") { (v, l) -> "v$v\n" + l.joinToString("\n") { "• " + tr(it) } }
        AlertDialog.Builder(a).setTitle(tr("What's new")).setMessage(all).setPositiveButton(tr("OK"), null).show()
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
