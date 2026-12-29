package com.jarvis.app

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.jarvis.app.apps.AppCatalog
import com.jarvis.app.assistant.LocalAssistantEngine
import com.jarvis.app.databinding.ActivityMainBinding
import com.jarvis.app.models.LiteRtModelManager
import com.jarvis.app.ui.core.JarvisCoreView
import com.jarvis.app.voice.VoiceController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var voiceController: VoiceController
    private lateinit var appCatalog: AppCatalog
    private lateinit var modelManager: LiteRtModelManager
    private lateinit var assistantEngine: LocalAssistantEngine
    private var voiceListening = false

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) voiceController.startListening()
        else setCoreState(JarvisCoreView.State.ERROR, "Permiso de micrófono denegado.")
    }

    private val modelPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                binding.btnImportModel.isEnabled = false
                binding.progressModel.visibility = View.VISIBLE
                binding.tvModelBadge.text = "IMPORTANDO…"
                binding.tvModelDetails.text = "Preparando importación segura..."
                val result = modelManager.importModel(uri)
                result.onSuccess { info ->
                    updateModelUI()
                    Toast.makeText(this@MainActivity, "Modelo importado: ${info.name}", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    binding.tvModelBadge.text = "ERROR DE IMPORTACIÓN"
                    binding.tvModelDetails.text = "No se pudo importar: ${err.message}"
                }
                binding.btnImportModel.isEnabled = true
                binding.progressModel.visibility = View.GONE
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        appCatalog = AppCatalog(this)
        modelManager = LiteRtModelManager(this)
        assistantEngine = LocalAssistantEngine(this, appCatalog, modelManager)

        voiceController = VoiceController(
            context = this,
            onListeningState = { listening ->
                runOnUiThread {
                    voiceListening = listening
                    if (listening) {
                        setCoreState(JarvisCoreView.State.LISTENING, getString(R.string.status_listening))
                        binding.tvVoiceBtnLabel.text = "ESCUCHANDO..."
                    } else {
                        binding.tvVoiceBtnLabel.text = "HABLAR"
                        if (binding.jarvisCore.state == JarvisCoreView.State.LISTENING) {
                            setCoreState(JarvisCoreView.State.IDLE, getString(R.string.status_nominal))
                        }
                    }
                }
            },
            onRmsChanged = { amp -> runOnUiThread { binding.jarvisCore.audioAmplitude = amp } },
            onResult = { spoken -> runOnUiThread { handleUserInput(spoken, speakBack = true) } },
            onSpeakingState = { speaking ->
                runOnUiThread {
                    if (speaking) setCoreState(JarvisCoreView.State.SPEAKING, getString(R.string.status_speaking))
                    else setCoreState(JarvisCoreView.State.IDLE, getString(R.string.status_nominal))
                }
            },
            onError = { err ->
                runOnUiThread {
                    setCoreState(JarvisCoreView.State.ERROR, err)
                    binding.tvLastReply.text = err
                }
            }
        )

        setupNavigation()
        setupActions()
        updateModelUI()
        playWelcomeTypewriter("Hola. Soy Jarvis 2. Todos los sistemas están listos.")
    }

    private fun setupNavigation() {
        binding.navCore.setOnClickListener { showSection(binding.sectionCore) }
        binding.navChat.setOnClickListener { showSection(binding.sectionChat) }
        binding.navApps.setOnClickListener {
            showSection(binding.sectionApps)
            populateApps()
        }
        binding.navSettings.setOnClickListener {
            showSection(binding.sectionSettings)
            updateModelUI()
        }
    }

    private fun showSection(target: View) {
        listOf(binding.sectionCore, binding.sectionChat, binding.sectionApps, binding.sectionSettings)
            .forEach { it.visibility = if (it == target) View.VISIBLE else View.GONE }
    }

    private fun setupActions() {
        val triggerVoice = View.OnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
            ) {
                if (voiceListening) voiceController.stopListening() else voiceController.startListening()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        binding.btnVoiceMain.setOnClickListener(triggerVoice)
        binding.jarvisCore.setOnClickListener(triggerVoice)

        binding.btnSendChat.setOnClickListener {
            val text = binding.etChatInput.text.toString().trim()
            if (text.isNotEmpty()) {
                binding.etChatInput.setText("")
                handleUserInput(text, speakBack = false)
            }
        }

        binding.btnImportModel.setOnClickListener {
            modelPickerLauncher.launch(arrayOf("*/*"))
        }

        binding.btnClearModel.setOnClickListener {
            modelManager.clearActiveModel()
            updateModelUI()
        }

        binding.btnRequestOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(intent)
            } else {
                Toast.makeText(this, "Permiso de Overlay ya concedido.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnRequestAssistantRole.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = getSystemService(RoleManager::class.java)
                if (roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                    !roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
                ) {
                    startActivity(roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                } else {
                    startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                }
            } else {
                startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            }
        }
    }

    private fun handleUserInput(input: String, speakBack: Boolean) {
        setCoreState(JarvisCoreView.State.THINKING, getString(R.string.status_thinking))
        addChatBubble(input, isUser = true)
        lifecycleScope.launch {
            delay(250)
            val reply = assistantEngine.processCommand(input)
            binding.tvLastReply.text = reply
            addChatBubble(reply, isUser = false)
            if (speakBack) voiceController.speak(reply)
            else setCoreState(JarvisCoreView.State.IDLE, getString(R.string.status_nominal))
        }
    }

    private fun addChatBubble(text: String, isUser: Boolean) {
        val tv = TextView(this).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 14f
            setPadding(32, 20, 32, 20)
            setBackgroundResource(if (isUser) R.drawable.bg_glass_card_cyan else R.drawable.bg_glass_card)
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = if (isUser) Gravity.END else Gravity.START
            topMargin = 14
        }
        binding.chatContainer.addView(tv, params)
        binding.scrollChat.post { binding.scrollChat.fullScroll(View.FOCUS_DOWN) }
    }

    private fun populateApps() {
        binding.appsContainer.removeAllViews()
        val apps = appCatalog.getLaunchableApps()
        if (apps.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No se encontraron aplicaciones con acceso directo. Comprueba la visibilidad de aplicaciones de Android."
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 14f
                setPadding(24, 32, 24, 32)
                gravity = Gravity.CENTER
            }
            binding.appsContainer.addView(empty)
            return
        }

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        apps.chunked(3).forEach { group ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            group.forEach { app ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(14), dp(8), dp(12))
                    setBackgroundResource(R.drawable.bg_glass_card)
                    isClickable = true
                    isFocusable = true
                    contentDescription = "Abrir ${app.label}"
                    setOnClickListener {
                        if (!appCatalog.launchApp(app.packageName)) {
                            Toast.makeText(this@MainActivity, "No se pudo abrir ${app.label}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                val icon = ImageView(this).apply {
                    setImageDrawable(app.icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                tile.addView(icon, LinearLayout.LayoutParams(dp(48), dp(48)))
                val label = TextView(this).apply {
                    text = app.label
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                    textSize = 11f
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(8), 0, 0)
                }
                tile.addView(label, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(34)
                ))
                val params = LinearLayout.LayoutParams(0, dp(112), 1f).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(8))
                }
                row.addView(tile, params)
            }
            repeat(3 - group.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(112), 1f))
            }
            binding.appsContainer.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun updateModelUI() {
        val model = modelManager.getActiveModel()
        if (model != null) {
            binding.tvModelBadge.text = "ARCHIVO IMPORTADO"
            binding.tvModelDetails.text = "Archivo guardado: ${model.name}\nTamaño: ${modelManager.formatSize(model.sizeBytes)}\n\nImportante: está almacenado, pero aún no se confirma que el runtime pueda ejecutarlo. Importar no equivale a tener una IA activa."
        } else {
            binding.tvModelBadge.text = "SIN MODELO"
            binding.tvModelDetails.text = "No hay un modelo importado. Selecciona un archivo compatible desde el almacenamiento."
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionLabels()
    }

    private fun refreshPermissionLabels() {
        val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        binding.tvVoiceBtnLabel.text = if (micGranted) "HABLAR" else "ACTIVAR MICRÓFONO"
        binding.btnRequestOverlay.text = if (Settings.canDrawOverlays(this)) "OVERLAY / HUD · CONCEDIDO" else "OVERLAY / HUD · NO CONCEDIDO"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            binding.btnRequestAssistantRole.text = if (roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) "ASISTENTE PREDETERMINADO · ACTIVO" else "ASISTENTE PREDETERMINADO · CONFIGURAR"
        }
    }

    private fun setCoreState(state: JarvisCoreView.State, statusText: String) {
        binding.jarvisCore.state = state
        binding.tvStatus.text = statusText
    }

    private fun playWelcomeTypewriter(message: String) {
        lifecycleScope.launch {
            binding.tvWelcome.text = ""
            for (i in message.indices) {
                binding.tvWelcome.text = message.substring(0, i + 1)
                delay(28)
            }
        }
    }

    override fun onDestroy() {
        voiceController.release()
        super.onDestroy()
    }
}
