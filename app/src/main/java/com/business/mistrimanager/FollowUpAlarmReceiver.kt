package com.business.mistrimanager

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat

object FollowUpScheduler {
    fun scheduleExactReminder(context: Context, worker: WorkerEntity) {
        val triggerTime = worker.followUpMillis ?: return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, FollowUpAlarmReceiver::class.java).apply {
            putExtra("phone", worker.phone)
            putExtra("name", worker.name ?: "অজানা কর্মী")
            putExtra("category", worker.category.bnTitle)
            putExtra("isTeamLeader", worker.isTeamLeader)
            putExtra("teamSize", worker.totalTeamSize)
            putExtra("notes", worker.notes ?: "ফলো-আপ কল করার সময় হয়েছে")
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            worker.phone.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
        }
    }
}

class FollowUpAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val phone = intent.getStringExtra("phone") ?: return
        val name = intent.getStringExtra("name") ?: "কর্মী"
        val category = intent.getStringExtra("category") ?: ""
        val isTeamLeader = intent.getBooleanExtra("isTeamLeader", false)
        val teamSize = intent.getIntExtra("teamSize", 1)
        val notes = intent.getStringExtra("notes") ?: ""

        val channelId = "mistri_followup_channel"
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "ফলো-আপ কল রিমাইন্ডার",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }

        val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$phone"))
        val callPendingIntent = PendingIntent.getActivity(
            context,
            phone.hashCode() + 1,
            callIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val teamInfo = if (isTeamLeader) " | টিম লিডার (মোট $teamSize জন)" else ""
        val bigText = "ফোন: $phone\nপদবী: $category$teamInfo\nশেষ নোট: $notes"

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle("ফলো-আপ কল: $name ($category)")
            .setContentText("$phone • $notes")
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(android.R.drawable.sym_action_call, "Call Now", callPendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(phone.hashCode(), notification)
    }
}
