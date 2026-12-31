package com.example.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.localization.formatNumberWestern
import com.example.data.model.FineRecord

/**
 * Local Android notification helper for newly approved fines.
 * Deduplicates alerts per fineId via SharedPreferences so each approved fine notifies once.
 */
object FineNotificationHelper {
    private const val CHANNEL_ID = "fines_alerts"
    private const val PREFS_NAME = "fine_notifications_prefs"
    private const val KEY_NOTIFIED_IDS = "notified_fine_ids"

    fun ensureChannel(context: Context, isArabic: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = if (isArabic) "تنبيهات الغرامات" else "Fine Alerts"
            val desc = if (isArabic) {
                "إشعارات الغرامات المعتمدة ومواعيد السداد"
            } else {
                "Notifications for approved fines and 1-hour payment deadlines"
            }
            val channel = NotificationChannel(
                CHANNEL_ID,
                name,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = desc
                enableVibration(true)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyIfNewApprovedFine(context: Context, fine: FineRecord, isArabic: Boolean) {
        val id = fine.effectiveId
        if (id.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val notified = prefs.getStringSet(KEY_NOTIFIED_IDS, emptySet()).orEmpty().toMutableSet()
        if (id in notified) return

        if (!hasNotificationPermission(context)) return
        ensureChannel(context, isArabic)

        val amountStr = formatNumberWestern(fine.baseAmount)
        val rateStr = formatNumberWestern(fine.hourlyPenalty.coerceAtLeast(1L))
        val title = if (isArabic) {
            "غرامة معتمدة واجبة السداد!"
        } else {
            "Approved Fine Due!"
        }
        val body = if (isArabic) {
            "عليك غرامة بقيمة $amountStr جنيه افتراضي (${fine.description.take(80)}). يجب السداد خلال ساعة وإلا تزيد $rateStr جنيه كل ساعة."
        } else {
            "You have a $amountStr Virtual EGP fine (${fine.description.take(80)}). Pay within 1 hour or +$rateStr EGP is added every hour."
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_art)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
            notified.add(id)
            if (notified.size > 200) {
                val trimmed = notified.toList().takeLast(150).toSet()
                prefs.edit().putStringSet(KEY_NOTIFIED_IDS, trimmed).apply()
            } else {
                prefs.edit().putStringSet(KEY_NOTIFIED_IDS, notified).apply()
            }
        }
    }

    fun clearNotifiedCache(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_NOTIFIED_IDS)
            .apply()
    }
}
