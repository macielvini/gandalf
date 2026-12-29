package dev.vini.gandalf

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle

const val CHANNEL = "blocked_alert"

fun createChannel(c: Context) = c.getSystemService(NotificationManager::class.java)
    .createNotificationChannel(
        NotificationChannel(CHANNEL, "Chamadas bloqueadas", NotificationManager.IMPORTANCE_HIGH))

fun notificationsOn(c: Context) = prefs(c).getBoolean("notify", false) &&
    c.getSystemService(NotificationManager::class.java).areNotificationsEnabled() && !channelOff(c)

fun channelOff(c: Context) = c.getSystemService(NotificationManager::class.java)
    .getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE

fun notifyBlocked(c: Context, number: String) {
    createChannel(c)
    val flags = PendingIntent.FLAG_IMMUTABLE
    val allow = Intent(c, AllowReceiver::class.java).setData(Uri.fromParts("tel", number, null))
    c.getSystemService(NotificationManager::class.java).notify(number, 0,
        Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_missed_call)
            .setContentTitle("Chamada bloqueada")
            .setContentText(formatForDisplay(number))
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), flags))
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null, "Ligar de volta",
                PendingIntent.getActivity(c, 0,
                    Intent(c, DialActivity::class.java).setData(Uri.fromParts("tel", number, null)),
                    flags)).build())
            .addAction(Notification.Action.Builder(null, "Permitir número",
                PendingIntent.getBroadcast(c, 0, allow, flags))
                .apply { if (Build.VERSION.SDK_INT >= 31) setAuthenticationRequired(true) }.build())
            .build())
}

class DialActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.data?.schemeSpecificPart?.let { number ->
            getSystemService(NotificationManager::class.java).cancel(number, 0)
            open(dialIntent(number))
        }
        finish()
    }
}

class AllowReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val number = intent.data?.schemeSpecificPart ?: return
        setAllowed(c, number, true)
        c.getSystemService(NotificationManager::class.java).cancel(number, 0)
        refresh?.invoke()
    }
}
