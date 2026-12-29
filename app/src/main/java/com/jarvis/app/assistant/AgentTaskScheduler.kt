package com.jarvis.app.assistant

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.UUID

class AgentTaskScheduler(private val context: Context) {
    fun scheduleLocalSearch(delayMinutes: Long, query: String): String {
        require(delayMinutes in 1..10080) { "El plazo debe estar entre 1 minuto y 7 días." }
        val cleanQuery = query.trim().take(180)
        require(cleanQuery.isNotBlank()) { "Indica qué lugar quieres buscar." }
        val id = UUID.randomUUID().hashCode()
        val intent = Intent(context, AgentTaskReceiver::class.java).apply {
            action = AgentTaskReceiver.ACTION_LOCAL_SEARCH
            putExtra(AgentTaskReceiver.EXTRA_QUERY, cleanQuery)
            putExtra(AgentTaskReceiver.EXTRA_ID, id)
        }
        val pending = PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } else {
            alarm.set(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
        return "Tarea programada. En $delayMinutes minuto(s) buscaré: $cleanQuery. Recibirás una notificación para abrir los resultados en el mapa. Android puede retrasar tareas durante el ahorro de batería."
    }

    companion object {
        fun parseAndSchedule(context: Context, input: String): String? {
            val regex = Regex("(?i).*?en\\s+(\\d{1,4})\\s+minutos?\\s+(?:busca|buscar|revisa|encuentra)\\s+(.+)")
            val match = regex.matchEntire(input.trim()) ?: return null
            val minutes = match.groupValues[1].toLongOrNull() ?: return "No pude interpretar el tiempo."
            val query = match.groupValues[2]
                .replace(Regex("(?i)\\s+y\\s+llévame\\s+por\\s+mapa.*$"), "")
                .replace(Regex("(?i)\\s+y\\s+abre\\s+el\\s+mapa.*$"), "")
                .trim()
            return runCatching { AgentTaskScheduler(context).scheduleLocalSearch(minutes, query) }
                .getOrElse { "No pude programar la tarea: ${it.message}" }
        }
    }
}
