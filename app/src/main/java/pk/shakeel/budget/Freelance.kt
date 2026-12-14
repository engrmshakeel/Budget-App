package pk.shakeel.budget

import android.app.AlertDialog
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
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

/** Freelance work: clients, work entries, client payments and PDF reports. */
object Freelance {
    const val DDL_CLIENT = "CREATE TABLE IF NOT EXISTS client(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, website TEXT, price REAL DEFAULT 0)"
    const val DDL_WORK = "CREATE TABLE IF NOT EXISTS work(id INTEGER PRIMARY KEY AUTOINCREMENT, client_id INTEGER, date TEXT, title TEXT, amount REAL)"
    const val DDL_PAY = "CREATE TABLE IF NOT EXISTS client_payment(id INTEGER PRIMARY KEY AUTOINCREMENT, client_id INTEGER, date TEXT, amount REAL, kind TEXT, note TEXT)"

    // ---------- data ----------
    fun clients(db: Db) = db.q(
        "SELECT c.*, IFNULL((SELECT SUM(amount) FROM work w WHERE w.client_id=c.id),0) AS worked, " +
            "IFNULL((SELECT SUM(amount) FROM client_payment p WHERE p.client_id=c.id),0) AS paid FROM client c ORDER BY c.name COLLATE NOCASE"
    )
    fun client(db: Db, id: Long) = clients(db).firstOrNull { it.l("id") == id }
    fun workIn(db: Db, ym: YearMonth) = db.num("SELECT SUM(amount) FROM work WHERE date LIKE ?", db.mk(ym))
    fun receivedIn(db: Db, ym: YearMonth) = db.num("SELECT SUM(amount) FROM client_payment WHERE date LIKE ?", db.mk(ym))
    fun totalDue(db: Db) = db.num("SELECT SUM(amount) FROM work") - db.num("SELECT SUM(amount) FROM client_payment")

    private const val WORK_SQL = "SELECT w.*, c.name AS client, c.website AS website FROM work w LEFT JOIN client c ON c.id=w.client_id"
    private const val PAY_SQL = "SELECT p.*, c.name AS client FROM client_payment p LEFT JOIN client c ON c.id=p.client_id"

