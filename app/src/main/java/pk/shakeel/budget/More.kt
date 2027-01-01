package pk.shakeel.budget

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

object More {
    const val CREDIT = "App design by Muhammad Shakeel"
    /** International format, as wa.me needs it. Only used for the link, never shown. */
    private const val WHATSAPP = "923184097608"
    const val EMAIL = "engrshakeel78@gmail.com"

    fun menu(a: MainActivity): View {
        val header = a.header("More", "Bills, cards, loans and settings", month = false)
        val body = a.vbox()
        body.add(View(a), h = a.dp(12))
        fun group(items: List<Triple<String, String, String>>) {
            val c = a.card(); c.setPaddingRelative(a.dp(16), a.dp(4), a.dp(16), a.dp(4))
            items.forEachIndexed { i, (icon, title, key) ->
                if (i > 0) c.add(a.divider(), h = 1)
                val r = a.listRow(a.iconBox(icon, Ui.PALETTE[(i + key.length) % Ui.PALETTE.size], 36), title, null, right(a, key))
                r.setOnClickListener { a.open(key) }
                c.add(r)
            }
            body.addCard(c)
        }
        group(listOf(
            Triple("🔔", "Recurring bills", "bills"),
            Triple("💳", "Credit cards", "cards"),
            Triple("🤝", "Loans (per person)", "loans"),
            Triple("✅", "To-do list", "todo"),
            Triple("🗓️", "Next month expense plan", "plan"),
            Triple("💻", "Company work & PDF reports", "work")
        ))
        group(listOf(
            Triple("🏷️", "Categories & budgets", "categories"),
            Triple("💼", "Salary & profile", "salary"),
            Triple("☁️", "Backup, restore & export", "backup"),
            Triple("🔒", "App lock (PIN)", "lock"),
            Triple("🌐", Lang.title(), "language"),
            Triple("💱", "Currency", "currency"),
            Triple("⬆️", "Check for updates", "update"),
            Triple("✨", "What's new", "whatsnew"),
            Triple("ℹ️", "About Budget App", "about")
        ).filter { !(Store.PLAY && it.third == "update") })
        body.add(a.tv(tr("Budget App v{0}", Updater.installedName(a)), 12f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, t = 6)
        return a.pageOf(header, body)
    }

    /** "›", with the current choice in front of it for language and currency. */
    private fun right(a: MainActivity, key: String): View {
        val now = when (key) { "language" -> Lang.current.name; "currency" -> if (Cur.sign == Cur.code) Cur.code else Cur.sign + " · " + Cur.code; else -> "" }
        val r = a.hbox()
        if (now.isNotEmpty()) r.add(a.tv(now, 12.5f, Ui.MUTED), w = WRAP, r = 6)
        r.add(a.tv("›", 20f, Ui.MUTED), w = WRAP)
        return r
    }

    fun page(a: MainActivity, key: String): View = when (key) {
        "bills" -> bills(a)
        "cards" -> cards(a)
        "loans" -> loans(a)
        "todo" -> todo(a)
        "categories" -> categories(a)
        "backup" -> Backup.page(a)
        "about" -> about(a)
        "plan" -> Plan.page(a)
        "work" -> Freelance.page(a)
        "whatsnew" -> { a.stack.removeAt(a.stack.size - 1); Changelog.showAll(a); menu(a) }
        "update" -> { a.stack.removeAt(a.stack.size - 1); if (!Store.PLAY) Updater.check(a, manual = true); menu(a) }
        "salary" -> { a.stack.removeAt(a.stack.size - 1); editSalary(a); menu(a) }
        "language" -> { a.stack.removeAt(a.stack.size - 1); Lang.choose(a); menu(a) }
        "currency" -> { a.stack.removeAt(a.stack.size - 1); Cur.choose(a); menu(a) }
        "lock" -> { a.stack.removeAt(a.stack.size - 1); Security.setup(a); menu(a) }
        else -> if (key.startsWith("client:")) Freelance.clientPage(a, key.removePrefix("client:").toLongOrNull() ?: 0L) else menu(a)
    }

    // ---------------- Bills ----------------
    /** Month in which the next unpaid bill is due. It can differ from the bill's own month: December's bill is often due in January. */
    fun billMonth(b: Row): YearMonth = YearMonth.parse(b.s("due_month"))

    fun billDue(b: Row): LocalDate = billMonth(b).let { it.atDay(b.i("due_day").coerceIn(1, it.lengthOfMonth())) }

    /** last_paid is the due month of the last payment. A bill shows as paid until the month of its next due date begins. */
    fun billPaid(b: Row) = b.s("last_paid").isNotEmpty() && billMonth(b) > YearMonth.now()

    fun billRow(a: MainActivity, b: Row, due: LocalDate): View {
        val days = ChronoUnit.DAYS.between(LocalDate.now(), due)
        val paid = billPaid(b)
        val cat = a.db.category(b.l("category_id"))
        val pill = when {
            paid -> a.pill("Paid", Ui.GREEN, 0xFFE7F5F0.toInt())
            else -> payButton(a, b)
        }
        val right = a.hbox()
        right.add(a.tv(Ui.money(b.d("amount")), 13.5f, Ui.TEXT, true), w = WRAP, r = 8)
        right.add(pill, w = WRAP)
        val left = when {
            days < 0 -> tr("Overdue")
            days == 0L -> tr("Today")
            else -> tr("{0} day{1} left", days, if (days == 1L) "" else "s")
        }
        val r = a.listRow(a.iconBox(cat?.s("icon") ?: "🔔", cat?.i("color") ?: Ui.PRIMARY, 36), b.s("name"),
            if (paid) tr("Paid · next due {0}", due.format(Ui.DAY)) else due.format(Ui.DAY) + " · " + left, right)
        if (!paid && days <= 5) ((r.getChildAt(1) as LinearLayout).getChildAt(1) as TextView).setTextColor(if (days <= 0) Ui.RED else Ui.AMBER)
        r.setOnClickListener { billMenu(a, b, paid) }
        return r
    }

    /** One tap pays the usual amount; holding it asks for this month's amount. */
    private fun payButton(a: MainActivity, b: Row): View {
        val t = a.tv("Mark paid", 12.5f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        t.background = rounded(Ui.PRIMARY, a.dpf(12f))
        t.setPaddingRelative(a.dp(11), a.dp(8), a.dp(11), a.dp(8))
        t.setOnClickListener {
            // the list moves after a payment, so a double tap could otherwise pay the next bill
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastPay < 800) return@setOnClickListener
            lastPay = now
            if (b.d("amount") > 0) payBill(a, b, b.d("amount")) else askBillAmount(a, b)
        }
        t.setOnLongClickListener { askBillAmount(a, b); true }
        return t
    }

    private var lastPay = 0L

    private fun askBillAmount(a: MainActivity, b: Row) {
        Form(a, b.s("name")).text("amount", "Amount paid (Rs)", if (b.d("amount") > 0) Ui.num(b.d("amount")) else "", number = true)
            .note("Only for this payment. The bill keeps its usual amount.")
            .show(saveLabel = "Mark paid") { v ->
                val amt = Quick.positive(a, v["amount"]) ?: return@show false
                payBill(a, b, amt); true
            }
    }

    /** Adds the expense and moves the bill to its next month. Undo reverses both. */
    private fun payBill(a: MainActivity, b: Row, amount: Double) {
        val db = a.db
        val id = db.insert("expense", "amount" to amount, "category_id" to b.l("category_id"), "date" to LocalDate.now().toString(),
            "note" to b.s("name"), "method" to "Cash", "card_id" to 0L)
        db.update("bill", b.l("id"), "last_paid" to b.s("due_month"), "due_month" to billMonth(b).plusMonths(1).toString())
        a.refresh()
        a.snack(tr("{0} paid · expense added", b.s("name")), "Undo") {
            db.delete("expense", id)
            db.update("bill", b.l("id"), "last_paid" to b.s("last_paid"), "due_month" to b.s("due_month"))
            a.refresh()
        }
    }

    private fun billMenu(a: MainActivity, b: Row, paid: Boolean) {
        val opts = if (paid) arrayOf(tr("Mark as not paid"), tr("Edit bill")) else arrayOf(tr("Mark as paid (adds an expense)"), tr("Edit bill"))
        android.app.AlertDialog.Builder(a).setTitle(b.s("name")).setItems(opts) { _, w ->
            if (w == 0) {
                if (paid) { a.db.update("bill", b.l("id"), "due_month" to b.s("last_paid"), "last_paid" to ""); a.refresh() }
                else payBill(a, b, b.d("amount"))
            } else editBill(a, b)
        }.show()
    }

    fun bills(a: MainActivity): View {
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val list = a.db.bills()
        val c = a.card()
        c.addView(a.titleRow("Monthly bills", tr("Total {0}", Ui.money(list.sumOf { it.d("amount") }))))
        if (list.isEmpty()) c.add(a.emptyNote("Add Electric, Gas, Water, WiFi, rent, school fees or subscriptions. You'll get a reminder before each due date."), t = 6)
        list.forEachIndexed { i, b -> if (i > 0) c.add(a.divider(), h = 1); c.add(billRow(a, b, billDue(b))) }
        presetRow(a)?.let { c.add(a.tv("Quick add", 12f, Ui.MUTED), t = 12); c.add(it, t = 6) }
        body.addCard(c)
        return a.pageOf(a.subHeader("Recurring bills", "+ Add") { editBill(a, null) }, body)
    }

    /** Common household bills offered as one-tap presets: name, category name. */
    val PRESETS = listOf(Triple("⚡", "Electric", "Electricity"), Triple("🔥", "Gas", "Gas"), Triple("💧", "Water", "Water"), Triple("📶", "WiFi", "WiFi / Internet"))

    /** Buttons for preset bills not added yet; null when all exist. */
    fun presetRow(a: MainActivity): View? {
        val names = a.db.bills().map { it.s("name").lowercase() }
        val missing = PRESETS.filter { p -> names.none { it.startsWith(p.second.lowercase()) || it.startsWith(tr(p.second).lowercase()) || it.startsWith(URDU.getValue(p.second)) } }
        if (missing.isEmpty()) return null
        val box = a.vbox()
        missing.chunked(2).forEachIndexed { n, pair ->
            val r = a.hbox()
            pair.forEachIndexed { i, p ->
                r.add(a.button("${p.first} ${tr(p.second)}", false) {
                    val cat = a.db.categories().firstOrNull { it.s("name") == p.third }?.s("id") ?: ""
                    editBill(a, null, tr(p.second), cat)
                }, w = 0, weight = 1f, l = if (i > 0) 4 else 0, r = if (i < pair.size - 1) 4 else 0)
            }
            box.add(r, t = if (n > 0) 8 else 0)
        }
        return box
    }

    fun editBill(a: MainActivity, b: Row?, presetName: String = "", presetCat: String = "") {
        val db = a.db
        val cats = db.categories().map { it.s("id") to (it.s("icon") + " " + tr(it.s("name"))) }
        val util = presetCat.ifEmpty { db.categories().firstOrNull { it.s("name") == "Electricity" }?.s("id") ?: "" }
        val now = YearMonth.now()
        val dueMonth = b?.let { billMonth(it) } ?: now
        val months = ((-2L..11L).map { now.plusMonths(it) } + dueMonth).distinct().sorted().map { it.toString() to it.format(Ui.MONTH) }
        var auto = dueMonth.toString()
        val f = Form(a, if (b == null) (if (presetName.isNotEmpty()) tr("Add {0} bill", presetName) else "Add bill") else "Edit bill")
            .text("name", "Bill name", b?.s("name") ?: presetName, hint = "e.g. Electricity")
            .text("amount", "Usual amount (Rs)", b?.let { Ui.num(it.d("amount")) } ?: "", number = true)
            .text("day", "Due day of month (1-31)", b?.s("due_day") ?: "", number = true)
            .more {
                val day = value("day").toIntOrNull()?.takeIf { it in 1..31 }
                val m = YearMonth.parse(value("month"))
                Form.summary((if (b == null) "First payment" else "Next payment") to (if (day == null) m.format(Ui.MONTH) else m.atDay(minOf(day, m.lengthOfMonth())).format(Ui.DAY) + " " + m.year),
                    "Category" to tr(db.category(value("cat").toLongOrNull() ?: 0L)?.s("name") ?: ""))
            }
            .choice("month", "Due month", months, dueMonth.toString())
            .note("Pick the month you have to pay in. For example, December's bill due on 3 January: day 3, month January. After you mark it paid, it moves to the next month.")
            .choice("cat", "Category", cats, b?.s("category_id") ?: util)
        // A new bill whose day has already passed starts next month, unless the user picked a month themselves.
        if (b == null) f.onChange("day") { v ->
            val day = v.toIntOrNull()
            if (day != null && day in 1..31 && f.value("month") == auto) {
                auto = (if (day < LocalDate.now().dayOfMonth) now.plusMonths(1) else now).toString()
                f.select("month", auto)
            }
        }
        f.show(onDelete = if (b == null) null else ({ db.delete("bill", b.l("id")); a.refresh() })) { v ->
                if (!Form.required(a, v["name"], "a bill name")) return@show false
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val day = v["day"]?.num()?.toInt()
                if (day == null || day !in 1..31) { toast(a, "Due day must be 1 to 31"); return@show false }
                val p = arrayOf<Pair<String, Any?>>("name" to v["name"], "amount" to amt, "due_day" to day, "due_month" to v["month"],
                    "category_id" to (v["cat"]?.toLongOrNull() ?: 0L),
                    // a newly picked month is a bill still to be paid
                    "last_paid" to (if (b != null && v["month"] == b.s("due_month")) b.s("last_paid") else ""))
                if (b == null) db.insert("bill", *p) else db.update("bill", b.l("id"), *p)
                a.refresh(); true
            }
    }

    // ---------------- Credit cards ----------------
    fun cardDue(cd: Row): LocalDate {
        val t = LocalDate.now(); val ym = YearMonth.from(t)
        val day = cd.i("due_day").coerceIn(1, 28)
        return if (t.dayOfMonth <= day) ym.atDay(day) else ym.plusMonths(1).atDay(day)
    }

    fun cardVisual(a: MainActivity, cd: Row): View {
        val out = a.db.cardOutstanding(cd.l("id"))
        val limit = cd.d("card_limit")
        val w = a.vbox()
        val v = a.vbox()
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.NAVY, 0xFF3B4F7A.toInt()))
        g.cornerRadius = a.dpf(16f)
        v.background = g
        v.setPaddingRelative(a.dp(16), a.dp(14), a.dp(16), a.dp(14))
        val r1 = a.hbox()
        r1.add(a.tv(cd.s("name") + (if (cd.s("last4").isNotEmpty()) " •••• " + cd.s("last4") else ""), 12.5f, 0xD9FFFFFF.toInt()), w = 0, weight = 1f)
        if (limit > 0) r1.add(a.tv(tr("Limit {0}", Ui.money(limit)), 12f, 0xD9FFFFFF.toInt()), w = WRAP)
        v.add(r1)
        v.add(a.tv(Ui.money(out), 22f, Color.WHITE, true), t = 6)
        v.add(a.tv("Outstanding balance", 11f, 0xD9FFFFFF.toInt()), b = 8)
        if (limit > 0) {
            v.add(a.progress((out / limit).toFloat(), Ui.ORANGE, 7, 0x33FFFFFF))
            val r2 = a.hbox()
            r2.add(a.tv(tr("{0}% of limit used", Math.round(out / limit * 100)), 11f, 0xE6FFFFFF.toInt()), w = 0, weight = 1f)
            r2.add(a.tv(tr("Available {0}", Ui.money(limit - out)), 11f, 0xE6FFFFFF.toInt()), w = WRAP)
            v.add(r2, t = 8)
        }
        w.add(v)
        val bt = a.hbox()
        fun box(label: String, value: String, color: Int) {
            val b = a.vbox(); b.background = rounded(Ui.BG, a.dpf(12f)); b.setPaddingRelative(a.dp(10), a.dp(8), a.dp(10), a.dp(8))
            b.add(a.tv(label, 11f, Ui.MUTED)); b.add(a.tv(value, 13f, color, true), t = 2)
            bt.add(b, w = 0, weight = 1f, r = 4, l = 4)
        }
        val due = cardDue(cd)
        box("Payment due", due.format(Ui.DAY), if (ChronoUnit.DAYS.between(LocalDate.now(), due) <= 5 && out > 0) Ui.RED else Ui.TEXT)
        box("Minimum due", Ui.money(Math.max(0.0, out * cd.d("min_pct") / 100.0)), Ui.TEXT)
        box("Pay in full", Ui.money(Math.max(0.0, out)), Ui.TEXT)
        w.add(bt, t = 8)
        w.setOnClickListener { cardMenu(a, cd) }
        return w
    }

    private fun cardMenu(a: MainActivity, cd: Row) {
        android.app.AlertDialog.Builder(a).setTitle(cd.s("name"))
            .setItems(arrayOf(tr("Record a payment to the card"), tr("Add a card purchase"), tr("Edit card"))) { _, w ->
                when (w) {
                    0 -> cardPayment(a, cd, null)
                    1 -> { toast(a, "Choose this card under \"Paid with\""); Screens.editExpense(a, null) }
                    else -> editCard(a, cd)
                }
            }.show()
    }

    fun cards(a: MainActivity): View {
        val db = a.db
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val list = db.cards()
        if (list.isEmpty()) {
            val c = a.card()
            c.add(a.emptyNote("Add your credit card to track its outstanding balance, limit and payment due date. Spending on the card, and its current balance, also goes to Expenses."))
            c.add(a.button("+ Add credit card") { editCard(a, null) }, t = 10)
            body.addCard(c)
        }
        for (cd in list) {
            val c = a.card()
            c.add(cardVisual(a, cd))
            val pay = db.q("SELECT * FROM card_payment WHERE card_id=? ORDER BY date DESC, id DESC LIMIT 5", cd.l("id"))
            val charges = db.q("SELECT e.*, c.name AS cat, c.icon AS icon, c.color AS color FROM expense e LEFT JOIN category c ON c.id=e.category_id WHERE e.card_id=? ORDER BY e.date DESC, e.id DESC LIMIT 5", cd.l("id"))
            c.add(a.titleRow("Recent spending", "+ Add spending") { Screens.editExpense(a, null, cd.l("id")) }, t = 14)
            if (charges.isEmpty()) c.add(a.emptyNote("No spending on this card yet. Everything you add here also goes to Expenses."))
            for (e in charges) c.add(Screens.expenseRow(a, e))
            c.add(a.titleRow("Payments made", "+ Pay bill") { cardPayment(a, cd, null) }, t = 10)
            if (pay.isEmpty()) c.add(a.emptyNote("No bill payments yet."))
            run {
                for (p in pay) {
                    val r = a.listRow(a.iconBox("✅", Ui.GREEN, 34), "Payment", Ui.nice(p.s("date")) + if (p.s("note").isNotEmpty()) " · " + p.s("note") else "",
                        a.tv(Ui.signed("+ ", p.d("amount")), 13.5f, Ui.GREEN, true))
                    r.setOnClickListener { cardPayment(a, cd, p) }
                    c.add(r)
                }
            }
            body.addCard(c)
        }
        return a.pageOf(a.subHeader("Credit cards", "+ Add") { editCard(a, null) }, body)
    }

    fun editCard(a: MainActivity, cd: Row?) {
        val db = a.db
        Form(a, if (cd == null) "Add credit card" else "Edit card")
            .text("name", "Card name", cd?.s("name") ?: "", hint = "e.g. My Visa")
            .text("last4", "Last 4 digits (optional)", cd?.s("last4") ?: "", number = true)
            .text("limit", "Credit limit (Rs)", cd?.let { Ui.num(it.d("card_limit")) } ?: "", number = true)
            .text("due", "Payment due day of month", cd?.s("due_day") ?: "", number = true)
            .text("min", "Minimum payment %", cd?.let { Ui.num(it.d("min_pct")) } ?: "5", number = true)
            .text("opening", "Current outstanding balance (Rs)", cd?.let { Ui.num(CardBill.balanceOf(db, it)) } ?: "0", number = true)
            .note("This balance is added to Expenses as Credit card spending.")
            .show(onDelete = if (cd == null) null else ({
                db.exec("DELETE FROM card_payment WHERE card_id=?", cd.l("id"))
                db.exec("UPDATE expense SET card_id=0, method='Cash' WHERE card_id=?", cd.l("id"))
                db.delete("card", cd.l("id")); a.refresh()
            })) { v ->
                if (!Form.required(a, v["name"], "a card name")) return@show false
                val day = v["due"]?.num()?.toInt() ?: 0
                if (day !in 1..31) { toast(a, "Due day must be 1 to 31"); return@show false }
                val p = arrayOf<Pair<String, Any?>>(
                    "name" to v["name"], "last4" to (v["last4"] ?: "").takeLast(4),
                    "card_limit" to (v["limit"]?.num() ?: 0.0), "due_day" to day,
                    "min_pct" to (v["min"]?.num() ?: 5.0)
                )
                val bal = v["opening"]?.num() ?: 0.0
                val id = if (cd == null) db.insert("card", *p) else { db.update("card", cd.l("id"), *p); cd.l("id") }
                CardBill.saveBalance(db, id, v["name"] ?: "Card", bal)
                a.refresh(); true
            }
    }

    private fun cardPayment(a: MainActivity, cd: Row, p: Row?) {
        val db = a.db
        val f = Form(a, if (p == null) tr("Pay {0}", cd.s("name")) else "Edit payment")
            .text("amount", "Amount paid (Rs)", p?.let { Ui.num(it.d("amount")) } ?: Ui.num(Math.max(0.0, Ui.round(db.cardOutstanding(cd.l("id"))))), number = true)
            .date("date", "Date", p?.s("date") ?: LocalDate.now().toString())
            .text("note", "Note (optional)", p?.s("note") ?: "")
        val linked = p?.l("expense_id") ?: 0L
        if (p == null) f.check("asExpense", "Also count this payment as an expense", false)
            .note("Your card spending is already in Expenses, so leave this off to avoid counting it twice.")
        f.show(onDelete = if (p == null) null else ({ db.delete("card_payment", p.l("id")); if (linked > 0) db.delete("expense", linked); a.refresh() })) { v ->
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val x = arrayOf<Pair<String, Any?>>("card_id" to cd.l("id"), "amount" to amt, "date" to v["date"], "note" to v["note"])
                if (p == null) {
                    var expId = 0L
                    if (v["asExpense"] == "1") expId = db.insert("expense", "amount" to amt, "category_id" to CardBill.categoryId(db), "date" to v["date"],
                        "note" to Lang.plain(tr("{0} bill", cd.s("name"))), "method" to "Bank", "card_id" to 0L)
                    db.insert("card_payment", *x, "expense_id" to expId)
                } else {
                    db.update("card_payment", p.l("id"), *x)
                    if (linked > 0) db.update("expense", linked, "amount" to amt, "date" to v["date"])
                }
                a.refresh(); true
            }
    }

    // ---------------- Loans (per person) ----------------
    fun loanRow(a: MainActivity, l: Row, i: Int, side: LoanSide): View {
        val col = Ui.PALETTE[(i + 2) % Ui.PALETTE.size]
        val left = l.d("total") - l.d("paid")
        val r = a.hbox(); r.setPaddingRelative(0, a.dp(8), 0, a.dp(8))
        val av = a.tv(l.s("person").take(1).uppercase(), 15f, Color.WHITE, true)
        av.gravity = Gravity.CENTER
        val ov = GradientDrawable(); ov.shape = GradientDrawable.OVAL; ov.setColor(col); av.background = ov
        r.add(av, w = a.dp(38), h = a.dp(38), r = 12)
        val mid = a.vbox()
        mid.add(a.tv(l.s("person") + if (l.s("relation").isNotEmpty()) " (${l.s("relation")})" else "", 14f).ellipsize1())
        val next = Ui.parse(l.s("next_date"))
        val sub = StringBuilder(tr(if (side == LoanSide.OWE) "{0} of {1} paid" else "{0} of {1} received", Ui.money(l.d("paid")), Ui.plain(l.d("total"))))
        if (left <= Cur.tiny) sub.append(tr(if (side == LoanSide.OWE) " · fully paid ✓" else " · fully received ✓"))
        else if (next != null) sub.append(if (l.d("installment") > 0) tr(" · next {0} on {1}", Ui.money(l.d("installment")), next.format(Ui.DAY)) else tr(" · next on {0}", next.format(Ui.DAY)))
        else if (l.d("installment") > 0) sub.append(tr(" · {0}/month", Ui.money(l.d("installment"))))
        mid.add(a.tv(sub.toString(), 11.5f, if (next != null && left > Cur.tiny && next.isBefore(LocalDate.now())) Ui.RED else Ui.MUTED), t = 2)
        mid.add(a.progress(if (l.d("total") > 0) (l.d("paid") / l.d("total")).toFloat() else 0f, col, 6), t = 6)
        r.add(mid, w = 0, weight = 1f)
        r.add(a.tv(Ui.money(Math.max(0.0, left)), 13.5f, if (left > Cur.tiny) Ui.TEXT else Ui.GREEN, true), w = WRAP, l = 10)
        r.setOnClickListener { loanMenu(a, l, side) }
        return r
    }

    private fun loanMenu(a: MainActivity, l: Row, side: LoanSide) {
        android.app.AlertDialog.Builder(a).setTitle(l.s("person"))
            .setItems(if (side == LoanSide.OWE) arrayOf(tr("Record a repayment"), tr("Add payment to to-do list"), tr("See repayments"), tr("Edit loan"))
                else arrayOf(tr("Record money received"), tr("Add to to-do list"), tr("See money received"), tr("Edit loan"))) { _, w ->
                when (w) { 0 -> loanPayment(a, l, null, side); 1 -> loanTodo(a, l, side); 2 -> loanHistory(a, l, side); else -> editLoan(a, l, side) }
            }.show()
    }

    private fun loanTodoTitle(amount: Double, person: String, side: LoanSide) =
        Lang.plain(if (side == LoanSide.OWE) tr("Repay {0} to {1}", Ui.money(amount), person) else tr("Collect {0} from {1}", Ui.money(amount), person))

    /** Puts the next repayment of a loan on the to-do list. */
    private fun loanTodo(a: MainActivity, l: Row, side: LoanSide) {
        val left = l.d("total") - l.d("paid")
        if (left <= Cur.tiny) { toast(a, if (side == LoanSide.OWE) "This loan is fully paid" else "This loan is fully received"); return }
        val amt = if (l.d("installment") > 0) Math.min(l.d("installment"), left) else left
        Form(a, "Add to to-do list")
            .text("title", "To-do", loanTodoTitle(amt, l.s("person"), side))
            .date("due", "Due date", l.s("next_date").ifEmpty { LocalDate.now().toString() })
            .show(saveLabel = "Add") { v ->
                if (!Form.required(a, v["title"], "a title")) return@show false
                val due = Ui.parse(v["due"] ?: "") ?: LocalDate.now()
                a.db.insert("todo", "title" to v["title"], "due" to due.toString(), "month" to YearMonth.from(due).toString(), "done" to 0)
                toast(a, tr("Added to {0} to-do list", YearMonth.from(due).format(Ui.MONTH)))
                a.refresh(); true
            }
    }

    private fun loanHistory(a: MainActivity, l: Row, side: LoanSide) {
        val pays = a.db.q("SELECT * FROM ${side.payTable} WHERE loan_id=? ORDER BY date DESC, id DESC", l.l("id"))
        if (pays.isEmpty()) { toast(a, if (side == LoanSide.OWE) "No repayments yet" else "Nothing received yet"); return }
        val labels = pays.map { Ui.nice(it.s("date")) + "  ·  " + Ui.money(it.d("amount")) + if (it.s("note").isNotEmpty()) "  ·  " + it.s("note") else "" }.toTypedArray()
        android.app.AlertDialog.Builder(a).setTitle(if (side == LoanSide.OWE) tr("Repayments to {0}", l.s("person")) else tr("Received from {0}", l.s("person")))
            .setItems(labels) { _, w -> loanPayment(a, l, pays[w], side) }.setNegativeButton(tr("Close"), null).show()
    }

    fun loans(a: MainActivity): View {
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        fun section(side: LoanSide, title: String, empty: String, note: String) {
            val list = a.db.loans(side)
            val c = a.card()
            c.addView(a.titleRow(title, Ui.money(list.sumOf { Math.max(0.0, it.d("total") - it.d("paid")) })))
            if (list.isEmpty()) c.add(a.emptyNote(empty), t = 6)
            list.forEachIndexed { i, l -> if (i > 0) c.add(a.divider(), h = 1); c.add(loanRow(a, l, i, side)) }
            c.add(a.button(if (side == LoanSide.OWE) "+ Money I borrowed" else "+ Money someone borrowed from me", false) { editLoan(a, null, side) }, t = 10)
            body.addCard(c)
            body.add(a.tv(note, 12f, Ui.MUTED), l = 18, r = 18, b = 16)
        }
        section(LoanSide.OWE, "You owe", "Add money you borrowed from a friend, relative, or a salary advance from your office, and track repayments per person.",
            "Repayments are counted as money going out in the month you pay them.")
        section(LoanSide.LENT, "Others owe you", "Add money someone borrowed from you, and track what they pay back.",
            "This is a record only. It doesn't change your income, expenses or remaining money.")
        return a.pageOf(a.subHeader("Loans", "+ Add") { addLoan(a) }, body)
    }

    fun addLoan(a: MainActivity) {
        android.app.AlertDialog.Builder(a).setTitle(tr("Add loan"))
            .setItems(arrayOf(tr("I borrowed money"), tr("Someone borrowed from me"))) { _, w -> editLoan(a, null, if (w == 0) LoanSide.OWE else LoanSide.LENT) }.show()
    }

    fun editLoan(a: MainActivity, l: Row?, side: LoanSide) {
        val db = a.db
        val owe = side == LoanSide.OWE
        Form(a, if (l != null) "Edit loan" else if (owe) "Money you borrowed" else "Money someone borrowed from you")
            .text("person", if (owe) "Person / lender" else "Who borrowed from you?", l?.s("person") ?: "", hint = "e.g. Imran")
            .text("total", if (owe) "Total amount borrowed (Rs)" else "Total amount you gave (Rs)", l?.let { Ui.num(it.d("total")) } ?: "", number = true)
            .date("next", if (owe) "Next payment date (optional)" else "Date they will pay you (optional)", l?.s("next_date") ?: "", optional = true)
            .more { listOf("Relation", "Monthly installment", "To-do", "Note").joinToString(" · ") { tr(it) } }
            .text("rel", "Relation (optional)", l?.s("relation") ?: "", hint = if (owe) "friend, brother, office…" else "friend, brother, colleague…")
            .text("inst", "Monthly installment (Rs, optional)", l?.let { Ui.num(it.d("installment")) } ?: "", number = true)
            .check("todo", if (owe) "Add the next payment to my to-do list" else "Add collecting this to my to-do list", false)
            .text("note", "Note (optional)", l?.s("note") ?: "")
            .show(onDelete = if (l == null) null else ({
                db.exec("DELETE FROM ${side.payTable} WHERE loan_id=?", l.l("id")); db.delete(side.table, l.l("id")); a.refresh()
            })) { v ->
                if (!Form.required(a, v["person"], "the person's name")) return@show false
                val total = Form.amount(a, v["total"]) ?: return@show false
                val p = arrayOf<Pair<String, Any?>>("person" to v["person"], "relation" to v["rel"], "total" to total,
                    "installment" to (v["inst"]?.num() ?: 0.0), "next_date" to v["next"], "note" to v["note"])
                if (l == null) db.insert(side.table, *p) else db.update(side.table, l.l("id"), *p)
                if (v["todo"] == "1") {
                    val inst = v["inst"]?.num() ?: 0.0
                    val amt = if (inst > 0) Math.min(inst, total) else total
                    val due = Ui.parse(v["next"] ?: "") ?: LocalDate.now()
                    db.insert("todo", "title" to loanTodoTitle(amt, v["person"] ?: "", side), "due" to due.toString(), "month" to YearMonth.from(due).toString(), "done" to 0)
                }
                a.refresh(); true
            }
    }

    private fun loanPayment(a: MainActivity, l: Row, p: Row?, side: LoanSide) {
        val db = a.db
        val left = l.d("total") - l.d("paid")
        Form(a, if (side == LoanSide.OWE) (if (p == null) tr("Repay {0}", l.s("person")) else "Edit repayment")
            else (if (p == null) tr("Received from {0}", l.s("person")) else "Edit money received"))
            .text("amount", "Amount (Rs)", p?.let { Ui.num(it.d("amount")) } ?: Ui.num(if (l.d("installment") > 0) Math.min(l.d("installment"), left) else Math.max(0.0, left)), number = true)
            .more { Form.summary("Date" to Ui.nice(value("date"))) + noteHint() }
            .date("date", "Date", p?.s("date") ?: LocalDate.now().toString())
            .text("note", "Note (optional)", p?.s("note") ?: "")
            .show(onDelete = if (p == null) null else ({ db.delete(side.payTable, p.l("id")); a.refresh() })) { v ->
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val x = arrayOf<Pair<String, Any?>>("loan_id" to l.l("id"), "amount" to amt, "date" to v["date"], "note" to v["note"])
                if (p == null) {
                    db.insert(side.payTable, *x)
                    // move the next due date forward one month
                    val nd = Ui.parse(l.s("next_date"))
                    if (nd != null) db.update(side.table, l.l("id"), "next_date" to nd.plusMonths(1).toString())
                } else db.update(side.payTable, p.l("id"), *x)
                a.refresh(); true
            }
    }

    // ---------------- To-do ----------------
    fun todo(a: MainActivity): View {
        val db = a.db
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val c = a.card()
        val list = db.todos(a.ym)
        val done = list.count { it.i("done") == 1 }
        c.addView(a.titleRow(a.ym.format(Ui.MONTH), tr("{0} of {1} done", done, list.size)))
        if (list.isEmpty()) c.add(a.emptyNote("Nothing yet. Add things like \"Pay electricity bill\" or \"Return money to Imran\"."), t = 6)
        list.forEachIndexed { i, t -> if (i > 0) c.add(a.divider(), h = 1); c.add(Screens.todoRow(a, t)) }
        body.addCard(c)
        val prev = db.todos(a.ym.minusMonths(1)).filter { it.i("done") == 0 }
        if (prev.isNotEmpty()) {
            val pc = a.card()
            pc.addView(a.titleRow(tr("{0} unfinished from last month", prev.size), "Move here") {
                for (t in prev) db.update("todo", t.l("id"), "month" to a.ym.toString())
                a.refresh()
            })
            body.addCard(pc)
        }
        return a.pageOf(a.subHeader("To-do list", "+ Add") { editTodo(a, null) }, body)
    }

    fun editTodo(a: MainActivity, t: Row?) {
        val db = a.db
        val def = if (a.ym == YearMonth.now()) "" else ""
        Form(a, if (t == null) "Add to-do" else "Edit to-do")
            .text("title", "What needs doing?", t?.s("title") ?: "", hint = "e.g. Pay electricity bill")
            .date("due", "Due date (optional)", t?.s("due") ?: def, optional = true)
            .show(onDelete = if (t == null) null else ({ db.delete("todo", t.l("id")); a.refresh() })) { v ->
                if (!Form.required(a, v["title"], "a title")) return@show false
                val due = Ui.parse(v["due"] ?: "")
                val month = if (due != null) YearMonth.from(due).toString() else (t?.s("month") ?: a.ym.toString())
                val p = arrayOf<Pair<String, Any?>>("title" to v["title"], "due" to v["due"], "month" to month)
                if (t == null) db.insert("todo", *p, "done" to 0) else db.update("todo", t.l("id"), *p)
                a.refresh(); true
            }
    }

    // ---------------- Categories & budgets ----------------
    fun categories(a: MainActivity): View {
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val rows = a.db.spentByCategory(a.ym).sortedBy { it.s("name") }
        val c = a.card()
        c.addView(a.titleRow("Monthly budgets", tr("Total {0}", Ui.money(rows.sumOf { it.d("budget") }))))
        c.add(a.tv("Tap a category to set its monthly limit. You'll be warned at 80% and when you go over.", 12f, Ui.MUTED), t = 4, b = 4)
        rows.forEachIndexed { i, x ->
            if (i > 0) c.add(a.divider(), h = 1)
            val b = x.d("budget")
            val right = a.tv(if (b > 0) Ui.plain(x.d("spent")) + " / " + Ui.plain(b) else "No limit", 12.5f, if (b > 0 && x.d("spent") > b) Ui.RED else Ui.MUTED)
            val r = a.listRow(a.iconBox(x.s("icon"), x.i("color"), 36), x.s("name"), null, right)
            r.setOnClickListener { editCategory(a, x) }
            c.add(r)
        }
        body.addCard(c)
        return a.pageOf(a.subHeader("Categories & budgets", "+ Add") { editCategory(a, null) }, body)
    }

    private fun editCategory(a: MainActivity, x: Row?) {
        val db = a.db
        Form(a, if (x == null) "New category" else "Edit category")
            .text("name", "Name", tr(x?.s("name") ?: ""))
            .icon("icon", x?.s("icon") ?: "📦", Form.ICONS)
            .text("budget", "Monthly budget (Rs, 0 = no limit)", x?.let { Ui.num(it.d("budget")) } ?: "0", number = true)
            .show(onDelete = if (x == null) null else ({
                db.exec("UPDATE expense SET category_id=0 WHERE category_id=?", x.l("id"))
                db.exec("UPDATE quick SET category_id=0 WHERE category_id=?", x.l("id"))
                db.delete("category", x.l("id")); a.refresh()
            })) { v ->
                if (!Form.required(a, v["name"], "a name")) return@show false
                // Built-in categories are stored in English and only shown translated.
                val name = if (x != null && v["name"] == Lang.plain(tr(x.s("name")))) x.s("name") else v["name"]
                val b = v["budget"]?.num() ?: 0.0
                if (x == null) {
                    val n = db.num("SELECT COUNT(*) FROM category").toInt()
                    db.insert("category", "name" to v["name"], "icon" to v["icon"], "budget" to b, "color" to Ui.PALETTE[n % Ui.PALETTE.size])
                } else db.update("category", x.l("id"), "name" to name, "icon" to v["icon"], "budget" to b)
                a.refresh(); true
            }
    }

    // ---------------- Salary / profile ----------------
    fun salaryForm(a: MainActivity, title: String): Form {
        val db = a.db
        return Form(a, title).text("name", "Your name", db.userName)
            .text("salary", "Monthly salary (take-home, Rs)", if (db.salary > 0) Ui.num(db.salary) else "", number = true)
            .text("payday", "Salary day of month (1-28)", db.payday.toString(), number = true)
            .text("target", "Monthly savings target (Rs, optional)", if (db.saveTarget > 0) Ui.num(db.saveTarget) else "", number = true)
    }

    fun editSalary(a: MainActivity) = salaryForm(a, "Salary & profile").show { v -> saveSalary(a, v).also { if (it) a.refresh() } }

    fun saveSalary(a: MainActivity, v: Map<String, String>): Boolean {
        val db = a.db
        val s = Form.amount(a, v["salary"]) ?: return false
        val p = v["payday"]?.num()?.toInt() ?: 1
        if (p !in 1..28) { toast(a, "Salary day must be 1 to 28"); return false }
        db.setSetting("name", v["name"] ?: ""); db.setSetting("salary", s.toString())
        db.setSetting("payday", p.toString())
        db.setSetting("save_target", (v["target"]?.num() ?: 0.0).toString())
        // from now on a later change of the phone's language or an update can't change these
        db.setSetting("lang", Lang.code); db.setSetting("currency", Cur.code)
        db.setSetting("setup_done", "1")
        return true
    }

    // ---------------- About ----------------
    fun about(a: MainActivity): View {
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val c = a.card(); c.gravity = Gravity.CENTER_HORIZONTAL
        val icon = android.widget.ImageView(a)
        icon.setImageDrawable(a.packageManager.getApplicationIcon(a.packageName))
        c.add(icon, w = a.dp(84), h = a.dp(84), t = 8)
        c.add(a.tv("Budget App", 22f, Ui.TEXT, true).also { it.gravity = Gravity.CENTER }, w = WRAP, t = 8)
        c.add(a.tv(tr("Version {0}", Updater.installedName(a)), 13f, Ui.MUTED), w = WRAP, t = 2)
        c.add(a.tv("A simple, private budget planner for salaried people. All your data stays on this phone. No account, no internet needed.", 13.5f, Ui.TEXT).also { it.gravity = Gravity.CENTER }, t = 14)
        body.addCard(c)
        val cr = a.card()
        cr.addView(a.titleRow("Credits"))
        cr.add(a.listRow(a.iconBox("👨‍💻", Ui.PRIMARY, 40), CREDIT, null, null), t = 4)
        val wa = a.listRow(a.iconBox("💬", 0xFF25D366.toInt(), 40), "Chat on WhatsApp", null, a.tv("›", 20f, Ui.MUTED))
        wa.setOnClickListener { chat(a) }
        cr.add(wa)
        val mail = a.listRow(a.iconBox("✉️", 0xFF4F7CFF.toInt(), 40), Lang.ltr(EMAIL), "Email", a.tv("›", 20f, Ui.MUTED))
        mail.setOnClickListener {
            try { a.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$EMAIL"))) } catch (e: Exception) { }
        }
        cr.add(mail)
        body.addCard(cr)
        if (!Store.PLAY) body.add(a.button("Check for updates", false) { Updater.check(a, manual = true) }, l = 14, r = 14)
        return a.pageOf(a.subHeader("About"), body)
    }

    /** Opens the chat in WhatsApp itself: in a browser the link would show the number. */
    private fun chat(a: MainActivity) {
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$WHATSAPP")).setPackage(pkg)); return } catch (e: Exception) { }
        }
        toast(a, "WhatsApp isn't installed")
    }
}
