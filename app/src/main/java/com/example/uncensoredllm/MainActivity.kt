package com.example.uncensoredllm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(private val app: UncensoredLlmApplication) : ViewModel() {

    val modelManager = ModelManager(app)
    val engine = LlmEngine(app.llama)

    var messages = mutableStateListOf<ChatMessage>()
        private set
    var isGenerating by mutableStateOf(false)
        private set
    var isLoadingModel by mutableStateOf(false)
        private set
    var currentModel by mutableStateOf<ModelInfo?>(null)
        private set
    var showModelPicker by mutableStateOf(false)
        private set
    var showSettings by mutableStateOf(false)
        private set
    var downloadProgress by mutableStateOf(0f)
        private set
    var isDownloading by mutableStateOf(false)
        private set
    var downloadingModelId by mutableStateOf<String?>(null)
        private set
    var statusMessage by mutableStateOf("Pilih model untuk mulai")
        private set
    var systemPrompt by mutableStateOf(LlmEngine.DEFAULT_SYSTEM_PROMPT)
        private set
    var samplingPreset by mutableStateOf(LlmEngine.PRESET_BALANCED)
        private set

    private var generationJob: Job? = null

    init {
        val def = ModelCatalog.defaultModel
        currentModel = def
        if (modelManager.isDownloaded(def)) {
            loadModel(def)
        } else {
            statusMessage = "Model default belum di-download: ${def.name}"
        }
    }

    fun loadModel(model: ModelInfo) {
        if (isLoadingModel || isGenerating) return
        if (!modelManager.isDownloaded(model)) {
            statusMessage = "Model belum di-download"
            currentModel = model
            return
        }
        isLoadingModel = true
        statusMessage = "Memuat model ${model.name}..."
        viewModelScope.launch {
            val path = modelManager.localFile(model).absolutePath
            val ok = engine.loadModel(model, path)
            if (ok) {
                currentModel = model
                engine.updateSystemPrompt(systemPrompt)
                engine.updateSampling(samplingPreset)
                statusMessage = "Model siap: ${model.name}"
            } else {
                statusMessage = "Gagal memuat model. Coba model lebih kecil / restart app."
            }
            isLoadingModel = false
        }
    }

    fun sendMessage(userText: String) {
        val text = userText.trim()
        if (text.isEmpty() || isGenerating || isLoadingModel) return
        if (!engine.isModelLoaded()) {
            statusMessage = "Load model dulu"
            return
        }
        messages.add(ChatMessage.user(text))
        messages.add(ChatMessage.assistant(""))
        val assistantIndex = messages.lastIndex
        isGenerating = true
        statusMessage = "Generating..."

        generationJob = viewModelScope.launch {
            val sb = StringBuilder()
            engine.sendMessage(text)
                .catch { e ->
                    sb.append("\n[Error: ${e.message}]")
                    messages[assistantIndex] = ChatMessage.assistant(sb.toString())
                }
                .onCompletion {
                    isGenerating = false
                    statusMessage = "Siap"
                }
                .collect { delta ->
                    sb.append(delta)
                    messages[assistantIndex] = ChatMessage.assistant(sb.toString())
                }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        isGenerating = false
        statusMessage = "Dihentikan"
    }

    fun clearChat() {
        messages.clear()
        engine.resetConversation()
        statusMessage = "Chat dibersihkan"
    }

    fun selectModel(model: ModelInfo) {
        currentModel = model
        showModelPicker = false
        if (modelManager.isDownloaded(model)) {
            loadModel(model)
        } else {
            statusMessage = "Model belum di-download"
        }
    }

    fun downloadModel(model: ModelInfo) {
        if (isDownloading) return
        isDownloading = true
        downloadingModelId = model.id
        downloadProgress = 0f
        modelManager.enqueueDownload(model)
        observeDownload(model)
    }

    private fun observeDownload(model: ModelInfo) {
        val wm = WorkManager.getInstance(app)
        viewModelScope.launch {
            wm.getWorkInfosForUniqueWorkFlow(modelManager.downloadWorkName(model)).collect { infos ->
                val info = infos.firstOrNull() ?: return@collect
                when (info.state) {
                    WorkInfo.State.RUNNING -> {
                        val p = info.progress.getFloat("progress", 0f)
                        downloadProgress = p
                        statusMessage = "Downloading ${model.name}: ${p.toInt()}%"
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        isDownloading = false
                        downloadProgress = 100f
                        downloadingModelId = null
                        statusMessage = "Download selesai: ${model.name}"
                        loadModel(model)
                    }
                    WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                        isDownloading = false
                        downloadingModelId = null
                        val err = info.outputData.getString("error") ?: "Download gagal"
                        statusMessage = err
                    }
                    else -> { /* ENQUEUED/BLOCKED */ }
                }
            }
        }
    }

    fun deleteModel(model: ModelInfo) {
        if (currentModel?.id == model.id) {
            engine.closeModel()
            currentModel = null
            statusMessage = "Model dihapus"
        }
        modelManager.deleteModel(model)
    }

    fun applySettings(newPrompt: String, preset: SamplingParams) {
        systemPrompt = newPrompt
        samplingPreset = preset
        engine.updateSystemPrompt(newPrompt)
        engine.updateSampling(preset)
        engine.resetConversation()
        statusMessage = "Settings diterapkan (chat direset)"
        showSettings = false
    }

    override fun onCleared() {
        engine.closeModel()
        super.onCleared()
    }

    companion object {
        fun factory(app: UncensoredLlmApplication): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(app) as T
                }
            }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as UncensoredLlmApplication
        val vm = ViewModelProvider(this, MainViewModel.factory(app))[MainViewModel::class.java]
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppScreen(vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen(vm: MainViewModel) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(vm.messages.size, vm.messages.lastOrNull()?.content?.length) {
        if (vm.messages.isNotEmpty()) {
            listState.animateScrollToItem(vm.messages.lastIndex.coerceAtLeast(0))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Uncensored LLM", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                actions = {
                    IconButton(onClick = { vm.showModelPicker = true }) {
                        Icon(Icons.Filled.Download, contentDescription = "Models")
                    }
                    IconButton(onClick = { vm.showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                    IconButton(onClick = { vm.clearChat() }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Clear")
                    }
                }
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Ketik pesan...") },
                        maxLines = 5,
                        enabled = !vm.isGenerating && !vm.isLoadingModel
                    )
                    Spacer(Modifier.width(8.dp))
                    if (vm.isGenerating) {
                        IconButton(onClick = { vm.stopGeneration() }) {
                            Icon(Icons.Filled.Stop, contentDescription = "Stop", tint = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val t = input
                                input = ""
                                vm.sendMessage(t)
                            },
                            enabled = input.isNotBlank() && vm.engine.isModelLoaded() && !vm.isLoadingModel
                        ) {
                            Icon(Icons.Filled.Send, contentDescription = "Send")
                        }
                    }
                }
            }
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            StatusBanner(vm)

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { Spacer(Modifier.height(8.dp)) }
                items(vm.messages) { msg ->
                    MessageBubble(msg)
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }

    if (vm.showModelPicker) ModelPickerDialog(vm)
    if (vm.showSettings) SettingsDialog(vm)
}

