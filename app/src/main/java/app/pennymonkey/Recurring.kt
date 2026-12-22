package app.pennymonkey

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.ZoneId

/** Autopay and autocredit. They record entries; no money moves. */
object Recurring {
    private fun at9(date: LocalDate) = date.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Records whatever has fallen due, then sets the alarm for the next one. Safe to call any time. */
    fun run(context: Context) {
        val store = Store.get(context)
        val today = LocalDate.now()
        while (true) {
            val rule = store.data.rules.firstOrNull { !it.next.isAfter(today) } ?: break
            store.applyRule(rule, minOf(at9(rule.next), System.currentTimeMillis()), nextDue(rule.next, rule.weekly, rule.anchorDay))
            notify(context, rule)
        }
        schedule(context, store.data.rules.minOfOrNull { it.next })
    }

    private fun schedule(context: Context, date: LocalDate?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(context, 0, Intent(context, RecurringReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        alarms.cancel(pending)
        if (date != null) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at9(date), pending)
    }

    private fun notify(context: Context, rule: Rule) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("recurring", "Autopay and autocredit", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            100 + rule.id.toInt(),
            Notification.Builder(context, "recurring")
                .setSmallIcon(R.drawable.ic_rupee)
                .setContentTitle((if (rule.isIn) "Autocredit: " else "Autopay: ") + rule.name)
                .setContentText(Money.format(rule.amount) + " recorded")
                .setContentIntent(open)
                .setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build(),
        )
    }
}

class RecurringReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Recurring.run(context)
}
