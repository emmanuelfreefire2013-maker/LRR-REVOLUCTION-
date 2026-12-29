package com.jarvis.app.models

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class ImportedModelInfo(
    val name: String,
    val path: String,
    val sizeBytes: Long
)

class LiteRtModelManager(private val context: Context) {

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    private val prefs = context.getSharedPreferences("jarvis_models", Context.MODE_PRIVATE)

    suspend fun importModel(uri: Uri): Result<ImportedModelInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = getDisplayName(uri) ?: "modelo_${System.currentTimeMillis()}.litertlm"
            if (!fileName.endsWith(".litertlm", ignoreCase = true) && !fileName.endsWith(".task", ignoreCase = true)) {
                throw IllegalArgumentException("Selecciona un archivo compatible (.litertlm o .task).")
            }
            val destFile = File(modelsDir, fileName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")

            val info = ImportedModelInfo(
                name = destFile.name,
                path = destFile.absolutePath,
                sizeBytes = destFile.length()
            )
            prefs.edit()
                .putString("active_model_name", info.name)
                .putString("active_model_path", info.path)
                .putLong("active_model_size", info.sizeBytes)
                .apply()
            info
        }
    }

    fun getActiveModel(): ImportedModelInfo? {
        val path = prefs.getString("active_model_path", null) ?: return null
        val file = File(path)
        if (!file.exists()) return null
        return ImportedModelInfo(
            name = prefs.getString("active_model_name", file.name) ?: file.name,
            path = file.absolutePath,
            sizeBytes = file.length()
        )
    }

    fun clearActiveModel() {
        getActiveModel()?.let { File(it.path).delete() }
        prefs.edit().clear().apply()
    }

    fun formatSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) String.format("%.2f GB", mb / 1024.0) else String.format("%.1f MB", mb)
    }

    private fun getDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx != -1 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return null
    }
}
