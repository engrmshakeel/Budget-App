package pk.shakeel.budget

import android.graphics.Color
import android.view.Gravity
import android.view.View
import java.time.YearMonth

/** Expense plan for a month (defaults to next month). */
object Plan {
    var month: YearMonth = YearMonth.now().plusMonths(1)

    fun items(db: Db, ym: YearMonth) = db.q(
        "SELECT p.*, c.name AS cat, c.icon AS icon, c.color AS color FROM plan p LEFT JOIN category c ON c.id=p.category_id " +
            "WHERE p.month=? ORDER BY c.name, p.id", ym.toString()
    )

    fun total(db: Db, ym: YearMonth) = db.num("SELECT SUM(amount) FROM plan WHERE month=?", ym.toString())

    /** Small card for the Home dashboard. */
    fun homeCard(a: MainActivity): View {
        val db = a.db
        val ym = YearMonth.now().plusMonths(1)
        val planned = total(db, ym)
        val income = db.income(ym)
        val left = income - planned - db.saveTarget
        val c = a.card()
        c.addView(a.titleRow(tr("Plan for {0}", ym.format(Ui.MONTH)), if (planned > 0) "Edit ›" else "Start ›") { month = ym; a.open("plan") })
        if (planned <= 0) {
            c.add(a.emptyNote("Plan next month's expenses before your salary arrives: bills, groceries, fees, and anything else."), t = 6)
            return c
        }
        val r = a.hbox()
        fun stat(label: String, v: Double, col: Int) {
            val b = a.vbox(); b.gravity = Gravity.CENTER_HORIZONTAL
            b.add(a.tv(label, 11f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, w = WRAP)
            b.add(a.tv(Ui.money(v), 14f, col, true).also { it.gravity = Gravity.CENTER }, w = WRAP, t = 3)
            r.add(b, w = 0, weight = 1f)
        }
        stat("Income", income, Ui.GREEN); stat("Planned", planned, Ui.RED); stat("Left over", left, if (left >= 0) Ui.PRIMARY else Ui.RED)
        c.add(r, t = 8)
        c.add(a.progress(if (income > 0) (planned / income).toFloat() else 1f, if (left >= 0) Ui.PRIMARY else Ui.RED, 8), t = 10)
        return c
    }

    fun page(a: MainActivity): View {
        val db = a.db
        val ym = month
        val isPast = !ym.isAfter(YearMonth.now())
        val body = a.vbox(); body.add(View(a), h = a.dp(12))

        // month switcher
        val sw = a.hbox(); sw.gravity = Gravity.CENTER
        val prev = a.tv("  ‹  ", 22f, Ui.PRIMARY, true); prev.setOnClickListener { month = month.minusMonths(1); a.render() }
        val next = a.tv("  ›  ", 22f, Ui.PRIMARY, true); next.setOnClickListener { month = month.plusMonths(1); a.render() }
        val lbl = a.tv(ym.format(Ui.MONTH) + when (ym) { YearMonth.now() -> tr(" (this month)"); YearMonth.now().plusMonths(1) -> tr(" (next month)"); else -> "" }, 16f, Ui.TEXT, true)
        sw.add(prev, w = WRAP); sw.add(lbl, w = WRAP); sw.add(next, w = WRAP)
        body.add(sw, b = 8)

        val items = items(db, ym)
        val planned = items.sumOf { it.d("amount") }
        val income = db.income(ym)
        val target = db.saveTarget
        val left = income - planned - target

        // summary
        val s = a.card()
        fun line(label: String, v: String, col: Int = Ui.TEXT, bold: Boolean = false) {
            val r = a.hbox(); r.setPaddingRelative(0, a.dp(3), 0, a.dp(3))
            r.add(a.tv(label, 13.5f, if (bold) Ui.TEXT else Ui.MUTED, bold), w = 0, weight = 1f)
            r.add(a.tv(v, 14f, col, true), w = WRAP)
            s.add(r)
        }
        line("Expected income", Ui.money(income), Ui.GREEN)
        line("Planned expenses", Ui.signed("- ", planned), Ui.RED)
        if (target > 0) line("Savings target", Ui.signed("- ", target), Ui.AMBER)
        s.add(a.divider(), h = 1, t = 6, b = 6)
        line(if (left >= 0) "Left over" else "Short by", Ui.money(Math.abs(left)), if (left >= 0) Ui.PRIMARY else Ui.RED, true)
        s.add(a.progress(if (income > 0) ((planned + target) / income).toFloat() else 1f, if (left >= 0) Ui.PRIMARY else Ui.RED, 8), t = 8)
        if (left < 0) s.add(a.tv("Your plan is more than your income. Reduce some items or the savings target.", 12f, Ui.RED), t = 6)
        if (income == db.salary && db.salary > 0) s.add(a.tv("Income = your monthly salary. Extra income added for this month is included automatically.", 11.5f, Ui.MUTED), t = 6)
        body.addCard(s)

        // quick fill
        val q = a.card()
        q.addView(a.titleRow("Quick fill"))
        val qr = a.hbox()
        qr.add(a.button("Add my bills", false) { fillBills(a, ym) }, w = 0, weight = 1f, r = 4)
        qr.add(a.button("Copy last plan", false) { copyPlan(a, ym) }, w = 0, weight = 1f, l = 4)
        q.add(qr, t = 10)
        q.add(a.button(tr("Use {0} spending", ym.minusMonths(1).format(Ui.MONTH)), false) { fromSpending(a, ym) }, t = 8)
        body.addCard(q)

        // items grouped by category
        val actual = if (isPast) db.spentByCategory(ym).associate { it.l("id") to it.d("spent") } else emptyMap()
        val c = a.card()
        c.addView(a.titleRow("Planned items", "+ Add") { editItem(a, null) })
        if (items.isEmpty()) c.add(a.emptyNote("No items yet. Use Quick fill or tap + Add."), t = 6)
        for ((catId, list) in items.groupBy { it.l("category_id") }) {
            val first = list[0]
            val sum = list.sumOf { it.d("amount") }
            val h = a.hbox(); h.setPaddingRelative(0, a.dp(12), 0, a.dp(4))
            h.add(a.tv((first.s("icon") + " " + tr(first.s("cat").ifEmpty { "Other" })).trim(), 13.5f, Ui.TEXT, true), w = 0, weight = 1f)
            if (isPast) {
                val sp = actual[catId] ?: 0.0
                h.add(a.tv(tr("spent {0} / {1}", Ui.plain(sp), Ui.plain(sum)), 12f, if (sp > sum) Ui.RED else Ui.GREEN, true), w = WRAP)
            } else h.add(a.tv(Ui.money(sum), 13f, Ui.TEXT, true), w = WRAP)
            c.add(h)
            if (isPast && sum > 0) c.add(a.progress(((actual[catId] ?: 0.0) / sum).toFloat(), if ((actual[catId] ?: 0.0) > sum) Ui.RED else Ui.PRIMARY, 6), b = 4)
            for (it in list) {
                val r = a.hbox(); r.setPaddingRelative(a.dp(8), a.dp(7), 0, a.dp(7))
                r.add(a.tv("• " + tr(it.s("name")), 13.5f).ellipsize1(), w = 0, weight = 1f)
                r.add(a.tv(Ui.money(it.d("amount")), 13.5f, Ui.MUTED), w = WRAP)
                r.setOnClickListener { _ -> editItem(a, it) }
                c.add(r)
            }
        }
        body.addCard(c)

        if (items.isNotEmpty()) {
            val b = a.card()
            b.addView(a.titleRow("Turn plan into budgets"))
            b.add(a.tv("Set each category's monthly budget to its planned total, so you get warnings at 80% and when you go over.", 12.5f, Ui.MUTED), t = 6)
            b.add(a.button("Use this plan as my budgets") { applyBudgets(a, ym) }, t = 10)
            body.addCard(b)
        }
        return a.pageOf(a.subHeader("Expense plan", "+ Add") { editItem(a, null) }, body)
    }

    fun editItem(a: MainActivity, x: Row?) {
        val db = a.db
        val cats = db.categories().map { it.s("id") to (it.s("icon") + " " + tr(it.s("name"))) }
        Form(a, if (x == null) tr("Add to {0} plan", month.format(Ui.MONTH)) else "Edit planned item")
            .text("name", "What for?", x?.s("name") ?: "", hint = "e.g. Monthly groceries")
            .text("amount", "Amount (Rs)", x?.let { Ui.num(it.d("amount")) } ?: "", number = true)
            .choice("cat", "Category", cats, x?.s("category_id") ?: "")
            .show(onDelete = if (x == null) null else ({ db.delete("plan", x.l("id")); a.refresh() })) { v ->
                if (!Form.required(a, v["name"], "what it's for")) return@show false
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val p = arrayOf<Pair<String, Any?>>("name" to v["name"], "amount" to amt, "category_id" to (v["cat"]?.toLongOrNull() ?: 0L))
                if (x == null) db.insert("plan", "month" to month.toString(), *p) else db.update("plan", x.l("id"), *p)
                a.refresh(); true
            }
    }

    private fun exists(db: Db, ym: YearMonth, name: String) =
        db.num("SELECT COUNT(*) FROM plan WHERE month=? AND name=?", ym.toString(), name) > 0

    private fun fillBills(a: MainActivity, ym: YearMonth) {
        val db = a.db; var n = 0
        for (b in db.bills()) if (!exists(db, ym, b.s("name"))) {
            val firstDue = b.s("last_paid").ifEmpty { b.s("due_month") }
            if (YearMonth.parse(firstDue) > ym) continue  // not due yet in this month
            db.insert("plan", "month" to ym.toString(), "name" to b.s("name"), "amount" to b.d("amount"), "category_id" to b.l("category_id")); n++
        }
        // planned loan installments and credit card dues too
        for (l in db.loans()) {
            val left = l.d("total") - l.d("paid")
            val inst = Math.min(l.d("installment"), left)
            val name = Lang.plain(tr("Repay {0}", l.s("person")))
            if (inst > 0 && !exists(db, ym, name) && !exists(db, ym, "Repay " + l.s("person"))) { db.insert("plan", "month" to ym.toString(), "name" to name, "amount" to inst, "category_id" to 0L); n++ }
        }
        toast(a, if (n == 0) "No new bills to add (add them in More → Recurring bills)" else tr("Added {0} item{1}", n, if (n == 1) "" else "s"))
        a.refresh()
    }

    private fun copyPlan(a: MainActivity, ym: YearMonth) {
        val db = a.db
        val src = items(db, ym.minusMonths(1))
        if (src.isEmpty()) { toast(a, tr("No plan for {0}", ym.minusMonths(1).format(Ui.MONTH))); return }
        var n = 0
        for (it in src) if (!exists(db, ym, it.s("name"))) {
            db.insert("plan", "month" to ym.toString(), "name" to it.s("name"), "amount" to it.d("amount"), "category_id" to it.l("category_id")); n++
        }
        toast(a, tr("Copied {0} item{1}", n, if (n == 1) "" else "s")); a.refresh()
    }

    private fun fromSpending(a: MainActivity, ym: YearMonth) {
        val db = a.db
        val rows = db.spentByCategory(ym.minusMonths(1)).filter { it.d("spent") > 0 }
        if (rows.isEmpty()) { toast(a, tr("No spending recorded in {0}", ym.minusMonths(1).format(Ui.MONTH))); return }
        var n = 0
        for (r in rows) {
            val name = r.s("name")
            if (exists(db, ym, name)) continue
            val rounded = Math.ceil(r.d("spent") / 500.0) * 500.0
            db.insert("plan", "month" to ym.toString(), "name" to name, "amount" to rounded, "category_id" to r.l("id")); n++
        }
        toast(a, tr("Added {0} categor{1} (rounded up to the nearest Rs 500)", n, if (n == 1) "y" else "ies")); a.refresh()
    }

    private fun applyBudgets(a: MainActivity, ym: YearMonth) {
        confirm(a, tr("Set category budgets from the {0} plan? Categories that aren't in the plan keep their current budget.", ym.format(Ui.MONTH))) {
            val db = a.db
            val sums = items(db, ym).filter { it.l("category_id") > 0 }.groupBy { it.l("category_id") }
            for ((id, list) in sums) db.update("category", id, "budget" to list.sumOf { it.d("amount") })
            toast(a, tr("Budgets updated for {0} categor{1}", sums.size, if (sums.size == 1) "y" else "ies"))
            a.refresh()
        }
    }
}
