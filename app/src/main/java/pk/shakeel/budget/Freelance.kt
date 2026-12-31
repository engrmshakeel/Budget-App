package pk.shakeel.budget

import android.app.AlertDialog
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Company work: companies you build websites for, projects under each company with an amount
 * and a status (Not Paid, Paid), totals, and PDF reports.
 * Tables keep their v1.4 names: client = company, work = project.
 */
object Freelance {
    const val DDL_CLIENT = "CREATE TABLE IF NOT EXISTS client(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, website TEXT, price REAL DEFAULT 0)"
    const val DDL_WORK = "CREATE TABLE IF NOT EXISTS work(id INTEGER PRIMARY KEY AUTOINCREMENT, client_id INTEGER, date TEXT, title TEXT, amount REAL, status TEXT DEFAULT 'Not Paid', paid_date TEXT DEFAULT '', description TEXT DEFAULT '')"
    const val DDL_PAY = "CREATE TABLE IF NOT EXISTS client_payment(id INTEGER PRIMARY KEY AUTOINCREMENT, client_id INTEGER, date TEXT, amount REAL, kind TEXT, note TEXT)"

    const val NOT_PAID = "Not Paid"; const val PAID = "Paid"
    val STATUSES = listOf(NOT_PAID, PAID)
    val DESCRIPTIONS = listOf("New website", "Website redesign", "Website migration", "Website fix", "Website maintenance")

    /** v1.4 → v1.5: add status columns; mark projects Paid oldest-first while old payments cover them. */
    fun migrateV5(db: SQLiteDatabase) {
        try { db.execSQL("ALTER TABLE work ADD COLUMN status TEXT DEFAULT 'Not Paid'") } catch (e: Exception) { }
        try { db.execSQL("ALTER TABLE work ADD COLUMN paid_date TEXT DEFAULT ''") } catch (e: Exception) { }
        db.execSQL("UPDATE work SET status='Not Paid' WHERE status IS NULL OR status=''")
        val clients = ArrayList<Long>()
        db.rawQuery("SELECT DISTINCT client_id FROM client_payment", null).use { while (it.moveToNext()) clients.add(it.getLong(0)) }
        for (cid in clients) {
            var left = 0.0; var lastDate = ""
            db.rawQuery("SELECT SUM(amount), MAX(date) FROM client_payment WHERE client_id=?", arrayOf(cid.toString())).use {
                if (it.moveToFirst()) { left = it.getDouble(0); lastDate = it.getString(1) ?: "" }
            }
            db.rawQuery("SELECT id, amount FROM work WHERE client_id=? ORDER BY date, id", arrayOf(cid.toString())).use {
                while (it.moveToNext()) {
                    val amt = it.getDouble(1)
                    if (amt > left + Cur.tiny) break
                    left -= amt
                    db.execSQL("UPDATE work SET status='Paid', paid_date=? WHERE id=?", arrayOf<Any>(lastDate, it.getLong(0)))
                }
            }
        }
    }

    /** v1.6: project description. */
    fun migrateV6(db: SQLiteDatabase) {
        try { db.execSQL("ALTER TABLE work ADD COLUMN description TEXT DEFAULT ''") } catch (e: Exception) { }
    }

    /** v1.7: Settled removed; Settled projects become Paid. */
    fun migrateV7(db: SQLiteDatabase) {
        db.execSQL("UPDATE work SET status='Paid', paid_date=CASE WHEN IFNULL(paid_date,'')='' THEN date ELSE paid_date END WHERE status='Settled'")
    }

    fun statusColor(s: String) = when (s) { PAID -> Ui.GREEN; else -> Ui.RED }
    fun statusBg(s: String) = when (s) { PAID -> 0xFFE7F5F0.toInt(); else -> 0xFFFDECEC.toInt() }