@Composable
fun StatusBanner(vm: MainViewModel) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            val modelName = vm.currentModel?.name ?: "Belum ada model"
            Text(modelName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(vm.statusMessage, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (vm.isLoadingModel) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (vm.isDownloading) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (vm.downloadProgress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("${vm.downloadProgress.toInt()}%", fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun MessageBubble(msg: ChatMessage) {
    val isUser = msg.role == ChatRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.widthIn(max = 320.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.secondaryContainer
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = msg.content.ifEmpty { "…" },
                modifier = Modifier.padding(12.dp),
                color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSecondaryContainer,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
fun ModelPickerDialog(vm: MainViewModel) {
    Dialog(onDismissRequest = { vm.showModelPicker = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .height(560.dp)
                .padding(8.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pilih Model", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { vm.showModelPicker = false }) { Text("Tutup") }
                }
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ModelCatalog.models) { model ->
                        ModelRow(model, vm)
                    }
                }
            }
        }
    }
}

@Composable
fun ModelRow(model: ModelInfo, vm: MainViewModel) {
    val isSelected = vm.currentModel?.id == model.id
    val downloaded = vm.modelManager.isDownloaded(model)
    val downloading = vm.isDownloading && vm.downloadingModelId == model.id

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = downloaded && !vm.isLoadingModel) { vm.selectModel(model) },
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(model.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(2.dp))
            Text(model.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                "${model.quant} • ~${"%.1f".format(model.sizeBytes / 1_000_000_000.0)} GB" +
                        if (downloaded) " • Downloaded" else " • Belum download",
                fontSize = 11.sp,
                color = if (downloaded) Color(0xFF7EE787) else MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!downloaded) {
                    Button(
                        onClick = { vm.downloadModel(model) },
                        enabled = !vm.isDownloading,
                        contentPadding = ButtonDefaults.ContentPadding
                    ) { Text("Download") }
                } else {
                    Button(onClick = { vm.selectModel(model) }, enabled = !vm.isLoadingModel) {
                        Text(if (isSelected) "Aktif" else "Pakai")
                    }
                    TextButton(onClick = { vm.deleteModel(model) }) { Text("Hapus") }
                }
                if (downloading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

@Composable
fun SettingsDialog(vm: MainViewModel) {
    var prompt by remember { mutableStateOf(vm.systemPrompt) }
    var preset by remember { mutableStateOf(vm.samplingPreset) }

    Dialog(onDismissRequest = { vm.showSettings = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(8.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text("System Prompt", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6
                )
                Spacer(Modifier.height(12.dp))
                Text("Sampling Preset", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                val presets = listOf(
                    LlmEngine.PRESET_CREATIVE to "Creative",
                    LlmEngine.PRESET_BALANCED to "Balanced",
                    LlmEngine.PRESET_PRECISE to "Precise",
                    LlmEngine.PRESET_DETERMINISTIC to "Deterministic"
                )
                presets.forEach { (p, label) ->
                    val selected = preset == p
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { preset = p }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { vm.showSettings = false }) { Text("Batal") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { vm.applySettings(prompt, preset) }) { Text("Simpan") }
                }
            }
        }
    }
}
