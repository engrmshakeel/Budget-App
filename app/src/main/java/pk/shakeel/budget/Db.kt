package pk.shakeel.budget

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.YearMonth

/** One database row, read by column name. */
class Row(val m: Map<String, Any?>) {
    fun s(k: String): String = m[k]?.toString() ?: ""
    fun d(k: String): Double = (m[k] as? Number)?.toDouble() ?: (m[k]?.toString()?.toDoubleOrNull() ?: 0.0)
    fun l(k: String): Long = (m[k] as? Number)?.toLong() ?: (m[k]?.toString()?.toLongOrNull() ?: 0L)
    fun i(k: String): Int = l(k).toInt()
}

/** Direction of a loan: money the user borrowed, or money someone borrowed from the user. */
enum class LoanSide(val table: String, val payTable: String) {
    OWE("loan", "loan_payment"), LENT("lent", "lent_payment")
}

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "budget.db", null, 12) {

    companion object {
        const val PLAN_DDL = "CREATE TABLE IF NOT EXISTS plan(id INTEGER PRIMARY KEY AUTOINCREMENT, month TEXT, name TEXT, category_id INTEGER, amount REAL)"
        /** Money other people borrowed from the user. Same columns as loan / loan_payment, see [LoanSide]. */
        const val LENT_DDL = "CREATE TABLE IF NOT EXISTS lent(id INTEGER PRIMARY KEY AUTOINCREMENT, person TEXT, relation TEXT, total REAL, next_date TEXT, installment REAL DEFAULT 0, note TEXT)"
        const val LENT_PAYMENT_DDL = "CREATE TABLE IF NOT EXISTS lent_payment(id INTEGER PRIMARY KEY AUTOINCREMENT, loan_id INTEGER, amount REAL, date TEXT, note TEXT)"
        /** Bills saved before v1.18 have no due month: next month if this month's bill is paid, else this month. */
        fun fillDueMonths(db: SQLiteDatabase) {
            val now = YearMonth.now()
            db.execSQL("UPDATE bill SET due_month = CASE WHEN last_paid=? THEN ? ELSE ? END WHERE IFNULL(due_month,'')=''",
                arrayOf<Any>(now.toString(), now.plusMonths(1).toString(), now.toString()))
        }

        @Volatile private var inst: Db? = null
        fun get(ctx: Context): Db = inst ?: synchronized(this) { inst ?: Db(ctx.applicationContext).also { inst = it } }

        val TABLES = listOf(
            "settings", "category", "expense", "income", "bill", "card", "card_payment",
            "loan", "loan_payment", "lent", "lent_payment", "todo", "goal", "saving", "plan", "client", "work", "client_payment", "quick"
        )
    }

    override fun onCreate(db: SQLiteDatabase) {
        val ddl = listOf(
            "CREATE TABLE settings(k TEXT PRIMARY KEY, v TEXT)",
            "CREATE TABLE category(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, icon TEXT, color INTEGER, budget REAL DEFAULT 0)",
            "CREATE TABLE expense(id INTEGER PRIMARY KEY AUTOINCREMENT, amount REAL, category_id INTEGER, date TEXT, note TEXT, method TEXT DEFAULT 'Cash', card_id INTEGER DEFAULT 0)",
            "CREATE TABLE income(id INTEGER PRIMARY KEY AUTOINCREMENT, amount REAL, source TEXT, date TEXT, note TEXT)",
            "CREATE TABLE bill(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, amount REAL, due_day INTEGER, category_id INTEGER, last_paid TEXT DEFAULT '', due_month TEXT DEFAULT '')",
            "CREATE TABLE card(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, last4 TEXT, card_limit REAL, due_day INTEGER, min_pct REAL DEFAULT 5, opening REAL DEFAULT 0, opening_expense_id INTEGER DEFAULT 0)",
            "CREATE TABLE card_payment(id INTEGER PRIMARY KEY AUTOINCREMENT, card_id INTEGER, amount REAL, date TEXT, note TEXT, expense_id INTEGER DEFAULT 0)",
            "CREATE TABLE loan(id INTEGER PRIMARY KEY AUTOINCREMENT, person TEXT, relation TEXT, total REAL, next_date TEXT, installment REAL DEFAULT 0, note TEXT)",
            "CREATE TABLE loan_payment(id INTEGER PRIMARY KEY AUTOINCREMENT, loan_id INTEGER, amount REAL, date TEXT, note TEXT)",
            "CREATE TABLE todo(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, due TEXT, done INTEGER DEFAULT 0, month TEXT)",
            "CREATE TABLE goal(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, icon TEXT, target REAL, target_date TEXT, monthly REAL DEFAULT 0)",
            "CREATE TABLE saving(id INTEGER PRIMARY KEY AUTOINCREMENT, goal_id INTEGER, amount REAL, date TEXT, note TEXT)"
        )
        for (s in ddl) db.execSQL(s)
        db.execSQL(PLAN_DDL)
        db.execSQL(LENT_DDL); db.execSQL(LENT_PAYMENT_DDL)
        CardBill.ensureCategory(db)
        CardBill.ensureCategory(db, CardBill.SPENDING, "🛍️")
        db.execSQL(Freelance.DDL_CLIENT); db.execSQL(Freelance.DDL_WORK); db.execSQL(Freelance.DDL_PAY)
        val cats = listOf(
            "Groceries" to "🛒", "Rent" to "🏠", "Electricity" to "⚡", "Gas" to "🔥", "Water" to "💧", "WiFi / Internet" to "📶",
            "Fuel / Transport" to "⛽", "Mobile" to "📱", "Food & Dining" to "🍽️", "Health" to "💊", "Education" to "🎓",
            "Family support" to "👪", "Shopping" to "🛍️", "Other" to "📦"
        )
        cats.forEachIndexed { i, c ->
            val cv = ContentValues()
            cv.put("name", c.first); cv.put("icon", c.second); cv.put("color", Ui.PALETTE[i % Ui.PALETTE.size]); cv.put("budget", 0.0)
            db.insert("category", null, cv)
        }
        Quick.create(db)
        val g = ContentValues()
        g.put("name", "Emergency fund"); g.put("icon", "🛡️"); g.put("target", 0.0); g.put("target_date", "")
        db.insert("goal", null, g)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL(PLAN_DDL)
        if (oldVersion < 4) { db.execSQL(Freelance.DDL_CLIENT); db.execSQL(Freelance.DDL_WORK); db.execSQL(Freelance.DDL_PAY) }
        if (oldVersion < 5) Freelance.migrateV5(db)
        if (oldVersion < 6) Freelance.migrateV6(db)
        if (oldVersion < 7) Freelance.migrateV7(db)
        if (oldVersion < 8) CardBill.migrateV8(db)
        if (oldVersion < 9) CardBill.migrateV9(db)
        if (oldVersion < 10) {
            // v1.16: money lent to others, and a Water category for the water bill
            db.execSQL(LENT_DDL); db.execSQL(LENT_PAYMENT_DDL)
            CardBill.ensureCategory(db, "Water", "💧")
        }
        if (oldVersion < 11) {
            db.execSQL("ALTER TABLE bill ADD COLUMN due_month TEXT DEFAULT ''")
            fillDueMonths(db)
            // savings plan: how much goes into a goal every month
            db.execSQL("ALTER TABLE goal ADD COLUMN monthly REAL DEFAULT 0")
        }
        if (oldVersion < 3) {
            // v1.2: split Utilities into Electricity, Gas and WiFi
            db.execSQL("UPDATE category SET name='Electricity', icon='⚡' WHERE name='Utilities'")
            db.execSQL("UPDATE category SET name='Mobile', icon='📱' WHERE name='Mobile / Internet'")
            for ((name, icon) in listOf("Electricity" to "⚡", "Gas" to "🔥", "WiFi / Internet" to "📶")) {
                val c = db.rawQuery("SELECT COUNT(*) FROM category WHERE name=?", arrayOf(name))
                val exists = c.use { it.moveToFirst() && it.getInt(0) > 0 }
                if (!exists) {
                    val n = db.rawQuery("SELECT COUNT(*) FROM category", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                    val cv = ContentValues()
                    cv.put("name", name); cv.put("icon", icon); cv.put("color", Ui.PALETTE[n % Ui.PALETTE.size]); cv.put("budget", 0.0)
                    db.insert("category", null, cv)
                }
            }
        }
        if (oldVersion < 12) Quick.create(db)  // v1.19: one-tap expenses; last, so every category exists
    }


    // ---------- generic helpers ----------
    private fun read(c: Cursor): List<Row> {
        val out = ArrayList<Row>()
        c.use {
            while (it.moveToNext()) {
                val m = HashMap<String, Any?>()
                for (i in 0 until it.columnCount) {
                    m[it.getColumnName(i)] = when (it.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> it.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> it.getDouble(i)
                        Cursor.FIELD_TYPE_NULL -> null
                        else -> it.getString(i)
                    }
                }
                out.add(Row(m))
            }
        }
        return out
    }

    fun q(sql: String, vararg args: Any): List<Row> =
        read(readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()))

    fun num(sql: String, vararg args: Any): Double {
        val c = readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray())
        c.use { return if (it.moveToFirst() && !it.isNull(0)) it.getDouble(0) else 0.0 }
    }

    private fun cv(pairs: Array<out Pair<String, Any?>>): ContentValues {
        val v = ContentValues()
        for ((k, x) in pairs) when (x) {
            null -> v.putNull(k)
            is Int -> v.put(k, x)
            is Long -> v.put(k, x)
            is Double -> v.put(k, x)
            is Boolean -> v.put(k, if (x) 1 else 0)
            else -> v.put(k, x.toString())
        }
        return v
    }

    fun insert(table: String, vararg pairs: Pair<String, Any?>): Long = writableDatabase.insert(table, null, cv(pairs))
    fun update(table: String, id: Long, vararg pairs: Pair<String, Any?>) {
        writableDatabase.update(table, cv(pairs), "id=?", arrayOf(id.toString()))
    }
    fun delete(table: String, id: Long) { writableDatabase.delete(table, "id=?", arrayOf(id.toString())) }
    fun exec(sql: String, vararg args: Any) { writableDatabase.execSQL(sql, args) }

    fun setting(k: String, def: String = ""): String =
        q("SELECT v FROM settings WHERE k=?", k).firstOrNull()?.s("v") ?: def
    fun setSetting(k: String, v: String) { exec("INSERT OR REPLACE INTO settings(k,v) VALUES(?,?)", k, v) }

    // ---------- domain ----------
    val salary get() = setting("salary", "0").toDoubleOrNull() ?: 0.0
    val payday get() = (setting("payday", "1").toIntOrNull() ?: 1).coerceIn(1, 28)
    val userName get() = setting("name", "")
    val saveTarget get() = setting("save_target", "0").toDoubleOrNull() ?: 0.0

    fun mk(ym: YearMonth) = ym.toString() + "%"

    fun categories() = q("SELECT * FROM category ORDER BY name")
    fun category(id: Long) = q("SELECT * FROM category WHERE id=?", id).firstOrNull()

    fun extraIncome(ym: YearMonth) = num("SELECT SUM(amount) FROM income WHERE date LIKE ?", mk(ym))
    fun freelanceIncome(ym: YearMonth) = Freelance.incomeIn(this, ym)
    fun income(ym: YearMonth) = salary + extraIncome(ym) + freelanceIncome(ym)
    fun spent(ym: YearMonth) = num("SELECT SUM(amount) FROM expense WHERE date LIKE ?", mk(ym))
    fun loanPaid(ym: YearMonth) = num("SELECT SUM(amount) FROM loan_payment WHERE date LIKE ?", mk(ym))
    fun savedIn(ym: YearMonth) = num("SELECT SUM(amount) FROM saving WHERE date LIKE ?", mk(ym))
    fun savedIn(ym: YearMonth, goalId: Long) = num("SELECT SUM(amount) FROM saving WHERE date LIKE ? AND goal_id=?", mk(ym), goalId)
    fun totalSavings() = num("SELECT SUM(amount) FROM saving")
    fun remaining(ym: YearMonth) = income(ym) - spent(ym) - loanPaid(ym) - savedIn(ym)

    fun spentByCategory(ym: YearMonth): List<Row> = q(
        "SELECT c.id, c.name, c.icon, c.color, c.budget, IFNULL(SUM(e.amount),0) AS spent FROM category c " +
            "LEFT JOIN expense e ON e.category_id=c.id AND e.date LIKE ? GROUP BY c.id ORDER BY spent DESC", mk(ym)
    )

    fun expenses(ym: YearMonth): List<Row> = q(
        "SELECT e.*, c.name AS cat, c.icon AS icon, c.color AS color FROM expense e LEFT JOIN category c ON c.id=e.category_id " +
            "WHERE e.date LIKE ? ORDER BY e.date DESC, e.id DESC", mk(ym)
    )

    fun recentExpenses(n: Int): List<Row> = q(
        "SELECT e.*, c.name AS cat, c.icon AS icon, c.color AS color FROM expense e LEFT JOIN category c ON c.id=e.category_id " +
            "ORDER BY e.date DESC, e.id DESC LIMIT $n"
    )

    fun cards() = q("SELECT * FROM card ORDER BY id")
    fun cardOutstanding(cardId: Long): Double {
        val opening = num("SELECT opening FROM card WHERE id=?", cardId)
        val charges = num("SELECT SUM(amount) FROM expense WHERE card_id=?", cardId)
        val paid = num("SELECT SUM(amount) FROM card_payment WHERE card_id=?", cardId)
        return opening + charges - paid
    }

    fun loans(side: LoanSide = LoanSide.OWE) = q(
        "SELECT l.*, IFNULL((SELECT SUM(amount) FROM ${side.payTable} p WHERE p.loan_id=l.id),0) AS paid FROM ${side.table} l ORDER BY l.id"
    )

    fun goals() = q(
        "SELECT g.*, IFNULL((SELECT SUM(amount) FROM saving s WHERE s.goal_id=g.id),0) AS saved FROM goal g ORDER BY g.id"
    )

    fun bills() = q("SELECT * FROM bill ORDER BY due_day")
    fun todos(ym: YearMonth) = q("SELECT * FROM todo WHERE month=? ORDER BY done, due, id", ym.toString())

    /** Next payday on or after today. */
    fun nextPayday(today: LocalDate = LocalDate.now()): LocalDate {
        val ym = YearMonth.from(today)
        val p = payday.coerceAtMost(ym.lengthOfMonth())
        return if (today.dayOfMonth < p) ym.atDay(p) else ym.plusMonths(1).atDay(payday.coerceAtMost(ym.plusMonths(1).lengthOfMonth()))
    }
}