    // ---------- data ----------
    fun companies(db: Db) = db.q(
        "SELECT c.*, IFNULL((SELECT SUM(amount) FROM work w WHERE w.client_id=c.id),0) AS total, " +
            "IFNULL((SELECT SUM(amount) FROM work w WHERE w.client_id=c.id AND w.status='Not Paid'),0) AS unpaid, " +
            "(SELECT COUNT(*) FROM work w WHERE w.client_id=c.id) AS projects FROM client c ORDER BY c.name COLLATE NOCASE"
    )
    fun company(db: Db, id: Long) = companies(db).firstOrNull { it.l("id") == id }
    /** v1.12: every project counts as income in the month of its date, Paid or Not Paid. Status is only a record. */
    fun incomeIn(db: Db, ym: YearMonth) = db.num("SELECT SUM(amount) FROM work WHERE date LIKE ?", db.mk(ym))
    /** The projects behind incomeIn, for the Income list. */
    fun incomeProjects(db: Db, ym: YearMonth) = db.q("$WORK_SQL WHERE w.date LIKE ? ORDER BY w.date DESC, w.id DESC", db.mk(ym))
    fun totalUnpaid(db: Db) = db.num("SELECT SUM(amount) FROM work WHERE status='Not Paid'")

    const val WORK_SQL = "SELECT w.*, c.name AS company FROM work w LEFT JOIN client c ON c.id=w.client_id"

    class Totals(rows: List<Row>) {
        val all = rows.sumOf { it.d("amount") }
        val paid = rows.filter { it.s("status") == PAID }.sumOf { it.d("amount") }
        val unpaid = rows.filter { it.s("status").ifEmpty { NOT_PAID } == NOT_PAID }.sumOf { it.d("amount") }
        val count = rows.size
    }

    private fun totalsView(a: MainActivity, t: Totals): View {
        val box = a.vbox()
        box.background = rounded(Ui.BG, a.dpf(12f))
        box.setPaddingRelative(a.dp(12), a.dp(8), a.dp(12), a.dp(8))
        fun line(label: String, v: Double, col: Int, bold: Boolean = false) {
            val r = a.hbox(); r.setPaddingRelative(0, a.dp(3), 0, a.dp(3))
            r.add(a.tv(label, 13f, if (bold) Ui.TEXT else Ui.MUTED, bold), w = 0, weight = 1f)
            r.add(a.tv(Ui.money(v), 13.5f, col, true), w = WRAP)
            box.add(r)
        }
        line(tr("Total ({0} project{1})", t.count, if (t.count == 1) "" else "s"), t.all, Ui.TEXT, true)
        line("Paid", t.paid, statusColor(PAID)); line("Not Paid", t.unpaid, statusColor(NOT_PAID))
        return box
    }

    // ---------- Home card ----------
    /** True once a company has been added. */
    fun used(db: Db) = db.num("SELECT COUNT(*) FROM client") > 0

