package pk.shakeel.budget

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object Reminders {
    private const val CHANNEL = "reminders"

    /** Daily check at 9 AM. */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        var next = LocalDateTime.of(LocalDate.now(), LocalTime.of(9, 0))
        if (!next.isAfter(LocalDateTime.now())) next = next.plusDays(1)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, at, AlarmManager.INTERVAL_DAY, pi)
    }

    private fun inDays(days: Long) = if (days == 0L) tr("today") else tr("in {0} day{1}", days, if (days == 1L) "" else "s")

    fun check(ctx: Context) {
        Lang.load(ctx)
        val db = Db.get(ctx)
        val today = LocalDate.now()
        val lines = ArrayList<String>()
        for (b in db.bills()) {
            if (b.s("last_paid") == YearMonth.now().toString()) continue
            val days = ChronoUnit.DAYS.between(today, More.billDue(b))
            if (days in 0..2) lines.add(tr("{0} {1} due {2}", b.s("name"), Ui.money(b.d("amount")), inDays(days)))
        }
        for (cd in db.cards()) {
            val out = db.cardOutstanding(cd.l("id"))
            val days = ChronoUnit.DAYS.between(today, More.cardDue(cd))
            if (out > 0 && days in 0..3) lines.add(tr("{0} payment {1} due {2}", cd.s("name"), Ui.money(out), inDays(days)))
        }
        for (l in db.loans()) {
            val nd = Ui.parse(l.s("next_date")) ?: continue
            if (l.d("total") - l.d("paid") <= 0.5) continue
            val days = ChronoUnit.DAYS.between(today, nd)
            if (days in 0..2) lines.add(if (l.d("installment") > 0) tr("Repay {0} {1} {2}", l.s("person"), Ui.money(l.d("installment")), inDays(days)) else tr("Repay {0} {1}", l.s("person"), inDays(days)))
        }
        for (l in db.loans(LoanSide.LENT)) {
            val nd = Ui.parse(l.s("next_date")) ?: continue
            val left = l.d("total") - l.d("paid")
            if (left <= 0.5) continue
            val days = ChronoUnit.DAYS.between(today, nd)
            val amt = if (l.d("installment") > 0) Math.min(l.d("installment"), left) else left
            if (days in 0..2) lines.add(tr("{0} is due to pay you back {1} {2}", l.s("person"), Ui.money(amt), inDays(days)))
        }
        for (t in db.todos(YearMonth.now())) {
            if (t.i("done") == 1) continue
            val d = Ui.parse(t.s("due")) ?: continue
            if (d == today) lines.add(tr("To-do: {0}", t.s("title")))
        }
        if (lines.isEmpty()) return
        notify(ctx, if (lines.size == 1) lines[0] else tr("{0} reminders today", lines.size), lines.joinToString("\n"))
    }

    private fun notify(ctx: Context, title: String, text: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Bill & payment reminders"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title).setContentText(text.lineSequence().first())
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build()
        try { nm.notify(1, n) } catch (e: SecurityException) { }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) { try { Reminders.check(ctx) } catch (e: Exception) { } }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) { Reminders.schedule(ctx) }
}
