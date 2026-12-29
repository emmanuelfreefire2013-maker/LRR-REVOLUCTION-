package com.jarvis.app.assistant

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.jarvis.app.apps.AppCatalog
import com.jarvis.app.models.LiteRtModelManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LocalAssistantEngine(
    private val context: Context,
    private val appCatalog: AppCatalog,
    private val modelManager: LiteRtModelManager
) {
    fun processCommand(rawInput: String): String {
        val input = rawInput.lowercase(Locale.ROOT).trim()
        AgentTaskScheduler.parseAndSchedule(context, rawInput)?.let { return it }
        return when {
            input.contains("hola") || input.contains("buenos") || input.contains("jarvis") && input.length < 15 ->
                "En línea y a tu servicio. Todos los sistemas operando con normalidad."
            input.contains("hora") -> {
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                "Son las $time."
            }
            input.contains("fecha") || input.contains("qué día") || input.contains("que dia") -> {
                val date = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy", Locale("es", "ES")).format(Date())
                "Hoy es $date."
            }
            input.contains("modelo") || input.contains("litertlm") || input.contains("ia") -> {
                val model = modelManager.getActiveModel()
                if (model != null) "Modelo local activo: ${model.name} (${modelManager.formatSize(model.sizeBytes)})."
                else "Aún no has importado un modelo .litertlm. Puedes cargarlo desde la pestaña de Ajustes."
            }
            input.contains("ajustes") || input.contains("configuración") -> {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Abriendo ajustes del sistema."
            }
            input.startsWith("abre ") || input.startsWith("abrir ") -> {
                val appName = input.removePrefix("abre ").removePrefix("abrir ").trim()
                val launched = appCatalog.findAndLaunchByName(appName)
                if (launched != null) "Abriendo $launched."
                else "No encontré una aplicación llamada \"$appName\"."
            }
            input.contains("ayuda") ->
                "Puedes pedirme la hora, la fecha, abrir aplicaciones instaladas, abrir ajustes o gestionar tu modelo .litertlm."
            else -> {
                val model = modelManager.getActiveModel()
                if (model != null) {
                    "Entendido. Modelo ${model.name} vinculado. Motor de inferencia local listo para procesar: \"$rawInput\"."
                } else {
                    "Recibido: \"$rawInput\". Para respuestas conversacionales avanzadas offline, importa un modelo .litertlm en Ajustes."
                }
            }
        }
    }
}