    fun homeCard(a: MainActivity): View? {
        val db = a.db
        if (!used(db)) return null
        val t = Totals(db.q("SELECT * FROM work WHERE date LIKE ?", db.mk(a.ym)))
        val c = a.card()
        c.addView(a.titleRow("Company work this month", "Open ›") { a.open("work") })
        val r = a.hbox()
        fun stat(label: String, v: Double, col: Int) {
            val b = a.vbox(); b.gravity = Gravity.CENTER_HORIZONTAL
            b.add(a.tv(label, 11f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, w = WRAP)
            b.add(a.tv(Ui.money(v), 14f, col, true).also { it.gravity = Gravity.CENTER }, w = WRAP, t = 3)
            r.add(b, w = 0, weight = 1f)
        }
        stat("Total", t.all, Ui.TEXT); stat("Paid", t.paid, statusColor(PAID)); stat("Not Paid", t.unpaid, statusColor(NOT_PAID))
        c.add(r, t = 8)
        c.add(a.button("+ Project", false) { editProject(a, null) }, t = 12)
        return c
    }

    // ---------- main page ----------
    fun page(a: MainActivity): View {
        val db = a.db; val ym = a.ym
        val body = a.vbox(); body.add(View(a), h = a.dp(12))

        val sw = a.hbox(); sw.gravity = Gravity.CENTER
        val prev = a.tv("  ‹  ", 22f, Ui.PRIMARY, true); prev.setOnClickListener { a.ym = a.ym.minusMonths(1); a.render() }
        val next = a.tv("  ›  ", 22f, Ui.PRIMARY, true); next.setOnClickListener { a.ym = a.ym.plusMonths(1); a.render() }
        sw.add(prev, w = WRAP); sw.add(a.tv(ym.format(Ui.MONTH), 16f, Ui.TEXT, true), w = WRAP); sw.add(next, w = WRAP)
        body.add(sw, b = 8)

        // companies
        val cc = a.card()
        cc.addView(a.titleRow("Companies", "+ Company") { editCompany(a, null) })
        val list = companies(db)
        if (list.isEmpty()) cc.add(a.emptyNote("Add the company you make websites for, then add its projects."), t = 6)
        list.forEachIndexed { i, co ->
            if (i > 0) cc.add(a.divider(), h = 1)
            val unpaid = co.d("unpaid")
            val right = a.tv(if (unpaid > Cur.tiny) tr("Not Paid {0}", Ui.money(unpaid)) else "All clear", 12.5f, if (unpaid > Cur.tiny) Ui.RED else Ui.GREEN, true)
            val row = a.listRow(initial(a, co.s("name"), i), co.s("name"), tr("{0} project{1} · {2}", co.i("projects"), if (co.i("projects") == 1) "" else "s", Ui.money(co.d("total"))), right)
            row.setOnClickListener { a.open("client:" + co.s("id")) }
            cc.add(row)
        }
        body.addCard(cc)

        // projects this month + totals at the end
        val wc = a.card()
        wc.addView(a.titleRow(tr("Projects in {0}", ym.format(Ui.MONTH)), "+ Project") { editProject(a, null) })
        val work = db.q("$WORK_SQL WHERE w.date LIKE ? ORDER BY w.date DESC, w.id DESC", db.mk(ym))
        if (work.isEmpty()) wc.add(a.emptyNote("No projects added for this month."), t = 6)
        work.forEachIndexed { i, w -> if (i > 0) wc.add(a.divider(), h = 1); wc.add(projectRow(a, w, true)) }
        if (work.isNotEmpty()) wc.add(totalsView(a, Totals(work)), t = 10)
        wc.add(a.button("📄 PDF report") { reportDialog(a, 0L) }, t = 12)
        body.addCard(wc)
        return a.pageOf(a.subHeader("Company work", "+ Project") { editProject(a, null) }, body)
    }

    // ---------- company page ----------
    fun clientPage(a: MainActivity, id: Long): View {
        val db = a.db
        val co = company(db, id) ?: return page(a)
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val br = a.hbox()
        br.add(a.button("+ Project", false) { editProject(a, null, id) }, w = 0, weight = 1f, r = 4)
        br.add(a.button("📄 PDF report") { reportDialog(a, id) }, w = 0, weight = 1f, l = 4)
        body.add(br, l = 14, r = 14, b = 12)

        val wc = a.card()
        wc.addView(a.titleRow("Projects"))
        val work = db.q("$WORK_SQL WHERE w.client_id=? ORDER BY w.date DESC, w.id DESC", id)
        if (work.isEmpty()) wc.add(a.emptyNote("No projects yet."), t = 6)
        work.forEachIndexed { i, w -> if (i > 0) wc.add(a.divider(), h = 1); wc.add(projectRow(a, w, false)) }
        if (work.isNotEmpty()) wc.add(totalsView(a, Totals(work)), t = 10)
        body.addCard(wc)
        return a.pageOf(a.subHeader(co.s("name"), "Edit") { editCompany(a, co) }, body)
    }

    private fun initial(a: MainActivity, name: String, i: Int): View {
        val t = a.tv(name.take(1).uppercase(), 15f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        val g = android.graphics.drawable.GradientDrawable(); g.shape = android.graphics.drawable.GradientDrawable.OVAL
        g.setColor(Ui.PALETTE[(i + 2) % Ui.PALETTE.size]); t.background = g
        t.width = a.dp(38); t.height = a.dp(38)
        return t
    }

    private fun projectRow(a: MainActivity, w: Row, showCompany: Boolean): View {
        val status = w.s("status").ifEmpty { NOT_PAID }
        val sub = (if (w.s("description").isNotEmpty()) tr(w.s("description")) + "\n" else "") + Ui.nice(w.s("date")) + if (showCompany) " · " + w.s("company") else ""
        val right = a.vbox(); right.gravity = Gravity.END
        right.add(a.tv(Ui.money(w.d("amount")), 13.5f, Ui.TEXT, true).also { it.gravity = Gravity.END }, w = WRAP)
        right.add(a.pill(status, statusColor(status), statusBg(status)), w = WRAP, t = 3)
        val r = a.listRow(a.iconBox("💻", Ui.PRIMARY, 36), w.s("title").ifEmpty { "Website project" }, sub, right)
        r.setOnClickListener { projectMenu(a, w) }
        return r
    }

    fun projectMenu(a: MainActivity, w: Row) {
        val cur = w.s("status").ifEmpty { NOT_PAID }
        val others = STATUSES.filter { it != cur }
        val items = others.map { tr("Mark as {0}", tr(it)) } + tr("Edit project")
        AlertDialog.Builder(a).setTitle(w.s("title").ifEmpty { tr("Project") } + " · " + Ui.money(w.d("amount")))
            .setItems(items.toTypedArray()) { _, i ->
                if (i < others.size) { setStatus(a.db, w.l("id"), others[i]); a.refresh() } else editProject(a, w)
            }.show()
    }

    private fun setStatus(db: Db, id: Long, status: String) {
        db.update("work", id, "status" to status, "paid_date" to (if (status == PAID) LocalDate.now().toString() else ""))
    }

    // ---------- forms ----------
    fun editCompany(a: MainActivity, co: Row?) {
        val db = a.db
        Form(a, if (co == null) "New company" else "Edit company")
            .text("name", "Company name", co?.s("name") ?: "")
            .show(onDelete = if (co == null) null else ({
                db.exec("DELETE FROM work WHERE client_id=?", co.l("id")); db.exec("DELETE FROM client_payment WHERE client_id=?", co.l("id"))
                db.delete("client", co.l("id")); a.stack.removeAll { it == "client:" + co.s("id") }; a.render()
            })) { v ->
                if (!Form.required(a, v["name"], "the company name")) return@show false
                if (co == null) db.insert("client", "name" to v["name"], "website" to "", "price" to 0.0) else db.update("client", co.l("id"), "name" to v["name"])
                a.refresh(); true
            }
    }

    private fun companyOptions(db: Db) = companies(db).map { it.s("id") to it.s("name") }

    fun editProject(a: MainActivity, w: Row?, companyId: Long = 0L) {
        val db = a.db
        val opts = companyOptions(db)
        if (opts.isEmpty()) { toast(a, "Add a company first"); editCompany(a, null); return }
        val cid = w?.s("client_id") ?: (if (companyId > 0) companyId.toString() else opts[0].first)
        val defDate = if (a.ym == YearMonth.now()) LocalDate.now().toString() else a.ym.atDay(1).toString()
        val oldStatus = w?.s("status")?.ifEmpty { NOT_PAID } ?: NOT_PAID
        Form(a, if (w == null) "Add project" else "Edit project")
            .choice("company", "Company", opts, cid)
            .text("title", "Website / project", w?.s("title") ?: "", hint = "e.g. abcstore.com")
            .choiceOther("desc", "Description", DESCRIPTIONS, w?.s("description") ?: "")
            .text("amount", "Amount (Rs)", w?.let { Ui.num(it.d("amount")) } ?: "", number = true)
            .date("date", "Date", w?.s("date") ?: defDate)
            .choice("status", "Status", STATUSES.map { it to it }, oldStatus)
            .show(onDelete = if (w == null) null else ({ db.delete("work", w.l("id")); a.refresh() })) { v ->
                if (!Form.required(a, v["title"], "the website or project name")) return@show false
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val st = v["status"] ?: NOT_PAID
                val paidDate = if (st != PAID) "" else if (oldStatus == PAID && !w?.s("paid_date").isNullOrEmpty()) w!!.s("paid_date") else LocalDate.now().toString()
                val p = arrayOf<Pair<String, Any?>>("client_id" to (v["company"]?.toLongOrNull() ?: 0L), "date" to v["date"],
                    "title" to v["title"], "description" to (v["desc"] ?: ""), "amount" to amt, "status" to st, "paid_date" to paidDate)
                if (w == null) db.insert("work", *p) else db.update("work", w.l("id"), *p)
                if (w == null) toast(a, tr("{0} added to income", Ui.money(amt)))
                a.refresh(); true
            }
    }

    // ---------- PDF report ----------
    fun reportDialog(a: MainActivity, companyId: Long) {
        val db = a.db
        val opts = listOf("0" to "All companies") + companyOptions(db)
        val ym = a.ym
        Form(a, "PDF report")
            .date("from", "From", ym.atDay(1).toString())
            .date("to", "To", ym.atEndOfMonth().toString())
            .choice("company", "Company", opts, companyId.toString())
            .show(saveLabel = "Create PDF") { v ->
                val from = Ui.parse(v["from"] ?: "") ?: return@show false
                val to = Ui.parse(v["to"] ?: "") ?: return@show false
                if (to.isBefore(from)) { toast(a, "'To' must be after 'From'"); return@show false }
                val file = try { makePdf(a, from, to, v["company"]?.toLongOrNull() ?: 0L) } catch (e: Exception) { toast(a, tr("Couldn't create PDF: {0}", e.message)); return@show false }
                shareOptions(a, file); true
            }
    }

    private fun shareOptions(a: MainActivity, file: File) {
        val uri = ReportProvider.uriFor(a, file)
        AlertDialog.Builder(a).setTitle(tr("PDF ready"))
            .setMessage(file.name)
            .setPositiveButton(tr("Send on WhatsApp")) { _, _ -> sendWhatsApp(a, uri) }
            .setNeutralButton(tr("Open")) { _, _ ->
                val i = Intent(Intent.ACTION_VIEW); i.setDataAndType(uri, "application/pdf"); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try { a.startActivity(i) } catch (e: Exception) { toast(a, "No PDF viewer found") }
            }
            .setNegativeButton(tr("Share / Save")) { _, _ -> a.startActivity(Intent.createChooser(shareIntent(uri), tr("Share PDF"))) }
            .show()
    }

    private fun shareIntent(uri: Uri): Intent {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "application/pdf"
        i.putExtra(Intent.EXTRA_STREAM, uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return i
    }

    private fun sendWhatsApp(a: MainActivity, uri: Uri) {
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try { val i = shareIntent(uri); i.setPackage(pkg); a.startActivity(i); return } catch (e: Exception) { }
        }
        toast(a, "WhatsApp isn't installed. Choose an app to share.")
        a.startActivity(Intent.createChooser(shareIntent(uri), tr("Share PDF")))
    }

    fun makePdf(a: MainActivity, from: LocalDate, to: LocalDate, companyId: Long): File {
        val db = a.db
        val f = from.toString(); val t = to.toString()
        val co = if (companyId > 0) company(db, companyId) else null
        val filter = if (companyId > 0) " AND w.client_id=$companyId" else ""
        val work = db.q("$WORK_SQL WHERE w.date>=? AND w.date<=?$filter ORDER BY w.date, w.id", f, t)
        val tot = Totals(work)
        val name = db.userName.ifBlank { "Freelancer" }
        val df = DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
        val sdf = DateTimeFormatter.ofPattern("d MMM yy", java.util.Locale.ENGLISH)

        val doc = PdfDocument()
        val W = 595; val H = 842; val M = 40f
        var pageNo = 0
        lateinit var page: PdfDocument.Page
        lateinit var c: android.graphics.Canvas
        var y = 0f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val green = 0xFF14806A.toInt(); val dark = 0xFF111827.toInt(); val muted = 0xFF6B7280.toInt(); val line = 0xFFE5E7EB.toInt()
        val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); val normal = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val colDate = M; val colCo = M + 72; val colProj = if (co == null) M + 190 else M + 72
        val colStatus = W - M - 150; val colAmt = W - M

        fun text(s: String, x: Float, size: Float, color: Int = dark, b: Boolean = false, right: Boolean = false, maxW: Float = 0f) {
            p.textSize = size; p.color = color; p.typeface = if (b) bold else normal
            p.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            var str = s
            if (maxW > 0) while (p.measureText(str) > maxW && str.length > 1) str = str.dropLast(2) + "…"
            c.drawText(str, x, y, p)
        }
        fun hline(col: Int = line) { p.color = col; p.strokeWidth = 1f; c.drawLine(M, y, W - M, y, p) }
        fun tableHeader() {
            y += 6; text("Date", colDate, 10f, muted, true)
            if (co == null) text("Company", colCo, 10f, muted, true)
            text("Website / project", colProj, 10f, muted, true)
            text("Status", colStatus, 10f, muted, true); text("Amount (${Cur.fileSign})", colAmt, 10f, muted, true, right = true)
            y += 8; hline(); y += 16
        }
        fun footer() {
            y = H - 28f
            text("Generated on ${LocalDate.now().format(df)}", M, 9f, muted)
            if (db.userName.isNotBlank()) text(db.userName, colAmt, 9f, muted, right = true, maxW = 300f)
        }
        fun newPage(first: Boolean) {
            if (pageNo > 0) { footer(); doc.finishPage(page) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create()); c = page.canvas
            y = M
            if (first) {
                p.color = green; c.drawRect(0f, 0f, W.toFloat(), 6f, p)
                y = M + 14; text(name, M, 22f, dark, true)
                y += 20; text("Projects report", M, 13f, green, true)
                y += 18; text("${from.format(df)} – ${to.format(df)}", M, 11f, muted)
                y += 26; text(if (co != null) "Company: " + co.s("name") else "All companies", M, 12f, dark, true)
                y += 18
            } else { y += 10; text("$name · Projects report (continued)", M, 10f, muted); y += 14 }
            tableHeader()
        }
        fun ensure(space: Float) { if (y + space > H - 60) newPage(false) }

        newPage(true)
        if (work.isEmpty()) { text("No projects in this period.", M, 11f, muted); y += 18 }
        for (w in work) {
            val desc = w.s("description")
            ensure(if (desc.isNotEmpty()) 34f else 20f)
            val st = w.s("status").ifEmpty { NOT_PAID }
            text(Ui.parse(w.s("date"))?.format(sdf) ?: w.s("date"), colDate, 10.5f)
            if (co == null) text(w.s("company"), colCo, 10.5f, maxW = colProj - colCo - 8)
            text(w.s("title").ifEmpty { "Website project" }, colProj, 10.5f, maxW = colStatus - colProj - 8)
            text(st, colStatus, 10.5f, statusColor(st), true)
            text(Ui.plain(w.d("amount")), colAmt, 10.5f, right = true)
            if (desc.isNotEmpty()) { y += 13; text(desc, colProj, 9.5f, muted, maxW = colStatus - colProj - 8) }
            y += 8; hline(0xFFF1F2F5.toInt()); y += 14
        }
        // totals at the end
        ensure(120f)
        y += 12
        p.color = 0xFFF6F7FB.toInt(); c.drawRect(M, y - 4, W - M, y + 74, p)
        y += 16; text("Total (${tot.count} project${if (tot.count == 1) "" else "s"})", M + 12, 12f, dark, true); text(Cur.fileSign + " " + Ui.plain(tot.all), colAmt - 12, 12.5f, dark, true, right = true)
        y += 22; text("Paid", M + 12, 11.5f); text(Cur.fileSign + " " + Ui.plain(tot.paid), colAmt - 12, 11.5f, statusColor(PAID), true, right = true)
        y += 22; text("Not Paid", M + 12, 11.5f); text(Cur.fileSign + " " + Ui.plain(tot.unpaid), colAmt - 12, 11.5f, statusColor(NOT_PAID), true, right = true)
        footer()
        doc.finishPage(page)

        val dir = File(a.cacheDir, "reports"); dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val safe = (co?.s("name") ?: "All-companies").replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
        val file = File(dir, "Projects-$safe-$f-to-$t.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }
}

/** Serves generated PDFs to other apps (WhatsApp, viewers) without AndroidX FileProvider. */
class ReportProvider : ContentProvider() {
    companion object {
        fun uriFor(ctx: android.content.Context, f: File): Uri =
            Uri.parse("content://" + ctx.packageName + ".reports/" + Uri.encode(f.name))
    }

    private fun file(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (name.contains('/') || name.contains("..")) return null
        val f = File(File(context!!.cacheDir, "reports"), name)
        return if (f.exists()) f else null
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/pdf"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = file(uri) ?: throw java.io.FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f = file(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val mc = MatrixCursor(cols)
        if (f != null) mc.addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }.toTypedArray())
        return mc
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