    // ---------- Home card ----------
    fun homeCard(a: MainActivity): View? {
        val db = a.db
        if (db.num("SELECT COUNT(*) FROM client") == 0.0) return null
        val c = a.card()
        c.addView(a.titleRow("Freelance this month", "Open ›") { a.open("work") })
        val r = a.hbox()
        fun stat(label: String, v: Double, col: Int) {
            val b = a.vbox(); b.gravity = Gravity.CENTER_HORIZONTAL
            b.add(a.tv(label, 11f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, w = WRAP)
            b.add(a.tv(Ui.money(v), 14f, col, true).also { it.gravity = Gravity.CENTER }, w = WRAP, t = 3)
            r.add(b, w = 0, weight = 1f)
        }
        stat("Work done", workIn(db, a.ym), Ui.TEXT); stat("Received", receivedIn(db, a.ym), Ui.GREEN); stat("Due (all)", totalDue(db), Ui.RED)
        c.add(r, t = 8)
        val br = a.hbox()
        br.add(a.button("+ Work", false) { editWork(a, null) }, w = 0, weight = 1f, r = 4)
        br.add(a.button("+ Payment", false) { editPayment(a, null) }, w = 0, weight = 1f, l = 4)
        c.add(br, t = 12)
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

        val s = a.card()
        val r = a.hbox()
        fun stat(label: String, v: Double, col: Int) {
            val b = a.vbox(); b.gravity = Gravity.CENTER_HORIZONTAL
            b.add(a.tv(label, 11f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, w = WRAP)
            b.add(a.tv(Ui.money(v), 14.5f, col, true).also { it.gravity = Gravity.CENTER }, w = WRAP, t = 3)
            r.add(b, w = 0, weight = 1f)
        }
        stat("Work done", workIn(db, ym), Ui.TEXT); stat("Received", receivedIn(db, ym), Ui.GREEN); stat("Due (all)", totalDue(db), Ui.RED)
        s.add(r)
        s.add(a.tv("Payments received count as income in the month you receive them.", 11.5f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, t = 8)
        val br = a.hbox()
        br.add(a.button("+ Payment", false) { editPayment(a, null) }, w = 0, weight = 1f, r = 4)
        br.add(a.button("📄 PDF report") { reportDialog(a, 0L) }, w = 0, weight = 1f, l = 4)
        s.add(br, t = 12)
        body.addCard(s)

        // clients
        val cc = a.card()
        cc.addView(a.titleRow("Clients", "+ Client") { editClient(a, null) })
        val clients = clients(db)
        if (clients.isEmpty()) cc.add(a.emptyNote("Add your clients first: name, website and your price."), t = 6)
        clients.forEachIndexed { i, cl ->
            if (i > 0) cc.add(a.divider(), h = 1)
            val due = cl.d("worked") - cl.d("paid")
            val right = a.vbox(); right.gravity = Gravity.END
            right.add(a.tv(if (due > 0.5) "Due " + Ui.money(due) else if (due < -0.5) "Advance " + Ui.money(-due) else "Settled", 12.5f,
                if (due > 0.5) Ui.RED else Ui.GREEN, true).also { it.gravity = Gravity.END }, w = WRAP)
            val row = a.listRow(initial(a, cl.s("name"), i), cl.s("name"),
                listOf(cl.s("website"), if (cl.d("price") > 0) Ui.money(cl.d("price")) else "").filter { it.isNotEmpty() }.joinToString(" · "), right)
            row.setOnClickListener { a.open("client:" + cl.s("id")) }
            cc.add(row)
        }
        body.addCard(cc)

        // work this month
        val wc = a.card()
        wc.addView(a.titleRow("Work in ${ym.format(Ui.MONTH)}", "+ Work") { editWork(a, null) })
        val work = db.q("$WORK_SQL WHERE w.date LIKE ? ORDER BY w.date DESC, w.id DESC", db.mk(ym))
        if (work.isEmpty()) wc.add(a.emptyNote("No work added for this month."), t = 6)
        work.forEachIndexed { i, w -> if (i > 0) wc.add(a.divider(), h = 1); wc.add(workRow(a, w, true)) }
        body.addCard(wc)

        // payments this month
        val pays = db.q("$PAY_SQL WHERE p.date LIKE ? ORDER BY p.date DESC, p.id DESC", db.mk(ym))
        if (pays.isNotEmpty()) {
            val pc = a.card()
            pc.addView(a.titleRow("Payments in ${ym.format(Ui.MONTH)}", "+ Payment") { editPayment(a, null) })
            pays.forEachIndexed { i, p -> if (i > 0) pc.add(a.divider(), h = 1); pc.add(payRow(a, p, true)) }
            body.addCard(pc)
        }
        return a.pageOf(a.subHeader("Freelance work", "+ Work") { editWork(a, null) }, body)
    }

    // ---------- client page ----------
    fun clientPage(a: MainActivity, id: Long): View {
        val db = a.db
        val cl = client(db, id) ?: return page(a)
        val due = cl.d("worked") - cl.d("paid")
        val body = a.vbox(); body.add(View(a), h = a.dp(12))
        val s = a.card()
        if (cl.s("website").isNotEmpty()) s.add(a.tv("🌐 " + cl.s("website"), 13.5f, Ui.PRIMARY))
        if (cl.d("price") > 0) s.add(a.tv("Price: " + Ui.money(cl.d("price")), 13.5f, Ui.MUTED), t = 2)
        val r = a.hbox()
        fun stat(label: String, v: Double, col: Int) {
            val b = a.vbox(); b.gravity = Gravity.CENTER_HORIZONTAL
            b.add(a.tv(label, 11f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, w = WRAP)
            b.add(a.tv(Ui.money(v), 14.5f, col, true).also { it.gravity = Gravity.CENTER }, w = WRAP, t = 3)
            r.add(b, w = 0, weight = 1f)
        }
        stat("Total work", cl.d("worked"), Ui.TEXT); stat("Paid", cl.d("paid"), Ui.GREEN)
        stat(if (due >= 0) "Due" else "Advance", Math.abs(due), if (due > 0.5) Ui.RED else Ui.GREEN)
        s.add(r, t = 10)
        val br = a.hbox()
        br.add(a.button("+ Work", false) { editWork(a, null, id) }, w = 0, weight = 1f, r = 3)
        br.add(a.button("+ Payment", false) { editPayment(a, null, id) }, w = 0, weight = 1f, l = 3, r = 3)
        br.add(a.button("📄 PDF") { reportDialog(a, id) }, w = 0, weight = 1f, l = 3)
        s.add(br, t = 12)
        body.addCard(s)

        val wc = a.card()
        wc.addView(a.titleRow("Work"))
        val work = db.q("$WORK_SQL WHERE w.client_id=? ORDER BY w.date DESC, w.id DESC LIMIT 100", id)
        if (work.isEmpty()) wc.add(a.emptyNote("No work yet."), t = 6)
        work.forEachIndexed { i, w -> if (i > 0) wc.add(a.divider(), h = 1); wc.add(workRow(a, w, false)) }
        body.addCard(wc)

        val pc = a.card()
        pc.addView(a.titleRow("Payments"))
        val pays = db.q("$PAY_SQL WHERE p.client_id=? ORDER BY p.date DESC, p.id DESC LIMIT 100", id)
        if (pays.isEmpty()) pc.add(a.emptyNote("No payments yet."), t = 6)
        pays.forEachIndexed { i, p -> if (i > 0) pc.add(a.divider(), h = 1); pc.add(payRow(a, p, false)) }
        body.addCard(pc)
        return a.pageOf(a.subHeader(cl.s("name"), "Edit") { editClient(a, cl) }, body)
    }

    private fun initial(a: MainActivity, name: String, i: Int): View {
        val t = a.tv(name.take(1).uppercase(), 15f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        val g = android.graphics.drawable.GradientDrawable(); g.shape = android.graphics.drawable.GradientDrawable.OVAL
        g.setColor(Ui.PALETTE[(i + 2) % Ui.PALETTE.size]); t.background = g
        t.width = a.dp(38); t.height = a.dp(38)
        return t
    }

    private fun workRow(a: MainActivity, w: Row, showClient: Boolean): View {
        val sub = Ui.nice(w.s("date")) + if (showClient) " · " + w.s("client") else ""
        val r = a.listRow(a.iconBox("💻", Ui.PRIMARY, 36), w.s("title").ifEmpty { "Website work" }, sub, a.tv(Ui.money(w.d("amount")), 13.5f, Ui.TEXT, true))
        r.setOnClickListener { editWork(a, w) }
        return r
    }

    private fun payRow(a: MainActivity, p: Row, showClient: Boolean): View {
        val sub = Ui.nice(p.s("date")) + (if (showClient) " · " + p.s("client") else "") + if (p.s("note").isNotEmpty()) " · " + p.s("note") else ""
        val r = a.listRow(a.iconBox(if (p.s("kind") == "Advance") "⏩" else "💵", Ui.GREEN, 36), p.s("kind").ifEmpty { "Payment" }, sub,
            a.tv("+ " + Ui.money(p.d("amount")), 13.5f, Ui.GREEN, true))
        r.setOnClickListener { editPayment(a, p) }
        return r
    }

    // ---------- forms ----------
    fun editClient(a: MainActivity, cl: Row?) {
        val db = a.db
        Form(a, if (cl == null) "New client" else "Edit client")
            .text("name", "Client name", cl?.s("name") ?: "")
            .text("website", "Website", cl?.s("website") ?: "", hint = "e.g. example.com")
            .text("price", "Price (Rs)", cl?.let { if (it.d("price") > 0) Ui.num(it.d("price")) else "" } ?: "", number = true)
            .show(onDelete = if (cl == null) null else ({
                db.exec("DELETE FROM work WHERE client_id=?", cl.l("id")); db.exec("DELETE FROM client_payment WHERE client_id=?", cl.l("id"))
                db.delete("client", cl.l("id")); a.stack.removeAll { it == "client:" + cl.s("id") }; a.render()
            })) { v ->
                if (!Form.required(a, v["name"], "the client's name")) return@show false
                val p = arrayOf<Pair<String, Any?>>("name" to v["name"], "website" to v["website"], "price" to (v["price"]?.replace(",", "")?.toDoubleOrNull() ?: 0.0))
                if (cl == null) db.insert("client", *p) else db.update("client", cl.l("id"), *p)
                a.refresh(); true
            }
    }

    private fun clientOptions(db: Db) = clients(db).map { it.s("id") to it.s("name") }

    fun editWork(a: MainActivity, w: Row?, clientId: Long = 0L) {
        val db = a.db
        val opts = clientOptions(db)
        if (opts.isEmpty()) { toast(a, "Add a client first"); editClient(a, null); return }
        val cid = w?.s("client_id") ?: (if (clientId > 0) clientId.toString() else opts[0].first)
        val defDate = if (a.ym == YearMonth.now()) LocalDate.now().toString() else a.ym.atDay(1).toString()
        val defAmount = w?.let { Ui.num(it.d("amount")) } ?: (client(db, cid.toLong())?.d("price")?.takeIf { it > 0 }?.let { Ui.num(it) } ?: "")
        Form(a, if (w == null) "Add work" else "Edit work")
            .choice("client", "Client", opts, cid)
            .date("date", "Date", w?.s("date") ?: defDate)
            .text("title", "Work done", w?.s("title") ?: "", hint = "e.g. Landing page, WordPress fixes")
            .text("amount", "Amount (Rs)", defAmount, number = true)
            .note("Leave the amount as the client's price, or change it for this job.")
            .show(onDelete = if (w == null) null else ({ db.delete("work", w.l("id")); a.refresh() })) { v ->
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val p = arrayOf<Pair<String, Any?>>("client_id" to (v["client"]?.toLongOrNull() ?: 0L), "date" to v["date"],
                    "title" to (v["title"] ?: ""), "amount" to amt)
                if (w == null) db.insert("work", *p) else db.update("work", w.l("id"), *p)
                a.refresh(); true
            }
    }

    fun editPayment(a: MainActivity, p: Row?, clientId: Long = 0L) {
        val db = a.db
        val opts = clientOptions(db)
        if (opts.isEmpty()) { toast(a, "Add a client first"); editClient(a, null); return }
        val cid = p?.s("client_id") ?: (if (clientId > 0) clientId.toString() else opts[0].first)
        val due = client(db, cid.toLong())?.let { it.d("worked") - it.d("paid") } ?: 0.0
        Form(a, if (p == null) "Payment received" else "Edit payment")
            .choice("client", "Client", opts, cid)
            .choice("kind", "Type", listOf("Payment" to "Payment received", "Advance" to "Advance"), p?.s("kind") ?: "Payment")
            .text("amount", "Amount (Rs)", p?.let { Ui.num(it.d("amount")) } ?: (if (due > 0) Ui.num(Math.round(due).toDouble()) else ""), number = true)
            .date("date", "Date", p?.s("date") ?: LocalDate.now().toString())
            .text("note", "Note (optional)", p?.s("note") ?: "", hint = "e.g. Bank transfer")
            .show(onDelete = if (p == null) null else ({ db.delete("client_payment", p.l("id")); a.refresh() })) { v ->
                val amt = Form.amount(a, v["amount"]) ?: return@show false
                val x = arrayOf<Pair<String, Any?>>("client_id" to (v["client"]?.toLongOrNull() ?: 0L), "kind" to v["kind"], "amount" to amt,
                    "date" to v["date"], "note" to v["note"])
                if (p == null) db.insert("client_payment", *x) else db.update("client_payment", p.l("id"), *x)
                a.refresh(); true
            }
    }

    // ---------- PDF report ----------
    fun reportDialog(a: MainActivity, clientId: Long) {
        val db = a.db
        val opts = listOf("0" to "All clients") + clientOptions(db)
        val ym = a.ym
        Form(a, "PDF work report")
            .date("from", "From", ym.atDay(1).toString())
            .date("to", "To", ym.atEndOfMonth().toString())
            .choice("client", "Client", opts, clientId.toString())
            .show(saveLabel = "Create PDF") { v ->
                val from = Ui.parse(v["from"] ?: "") ?: return@show false
                val to = Ui.parse(v["to"] ?: "") ?: return@show false
                if (to.isBefore(from)) { toast(a, "'To' must be after 'From'"); return@show false }
                val file = try { makePdf(a, from, to, v["client"]?.toLongOrNull() ?: 0L) } catch (e: Exception) { toast(a, "Couldn't create PDF: ${e.message}"); return@show false }
                shareOptions(a, file); true
            }
    }

    private fun shareOptions(a: MainActivity, file: File) {
        val uri = ReportProvider.uriFor(a, file)
        AlertDialog.Builder(a).setTitle("PDF ready")
            .setMessage(file.name)
            .setPositiveButton("Send on WhatsApp") { _, _ -> sendWhatsApp(a, uri) }
            .setNeutralButton("Open") { _, _ ->
                val i = Intent(Intent.ACTION_VIEW); i.setDataAndType(uri, "application/pdf"); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try { a.startActivity(i) } catch (e: Exception) { toast(a, "No PDF viewer found") }
            }
            .setNegativeButton("Share / Save") { _, _ -> a.startActivity(Intent.createChooser(shareIntent(uri), "Share PDF")) }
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
        a.startActivity(Intent.createChooser(shareIntent(uri), "Share PDF"))
    }

    fun makePdf(a: MainActivity, from: LocalDate, to: LocalDate, clientId: Long): File {
        val db = a.db
        val f = from.toString(); val t = to.toString()
        val cl = if (clientId > 0) client(db, clientId) else null
        val cFilter = if (clientId > 0) " AND w.client_id=$clientId" else ""
        val pFilter = if (clientId > 0) " AND p.client_id=$clientId" else ""
        val work = db.q("$WORK_SQL WHERE w.date>=? AND w.date<=?$cFilter ORDER BY w.date, w.id", f, t)
        val pays = db.q("$PAY_SQL WHERE p.date>=? AND p.date<=?$pFilter ORDER BY p.date, p.id", f, t)
        val workTotal = work.sumOf { it.d("amount") }
        val paidTotal = pays.sumOf { it.d("amount") }
        val dueAll = db.num("SELECT SUM(amount) FROM work w WHERE w.date<=?$cFilter", t) - db.num("SELECT SUM(amount) FROM client_payment p WHERE p.date<=?$pFilter", t)
        val name = db.userName.ifEmpty { "Freelancer" }
        val df = DateTimeFormatter.ofPattern("d MMM yyyy")

        val doc = PdfDocument()
        val W = 595; val H = 842; val M = 40f
        var pageNo = 0
        lateinit var page: PdfDocument.Page
        lateinit var c: android.graphics.Canvas
        var y = 0f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val green = 0xFF14806A.toInt(); val dark = 0xFF111827.toInt(); val muted = 0xFF6B7280.toInt(); val line = 0xFFE5E7EB.toInt()
        val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); val normal = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val colDate = M; val colClient = M + 80; val colWork = if (cl == null) M + 205 else M + 80; val colAmt = W - M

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
            if (cl == null) text("Client", colClient, 10f, muted, true)
            text("Work", colWork, 10f, muted, true); text("Amount (Rs)", colAmt, 10f, muted, true, right = true)
            y += 8; hline(); y += 16
        }
        fun newPage(first: Boolean) {
            if (pageNo > 0) doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create()); c = page.canvas
            y = M
            if (first) {
                p.color = green; c.drawRect(0f, 0f, W.toFloat(), 6f, p)
                y = M + 14; text(name, M, 22f, dark, true)
                y += 20; text("Work report", M, 13f, green, true)
                y += 18; text("${from.format(df)} – ${to.format(df)}", M, 11f, muted)
                if (cl != null) {
                    y += 26; text("Client: " + cl.s("name"), M, 12f, dark, true)
                    if (cl.s("website").isNotEmpty()) { y += 16; text(cl.s("website"), M, 11f, muted) }
                } else { y += 26; text("All clients", M, 12f, dark, true) }
                y += 18
            } else { y += 10; text("$name · Work report (continued)", M, 10f, muted); y += 14 }
            tableHeader()
        }
        fun ensure(space: Float) { if (y + space > H - 60) newPage(false) }

        newPage(true)
        if (work.isEmpty()) { text("No work in this period.", M, 11f, muted); y += 18 }
        for (w in work) {
            ensure(20f)
            val d = Ui.parse(w.s("date"))
            text(d?.format(DateTimeFormatter.ofPattern("d MMM yy")) ?: w.s("date"), colDate, 10.5f)
            if (cl == null) text(w.s("client"), colClient, 10.5f, maxW = colWork - colClient - 8)
            text(w.s("title").ifEmpty { "Website work" }, colWork, 10.5f, maxW = colAmt - colWork - 80)
            text(Ui.plain(w.d("amount")), colAmt, 10.5f, right = true)
            y += 8; hline(0xFFF1F2F5.toInt()); y += 14
        }
        // payments in period
        if (pays.isNotEmpty()) {
            ensure(60f); y += 10; text("Payments received", M, 12f, green, true); y += 8; hline(); y += 16
            for (x in pays) {
                ensure(20f)
                val d = Ui.parse(x.s("date"))
                text(d?.format(DateTimeFormatter.ofPattern("d MMM yy")) ?: x.s("date"), colDate, 10.5f)
                val label = x.s("kind").ifEmpty { "Payment" } + (if (cl == null) " · " + x.s("client") else "") + if (x.s("note").isNotEmpty()) " · " + x.s("note") else ""
                text(label, colClient, 10.5f, maxW = colAmt - colClient - 80)
                text(Ui.plain(x.d("amount")), colAmt, 10.5f, right = true)
                y += 8; hline(0xFFF1F2F5.toInt()); y += 14
            }
        }
        // totals
        ensure(110f)
        y += 14
        p.color = 0xFFF6F7FB.toInt(); c.drawRect(M, y - 4, W - M, y + 74, p)
        y += 16; text("Total work (${work.size} item${if (work.size == 1) "" else "s"})", M + 12, 11.5f); text("Rs " + Ui.plain(workTotal), colAmt - 12, 11.5f, dark, true, right = true)
        y += 22; text("Received in this period", M + 12, 11.5f); text("Rs " + Ui.plain(paidTotal), colAmt - 12, 11.5f, green, true, right = true)
        y += 22; text(if (dueAll >= 0) "Balance due (as of ${to.format(df)})" else "Advance balance (as of ${to.format(df)})", M + 12, 12f, dark, true)
        text("Rs " + Ui.plain(Math.abs(dueAll)), colAmt - 12, 12.5f, if (dueAll > 0.5) 0xFFD64545.toInt() else green, true, right = true)
        // footer
        y = H - 28f; text("Generated on ${LocalDate.now().format(df)}", M, 9f, muted)
        doc.finishPage(page)

        val dir = File(a.cacheDir, "reports"); dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val safe = (cl?.s("name") ?: "All-clients").replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
        val file = File(dir, "Work-report-$safe-$f-to-$t.pdf")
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
