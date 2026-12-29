package com.jarvis.app.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.jarvis.app.MainActivity
import com.jarvis.app.R

class AgentTaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_LOCAL_SEARCH) return
        val query = intent.getStringExtra(EXTRA_QUERY).orEmpty()
        if (query.isBlank()) return
        val channelId = "jarvis_agent_tasks"
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Tareas del agente", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val mapIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query)))
        val mapPending = PendingIntent.getActivity(
            context, intent.getIntExtra(EXTRA_ID, 0), mapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openApp = PendingIntent.getActivity(
            context, 9917, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_core)
            .setContentTitle("Jarvis: tarea lista")
            .setContentText("Es hora de buscar: $query")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Tu tarea programada está lista. Abre el mapa para consultar: $query"))
            .setContentIntent(mapPending)
            .addAction(0, "Abrir mapa", mapPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        manager.notify(intent.getIntExtra(EXTRA_ID, 9917), notification)
    }

    companion object {
        const val ACTION_LOCAL_SEARCH = "com.jarvis.app.ACTION_LOCAL_SEARCH"
        const val EXTRA_QUERY = "query"
        const val EXTRA_ID = "task_id"
    }
}
