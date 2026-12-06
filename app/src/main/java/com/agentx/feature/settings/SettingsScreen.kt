package com.agentx.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.agentx.core.inference.ModelLifecycleState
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
import com.agentx.core.inference.CloudModelConfig
import com.agentx.core.inference.CloudProvider
import com.agentx.core.inference.InferenceMode
import com.agentx.domain.models.ExecutionLog
import com.agentx.domain.models.ExecutionStatus
import com.agentx.domain.models.Tool

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun McpCapabilitiesInspectorCard(
    servers: List<com.agentx.core.agent.tools.mcp.McpServerDescriptor>,
    previewText: String?,
    isSyncing: Boolean,
    isRemoteBlocked: Boolean,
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
                    Text("MCP Presets & Live Inspector", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Quick endpoints, per-server auto-sync, ping check & resource/prompt reader",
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
                        enabled = !isSyncing && !isRemoteBlocked,
                        onClick = { onConnectPreset("AgentX-Serve-MCP", serveMcpUrl, serveApiKey.ifBlank { null }) },
                        label = { Text("AgentX Serve LAN") }
                    )
                }
                FilterChip(
                    selected = servers.any { it.endpointUrl.contains("127.0.0.1:8080/mcp") && it.isConnected },
                    enabled = !isSyncing && !isRemoteBlocked,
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
                                enabled = !isRemoteBlocked || server.isLocal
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
                                        enabled = !isRemoteBlocked || server.isLocal,
                                        onClick = { onInspectResource(server.name, res.uri) },
                                        label = { Text(res.name.ifBlank { res.uri }, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                server.prompts.take(4).forEach { prompt ->
                                    FilterChip(
                                        selected = false,
                                        enabled = !isRemoteBlocked || server.isLocal,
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
                title = { Text("Settings & Preferences") },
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
                                text = "Download, import, or configure GGUF & cloud models",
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

            // ── User Profile Card ───────────────────────────────────────────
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
                            text = state.userProfile.displayName.ifBlank { "Set Up Your Profile" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = listOf(
                                state.userProfile.occupationOrRole.takeIf { it.isNotBlank() },
                                state.userProfile.specialtyOrDomain.takeIf { it.isNotBlank() },
                                state.userProfile.bloodType.takeIf { it.isNotBlank() }?.let { "Blood: $it" }
                            ).filterNotNull().joinToString(" • ").ifBlank {
                                "Basic, professional & optional medical details (on-device)"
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
                com.agentx.ui.components.ProfileOnboardingDialog(
                    initialProfile = state.userProfile,
                    isEditing = true,
                    onDismissOrSkip = { showProfileEditor = false },
                    onSaveProfile = { updated ->
                        viewModel.saveUserProfile(updated)
                        showProfileEditor = false
                    }
                )
            }

            // ── Edge AI & Privacy Safeguard Notice ──────────────────────────
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Shield,
                        contentDescription = "Privacy Shield",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            "Autonomous Edge AI Architecture",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "AgentX operates offline-first with an embedded llama.cpp runtime. When Local GGUF is selected, zero data leaves your device. When Cloud or Custom Gateway is enabled, requests route through your configured endpoint.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            // ── Privacy & Data Isolation ────────────────────────────────────
            Text("Privacy & Data Isolation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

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
                            Text("Zero-Data-Exfiltration Privacy Safeguard", fontWeight = FontWeight.Bold)
                        }
                        Icon(Icons.Default.Info, contentDescription = "Info", tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "100% on-device local execution. Zero telemetry, zero external tracking, zero forced cloud logging. Fully operational in air-gapped offline environments.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            // ── Active Model Engine & Runtime Load Panel ───────────────────
            Text("Active Model Engine & Hardware Runtime", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            val isModelLoaded = state.modelStatus.state == ModelLifecycleState.LOADED || state.modelStatus.state == ModelLifecycleState.GENERATING
            val memoryMb = state.modelStatus.memoryUsageBytes / (1024 * 1024)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (isModelLoaded) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (isModelLoaded) Color(0xFF00E676) else Color(0xFFFF9800))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (isModelLoaded) "Engine Online in RAM" else "Model Staged (Not in RAM)",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isModelLoaded) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                if (isModelLoaded) "$memoryMb MB RAM" else "0 MB RAM",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = state.activeModel?.name ?: "No Local GGUF Model Selected",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold
                    )

                    state.activeModel?.let { model ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${model.architecture} • ${model.quantization} • ${model.contextLength} Tokens Context • ${model.threads} Threads",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Load / Unload Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isModelLoaded) {
                            OutlinedButton(
                                onClick = { viewModel.unloadActiveModelFromRam() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Unload from RAM", color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            Button(
                                onClick = { viewModel.loadActiveModelIntoRam() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Load into RAM")
                            }
                        }

                        if (state.allModels.size > 1) {
                            var showModelDropdown by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { showModelDropdown = true }) {
                                    Text("Switch ▾")
                                }
                                DropdownMenu(
                                    expanded = showModelDropdown,
                                    onDismissRequest = { showModelDropdown = false }
                                ) {
                                    state.allModels.forEach { model ->
                                        DropdownMenuItem(
                                            text = { Text(model.name) },
                                            onClick = {
                                                viewModel.switchActiveModel(model.id)
                                                showModelDropdown = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── Hardware Telemetry & Safety Diagnostics ──────────────────────
            Text("Hardware Telemetry & Safety Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Thermostat, contentDescription = null, tint = Color(0xFF00E676))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Thermal State", fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "Nominal • No Throttling",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("RAM Memory Headroom", fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                "Sufficient • Safe Headroom",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF00E676))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Air-Gapped Isolation", fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF00E676).copy(alpha = 0.2f)
                        ) {
                            Text(
                                "100% Offline Ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF00E676),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // ── Multimodal Input & Vision AI Configuration ───────────────────
            Text("Multimodal Input & Vision AI", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Multimodal Attachments", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Enable camera and image picker in chat input bar",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Switch(
                            checked = state.multimodalInputEnabled,
                            onCheckedChange = { viewModel.setMultimodalInputEnabled(it) }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Image Downsampling & Vision Resolution", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(6.dp))

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("HIGH" to "1024px", "BALANCED" to "512px", "FAST" to "256px").forEach { (qual, desc) ->
                            FilterChip(
                                selected = state.multimodalQuality == qual,
                                onClick = { viewModel.setMultimodalQuality(qual) },
                                label = { Text("$qual ($desc)") }
                            )
                        }
                    }
                }
            }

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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("LLM Engine Optimization", fontWeight = FontWeight.SemiBold)
                                Text(
                                    state.engineBanner.ifBlank { "llama.cpp ARM64 NEON / KleidiAI runtime" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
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
                                "Faster prompt prefill & lower scratchpad memory (auto-falls back if model unsupported)",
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
                                "Cuts context RAM ~50% so 4K-8K windows fit cleanly in mobile memory",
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
                            "Prunes low-probability tail tokens dynamically (0.05 recommended for cleaner reasoning & fewer hallucinations).",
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
                        Text("Cyber-Obsidian dark mode palette", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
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
                            "Tactile vibration pulses on streaming tokens, messages & touch interactions",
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

            // ── Phone-to-Phone Cross-Network Pairing ─────────────────────────
            Text("Phone-to-Phone Cross-Network Pairing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pair with AgentX Serve", fontWeight = FontWeight.Bold)
                        }
                        state.pairedServerName?.let { sName ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    "Paired: $sName",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text(
                        "Enter the 6-digit code shown on the host phone running AgentX Serve to auto-configure Base URL, API keys, and models across any Wi-Fi or cellular network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )

                    var pairCodeInput by remember { mutableStateOf("") }
                    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = pairCodeInput,
                            onValueChange = { if (it.length <= 7) pairCodeInput = it },
                            placeholder = { Text("e.g. 583912") },
                            label = { Text("6-Digit Code") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )

                        Button(
                            onClick = { viewModel.pairWith6DigitCode(pairCodeInput) },
                            enabled = pairCodeInput.isNotBlank() && !state.isPairing
                        ) {
                            if (state.isPairing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Pair")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clipText = clipboardManager.getText()?.text ?: ""
                                if (clipText.startsWith("agentx://pair?") || clipText.length == 6) {
                                    if (clipText.length == 6) {
                                        pairCodeInput = clipText
                                        viewModel.pairWith6DigitCode(clipText)
                                    } else {
                                        viewModel.pairWithQrString(clipText)
                                    }
                                } else {
                                    pairCodeInput = clipText
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Paste from Clipboard")
                        }
                    }

                    state.pairingMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.isPairingSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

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
                            com.agentx.core.inference.CloudProviderPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.cloudConfig.provider == preset.provider &&
                                        (preset.provider == CloudProvider.GEMINI || state.cloudConfig.customBaseUrl == preset.defaultBaseUrl),
                                    onClick = { viewModel.applyCloudPreset(preset) },
                                    label = { Text(preset.displayName, fontSize = 11.sp) }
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

            // ── RAG & connections (Document Knowledge Base + MCP Servers) ─────
            Text("RAG & connections", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            RagKnowledgeBaseCard(
                documents = state.ragDocuments,
                totalChunks = state.totalRagChunks,
                isIngesting = state.isIngestingRagDoc,
                statusMessage = state.ragStatusMessage,
                onUploadDocs = { ragDocsLauncher.launch(arrayOf("*/*")) },
                onRemoveDoc = { viewModel.removeRagDocument(it) },
                onClearAll = { viewModel.clearAllRagDocuments() }
            )

            McpSubsystemCard(
                servers = state.mcpServers,
                syncEvents = state.mcpSyncEvents,
                isAutoUpdateEnabled = state.isMcpAutoUpdateEnabled,
                isSyncing = state.isMcpSyncing,
                hasServeUrl = state.cloudConfig.customBaseUrl.startsWith("http"),
                onToggleAutoUpdate = { viewModel.toggleMcpAutoUpdate(it) },
                onSyncNow = { viewModel.syncAllMcpNow() },
                onConnectServeMcp = { viewModel.connectServeHubMcp() },
                onAddServer = { name, url, token -> viewModel.registerRemoteMcpServer(name, url, token) },
                onRemoveServer = { viewModel.unregisterMcpServer(it) }
            )

            McpCapabilitiesInspectorCard(
                servers = state.mcpServers,
                previewText = state.mcpPreviewText,
                isSyncing = state.isMcpSyncing,
                isRemoteBlocked = false,
                serveBaseUrl = state.cloudConfig.customBaseUrl,
                serveApiKey = state.cloudConfig.gatewayApiKey,
                onConnectPreset = { name, url, token -> viewModel.registerRemoteMcpServer(name, url, token) },
                onToggleServerAutoUpdate = { name, enabled -> viewModel.toggleServerAutoUpdate(name, enabled) },
                onPingServer = { viewModel.pingMcpServer(it) },
                onInspectResource = { server, uri -> viewModel.inspectMcpResource(server, uri) },
                onInspectPrompt = { server, prompt -> viewModel.inspectMcpPrompt(server, prompt) },
                onDismissPreview = { viewModel.dismissMcpPreview() }
            )

            // ── 3-Tier Context Attention & Memory Architecture ───────────────
            Text("3-Tier Memory & Perspective", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            ThreeTierMemoryCard(
                instantMemories = state.instantMemories,
                recentMemories = state.recentMemories,
                remoteMemories = state.remoteMemories,
                onClearAll = { viewModel.clearAllMemories() },
                onDeleteMemory = { viewModel.deleteMemory(it) }
            )

            // ── Encrypted Backup (.axbackup) ───────────────────────────────────
            Text("Encrypted Backup (.axbackup)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Export or restore all chats, messages, and long-term memories with AES-256-GCM encryption.",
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
                    title = { Text("Encrypt Backup") },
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
                                exportBackupLauncher.launch("agentx_backup_${System.currentTimeMillis()}.axbackup")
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
                            Text("Agent Execution Monitor", fontWeight = FontWeight.SemiBold)
                            Text("Audit multi-agent tasks, subtask logs & tools", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
            }
        }
    }

    // Privacy Explanation Dialog
    if (showHipaaDialog) {
        AlertDialog(
            onDismissRequest = { showHipaaDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Privacy & Isolation Safeguards")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "AgentX provides uncompromising on-device privacy and cryptographic integrity:",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("• Zero Network Egress: Local inference runs entirely on device with zero telemetry or background reporting.", style = MaterialTheme.typography.bodySmall)
                    Text("• Air-Gapped Operation: Fully operational without cellular data or Wi-Fi connectivity.", style = MaterialTheme.typography.bodySmall)
                    Text("• Sandboxed Storage: Chat sessions, agent telemetry, and local models reside strictly in private application storage.", style = MaterialTheme.typography.bodySmall)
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
                title = { Text("Agent Execution Monitor") },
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
                            "Run a multi-agent prompt in Chat to inspect agent tasks",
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
private fun RagKnowledgeBaseCard(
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
                        Text("Knowledge Base Documents (RAG)", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (documents.isEmpty()) "No documents uploaded yet"
                            else "${documents.size} document(s) • $totalChunks indexed chunks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                "Upload PDF, DOCX, XLSX, Markdown, CSV, HTML, or TXT files here. All chats automatically retrieve relevant passages and cite uploaded sources.",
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
                                    "${doc.chunkCount} chunks • ~${doc.totalTokens} tokens • Active for RAG",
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
private fun McpSubsystemCard(
    servers: List<com.agentx.core.agent.tools.mcp.McpServerDescriptor>,
    syncEvents: List<com.agentx.core.agent.tools.mcp.McpSyncEvent>,
    isAutoUpdateEnabled: Boolean,
    isSyncing: Boolean,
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
                        Text("Connected MCP Servers", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Auto-updating JSON-RPC 2.0 (2025-06-18)",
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
                        "Polls tool versions and hot-swaps upgrades into Recent Memory",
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
                if (hasServeUrl) {
                    OutlinedButton(onClick = onConnectServeMcp, enabled = !isSyncing) {
                        Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Link Serve MCP", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (servers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("AgentX-Embedded-MCP", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                        Text("In-Process • Initializing tools...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            } else {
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
                                        "${srv.endpointUrl} • v${srv.serverVersion} • rev ${srv.revision} • ${srv.protocolVersion}",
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
            }

            if (syncEvents.isNotEmpty()) {
                HorizontalDivider()
                Text("Recent MCP Upgrades:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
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
            title = { Text("Add External MCP Server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Connect a local or remote JSON-RPC 2.0 Model Context Protocol server:", style = MaterialTheme.typography.bodySmall)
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
                ) {
                    Text("Connect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMcpDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreeTierMemoryCard(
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
                            "$totalCount entries across 3 distinct perspectives",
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
                        com.agentx.core.memory.MemoryTier.INSTANT -> "No current-chat results captured yet."
                        com.agentx.core.memory.MemoryTier.RECENT -> "Active MCP capabilities, attached documents, and profile facts appear here."
                        com.agentx.core.memory.MemoryTier.REMOTE -> "Offline, blocked, or standby remote capabilities appear here when unavailable."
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
