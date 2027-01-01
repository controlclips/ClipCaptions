package com.clipcaptions.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The daily practice reminder: off until it's switched on in Practise. It's worked out on the phone,
 * and stays quiet if you've already practised today or nothing is ready.
 */
object Reminder {

    private const val CHANNEL = "practice"
    private const val NOTIFICATION = 2
    private const val DEFAULT_MINUTES = 18 * 60 + 30

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun isOn(context: Context) = prefs(context).getBoolean("reminder_on", false)

    /** Minutes past midnight. */
    fun time(context: Context) = prefs(context).getInt("reminder_time", DEFAULT_MINUTES)

    fun set(context: Context, on: Boolean, minutes: Int = time(context)) {
        prefs(context).edit().putBoolean("reminder_on", on).putInt("reminder_time", minutes).apply()
        schedule(context)
    }

    fun canNotify(context: Context): Boolean {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return allowed && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    /** Sets (or clears) the next reminder. Android may run it a few minutes late to save battery. */
    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val fire = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMIND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!isOn(context)) {
            alarms.cancel(fire)
            return
        }
        val next = Learn.nextReminder(LocalDateTime.now(), time(context)).atZone(ZoneId.systemDefault())
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), fire)
    }

    fun show(context: Context) {
        if (!isOn(context) || !canNotify(context)) return
        val text = Learn.reminderText(PhraseBook.due(context).size, StreakStore.now(context)) ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Practice reminder", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context,
            2,
            Intent(context, LearnActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_caption)
                .setContentTitle("Time to practise")
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    /** Practising answers the reminder. */
    fun dismiss(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)

    const val ACTION_REMIND = "com.clipcaptions.app.REMIND"
}

/** Shows the reminder, and sets it again afterwards and whenever the phone restarts or its clock changes. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Reminder.ACTION_REMIND) Reminder.show(context)
        Reminder.schedule(context)
    }
}
