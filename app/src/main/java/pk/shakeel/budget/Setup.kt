package pk.shakeel.budget

import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

/** First launch: language, then currency, then salary. The phone's own language and currency are already chosen. */
object Setup {
    /** The person closed the salary step; it is offered again the next time the app starts. */
    var skipped = false

    fun needed(db: Db) = !skipped && db.setting("setup_done").isEmpty()

    private fun step(db: Db) = db.setting("setup_step").toIntOrNull() ?: 1
    private fun go(a: MainActivity, n: Int) { a.db.setSetting("setup_step", n.toString()); a.render() }

    /** Back on steps 2 and 3 returns to the step before. */
    fun back(a: MainActivity): Boolean {
        if (!needed(a.db) || step(a.db) <= 1) return false
        go(a, step(a.db) - 1); return true
    }

    fun view(a: MainActivity): View = when (step(a.db)) {
        1 -> page(a, 1, "Choose your language", "You can change it later in More", scroll(a, Lang.grid(a, Color.WHITE) { Lang.set(a, it); a.render() }), "Next") {
            a.db.setSetting("lang", Lang.code); go(a, 2)
        }
        2 -> {
            var pick = a.db.setting("currency").ifEmpty { Cur.guess(a) }
            page(a, 2, "Choose your currency", "Amounts will show this sign", Cur.picker(a, pick, Color.WHITE) { pick = it }, "Next") {
                Cur.set(a.db, pick, setup = true); go(a, 3)
            }
        }
        else -> {
            val f = More.salaryForm(a, "")
            val c = a.card(); c.addView(f.view())
            val body = a.vbox(); body.add(c, l = 2, t = 2, r = 2, b = 8)
            page(a, 3, "Your monthly salary", "You can change it later in More", scroll(a, body), "Start", later = true) {
                if (More.saveSalary(a, f.values())) a.render()
            }
        }
    }

    private fun scroll(a: MainActivity, v: View): View { val s = ScrollView(a); s.addView(v); return s }

    private fun page(a: MainActivity, n: Int, title: String, sub: String, body: View, button: String, later: Boolean = false, next: () -> Unit): View {
        val v = a.vbox()
        val h = a.header(title, sub, month = false)
        val top = h.getChildAt(0) as LinearLayout
        val count = a.tv(Lang.ltr("$n / 3"), 13f, Color.WHITE)
        count.background = rounded(0x26FFFFFF, a.dpf(14f))
        count.setPaddingRelative(a.dp(12), a.dp(3), a.dp(12), a.dp(3))
        top.add(count, w = WRAP, l = 8)
        v.add(h)
        v.add(body, h = 0, weight = 1f, l = 14, t = 14, r = 14)
        if (later) v.add(a.tv("Later", 14f, Ui.PRIMARY, true).also {
            it.gravity = android.view.Gravity.CENTER; it.setPadding(0, a.dp(10), 0, a.dp(4))
            it.setOnClickListener { skipped = true; a.render() }
        })
        v.add(a.button(button) { next() }, l = 16, t = 8, r = 16, b = 16 + a.navInset())
        return v
    }
}
