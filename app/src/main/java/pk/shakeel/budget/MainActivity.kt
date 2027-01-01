package pk.shakeel.budget

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.text.InputType
import java.time.LocalDate
import java.time.YearMonth

class MainActivity : Activity() {
    lateinit var db: Db
    var ym: YearMonth = YearMonth.now()
    var tab = "home"
    val stack = ArrayList<String>()
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private lateinit var fab: TextView
    private var unlocked = false
    private var leftAt = 0L

    private val tabs = listOf(
        Triple("home", "🏠", "Home"), Triple("expenses", "📋", "Expenses"), Triple("savings", "💰", "Savings"),
        Triple("reports", "📊", "Reports"), Triple("more", "☰", "More")
    )

    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db.get(this)
        window.statusBarColor = Ui.DARK

        val root = FrameLayout(this)
        root.layoutDirection = if (Lang.rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        root.setBackgroundColor(Ui.BG)
        val col = vbox()
        col.setBackgroundColor(Ui.BG)
        content = FrameLayout(this)
        col.add(content, h = 0, weight = 1f)
        nav = hbox()
        nav.setBackgroundColor(Color.WHITE)
        nav.elevation = dpf(8f)
        nav.setPadding(0, dp(6), 0, dp(8))
        for ((key, icon, label) in tabs) {
            val item = vbox(); item.gravity = Gravity.CENTER
            item.add(tv(icon, 19f).also { it.gravity = Gravity.CENTER }, w = WRAP)
            item.add(tv(label, 11f, Ui.MUTED).also { it.gravity = Gravity.CENTER }, w = WRAP)
            item.tag = key
            item.setOnClickListener { stack.clear(); tab = key; render() }
            nav.add(item, w = 0, weight = 1f)
        }
        col.add(nav)
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))

        fab = tv("+", 30f, Color.WHITE)
        fab.gravity = Gravity.CENTER
        fab.background = rounded(Ui.PRIMARY, dpf(18f))
        fab.elevation = dpf(6f)
        fab.setOnClickListener { Screens.addExpense(this) }
        val fp = FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM or Gravity.END)
        fp.marginEnd = dp(20); fp.bottomMargin = dp(80)
        root.addView(fab, fp)
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 35) edgeToEdge(root, fp)

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 7)
        }
        Reminders.schedule(this)
        render()
        if (!Store.PLAY) Updater.autoCheck(this)
        if (db.setting("setup_done").isNotEmpty()) Changelog.maybeShow(this) else db.setSetting("seen_version", Updater.installedName(this))
    }

    /** Android 15+ draws apps behind the status and navigation bars: pad the layout so nothing is hidden. */
    private fun edgeToEdge(root: FrameLayout, fp: FrameLayout.LayoutParams) {
        root.setBackgroundColor(Ui.DARK)
        window.insetsController?.setSystemBarsAppearance(0,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
            val navBottom = if (ime.bottom > 0) 0 else bars.bottom
            v.setPadding(bars.left, bars.top, bars.right, if (ime.bottom > 0) ime.bottom else 0)
            bottomInset = navBottom; padContent()
            nav.setPadding(0, dp(6), 0, dp(8) + navBottom)
            fp.bottomMargin = dp(80) + navBottom
            fab.layoutParams = fp
            insets
        }
    }

    private var bottomInset = 0
    /** Setup has no tabs under it, so it must clear the phone's navigation bar itself. Only padding changes here:
     *  rebuilding the page when the keyboard opens would drop the field being typed in and close the keyboard. */
    private fun padContent() = content.setPadding(0, 0, 0, if (unlocked && Setup.needed(db)) bottomInset else 0)

    /** Rebuilds the current screen, keeping the scroll position. */
    fun refresh() {
        val sv = content.getChildAt(0) as? ScrollView
        val y = sv?.scrollY ?: 0
        render()
        val nsv = content.getChildAt(0) as? ScrollView
        nsv?.post { nsv.scrollTo(0, y) }
    }

    fun render() {
        content.removeAllViews()
        if (!unlocked && db.setting("pin").isNotEmpty()) {
            nav.visibility = View.GONE; fab.visibility = View.GONE; hideSnack()
            content.addView(lockView()); return
        }
        unlocked = true
        padContent()
        if (Setup.needed(db)) {
            nav.visibility = View.GONE; fab.visibility = View.GONE
            content.addView(Setup.view(this)); return
        }
        val page = stack.lastOrNull()
        val v: View = if (page != null) More.page(this, page) else when (tab) {
            "expenses" -> Screens.expenses(this)
            "savings" -> Screens.savings(this)
            "reports" -> Screens.reports(this)
            "more" -> More.menu(this)
            else -> Screens.home(this)
        }
        content.addView(v)
        nav.visibility = View.VISIBLE
        fab.visibility = if (page == null && tab == "expenses") View.VISIBLE else View.GONE
        for (i in 0 until nav.childCount) {
            val item = nav.getChildAt(i) as LinearLayout
            val on = item.tag == tab
            (item.getChildAt(1) as TextView).setTextColor(if (on) Ui.PRIMARY else 0xFF9CA3AF.toInt())
            item.getChildAt(0).alpha = if (on) 1f else 0.55f
        }
    }

    private var snackView: View? = null

    /** Message above the navigation bar with one action, for example Undo. Goes away after a few seconds. */
    fun snack(msg: String, action: String, onAction: () -> Unit) {
        hideSnack()
        val root = nav.parent.parent as FrameLayout
        val s = hbox()
        s.background = rounded(Ui.NAVY, dpf(14f)); s.elevation = dpf(8f)
        s.setPaddingRelative(dp(16), dp(4), dp(6), dp(4))
        s.isClickable = true
        s.add(tv(msg, 14f, Color.WHITE), w = 0, weight = 1f)
        val b = tv(action, 14f, 0xFF7FE0C4.toInt(), true)
        b.setPadding(dp(12), dp(10), dp(12), dp(10))
        b.setOnClickListener { hideSnack(); onAction() }
        s.add(b, w = WRAP)
        val p = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM)
        p.setMargins(dp(14), 0, dp(14), nav.height + dp(10))
        root.addView(s, p)
        snackView = s
        s.postDelayed({ if (snackView === s) hideSnack() }, 6000)
    }

    private fun hideSnack() {
        snackView?.let { (it.parent as? FrameLayout)?.removeView(it) }
        snackView = null
    }

    fun open(page: String) { stack.add(page); render() }

    override fun onBackPressed() {
        when {
            Setup.back(this) -> {}
            stack.isNotEmpty() -> { stack.removeAt(stack.size - 1); render() }
            tab != "home" -> { tab = "home"; render() }
            else -> super.onBackPressed()
        }
    }

    override fun onStop() { super.onStop(); leftAt = System.currentTimeMillis() }

    override fun onRestart() {
        super.onRestart()
        if (db.setting("pin").isNotEmpty() && System.currentTimeMillis() - leftAt > 60_000) unlocked = false
        if (ym != YearMonth.now() && stack.isEmpty()) { /* keep the month the user chose */ }
        render()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK && data?.data != null) Backup.onResult(this, requestCode, data.data!!)
    }

    private fun lockView(): View {
        val v = vbox(); v.gravity = Gravity.CENTER
        v.setBackgroundColor(Ui.DARK)
        v.setPadding(dp(40), 0, dp(40), 0)
        v.add(tv("🔒", 44f, Color.WHITE).also { it.gravity = Gravity.CENTER })
        v.add(tv("Budget App", 22f, Color.WHITE, true).also { it.gravity = Gravity.CENTER }, t = 8)
        v.add(tv("Enter your PIN", 14f, 0xCCFFFFFF.toInt()).also { it.gravity = Gravity.CENTER }, t = 4, b = 16)
        val e = EditText(this)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        e.gravity = Gravity.CENTER; e.textSize = 24f; e.setTextColor(Ui.TEXT)
        e.background = rounded(Color.WHITE, dpf(14f))
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        v.add(e)
        val go = button("Unlock") {
            if (Security.hash(e.text.toString()) == db.setting("pin")) { unlocked = true; render() }
            else { e.setText(""); toast(this, "Wrong PIN") }
        }
        v.add(go, t = 14)
        return v
    }

    // ---------------- shared page chrome ----------------

    /** Month switcher pill: ‹ Dec 2026 › */
    fun monthSwitcher(): View {
        val r = hbox()
        r.background = rounded(0x26FFFFFF, dpf(16f))
        r.setPadding(dp(4), dp(2), dp(4), dp(2))
        val prev = tv(" ‹ ", 18f, Color.WHITE, true)
        val label = tv(ym.format(Ui.MONTH), 13f, Color.WHITE)
        val next = tv(" › ", 18f, Color.WHITE, true)
        prev.setOnClickListener { ym = ym.minusMonths(1); render() }
        next.setOnClickListener { ym = ym.plusMonths(1); render() }
        label.setOnClickListener { ym = YearMonth.now(); render() }
        r.add(prev, w = WRAP); r.add(label, w = WRAP); r.add(next, w = WRAP)
        return r
    }

    /** Green header used by the main tabs. */
    fun header(title: String, sub: String, bigLabel: String? = null, big: String? = null, bigSub: String? = null, extraBottom: Boolean = false, month: Boolean = true): LinearLayout {
        val h = vbox()
        h.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.DARK, Ui.PRIMARY)
        )
        h.setPadding(dp(18), dp(16), dp(18), dp(if (extraBottom) 66 else 18))
        val top = hbox()
        val t = vbox()
        t.add(tv(title, 19f, Color.WHITE, true))
        if (sub.isNotEmpty()) t.add(tv(sub, 12f, 0xD9FFFFFF.toInt()), t = 2)
        top.add(t, w = 0, weight = 1f)
        if (month) top.add(monthSwitcher(), w = WRAP)
        h.add(top)
        if (big != null) {
            h.add(tv(bigLabel ?: "", 12f, 0xD9FFFFFF.toInt()), t = 18)
            h.add(tv(big, 30f, Color.WHITE, true), t = 2)
            if (bigSub != null) h.add(tv(bigSub, 12f, 0xD9FFFFFF.toInt()), t = 4)
        }
        return h
    }

    /** Header for pages opened from More. */
    fun subHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null): LinearLayout {
        val h = hbox()
        h.setBackgroundColor(Ui.DARK)
        h.setPaddingRelative(dp(8), dp(14), dp(16), dp(14))
        val back = tv(if (Lang.rtl) " → " else " ← ", 22f, Color.WHITE, true)
        back.setOnClickListener { onBackPressed() }
        h.add(back, w = WRAP)
        h.add(tv(title, 18f, Color.WHITE, true), w = 0, weight = 1f, l = 4)
        if (action != null) {
            val a = tv(action, 14f, Color.WHITE, true)
            a.background = rounded(0x26FFFFFF, dpf(14f))
            a.setPadding(dp(12), dp(6), dp(12), dp(6))
            a.setOnClickListener { onAction?.invoke() }
            h.add(a, w = WRAP)
        }
        return h
    }

    /** Wraps a page: header on top, scrolling body. */
    fun pageOf(header: View?, body: LinearLayout, scrollHeader: Boolean = true): View {
        body.setPadding(0, 0, 0, dp(90))
        if (header == null) { val sv = ScrollView(this); sv.addView(body); return sv }
        return if (scrollHeader) {
            // Home's summary card overlaps the header, so it must be allowed to draw above the body's top edge.
            val all = vbox(); all.clipChildren = false; body.clipToPadding = false
            all.add(header); all.add(body)
            val sv = ScrollView(this); sv.addView(all); sv
        } else {
            val all = vbox(); all.add(header)
            val sv = ScrollView(this); sv.addView(body)
            all.add(sv, h = 0, weight = 1f); all
        }
    }

    fun today(): LocalDate = LocalDate.now()
}
