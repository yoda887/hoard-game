package com.example.notifications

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
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Calendar

/**
 * Restrained, value-driven local reminder scheduler compliant with Android 13+ POST_NOTIFICATIONS.
 * - Never prompts on launch; only activates when the player explicitly opts in.
 * - Schedules at most 1 concrete, useful reminder per day aligned with the player's own preferred activity hour.
 * - Uses inexact AlarmManager.setAndAllowWhileIdle (zero SCHEDULE_EXACT_ALARM permission needed).
 */
object ShepherdReminderScheduler {

    private const val CHANNEL_ID = "pastukh_rewards_channel"
    private const val REQUEST_CODE = 7104
    private const val NOTIFICATION_ID = 7104
    internal const val EXTRA_TITLE = "reminder_title"
    internal const val EXTRA_BODY = "reminder_body"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Награды и события луга",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Редкие полезные напоминания о сундуке 7-го дня и Золотом обмене"
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun scheduleNextHelpfulReminder(
        context: Context,
        preferredHour: Int,
        nextRewardDayNumber: Int,
        goldenBlitzTomorrow: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val title = when {
            nextRewardDayNumber >= 7 -> "Сундук 7-го дня ждёт на лугу!"
            goldenBlitzTomorrow -> "Открыт Золотой обмен карточек"
            else -> "Награда дня $nextRewardDayNumber готова"
        }
        val body = when {
            nextRewardDayNumber >= 7 -> "Заберите 900 шерсти, Золотой пак и Джокера, чтобы закрыть альбом."
            goldenBlitzTomorrow -> "Сегодня в Братстве долины можно выменять редкую золотую карточку."
            else -> "Загляните на пару минут за наградой и свежим паком карточек."
        }

        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, preferredHour.coerceIn(9, 21))
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
        }

        val intent = Intent(context, ShepherdReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }

    fun cancelReminder(context: Context) {
        val intent = Intent(context, ShepherdReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(pi)
    }

    internal fun showNotification(context: Context, title: String, body: String) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            REQUEST_CODE + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentPi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, notification)
    }
}

class ShepherdReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(ShepherdReminderScheduler.EXTRA_TITLE)
            ?: "Награда дня готова на лугу"
        val body = intent.getStringExtra(ShepherdReminderScheduler.EXTRA_BODY)
            ?: "Заберите сундук и карточки альбома в Пастух 3D."
        ShepherdReminderScheduler.showNotification(context, title, body)
    }
}
