package com.purpleindustries.aicallnotes.processing

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.purpleindustries.aicallnotes.CallNotesApplication
import com.purpleindustries.aicallnotes.MainActivity
import com.purpleindustries.aicallnotes.R

/** One result notification, only if the person left them on. */
object ResultNotice {
    private const val NOTIFICATION_ID = 42

    fun show(context: Context, text: String) {
        if (!context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("notifications", true)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context,
            3,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val result = NotificationCompat.Builder(context, CallNotesApplication.RESULTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("AI Call Notes")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, result)
    }
}
