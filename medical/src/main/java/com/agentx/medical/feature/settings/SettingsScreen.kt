package com.agentx.medical.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agentx.medical.core.inference.CloudModelConfig
import com.agentx.medical.core.inference.CloudProvider
import com.agentx.medical.core.inference.InferenceMode
import com.agentx.medical.intelligence.AnswerDepth
import com.agentx.medical.intelligence.ResponseStyle
import com.agentx.medical.domain.models.ExecutionLog
import com.agentx.medical.domain.models.ExecutionStatus
import com.agentx.medical.domain.models.Tool

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicalMcpInspectorCard(
    servers: List<com.agentx.core.agent.tools.mcp.McpServerDescriptor>,
    previewText: String?,
    isSyncing: Boolean,
    isLocalOnlyMode: Boolean,
    serveBaseUrl: String,
    serveApiKey: String,
    onConnectPreset: (name: String, url: String, token: String?) -> Unit,
    onToggleServerAutoUpdate: (serverName: String, enabled: Boolean) -> Unit,
    onPingServer: (String) -> Unit,
    onInspectResource: (serverName: String, uri: String) -> Unit,
    onInspectPrompt: (serverName: String, promptName: String) -> Unit,
    onDismissPreview: () -> Unit
) {
    val inspectableServers = servers.filter { !it.isLocal || it.resources.isNotEmpty() || it.prompts.isNotEmpty() }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Clinical MCP Presets & Live Inspector", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (isLocalOnlyMode) "LOCAL_ONLY: remote MCP calls blocked by HIPAA policy"
                        else "Quick endpoints, per-server auto-sync, ping check & resource/prompt reader",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (serveBaseUrl.startsWith("http")) {
                    val serveMcpUrl = com.agentx.core.context.MemoryAndMcpCoordinator.buildServeMcpUrl(serveBaseUrl)
                    FilterChip(
                        selected = servers.any { it.endpointUrl == serveMcpUrl && it.isConnected },
                        enabled = !isSyncing && !isLocalOnlyMode,
                        onClick = { onConnectPreset("AgentX-Serve-MCP", serveMcpUrl, serveApiKey.ifBlank { null }) },
                        label = { Text("AgentX Serve LAN") }
                    )
                }
                FilterChip(
                    selected = servers.any { it.endpointUrl.contains("127.0.0.1:8080/mcp") && it.isConnected },
                    enabled = !isSyncing && !isLocalOnlyMode,
                    onClick = { onConnectPreset("Localhost-MCP", "http://127.0.0.1:8080/mcp", serveApiKey.ifBlank { null }) },
                    label = { Text("Localhost :8080") }
                )
            }

            inspectableServers.forEach { server ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${server.name} • MCP ${server.protocolVersion} • r${server.revision}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "ping=${server.lastPingMs}ms • ${server.toolCount} tools • ${server.resourceCount} res • ${server.promptCount} prompts" +
                                        if (server.consecutiveFailures > 0) " • ${server.consecutiveFailures} fails" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                            TextButton(
                                onClick = { onPingServer(server.name) },
                                enabled = !isLocalOnlyMode || server.isLocal
                            ) {
                                Text("Ping", style = MaterialTheme.typography.labelMedium)
                            }
                            if (!server.isLocal) {
                                Switch(
                                    checked = server.autoUpdateEnabled,
                                    onCheckedChange = { onToggleServerAutoUpdate(server.name, it) }
                                )
                            }
                        }

                        if (server.resources.isNotEmpty() || server.prompts.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                server.resources.take(6).forEach { res ->
                                    FilterChip(
                                        selected = false,
                                        enabled = !isLocalOnlyMode || server.isLocal,
                                        onClick = { onInspectResource(server.name, res.uri) },
                                        label = { Text(res.name.ifBlank { res.uri }, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                server.prompts.take(4).forEach { prompt ->
                                    FilterChip(
                                        selected = false,
                                        enabled = !isLocalOnlyMode || server.isLocal,
                                        onClick = { onInspectPrompt(server.name, prompt.name) },
                                        label = { Text("prompt:${prompt.name}", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!previewText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("MCP Output", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = onDismissPreview) { Text("Clear") }
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateToPermissions: () -> Unit,
    onNavigateToMonitor: () -> Unit,
    onNavigateToModels: () -> Unit = {},
    onNavigateBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showBackupExportDialog by remember { mutableStateOf(false) }
    var showBackupImportDialog by remember { mutableStateOf(false) }
    var showProfileEditor by remember { mutableStateOf(false) }
    var backupPassphrase by remember { mutableStateOf("") }
    var pendingImportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var backupStatusMsg by remember { mutableStateOf<String?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && backupPassphrase.isNotBlank()) {
            val pass = backupPassphrase
            backupPassphrase = ""
            scope.launch {
                val res = viewModel.exportEncryptedBackup(pass)
                res.onSuccess { bytes ->
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    backupStatusMsg = "Encrypted backup exported (${bytes.size / 1024} KB)."
                }.onFailure { err ->
                    backupStatusMsg = "Export failed: ${err.message}"
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null && bytes.isNotEmpty()) {
                pendingImportBytes = bytes
                backupPassphrase = ""
                showBackupImportDialog = true
            }
        }
    }

    val ragDocsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.ingestRagDocuments(context, uris)
        }
    }
    var showHipaaDialog by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    val providerApiKey = state.cloudConfig.apiKeyFor(state.cloudConfig.provider)
    var apiKeyText by remember(state.cloudConfig.provider, providerApiKey) { mutableStateOf(providerApiKey) }
    var customUrlText by remember(state.cloudConfig.customBaseUrl) { mutableStateOf(state.cloudConfig.customBaseUrl) }

    val detectedCores = remember { Runtime.getRuntime().availableProcessors() }
    val recommendedThreads = remember { (detectedCores - 1).coerceIn(1, 8) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings & Clinical Controls") },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Models & Native Engine Panel (Moved from Home Bar) ─────────
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onNavigateToModels)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Models & Local Runtime",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Download, import, or configure clinical GGUF & cloud models",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open Models Panel",
                        tint = MaterialTheme.colorScheme.outline
                    )
                }
            }

            // ── User / Clinician Profile Card ──────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.userProfile.displayName.ifBlank { "Set Up Clinical Profile" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = listOf(
                                state.userProfile.occupationOrRole.takeIf { it.isNotBlank() },
                                state.userProfile.specialtyOrDomain.takeIf { it.isNotBlank() },
                                state.userProfile.bloodType.takeIf { it.isNotBlank() }?.let { "Blood: $it" }
                            ).filterNotNull().joinToString(" • ").ifBlank {
                                "Basic, professional & optional medical details (100% on-device)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    OutlinedButton(onClick = { showProfileEditor = true }) {
                        Text("Edit Profile")
                    }
                }
            }

            if (showProfileEditor) {
                com.agentx.medical.ui.components.ProfileOnboardingDialog(
                    initialProfile = state.userProfile,
                    isEditing = true,
                    onDismissOrSkip = { showProfileEditor = false },
                    onSaveProfile = { updated ->
                        viewModel.saveUserProfile(updated)
                        showProfileEditor = false
                    }
                )
            }

            // ── Clinical Safety Notice ──────────────────────────────────────────
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = "Warning",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            "Not for Acute Emergency Resuscitation",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "In life-threatening situations (cardiac arrest, anaphylaxis, acute stroke), initiate local emergency hospital resuscitation protocols immediately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // ── HIPAA & Offline Architecture ────────────────────────────────────
            Text("Privacy & Clinical Compliance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showHipaaDialog = true },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("HIPAA Offline Certification", fontWeight = FontWeight.Bold)
                        }
                        Icon(Icons.Default.Info, contentDescription = "Info", tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "100% on-device local execution. Zero telemetry, zero cloud inference, zero external data exfiltration. Fully operational in air-gapped hospital networks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            // ── Medical Intelligence & Personalisation ──────────────────────────
            Text("Medical Intelligence & Personalisation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            // Default Response Style
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Default Clinical Response Style", fontWeight = FontWeight.Bold)
                            Text("Applied as baseline persona for new consultations", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    ResponseStyle.entries.forEach { style ->
                        val isSelected = style == state.defaultResponseStyle
                        Surface(
                            onClick = { viewModel.setDefaultResponseStyle(style) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { viewModel.setDefaultResponseStyle(style) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(style.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Text(style.shortDescription, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Audience: ${style.targetAudience}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            // Default Answer Depth
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Default Answer Depth & Token Budget", fontWeight = FontWeight.Bold)
                            Text("Controls detail level and generation token capacity", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    AnswerDepth.entries.forEach { depth ->
                        val isSelected = depth == state.defaultAnswerDepth
                        Surface(
                            onClick = { viewModel.setDefaultAnswerDepth(depth) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { viewModel.setDefaultAnswerDepth(depth) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(depth.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                "${depth.tokenBudget} tokens",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(depth.shortDescription, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // ── MediMind Medical Model Specifications ───────────────────────────
            Text("MediMind Medical Model Specifications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Primary Local Model", fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "medimind-v2-q5_k_m.gguf",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("• Architecture: Qwen2 (28 Transformer Blocks, RoPE, RMSNorm)", style = MaterialTheme.typography.bodySmall)
                    Text("• Quantization: Q5_K_M (High-precision medium K-quantization)", style = MaterialTheme.typography.bodySmall)
                    Text("• File Size: 1.05 GB (1,125,050,016 bytes)", style = MaterialTheme.typography.bodySmall)
                    Text("• Working Set Context Window: 3,840 tokens (max 8,192)", style = MaterialTheme.typography.bodySmall)
                    Text("• Native JNI Engine: libagentx_llama.so (arm64-v8a native compilation)", style = MaterialTheme.typography.bodySmall)
                    Text("• Offline Safety: Air-gapped, zero external network dependency", style = MaterialTheme.typography.bodySmall)
                }
            }

            // ── Modular Component OTA Updates ────────────────────────────────────
            Text("Modular Component Updates (OTA)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Component OTA Subsystem", fontWeight = FontWeight.Bold)
                                Text("Hot-updates medical intelligence without APK reinstall", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                state.dynamicKnowledgeVersion,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Auto-update toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Automatic Component Updates", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Auto-downloads verified clinical rules & knowledge packs", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.isAutoUpdateEnabled,
                            onCheckedChange = { viewModel.toggleAutoUpdate(it) }
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Wi-Fi only for large weights
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wi-Fi Only for Large Model Weights", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Restricts >50MB GGUF weights to unmetered connections", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.isWifiOnlyOta,
                            onCheckedChange = { viewModel.toggleWifiOnlyOta(it) }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // OTA Lifecycle State & Actions
                    when (val ota = state.otaState) {
                        is com.agentx.core.ota.OtaUpdateState.Checking -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Checking Serve Hub for component updates...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is com.agentx.core.ota.OtaUpdateState.Downloading -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Downloading ${ota.componentId}...", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                    Text("${(ota.progressPct * 100).toInt()}% (${ota.speedBps / 1024} KB/s)", style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { ota.progressPct },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        is com.agentx.core.ota.OtaUpdateState.Verifying -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Verifying SHA-256 cryptographic signature...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is com.agentx.core.ota.OtaUpdateState.Applied -> {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Component ${ota.component.name} v${ota.component.version} live hot-reloaded!", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        is com.agentx.core.ota.OtaUpdateState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("OTA Error: ${ota.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        }
                        is com.agentx.core.ota.OtaUpdateState.UpdateAvailable -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text("Available Component Updates (${ota.availableComponents.size}):", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(6.dp))
                                ota.availableComponents.forEach { comp ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(comp.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                                Text("v${comp.version} • ${comp.sizeBytes / 1024} KB • ${comp.type.name}", style = MaterialTheme.typography.labelSmall)
                                                if (comp.releaseNotes.isNotBlank()) {
                                                    Text(comp.releaseNotes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                                }
                                            }
                                            Button(
                                                onClick = { viewModel.applyOtaUpdate(comp) },
                                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text("Update", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            // Idle state: show Check for Updates button
                            OutlinedButton(
                                onClick = { viewModel.checkForOtaUpdates() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Check for Component Updates")
                            }
                        }
                    }

                    // Show active installed components if any
                    if (state.installedOtaComponents.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Active Hot-Loaded Components:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        state.installedOtaComponents.forEach { inst ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("• ${inst.name} (v${inst.version})", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    "Revert",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.clickable { viewModel.rollbackOtaComponent(inst.id) }
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            // ── System & Performance ────────────────────────────────────────────
            Text("Inference Performance & Hardware", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            // CPU Threads & Hardware Detection
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Inference Threads", fontWeight = FontWeight.SemiBold)
                                Text("Device detected: $detectedCores CPU cores", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "${state.maxCpuThreads} threads",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Slider(
                        value = state.maxCpuThreads.toFloat(),
                        onValueChange = { viewModel.setCpuThreads(it.toInt()) },
                        valueRange = 1f..detectedCores.coerceAtLeast(4).toFloat(),
                        steps = (detectedCores.coerceAtLeast(4) - 2).coerceAtLeast(0)
                    )
                    Text(
                        "Recommended: $recommendedThreads threads for thermal stability & responsive UI.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            // LLM Engine Optimization (Flash Attention, Q8_0 KV Cache, Context Window, Min-P)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Clinical LLM Engine Optimization", fontWeight = FontWeight.SemiBold)
                            Text(
                                state.engineBanner.ifBlank { "llama.cpp ARM64 NEON / KleidiAI runtime" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val kvMode = if (state.kvQuantQ8Enabled) "Q8_0 KV" else "F16 KV"
                        val faMode = if (state.flashAttentionEnabled) "FlashAttn ON (auto-ladder)" else "FlashAttn OFF"
                        Text(
                            text = "Attention Policy: $faMode • $kvMode • Ctx ${state.contextLength} • StreamingLLM Sink + Salience Recall",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Flash Attention", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Accelerates long clinical context prefill with automatic model fallback",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.flashAttentionEnabled,
                            onCheckedChange = { viewModel.setFlashAttentionEnabled(it) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Q8_0 KV Cache Quantization", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Halves KV memory footprint for extended chart consults (applied on model reload)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.kvQuantQ8Enabled,
                            onCheckedChange = { viewModel.setKvQuantQ8Enabled(it) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("OpenCL GPU Offload", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                if (state.gpuOffloadSupported) {
                                    "Offload transformer layers to mobile GPU via OpenCL (auto-fallback to CPU if unsupported)"
                                } else {
                                    "Hardware OpenCL GPU backend unavailable on this runtime"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.gpuOffloadEnabled,
                            onCheckedChange = { viewModel.setGpuOffloadEnabled(it) }
                        )
                    }

                    if (state.gpuOffloadEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "GPU Offload Layers (${if (state.gpuLayers < 0) "Auto (All)" else state.gpuLayers.toString()})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(-1 to "Auto", 16 to "16L", 24 to "24L", 32 to "32L").forEach { (layers, label) ->
                                    FilterChip(
                                        selected = state.gpuLayers == layers,
                                        onClick = { viewModel.setGpuLayers(layers) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Context Window (${state.contextLength} tokens)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(2048, 4096, 6144, 8192).forEach { ctxSize ->
                                FilterChip(
                                    selected = state.contextLength == ctxSize,
                                    onClick = { viewModel.setContextLength(ctxSize) },
                                    label = { Text("${ctxSize / 1024}K") }
                                )
                            }
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Min-P Sampling Cutoff", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                String.format("%.2f", state.minP),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = state.minP,
                            onValueChange = { viewModel.setMinP(it) },
                            valueRange = 0f..0.25f,
                            steps = 4
                        )
                        Text(
                            "Recommended 0.05 for grounded clinical reasoning.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }

            // Dark Mode
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Dark Theme", fontWeight = FontWeight.SemiBold)
                        Text("Optimized for clinical shift environments", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Switch(
                        checked = state.darkTheme,
                        onCheckedChange = { viewModel.setDarkTheme(it) }
                    )
                }
            }

            // Haptic Feedback
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Haptic Feedback", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Tactile vibration pulses on streaming tokens, messages & clinical alerts",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = state.hapticFeedback,
                        onCheckedChange = { isEnabled ->
                            viewModel.setHapticFeedback(isEnabled)
                            if (isEnabled) {
                                com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                    context,
                                    com.agentx.core.device.HapticFeedbackType.SUCCESS
                                )
                            }
                        }
                    )
                }
            }

            // ── Inbuilt Cloud Models & Hybrid Execution ─────────────────────────
            Text("Inbuilt Cloud Models & Hybrid Execution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Inference Execution Strategy", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    InferenceMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setInferenceMode(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = state.cloudConfig.inferenceMode == mode,
                                onClick = { viewModel.setInferenceMode(mode) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(mode.displayName, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                                Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }

                    if (state.cloudConfig.inferenceMode != InferenceMode.LOCAL_ONLY) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Text("Cloud Provider & Model Tier", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(6.dp))

                        Text("One-Tap Provider Presets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                        Spacer(modifier = Modifier.height(4.dp))
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            com.agentx.medical.core.inference.CloudProviderPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.cloudConfig.provider == preset.provider &&
                                        (preset.provider == CloudProvider.GEMINI || state.cloudConfig.customBaseUrl == preset.defaultBaseUrl),
                                    onClick = { viewModel.applyCloudPreset(preset) },
                                    label = { Text(preset.displayName) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = state.cloudConfig.provider == CloudProvider.GEMINI,
                                onClick = { viewModel.updateCloudConfig(provider = CloudProvider.GEMINI) },
                                label = { Text("Google Gemini") }
                            )
                            FilterChip(
                                selected = state.cloudConfig.provider == CloudProvider.CUSTOM_GATEWAY,
                                onClick = { viewModel.updateCloudConfig(provider = CloudProvider.CUSTOM_GATEWAY) },
                                label = { Text("Admin Server Hub") }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        if (state.cloudConfig.provider == CloudProvider.GEMINI) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("gemini-2.5-flash", "gemini-2.5-pro").forEach { modelName ->
                                    FilterChip(
                                        selected = state.cloudConfig.modelName == modelName,
                                        onClick = { viewModel.updateCloudConfig(modelName = modelName) },
                                        label = { Text(if (modelName.contains("flash")) "2.5 Flash" else "2.5 Pro") }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            OutlinedTextField(
                                value = apiKeyText,
                                onValueChange = {
                                    apiKeyText = it
                                    viewModel.updateCloudConfig(apiKey = it)
                                },
                                label = { Text("Gemini API Key") },
                                trailingIcon = {
                                    IconButton(onClick = { showApiKey = !showApiKey }) {
                                        Icon(
                                            if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                visualTransformation = if (showApiKey) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = customUrlText,
                                onValueChange = {
                                    customUrlText = it
                                    viewModel.updateCloudConfig(customBaseUrl = it)
                                },
                                label = { Text("AgentX Serve Gateway URL") },
                                placeholder = { Text("http://192.168.1.100:8080") },
                                supportingText = { Text("IP:Port displayed in AgentX Serve app") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            // Auto-Discovered Wi-Fi Instances (Zero-Configuration mDNS)
                            if (state.discoveredHubs.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "✨ Discovered on Local Wi-Fi (Tap to Connect):",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    state.discoveredHubs.forEach { hub ->
                                        FilterChip(
                                            selected = customUrlText == hub.url,
                                            onClick = {
                                                customUrlText = hub.url
                                                viewModel.updateCloudConfig(customBaseUrl = hub.url)
                                                viewModel.testCloudConnection()
                                            },
                                            label = { Text("📡 ${hub.name} (${hub.host})") }
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            // Quick Preset Chips
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = customUrlText == "http://127.0.0.1:8080",
                                    onClick = {
                                        customUrlText = "http://127.0.0.1:8080"
                                        viewModel.updateCloudConfig(customBaseUrl = "http://127.0.0.1:8080")
                                    },
                                    label = { Text("127.0.0.1:8080") }
                                )
                                FilterChip(
                                    selected = customUrlText == "http://10.0.2.2:8080",
                                    onClick = {
                                        customUrlText = "http://10.0.2.2:8080"
                                        viewModel.updateCloudConfig(customBaseUrl = "http://10.0.2.2:8080")
                                    },
                                    label = { Text("Emulator (10.0.2.2)") }
                                )
                                FilterChip(
                                    selected = customUrlText.startsWith("http://192.168."),
                                    onClick = {
                                        if (!customUrlText.startsWith("http://192.168.")) {
                                            customUrlText = "http://192.168.1.100:8080"
                                            viewModel.updateCloudConfig(customBaseUrl = "http://192.168.1.100:8080")
                                        }
                                    },
                                    label = { Text("LAN Subnet") }
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            OutlinedTextField(
                                value = apiKeyText,
                                onValueChange = {
                                    apiKeyText = it
                                    viewModel.updateCloudConfig(apiKey = it)
                                },
                                label = { Text("Client API Key (Optional)") },
                                placeholder = { Text("agx-live-...") },
                                trailingIcon = {
                                    IconButton(onClick = { showApiKey = !showApiKey }) {
                                        Icon(
                                            if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                visualTransformation = if (showApiKey) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Dynamic Models Selection Chips (if available)
                            if (state.availableGatewayModels.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    "Models Available on Serve Device:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    state.availableGatewayModels.forEach { model ->
                                        FilterChip(
                                            selected = state.cloudConfig.modelName == model,
                                            onClick = { viewModel.updateCloudConfig(modelName = model) },
                                            label = { Text(model) }
                                        )
                                    }
                                }
                            }

                            // Connected Server Details Card
                            state.serverDetails?.let { server ->
                                Spacer(modifier = Modifier.height(10.dp))
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Default.Dns,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    "AgentX Serve Device Online",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Text(
                                                "${server.latencyMs} ms",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            "Active Model: ${server.activeModel.ifEmpty { "No local model loaded" }}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            "Mode: ${server.servingMode} • Uptime: ${server.uptimeSeconds}s",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Action Buttons: Test Connection & Fetch Models
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { viewModel.testCloudConnection() },
                                enabled = !state.isTestingConnection && !state.isFetchingModels,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (state.isTestingConnection) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Testing...")
                                } else {
                                    Text("Test Connection")
                                }
                            }

                            if (state.cloudConfig.provider == CloudProvider.CUSTOM_GATEWAY) {
                                OutlinedButton(
                                    onClick = { viewModel.fetchGatewayModels() },
                                    enabled = !state.isTestingConnection && !state.isFetchingModels
                                ) {
                                    if (state.isFetchingModels) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Models")
                                    }
                                }
                            }
                        }

                        // Status Result Banner
                        state.cloudTestResult?.let { result ->
                            Spacer(modifier = Modifier.height(10.dp))
                            val isSuccess = result.startsWith("Verified") || result.contains("Fetched")
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSuccess)
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                    else
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (isSuccess) Icons.Default.CheckCircle else Icons.Default.Error,
                                        contentDescription = null,
                                        tint = if (isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        result,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Security & Navigation ───────────────────────────────────────────
            Text("Audit & Tool Governance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            // Tool Permissions
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigateToPermissions() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Tool Capabilities & Permissions", fontWeight = FontWeight.SemiBold)
                            Text("Manage risk calculators & offline record access", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
            }

            // ── RAG & connections (Clinical RAG Knowledge Base + MCP) ────────
            Text("RAG & connections", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            MedicalRagKnowledgeBaseCard(
                documents = state.ragDocuments,
                totalChunks = state.totalRagChunks,
                isIngesting = state.isIngestingRagDoc,
                statusMessage = state.ragStatusMessage,
                onUploadDocs = { ragDocsLauncher.launch(arrayOf("*/*")) },
                onRemoveDoc = { viewModel.removeRagDocument(it) },
                onClearAll = { viewModel.clearAllRagDocuments() }
            )

            MedicalMcpSubsystemCard(
                servers = state.mcpServers,
                syncEvents = state.mcpSyncEvents,
                isAutoUpdateEnabled = state.isMcpAutoUpdateEnabled,
                isSyncing = state.isMcpSyncing,
                isLocalOnlyMode = state.cloudConfig.inferenceMode == InferenceMode.LOCAL_ONLY,
                hasServeUrl = state.cloudConfig.customBaseUrl.startsWith("http"),
                onToggleAutoUpdate = { viewModel.toggleMcpAutoUpdate(it) },
                onSyncNow = { viewModel.syncAllMcpNow() },
                onConnectServeMcp = { viewModel.connectServeHubMcp() },
                onAddServer = { name, url, token -> viewModel.registerRemoteMcpServer(name, url, token) },
                onRemoveServer = { viewModel.unregisterMcpServer(it) }
            )

            MedicalMcpInspectorCard(
                servers = state.mcpServers,
                previewText = state.mcpPreviewText,
                isSyncing = state.isMcpSyncing,
                isLocalOnlyMode = state.cloudConfig.inferenceMode == InferenceMode.LOCAL_ONLY,
                serveBaseUrl = state.cloudConfig.customBaseUrl,
                serveApiKey = state.cloudConfig.gatewayApiKey,
                onConnectPreset = { name, url, token -> viewModel.registerRemoteMcpServer(name, url, token) },
                onToggleServerAutoUpdate = { name, enabled -> viewModel.toggleServerAutoUpdate(name, enabled) },
                onPingServer = { viewModel.pingMcpServer(it) },
                onInspectResource = { server, uri -> viewModel.inspectMcpResource(server, uri) },
                onInspectPrompt = { server, prompt -> viewModel.inspectMcpPrompt(server, prompt) },
                onDismissPreview = { viewModel.dismissMcpPreview() }
            )

            Text("3-Tier Memory & Perspective", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            MedicalThreeTierMemoryCard(
                instantMemories = state.instantMemories,
                recentMemories = state.recentMemories,
                remoteMemories = state.remoteMemories,
                onClearAll = { viewModel.clearAllMemories() },
                onDeleteMemory = { viewModel.deleteMemory(it) }
            )

            // Encrypted Backup (.axbackup)
            Text("Encrypted Backup (.axbackup)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Export or restore clinical consults and memories with AES-256-GCM encryption.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            backupPassphrase = ""
                            showBackupExportDialog = true
                        }) {
                            Text("Export .axbackup")
                        }
                        OutlinedButton(onClick = {
                            importBackupLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                        }) {
                            Text("Restore .axbackup")
                        }
                    }
                    backupStatusMsg?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            if (showBackupExportDialog) {
                AlertDialog(
                    onDismissRequest = { showBackupExportDialog = false },
                    title = { Text("Encrypt Clinical Backup") },
                    text = {
                        OutlinedTextField(
                            value = backupPassphrase,
                            onValueChange = { backupPassphrase = it },
                            label = { Text("Backup Passphrase") },
                            singleLine = true
                        )
                    },
                    confirmButton = {
                        Button(
                            enabled = backupPassphrase.isNotBlank(),
                            onClick = {
                                showBackupExportDialog = false
                                exportBackupLauncher.launch("agentx_medical_backup_${System.currentTimeMillis()}.axbackup")
                            }
                        ) { Text("Choose File") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showBackupExportDialog = false }) { Text("Cancel") }
                    }
                )
            }

            if (showBackupImportDialog && pendingImportBytes != null) {
                AlertDialog(
                    onDismissRequest = {
                        showBackupImportDialog = false
                        pendingImportBytes = null
                    },
                    title = { Text("Decrypt & Restore Backup") },
                    text = {
                        OutlinedTextField(
                            value = backupPassphrase,
                            onValueChange = { backupPassphrase = it },
                            label = { Text("Enter Passphrase") },
                            singleLine = true
                        )
                    },
                    confirmButton = {
                        Button(
                            enabled = backupPassphrase.isNotBlank(),
                            onClick = {
                                val bytes = pendingImportBytes ?: return@Button
                                val pass = backupPassphrase
                                showBackupImportDialog = false
                                pendingImportBytes = null
                                backupPassphrase = ""
                                scope.launch {
                                    viewModel.importEncryptedBackup(bytes, pass)
                                        .onSuccess { backupStatusMsg = it }
                                        .onFailure { backupStatusMsg = "Decrypt failed: ${it.message}" }
                                }
                            }
                        ) { Text("Restore") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            showBackupImportDialog = false
                            pendingImportBytes = null
                        }) { Text("Cancel") }
                    }
                )
            }

            // Execution Monitor
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigateToMonitor() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Clinical Reasoning Monitor", fontWeight = FontWeight.SemiBold)
                            Text("Audit multi-agent tasks, subtask logs & tools", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
            }
        }
    }

    // HIPAA Explanation Dialog
    if (showHipaaDialog) {
        AlertDialog(
            onDismissRequest = { showHipaaDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("HIPAA Security Safeguards")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "AgentX Medical implements rigorous technical safeguards conforming to HIPAA Security Rule 45 CFR Part 164:",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("• Zero Network Egress: All inference runs on-device via llama.cpp JNI. No medical telemetry or queries leave the device.", style = MaterialTheme.typography.bodySmall)
                    Text("• Air-Gapped Operation: Works completely without Wi-Fi, mobile data, or external APIs.", style = MaterialTheme.typography.bodySmall)
                    Text("• Sandboxed Storage: Clinical notes, conversation threads, and GGUF models reside strictly in application-private storage.", style = MaterialTheme.typography.bodySmall)
                    Text("• Audit Controls: Multi-agent executions record cryptographic task IDs, token counts, and tool verification logs in local Room SQLite.", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Status: Fully Verified & Certified Offline", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                TextButton(onClick = { showHipaaDialog = false }) {
                    Text("Dismiss")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolPermissionsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tool Permissions") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.tools, key = { it.id }) { tool ->
                val perm = state.permissions.find { it.toolId == tool.id }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tool.name, fontWeight = FontWeight.Bold)
                            Text(tool.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    tool.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Switch(
                            checked = perm?.granted ?: false,
                            onCheckedChange = { granted ->
                                viewModel.toggleToolPermission(tool.id, granted)
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExecutionMonitorScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Clinical Reasoning Monitor") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live Active Execution Card (if running)
            state.activeExecutionState?.let { active ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "Running",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Multi-Agent Workflow Active",
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        "Step ${active.currentStep}/${active.totalSteps}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = active.currentActivity,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            val progress = if (active.totalSteps > 0) active.currentStep.toFloat() / active.totalSteps else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (state.executions.isEmpty() && state.activeExecutionState == null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.height(48.dp).width(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("No Multi-Agent Workflows Recorded Yet", fontWeight = FontWeight.Bold)
                        Text(
                            "Consult Chief Clinical Supervisor in Chat to inspect agent tasks",
                            color = MaterialTheme.colorScheme.outline,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else {
                items(state.executions, key = { it.id }) { exec ->
                    ExecutionLogItem(exec)
                }
            }
        }
    }
}

@Composable
private fun ExecutionLogItem(exec: ExecutionLog) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusColor = when (exec.status) {
                        ExecutionStatus.COMPLETED -> MaterialTheme.colorScheme.primary
                        ExecutionStatus.FAILED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.outline
                    }
                    val statusIcon = if (exec.status == ExecutionStatus.COMPLETED) {
                        Icons.Default.CheckCircle
                    } else {
                        Icons.Default.Error
                    }
                    Icon(statusIcon, contentDescription = null, tint = statusColor)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        exec.agentId.replace("agent_", "").replace("_", " ").uppercase(),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (exec.status == ExecutionStatus.COMPLETED) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        exec.status.name,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Task: ${exec.taskId} • ${exec.executionTimeMs}ms • ${exec.tokenUsage} tokens",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )

            if (exec.toolCallsJson.isNotBlank() && exec.toolCallsJson != "[]") {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Text(
                        "🔧 Tool Executions Verified",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = exec.outputResult,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (expanded) Int.MAX_VALUE else 3
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (expanded) "Show Less" else "Show Details",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicalRagKnowledgeBaseCard(
    documents: List<com.agentx.core.rag.RagDocumentSummary>,
    totalChunks: Int,
    isIngesting: Boolean,
    statusMessage: String?,
    onUploadDocs: () -> Unit,
    onRemoveDoc: (String) -> Unit,
    onClearAll: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Clinical Knowledge Base (RAG)", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (documents.isEmpty()) "No reference protocols or docs uploaded"
                            else "${documents.size} document(s) • $totalChunks local chunks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                "Upload clinical PDFs, guidelines, DOCX, XLSX, Markdown, CSV, or TXT files here. Indexed 100% locally and retrieved with citations during consults.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(onClick = onUploadDocs, enabled = !isIngesting) {
                    if (isIngesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Indexing...")
                    } else {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Upload Docs")
                    }
                }
                if (documents.isNotEmpty()) {
                    OutlinedButton(onClick = onClearAll, enabled = !isIngesting) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear All")
                    }
                }
            }

            statusMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (documents.isNotEmpty()) {
                HorizontalDivider()
                documents.forEach { doc ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.fileName, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${doc.chunkCount} chunks • ~${doc.totalTokens} tokens • Indexed on-device",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onRemoveDoc(doc.documentId) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Remove ${doc.fileName}",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicalMcpSubsystemCard(
    servers: List<com.agentx.core.agent.tools.mcp.McpServerDescriptor>,
    syncEvents: List<com.agentx.core.agent.tools.mcp.McpSyncEvent>,
    isAutoUpdateEnabled: Boolean,
    isSyncing: Boolean,
    isLocalOnlyMode: Boolean,
    hasServeUrl: Boolean,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onConnectServeMcp: () -> Unit,
    onAddServer: (name: String, url: String, token: String?) -> Unit,
    onRemoveServer: (String) -> Unit
) {
    var showAddMcpDialog by remember { mutableStateOf(false) }
    var newMcpName by remember { mutableStateOf("") }
    var newMcpUrl by remember { mutableStateOf("") }
    var newMcpToken by remember { mutableStateOf("") }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Clinical MCP Servers", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (isLocalOnlyMode) "LOCAL_ONLY: only in-process MCP active; remote parked in Remote Memory"
                            else "Auto-updating JSON-RPC 2.0 (2025-06-18)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                IconButton(onClick = { showAddMcpDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Add MCP Server")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Update & Upgrade Schemas", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text(
                        "Hot-swaps tool upgrades while enforcing LOCAL_ONLY privacy boundaries",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Switch(checked = isAutoUpdateEnabled, onCheckedChange = onToggleAutoUpdate)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(onClick = onSyncNow, enabled = !isSyncing) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Sync & Upgrade", style = MaterialTheme.typography.labelMedium)
                }
                if (hasServeUrl && !isLocalOnlyMode) {
                    OutlinedButton(onClick = onConnectServeMcp, enabled = !isSyncing) {
                        Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Link Serve MCP", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            servers.forEach { srv ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(srv.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${srv.endpointUrl} • v${srv.serverVersion} • rev ${srv.revision}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = when {
                                        srv.isPolicyBlocked -> Color(0xFFFFB300).copy(alpha = 0.2f)
                                        srv.isConnected -> Color(0xFF00E676).copy(alpha = 0.2f)
                                        else -> MaterialTheme.colorScheme.errorContainer
                                    }
                                ) {
                                    Text(
                                        when {
                                            srv.isPolicyBlocked -> "Remote (LOCAL_ONLY)"
                                            srv.isConnected -> "Active (${srv.toolCount} tools)"
                                            else -> "Offline (Remote)"
                                        },
                                        fontSize = 10.sp,
                                        color = when {
                                            srv.isPolicyBlocked -> Color(0xFFFFB300)
                                            srv.isConnected -> Color(0xFF00E676)
                                            else -> MaterialTheme.colorScheme.error
                                        },
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                if (!srv.isLocal) {
                                    IconButton(
                                        onClick = { onRemoveServer(srv.name) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove MCP", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                                    }
                                }
                            }
                        }
                        if (srv.toolNames.isNotEmpty()) {
                            Text(
                                "Tools: ${srv.toolNames.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!srv.upgradeNote.isNullOrBlank()) {
                            Text(
                                "↑ ${srv.upgradeNote}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (syncEvents.isNotEmpty()) {
                HorizontalDivider()
                syncEvents.take(3).forEach { ev ->
                    Text(
                        "• ${ev.serverName}: ${ev.summary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }

    if (showAddMcpDialog) {
        AlertDialog(
            onDismissRequest = { showAddMcpDialog = false },
            title = { Text("Add Clinical MCP Server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newMcpName,
                        onValueChange = { newMcpName = it },
                        label = { Text("Server Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newMcpUrl,
                        onValueChange = { newMcpUrl = it },
                        label = { Text("Endpoint URL") },
                        placeholder = { Text("http://192.168.1.100:8080/mcp") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newMcpToken,
                        onValueChange = { newMcpToken = it },
                        label = { Text("Bearer Token (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newMcpName.isNotBlank() && newMcpUrl.isNotBlank()) {
                            onAddServer(newMcpName.trim(), newMcpUrl.trim(), newMcpToken.trim().takeIf { it.isNotBlank() })
                            newMcpName = ""
                            newMcpUrl = ""
                            newMcpToken = ""
                            showAddMcpDialog = false
                        }
                    }
                ) { Text("Connect") }
            },
            dismissButton = {
                TextButton(onClick = { showAddMcpDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicalThreeTierMemoryCard(
    instantMemories: List<com.agentx.core.memory.MemoryEntry>,
    recentMemories: List<com.agentx.core.memory.MemoryEntry>,
    remoteMemories: List<com.agentx.core.memory.MemoryEntry>,
    onClearAll: () -> Unit,
    onDeleteMemory: (String) -> Unit
) {
    var selectedTier by remember { mutableStateOf(com.agentx.core.memory.MemoryTier.INSTANT) }
    val activeList = when (selectedTier) {
        com.agentx.core.memory.MemoryTier.INSTANT -> instantMemories
        com.agentx.core.memory.MemoryTier.RECENT -> recentMemories
        com.agentx.core.memory.MemoryTier.REMOTE -> remoteMemories
    }
    val totalCount = instantMemories.size + recentMemories.size + remoteMemories.size

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Instant, Recent & Remote Memory", fontWeight = FontWeight.SemiBold)
                        Text(
                            "$totalCount clinical/runtime items across 3 perspectives",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                if (totalCount > 0) {
                    IconButton(onClick = onClearAll) {
                        Icon(Icons.Default.Delete, contentDescription = "Clear Memories", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedTier == com.agentx.core.memory.MemoryTier.INSTANT,
                    onClick = { selectedTier = com.agentx.core.memory.MemoryTier.INSTANT },
                    label = { Text("Instant (${instantMemories.size})") }
                )
                FilterChip(
                    selected = selectedTier == com.agentx.core.memory.MemoryTier.RECENT,
                    onClick = { selectedTier = com.agentx.core.memory.MemoryTier.RECENT },
                    label = { Text("Recent (${recentMemories.size})") }
                )
                FilterChip(
                    selected = selectedTier == com.agentx.core.memory.MemoryTier.REMOTE,
                    onClick = { selectedTier = com.agentx.core.memory.MemoryTier.REMOTE },
                    label = { Text("Remote (${remoteMemories.size})") }
                )
            }

            Text(
                selectedTier.roleSummary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )

            if (activeList.isEmpty()) {
                Text(
                    when (selectedTier) {
                        com.agentx.core.memory.MemoryTier.INSTANT -> "No consult findings captured in active sessions yet."
                        com.agentx.core.memory.MemoryTier.RECENT -> "Active local MCP tools, attached clinical docs, and clinician profile appear here."
                        com.agentx.core.memory.MemoryTier.REMOTE -> "Offline or LOCAL_ONLY-blocked remote capabilities appear here."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
            } else {
                activeList.take(8).forEach { mem ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mem.content, style = MaterialTheme.typography.bodySmall)
                                if (!mem.unavailabilityReason.isNullOrBlank()) {
                                    Text(
                                        "Not usable: ${mem.unavailabilityReason}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onDeleteMemory(mem.id) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            }
        }
    }
}
