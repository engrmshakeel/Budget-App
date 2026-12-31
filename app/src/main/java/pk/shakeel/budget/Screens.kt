package pk.shakeel.budget

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

object Screens {

    // =============================== HOME ===============================
    fun home(a: MainActivity): View {
        val db = a.db; val ym = a.ym
        val today = LocalDate.now()
        val isCurrent = ym == YearMonth.now()
        val income = db.income(ym); val spent = db.spent(ym)
        val loanPaid = db.loanPaid(ym); val saved = db.savedIn(ym)
        val remaining = income - spent - loanPaid - saved
        val payday = db.nextPayday(today)
        val daysToPay = ChronoUnit.DAYS.between(today, payday).toInt()
        val name = db.userName
        val salam = Lang.code == "ur" || (Lang.code == "en" && Cur.code == "PKR")
        val hello = if (name.isEmpty()) (if (salam) "Salam!" else "Hello!") else tr(if (salam) "Salam, {0}" else "Hello, {0}", name)
        val outflow = StringBuilder()
        outflow.append(tr("Income {0}", Ui.money(income)))
        val header = a.header(
            hello,
            if (isCurrent) tr("Payday in {0} day{1} ({2})", daysToPay, if (daysToPay == 1) "" else "s", payday.format(Ui.DAY)) else ym.format(Ui.MONTH),
            "Remaining this month", Ui.money(remaining),
            "after expenses, loan payments and savings", extraBottom = true
        )
        val body = a.vbox()

        // summary
        val sum = a.card()
        val row = a.hbox()
        fun stat(label: String, v: Double, c: Int) {
            val b = a.vbox(); b.gravity = Gravity.CENTER_HORIZONTAL
            b.add(a.tv(label, 11f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, w = WRAP)
            b.add(a.tv(Ui.money(v), 14.5f, c, true).also { it.gravity = Gravity.CENTER }, w = WRAP, t = 3)
            row.add(b, w = 0, weight = 1f)
        }
        stat("Income", income, Ui.GREEN); stat("Spent", spent + loanPaid, Ui.RED); stat("Saved", saved, Ui.AMBER)
        sum.add(row)
        val frac = if (income > 0) ((spent + loanPaid + saved) / income).toFloat() else 0f
        sum.add(a.progress(frac, if (frac > 0.9f) Ui.RED else Ui.PRIMARY, 10), t = 14)
        val r2 = a.hbox()
        r2.add(a.tv(tr("{0}% of income used", Math.round(frac * 100)), 11f, Ui.MUTED), w = 0, weight = 1f)
        if (isCurrent) r2.add(a.tv(tr("Day {0} of {1}", today.dayOfMonth, ym.lengthOfMonth()), 11f, Ui.MUTED), w = WRAP)
        sum.add(r2, t = 6)
        val sp = LinearLayout.LayoutParams(MATCH, WRAP)
        sp.setMargins(a.dp(14), -a.dp(50), a.dp(14), a.dp(12))
        body.addView(sum, sp)

        if (isCurrent) body.addCard(Quick.homeCard(a))
        body.addCard(quickAdd(a))

        // safe per day
        if (isCurrent) {
            val days = Math.max(1, daysToPay)
            val perDay = Math.max(0.0, remaining) / days
            val c = a.card()
            c.addView(a.listRow(a.iconBox("📅", Ui.PRIMARY, 42), tr("{0} / day", Ui.money(perDay)), "Safe to spend each day until payday", null).also {
                (((it.getChildAt(1) as LinearLayout).getChildAt(0)) as android.widget.TextView).apply { textSize = 18f; setTypeface(typeface, android.graphics.Typeface.BOLD) }
            })
            body.addCard(c)
        }

        Freelance.homeCard(a)?.let { body.addCard(it) }
        // cards with nothing in them stay off Home; everything is still under More
        if (db.todos(ym).isNotEmpty()) body.addCard(todoCard(a, 5))
        cardSummary(a)?.let { body.addCard(it) }
        loansSummary(a, LoanSide.OWE)?.let { body.addCard(it) }
        loansSummary(a, LoanSide.LENT)?.let { body.addCard(it) }
        if (db.spentByCategory(ym).any { it.d("spent") > 0 }) body.addCard(categoryCard(a, ym, "Reports ›") { a.tab = "reports"; a.render() })
        budgetsCard(a)?.let { body.addCard(it) }
        Plan.homeCard(a)?.let { body.addCard(it) }
        billsCard(a)?.let { body.addCard(it) }

        // recent
        val recent = db.recentExpenses(4)
        if (recent.isEmpty()) return a.pageOf(header, body)
        val rc = a.card()
        rc.addView(a.titleRow("Recent expenses", "See all ›") { a.tab = "expenses"; a.render() })
        recent.forEachIndexed { i, e ->
            if (i > 0) rc.add(a.divider(), h = 1)
            rc.add(expenseRow(a, e))
        }
        body.addCard(rc)
        return a.pageOf(header, body)
    }

    /** Shortcuts that open the entry forms straight from Home, in one small row. Project is only for people with company work. */
    private fun quickAdd(a: MainActivity): View {
        class Item(val icon: String, val color: Int, val label: String, val open: () -> Unit)
        val items = listOfNotNull(
            Item("💸", Ui.RED, "Expense") { editExpense(a, null) },
            Item("💵", Ui.GREEN, "Income") { editIncome(a, null) },
            Item("💰", Ui.ORANGE, "Savings") { savingTxn(a, null, deposit = true) },
            Item("🤝", 0xFF4F7CFF.toInt(), "Loan") { More.addLoan(a) },
            Item("🔔", 0xFF9B6BD6.toInt(), "Bill") { More.editBill(a, null) },
            Item("💻", 0xFF2BB3C0.toInt(), "Project") { Freelance.editProject(a, null) }.takeIf { Freelance.used(a.db) }
        )
        val c = a.card()
        c.addView(a.titleRow("Quick add"))
        val r = a.hbox()
        val size = a.fitSize(items.map { it.label }, 12f, 9f, (a.resources.displayMetrics.widthPixels - a.dp(62)) / items.size - a.dp(3))
        for (it in items) {
            val b = a.vbox(); b.gravity = Gravity.CENTER_HORIZONTAL
            b.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.tint(Ui.PRIMARY)), null, rounded(Color.WHITE, a.dpf(14f)))
            b.setPadding(0, a.dp(6), 0, a.dp(6))
            b.add(a.iconBox(it.icon, it.color, 42), w = WRAP)
            b.add(a.tv(it.label, size, Ui.TEXT, true).also { t -> t.gravity = Gravity.CENTER }.ellipsize1(), t = 4)
            b.setOnClickListener { _ -> it.open() }
            r.add(b, w = 0, weight = 1f)
        }
        c.add(r, t = 6)
        return c
    }

    fun expenseRow(a: MainActivity, e: Row): View {
        val sub = Ui.nice(e.s("date")) + (if (e.s("note").isNotEmpty()) " · " + e.s("note") else "") +
            (if (e.s("method") != "Cash" && e.s("method").isNotEmpty()) " · " + tr(e.s("method").let { if (it == "Wallet") Cur.walletName else it }) else "")
        val r = a.listRow(a.iconBox(e.s("icon").ifEmpty { "📦" }, e.i("color").takeIf { it != 0 } ?: Ui.MUTED, 36),
            e.s("cat").ifEmpty { "Uncategorised" }, sub, a.tv(Ui.signed("- ", e.d("amount")), 13.5f, Ui.RED, true))
        r.setOnClickListener { editExpense(a, e) }
        return r
    }

    fun todoCard(a: MainActivity, limit: Int): View {
        val db = a.db
        val c = a.card()
        c.addView(a.titleRow("To-do this month", "+ Add") { More.editTodo(a, null) })
        val list = db.todos(a.ym)
        if (list.isEmpty()) c.add(a.emptyNote("Nothing planned. Add reminders like bills to pay or money to return."), t = 6)
        list.take(limit).forEachIndexed { i, t ->
            if (i > 0) c.add(a.divider(), h = 1)
            c.add(todoRow(a, t))
        }
        if (list.size > limit) c.add(a.tv(tr("See all {0} ›", list.size), 13f, Ui.PRIMARY, true).clickable { a.open("todo") }, t = 6)
        return c
    }

    fun todoRow(a: MainActivity, t: Row): View {
        val r = a.hbox()
        val cb = CheckBox(a)
        cb.isChecked = t.i("done") == 1
        cb.setOnCheckedChangeListener { _, on -> a.db.update("todo", t.l("id"), "done" to (if (on) 1 else 0)); a.refresh() }
        r.add(cb, w = WRAP)
        val title = a.tv(t.s("title"), 14f, if (t.i("done") == 1) 0xFF9CA3AF.toInt() else Ui.TEXT)
        if (t.i("done") == 1) title.paintFlags = title.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
        r.add(title, w = 0, weight = 1f)
        val due = Ui.parse(t.s("due"))
        if (due != null) {
            val late = t.i("done") == 0 && due.isBefore(LocalDate.now())
            r.add(a.tv(due.format(Ui.DAY), 11.5f, if (late) Ui.RED else Ui.MUTED), w = WRAP)
        }
        r.setOnClickListener { More.editTodo(a, t) }
        return r
    }

    fun cardSummary(a: MainActivity): View? {
        val cards = a.db.cards()
        if (cards.isEmpty()) return null
        val c = a.card()
        c.addView(a.titleRow("Credit card", "Details ›") { a.open("cards") })
        for (cd in cards) c.add(More.cardVisual(a, cd), t = 10)
        return c
    }

    fun loansSummary(a: MainActivity, side: LoanSide): View? {
        val owe = side == LoanSide.OWE
        val textCol = if (owe) 0xFFB83232.toInt() else 0xFF0F6B58.toInt()
        val loans = a.db.loans(side).filter { it.d("total") - it.d("paid") > Cur.tiny }
        if (loans.isEmpty()) return null
        val c = a.card()
        c.addView(a.titleRow(if (owe) "Loans to pay" else "Loans to receive", "All ›") { a.open("loans") })
        val total = loans.sumOf { it.d("total") - it.d("paid") }
        val tot = a.hbox()
        tot.background = rounded(if (owe) 0xFFFDECEC.toInt() else 0xFFE7F5F0.toInt(), a.dpf(10f))
        tot.setPaddingRelative(a.dp(12), a.dp(8), a.dp(12), a.dp(8))
        tot.add(a.tv(if (owe) "Total you owe" else "Total others owe you", 12.5f, textCol), w = 0, weight = 1f)
        tot.add(a.tv(Ui.money(total), 13f, textCol, true), w = WRAP)
        c.add(tot, t = 10, b = 4)
        loans.take(4).forEachIndexed { i, l ->
            if (i > 0) c.add(a.divider(), h = 1)
            c.add(More.loanRow(a, l, i, side))
        }
        return c
    }

    fun categoryCard(a: MainActivity, ym: YearMonth, action: String?, onAction: (() -> Unit)?): View {
        val rows = a.db.spentByCategory(ym).filter { it.d("spent") > 0 }
        val total = rows.sumOf { it.d("spent") }
        val c = a.card()
        c.addView(a.titleRow("Spending by category", action, onAction))
        if (rows.isEmpty()) { c.add(a.emptyNote("No spending recorded this month."), t = 6); return c }
        val r = a.hbox()
        val top = rows.take(5)
        val others = rows.drop(5).sumOf { it.d("spent") }
        val vals = top.map { it.d("spent") to it.i("color") }.toMutableList()
        if (others > 0) vals.add(others to 0xFFCBD5E1.toInt())
        val donut = DonutView(a, vals, "Spent", Ui.money(total))
        r.add(donut, w = a.dp(124), h = a.dp(124), r = 14)
        val legend = a.vbox()
        for (x in top) {
            val lr = a.hbox()
            val dot = View(a); dot.background = rounded(x.i("color"), a.dpf(3f))
            lr.add(dot, w = a.dp(9), h = a.dp(9), r = 6)
            lr.add(a.tv(x.s("name"), 12.5f).ellipsize1(), w = 0, weight = 1f)
            lr.add(a.tv(Ui.plain(x.d("spent")), 12.5f, Ui.TEXT, true), w = WRAP)
            legend.add(lr, t = 3, b = 3)
        }
        if (others > 0) {
            val lr = a.hbox()
            val dot = View(a); dot.background = rounded(0xFFCBD5E1.toInt(), a.dpf(3f))
            lr.add(dot, w = a.dp(9), h = a.dp(9), r = 6)
            lr.add(a.tv("Others", 12.5f), w = 0, weight = 1f)
            lr.add(a.tv(Ui.plain(others), 12.5f, Ui.TEXT, true), w = WRAP)
            legend.add(lr, t = 3, b = 3)
        }
        r.add(legend, w = 0, weight = 1f)
        c.add(r, t = 10)
        return c
    }

    /** Spending exactly the budget is still within it. Compared as shown on screen. */
    fun overBudget(spent: Double, budget: Double) = Ui.round(spent) > Ui.round(budget)

    fun budgetsCard(a: MainActivity): View? {
        val rows = a.db.spentByCategory(a.ym).filter { it.d("budget") > 0 }
        if (rows.isEmpty()) return null
        val c = a.card()
        c.addView(a.titleRow("Budgets", "Edit ›") { a.open("categories") })
        for (x in rows.sortedByDescending { it.d("spent") / it.d("budget") }) {
            val f = (x.d("spent") / x.d("budget")).toFloat()
            val over = overBudget(x.d("spent"), x.d("budget"))
            val col = when { over -> Ui.RED; f >= 0.8f -> Ui.ORANGE; else -> Ui.PRIMARY }
            val t = a.hbox()
            t.add(a.tv(x.s("icon") + " " + tr(x.s("name")), 13.5f, Ui.TEXT, true), w = WRAP)
            if (over) t.add(a.pill("Over budget", Ui.RED, 0xFFFDECEC.toInt()), w = WRAP, l = 6)
            else if (f >= 0.8f) t.add(a.pill(tr("{0}% used", Math.round(f * 100)), Ui.AMBER, 0xFFFDF2E1.toInt()), w = WRAP, l = 6)
            t.add(a.spacer(), w = 0, weight = 1f)
            t.add(a.tv(Ui.plain(x.d("spent")) + " / " + Ui.plain(x.d("budget")), 12.5f, Ui.MUTED), w = WRAP)
            c.add(t, t = 10)
            c.add(a.progress(f, col, 7), t = 5)
        }
        return c
    }

    fun billsCard(a: MainActivity): View? {
        val bills = a.db.bills()
        if (bills.isEmpty()) return null
        val c = a.card()
        c.addView(a.titleRow("Upcoming bills", "All ›") { a.open("bills") })
        val upcoming = bills.map { it to More.billDue(it) }.sortedBy { it.second }.take(4)
        upcoming.forEachIndexed { i, (b, due) ->
            if (i > 0) c.add(a.divider(), h = 1)
            c.add(More.billRow(a, b, due))
        }
        return c
    }

    // =============================== EXPENSES ===============================
    var expenseMode = "expenses"
    var catFilter = 0L

    fun expenses(a: MainActivity): View {
        val db = a.db; val ym = a.ym
        val isExp = expenseMode == "expenses"
        val header = a.header(
            if (isExp) "Expenses" else "Income", "",
            if (isExp) tr("Spent in {0}", ym.format(Ui.MONTH)) else tr("Income in {0}", ym.format(Ui.MONTH)),
            Ui.money(if (isExp) db.spent(ym) else db.income(ym)), null
        )
        val body = a.vbox()
        // segmented control
        val seg = a.hbox()
        seg.background = rounded(0xFFE9ECF1.toInt(), a.dpf(12f))
        seg.setPaddingRelative(a.dp(4), a.dp(4), a.dp(4), a.dp(4))
        for ((k, label) in listOf("expenses" to "Expenses", "income" to "Income")) {
            val on = expenseMode == k
            val t = a.tv(label, 14f, if (on) Ui.PRIMARY else Ui.MUTED, true)
            t.gravity = Gravity.CENTER
            t.setPaddingRelative(0, a.dp(8), 0, a.dp(8))
            if (on) t.background = rounded(Color.WHITE, a.dpf(10f))
            t.setOnClickListener { expenseMode = k; a.render() }
            seg.add(t, w = 0, weight = 1f)
        }
        body.add(seg, l = 14, t = 12, r = 14, b = 12)

        if (isExp) {
            // category chips
            val chips = android.widget.HorizontalScrollView(a)
            chips.isHorizontalScrollBarEnabled = false
            val cr = a.hbox(); cr.setPaddingRelative(a.dp(14), 0, a.dp(14), 0)
            val cats = listOf(Row(mapOf("id" to 0L, "name" to "All", "icon" to ""))) + db.categories()
            for (cat in cats) {
                val on = catFilter == cat.l("id")
                val t = a.tv((cat.s("icon") + " " + tr(cat.s("name"))).trim(), 12.5f, if (on) Color.WHITE else Ui.TEXT)
                t.background = rounded(if (on) Ui.PRIMARY else Color.WHITE, a.dpf(16f), if (on) 0 else 1, Ui.TRACK)
                t.setPaddingRelative(a.dp(12), a.dp(6), a.dp(12), a.dp(6))
                t.setOnClickListener { catFilter = cat.l("id"); a.render() }
                cr.add(t, w = WRAP, r = 6)
            }
            chips.addView(cr)
            body.add(chips, b = 10)

            val list = db.expenses(ym).filter { catFilter == 0L || it.l("category_id") == catFilter }
            if (list.isEmpty()) {
                val c = a.card(); c.add(a.emptyNote("No expenses for this month yet. Tap + to add one.")); body.addCard(c)
            }
            for ((date, items) in list.groupBy { it.s("date") }) {
                val c = a.card()
                val h = a.hbox()
                h.add(a.tv(Ui.nice(date), 13f, Ui.MUTED, true), w = 0, weight = 1f)
                h.add(a.tv(Ui.money(items.sumOf { it.d("amount") }), 13f, Ui.MUTED), w = WRAP)
                c.add(h)
                items.forEachIndexed { i, e -> if (i > 0) c.add(a.divider(), h = 1); c.add(expenseRow(a, e)) }
                body.addCard(c)
            }
        } else {
            val c = a.card()
            c.addView(a.titleRow("Monthly salary", "Edit ›") { More.editSalary(a) })
            c.add(a.listRow(a.iconBox("💼", Ui.PRIMARY), Ui.money(db.salary), tr("Counted every month · payday on day {0}", db.payday), null), t = 4)
            body.addCard(c)
            val fl = db.freelanceIncome(ym)
            val fc = a.card()
            fc.addView(a.titleRow("Company projects", "Open ›") { a.open("work") })
            val projs = Freelance.incomeProjects(db, ym)
            if (projs.isEmpty()) fc.add(a.emptyNote("Every company project you add is counted here as income, in the month of its date."), t = 6)
            else {
                fc.add(a.listRow(a.iconBox("💻", Ui.PRIMARY), Ui.money(fl), tr("{0} project{1} in {2}", projs.size, if (projs.size == 1) "" else "s", ym.format(Ui.MONTH)), null), t = 4)
                projs.forEach { w ->
                    fc.add(a.divider(), h = 1)
                    val r = a.listRow(a.iconBox("💵", Ui.GREEN, 36), w.s("company").ifEmpty { tr("Company") } + " · " + w.s("title").ifEmpty { tr("Website project") },
                        Ui.nice(w.s("date")) + " · " + tr(w.s("status").ifEmpty { Freelance.NOT_PAID }), a.tv(Ui.signed("+ ", w.d("amount")), 13.5f, Ui.GREEN, true))
                    r.setOnClickListener { Freelance.projectMenu(a, w) }
                    fc.add(r)
                }
            }
            body.addCard(fc)
            val c2 = a.card()
            c2.addView(a.titleRow("Other income", "+ Add") { editIncome(a, null) })
            val list = db.q("SELECT * FROM income WHERE date LIKE ? ORDER BY date DESC", db.mk(ym))
            if (list.isEmpty()) c2.add(a.emptyNote("Bonus, freelance, profit or gifts go here."), t = 6)
            list.forEachIndexed { i, x ->
                if (i > 0) c2.add(a.divider(), h = 1)
                val r = a.listRow(a.iconBox("💵", Ui.GREEN, 36), x.s("source"), Ui.nice(x.s("date")) + if (x.s("note").isNotEmpty()) " · " + x.s("note") else "",
                    a.tv(Ui.signed("+ ", x.d("amount")), 13.5f, Ui.GREEN, true))
                r.setOnClickListener { editIncome(a, x) }
                c2.add(r)
            }
            body.addCard(c2)
        }
        return a.pageOf(header, body)
    }

    fun addExpense(a: MainActivity) = if (expenseMode == "income" && a.tab == "expenses") editIncome(a, null) else editExpense(a, null)

    fun editExpense(a: MainActivity, e: Row?, presetCard: Long = 0L) {
        val db = a.db
        val cats = db.categories().map { it.s("id") to (it.s("icon") + " " + tr(it.s("name"))) }
        val methods = mutableListOf("Cash" to "Cash", "Bank" to "Bank / Debit card", "Wallet" to Cur.walletName)
        for (cd in db.cards()) methods.add("card:" + cd.s("id") to "💳 " + cd.s("name"))
        val curMethod = if (e != null && e.l("card_id") > 0) "card:" + e.s("card_id") else if (e == null && presetCard > 0) "card:$presetCard" else e?.s("method") ?: "Cash"
        val defDate = if (a.ym == YearMonth.now()) LocalDate.now().toString() else a.ym.atDay(1).toString()
        val f = Form(a, if (e == null) "Add expense" else "Edit expense")
            .text("amount", "Amount (Rs)", e?.let { Ui.num(it.d("amount")) } ?: "", number = true)
            .choice("cat", "Category", cats, e?.s("category_id") ?: (if (catFilter > 0) catFilter.toString()
                else if (presetCard > 0) CardBill.spendingId(db).let { if (it > 0) it.toString() else "" }
                else db.categories().firstOrNull { it.s("name") == "Food & Dining" }?.s("id") ?: ""))
            .more { Form.summary("Date" to Ui.nice(value("date")), "Payment" to tr(methods.firstOrNull { it.first == value("method") }?.second ?: "")) + noteHint() }
            .date("date", "Date", e?.s("date") ?: defDate)
            .choice("method", "Paid with", methods, curMethod)
            .text("note", "Note (optional)", e?.s("note") ?: "", hint = "e.g. Supermarket")
        f.show(onDelete = if (e == null) null else ({ db.delete("expense", e.l("id")); CardBill.onExpenseDeleted(db, e.l("id")); a.refresh() })) { v ->
            val amt = Form.amount(a, v["amount"]) ?: return@show false
            if (amt == 0.0) { toast(a, "Amount can't be zero"); return@show false }
            val m = v["method"] ?: "Cash"
            val cardId = if (m.startsWith("card:")) m.removePrefix("card:").toLong() else 0L
            val method = if (cardId > 0) "Credit card" else m
            val pairs = arrayOf<Pair<String, Any?>>(
                "amount" to amt, "category_id" to (v["cat"]?.toLongOrNull() ?: 0L), "date" to v["date"],
                "note" to v["note"], "method" to method, "card_id" to cardId
            )
            val id = if (e == null) db.insert("expense", *pairs) else { db.update("expense", e.l("id"), *pairs); e.l("id") }
            if (e == null) checkBudget(a, v["cat"]?.toLongOrNull() ?: 0L, v["date"] ?: "")
            CardBill.afterExpenseSaved(a, id, v["cat"]?.toLongOrNull() ?: 0L, amt, v["date"] ?: "") { a.refresh() }
            true
        }
    }

    fun checkBudget(a: MainActivity, catId: Long, date: String) {
        val cat = a.db.category(catId) ?: return
        val budget = cat.d("budget"); if (budget <= 0) return
        val ym = Ui.parse(date)?.let { YearMonth.from(it) } ?: return
        val spent = a.db.num("SELECT SUM(amount) FROM expense WHERE category_id=? AND date LIKE ?", catId, a.db.mk(ym))
        val f = spent / budget
        if (overBudget(spent, budget)) toast(a, tr("⚠️ {0} is over budget ({1} of {2})", tr(cat.s("name")), Ui.money(spent), Ui.money(budget)))
        else if (f >= 0.8) toast(a, tr("{0}: {1}% of budget used", tr(cat.s("name")), Math.round(f * 100)))
    }

    fun editIncome(a: MainActivity, x: Row?) {
        val db = a.db
        Form(a, if (x == null) "Add income" else "Edit income")
            .text("amount", "Amount (Rs)", x?.let { Ui.num(it.d("amount")) } ?: "", number = true)
            .text("source", "Source", x?.s("source") ?: "", hint = "Bonus, freelance, profit…")
            .more { Form.summary("Date" to Ui.nice(value("date"))) + noteHint() }
            .date("date", "Date", x?.s("date") ?: LocalDate.now().toString())
            .text("note", "Note (optional)", x?.s("note") ?: "")
            .show(onDelete = if (x == null) null else ({ db.delete("income", x.l("id")); a.refresh() })) { v ->
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val src = v["source"].takeUnless { it.isNullOrBlank() } ?: "Other income"
                val p = arrayOf<Pair<String, Any?>>("amount" to amt, "source" to src, "date" to v["date"], "note" to v["note"])
                if (x == null) db.insert("income", *p) else db.update("income", x.l("id"), *p)
                a.refresh(); true
            }
    }

    // =============================== SAVINGS ===============================
    fun savings(a: MainActivity): View {
        val db = a.db; val ym = a.ym
        val total = db.totalSavings(); val month = db.savedIn(ym); val target = db.saveTarget
        val header = a.header("Savings", "Your money set aside", "Total savings", Ui.money(total),
            tr("{0} this month", Ui.signed(if (month >= 0) "+ " else "", month)) + (if (target > 0) tr(" · target {0}", Ui.money(target)) else ""), extraBottom = true)
        val body = a.vbox()
        val tc = a.card()
        tc.addView(a.titleRow("This month's target", "Edit ›") { editSaveTarget(a) })
        if (target > 0) {
            val r = a.hbox()
            r.add(a.tv(tr("{0} of {1}", Ui.money(month), Ui.plain(target)), 14f, Ui.TEXT, true), w = 0, weight = 1f)
            r.add(a.tv("${Math.round(month / target * 100)}%", 13f, Ui.MUTED), w = WRAP)
            tc.add(r, t = 8)
            tc.add(a.progress((month / target).toFloat(), Ui.PRIMARY, 8), t = 6)
        } else tc.add(a.emptyNote("Set how much you want to save every month."), t = 6)
        val btns = a.hbox()
        btns.add(a.button("+ Add to savings") { savingTxn(a, null, true) }, w = 0, weight = 1f, r = 5)
        btns.add(a.button("− Withdraw", false) { savingTxn(a, null, false) }, w = 0, weight = 1f, l = 5)
        tc.add(btns, t = 14)
        val sp = LinearLayout.LayoutParams(MATCH, WRAP)
        sp.setMargins(a.dp(14), -a.dp(50), a.dp(14), a.dp(12))
        body.addView(tc, sp)

        val gc = a.card()
        gc.addView(a.titleRow("Savings goals", "+ New goal") { editGoal(a, null) })
        val goals = db.goals()
        goals.forEachIndexed { i, g ->
            if (i > 0) gc.add(a.divider(), h = 1)
            val col = Ui.PALETTE[(i + 3) % Ui.PALETTE.size]
            val saved = g.d("saved"); val tgt = g.d("target")
            val r = a.hbox(); r.setPaddingRelative(0, a.dp(10), 0, a.dp(10))
            r.add(a.iconBox(g.s("icon").ifEmpty { "🎯" }, col, 40), w = WRAP, r = 12)
            val mid = a.vbox()
            mid.add(a.tv(g.s("name"), 14f))
            val d = Ui.parse(g.s("target_date"))
            val sub = if (tgt > 0) tr("{0} of {1}", Ui.money(saved), Ui.plain(tgt)) + (if (d != null) tr(" · by {0}", d.format(Ui.MONTH)) else "") else Ui.money(saved) + tr(" · no fixed target")
            mid.add(a.tv(sub, 11.5f, Ui.MUTED), t = 2)
            val plan = goalPlan(db, g)
            if (plan != null) mid.add(a.tv(tr("{0}/month · {1} month{2} left ({3})", Ui.money(g.d("monthly")), plan.first,
                if (plan.first == 1L) "" else "s", plan.second.format(Ui.MONTH)), 11f, Ui.PRIMARY), t = 1)
            // with a monthly amount, the date hint is only needed when that amount is too small
            if (tgt > 0 && d != null && saved < tgt && (plan == null || plan.second > YearMonth.from(d))) {
                val months = Math.max(1L, ChronoUnit.MONTHS.between(YearMonth.now(), YearMonth.from(d)))
                mid.add(a.tv(tr("Save {0}/month to reach it", Ui.money((tgt - saved) / months)), 11f, Ui.PRIMARY), t = 1)
            }
            mid.add(a.progress(if (tgt > 0) (saved / tgt).toFloat() else 0.08f, col, 7), t = 6)
            r.add(mid, w = 0, weight = 1f)
            r.add(a.tv(if (tgt > 0) "${Math.round(saved / tgt * 100)}%" else "—", 13f, Ui.PRIMARY, true), w = WRAP, l = 10)
            r.setOnClickListener { goalMenu(a, g) }
            gc.add(r)
        }
        if (goals.isEmpty()) gc.add(a.emptyNote("Create goals like Emergency fund, Bike or Travel."), t = 6)
        body.addCard(gc)

        // per-month chart (last 6 months)
        val ch = a.card()
        ch.addView(a.titleRow("Saved per month"))
        val months = (5 downTo 0).map { ym.minusMonths(it.toLong()) }
        val vals = months.map { Math.max(0.0, db.savedIn(it)) }
        ch.add(BarsView(a, months.map { it.format(Ui.MON) }, listOf(vals), listOf(Ui.PRIMARY), true), h = a.dp(130), t = 10)
        body.addCard(ch)

        val act = a.card()
        act.addView(a.titleRow("Recent activity"))
        val tx = db.q("SELECT s.*, g.name AS goal FROM saving s LEFT JOIN goal g ON g.id=s.goal_id ORDER BY s.date DESC, s.id DESC LIMIT 8")
        if (tx.isEmpty()) act.add(a.emptyNote("No savings yet."), t = 6)
        tx.forEachIndexed { i, x ->
            if (i > 0) act.add(a.divider(), h = 1)
            val inc = x.d("amount") >= 0
            val r = a.listRow(a.iconBox(if (inc) "⬆️" else "⬇️", if (inc) Ui.GREEN else Ui.RED, 36),
                tr(if (inc) "Added to {0}" else "Withdrawn from {0}", tr(x.s("goal").ifEmpty { "savings" })),
                Ui.nice(x.s("date")) + if (x.s("note").isNotEmpty()) " · " + x.s("note") else "",
                a.tv(Ui.signed(if (inc) "+ " else "", x.d("amount")), 13.5f, if (inc) Ui.GREEN else Ui.RED, true))
            r.setOnClickListener { savingTxn(a, x, inc) }
            act.add(r)
        }
        body.addCard(act)
        return a.pageOf(header, body)
    }

    /** For a goal with a monthly amount: months still needed and the month it completes. Null without a plan or once reached. */
    fun goalPlan(db: Db, g: Row): Pair<Long, YearMonth>? {
        val monthly = g.d("monthly"); val left = g.d("target") - g.d("saved")
        if (monthly <= 0 || left <= 0) return null
        val n = Math.ceil(left / monthly).toLong()
        val now = YearMonth.now()
        val start = if (db.savedIn(now, g.l("id")) >= monthly) now.plusMonths(1) else now
        return n to start.plusMonths(n - 1)
    }

    private fun editSaveTarget(a: MainActivity) {
        Form(a, "Monthly savings target")
            .text("t", "Amount to save each month (Rs)", Ui.num(a.db.saveTarget), number = true)
            .show { v -> val x = Form.amount(a, v["t"]) ?: return@show false; a.db.setSetting("save_target", x.toString()); a.refresh(); true }
    }

    private fun goalMenu(a: MainActivity, g: Row) {
        android.app.AlertDialog.Builder(a).setTitle(tr(g.s("name")))
            .setItems(arrayOf(tr("Add money"), tr("Withdraw"), tr("Edit goal"))) { _, w ->
                when (w) { 0 -> savingTxn(a, null, true, g.l("id")); 1 -> savingTxn(a, null, false, g.l("id")); else -> editGoal(a, g) }
            }.show()
    }

    fun savingTxn(a: MainActivity, x: Row?, deposit: Boolean, goalId: Long = 0L) {
        val db = a.db
        val goals = db.goals().map { it.s("id") to (it.s("icon") + " " + tr(it.s("name"))) }
        if (goals.isEmpty()) { toast(a, "Create a savings goal first"); editGoal(a, null); return }
        // adding to a goal with a plan starts from its monthly amount
        val planned = db.goals().firstOrNull { deposit && it.l("id") == goalId && it.d("monthly") > 0 }?.let { Ui.num(it.d("monthly")) } ?: ""
        Form(a, if (x != null) "Edit entry" else if (deposit) "Add to savings" else "Withdraw from savings")
            .text("amount", "Amount (Rs)", x?.let { Ui.num(Math.abs(it.d("amount"))) } ?: planned, number = true)
            .choice("goal", "Goal", goals, x?.s("goal_id") ?: (if (goalId > 0) goalId.toString() else ""))
            .more { Form.summary("Date" to Ui.nice(value("date"))) + noteHint() }
            .date("date", "Date", x?.s("date") ?: LocalDate.now().toString())
            .text("note", "Note (optional)", x?.s("note") ?: "")
            .show(onDelete = if (x == null) null else ({ db.delete("saving", x.l("id")); a.refresh() })) { v ->
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val signed = if (deposit) amt else -amt
                val p = arrayOf<Pair<String, Any?>>("amount" to signed, "goal_id" to (v["goal"]?.toLongOrNull() ?: 0L), "date" to v["date"], "note" to v["note"])
                if (x == null) db.insert("saving", *p) else db.update("saving", x.l("id"), *p)
                a.refresh(); true
            }
    }

    fun editGoal(a: MainActivity, g: Row?) {
        val db = a.db
        Form(a, if (g == null) "New savings goal" else "Edit goal")
            .text("name", "Goal name", tr(g?.s("name") ?: ""), hint = "e.g. New bike")
            .icon("icon", g?.s("icon") ?: "🎯", Form.GOAL_ICONS)
            .text("target", "Target amount (Rs, optional)", g?.let { Ui.num(it.d("target")) } ?: "", number = true)
            .more { value("monthly").let { m -> if (m.isEmpty()) tr("Monthly amount") else tr("Monthly amount") + ": " + m } + " · " +
                tr("Target date") + (if (value("td").isEmpty()) "" else ": " + Ui.nice(value("td"))) }
            .text("monthly", "Amount you'll add each month (Rs, optional)", g?.d("monthly")?.takeIf { it > 0 }?.let { Ui.num(it) } ?: "", number = true)
            .note("Example: a laptop for 150,000 at 10,000 a month takes 15 months.")
            .date("td", "Target date (optional)", g?.s("target_date") ?: "", optional = true)
            .show(onDelete = if (g == null) null else ({
                db.exec("DELETE FROM saving WHERE goal_id=?", g.l("id")); db.delete("goal", g.l("id")); a.refresh()
            })) { v ->
                if (!Form.required(a, v["name"], "a goal name")) return@show false
                val tgt = v["target"]?.num() ?: 0.0
                val p = arrayOf<Pair<String, Any?>>("name" to (if (g != null && v["name"] == tr(g.s("name"))) g.s("name") else v["name"]), "icon" to v["icon"], "target" to tgt, "target_date" to v["td"],
                    "monthly" to (v["monthly"]?.num() ?: 0.0))
                if (g == null) db.insert("goal", *p) else db.update("goal", g.l("id"), *p)
                a.refresh(); true
            }
    }

    // =============================== REPORTS ===============================
    fun reports(a: MainActivity): View {
        val db = a.db; val ym = a.ym
        val inc = db.income(ym); val sp = db.spent(ym); val sv = db.savedIn(ym); val lp = db.loanPaid(ym)
        val header = a.header("Reports", "Where your money goes", tr("Net for {0}", ym.format(Ui.MONTH)), Ui.money(inc - sp - lp - sv),
            tr("Income {0} · Spent {1}", Ui.money(inc), Ui.money(sp)))
        val body = a.vbox()
        body.add(View(a), h = a.dp(12))
        body.addCard(categoryCard(a, ym, null, null))

        // category table with % and change vs last month
        val tc = a.card()
        tc.addView(a.titleRow("Category details"))
        val prev = db.spentByCategory(ym.minusMonths(1)).associate { it.l("id") to it.d("spent") }
        val rows = db.spentByCategory(ym).filter { it.d("spent") > 0 || (prev[it.l("id")] ?: 0.0) > 0 }
        if (rows.isEmpty()) tc.add(a.emptyNote("No data for this month."), t = 6)
        rows.forEachIndexed { i, r ->
            if (i > 0) tc.add(a.divider(), h = 1)
            val p = prev[r.l("id")] ?: 0.0
            val diff = r.d("spent") - p
            val sub = if (sp > 0) tr("{0}% of spending", Math.round(r.d("spent") / sp * 100)) else ""
            val ch = if (p > 0) (if (diff >= 0) "▲ " else "▼ ") + tr("{0} vs last month", Ui.money(Math.abs(diff))) else "new this month"
            val right = a.vbox(); right.gravity = Gravity.END
            right.add(a.tv(Ui.money(r.d("spent")), 13.5f, Ui.TEXT, true).also { it.gravity = Gravity.END }, w = WRAP)
            right.add(a.tv(ch, 10.5f, if (diff > 0) Ui.RED else Ui.GREEN).also { it.gravity = Gravity.END }, w = WRAP)
            tc.add(a.listRow(a.iconBox(r.s("icon"), r.i("color"), 34), r.s("name"), sub, right))
        }
        body.addCard(tc)

        // 6-month trend
        val trend = a.card()
        trend.addView(a.titleRow("Last 6 months"))
        val months = (5 downTo 0).map { ym.minusMonths(it.toLong()) }
        val lbl = months.map { it.format(Ui.MON) }
        trend.add(BarsView(a, lbl, listOf(months.map { db.income(it) }, months.map { db.spent(it) + db.loanPaid(it) }, months.map { Math.max(0.0, db.savedIn(it)) }),
            listOf(Ui.PRIMARY, Ui.RED, Ui.ORANGE)), h = a.dp(150), t = 10)
        val lg = a.hbox(); lg.gravity = Gravity.CENTER
        for ((n, c) in listOf("Income" to Ui.PRIMARY, "Spent" to Ui.RED, "Saved" to Ui.ORANGE)) {
            val dot = View(a); dot.background = rounded(c, a.dpf(3f))
            lg.add(dot, w = a.dp(9), h = a.dp(9), r = 5); lg.add(a.tv(n, 12f, Ui.MUTED), w = WRAP, r = 14)
        }
        trend.add(lg, t = 8)
        for (m in months.reversed()) {
            val i = db.income(m); val s = db.spent(m) + db.loanPaid(m); val v = db.savedIn(m)
            if (i == 0.0 && s == 0.0) continue
            val r = a.hbox(); r.setPaddingRelative(0, a.dp(6), 0, a.dp(6))
            r.add(a.tv(m.format(Ui.MONTH), 13f), w = 0, weight = 1f)
            r.add(a.tv(tr("Spent {0}", Ui.plain(s)), 12f, Ui.RED), w = WRAP, r = 10)
            r.add(a.tv(tr("Saved {0}", Ui.plain(v)), 12f, Ui.AMBER), w = WRAP)
            trend.add(r)
        }
        body.addCard(trend)

        val ex = a.card()
        ex.addView(a.titleRow("Export"))
        ex.add(a.tv("Save all your expenses as a CSV file you can open in Excel or Google Sheets.", 12.5f, Ui.MUTED), t = 6)
        ex.add(a.button("Export expenses to Excel (CSV)") { Backup.exportCsv(a) }, t = 10)
        body.addCard(ex)
        return a.pageOf(header, body)
    }
}
