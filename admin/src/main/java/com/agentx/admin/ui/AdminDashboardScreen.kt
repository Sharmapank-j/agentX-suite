package com.agentx.admin.ui

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.agentx.admin.ui.theme.MatrixGreenBright
import com.agentx.admin.ui.theme.RoseError
import com.agentx.admin.ui.theme.ServerBorder
import com.agentx.admin.ui.theme.ServerGlass
import com.agentx.admin.ui.theme.ServerGlassElevated
import com.agentx.admin.ui.theme.ServerSurface
import com.agentx.admin.ui.theme.ServerTextPrimary
import com.agentx.admin.ui.theme.ServerTextSecondary
import com.agentx.admin.ui.theme.ServerVoid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentx.admin.models.ApiKeyRecord
import com.agentx.admin.models.CliEntry
import com.agentx.admin.models.ClientSession
import com.agentx.admin.models.LocalModelStatus
import com.agentx.admin.models.LocalServerModel
import com.agentx.admin.models.ServingMode
import com.agentx.admin.models.TrafficLog
import com.agentx.admin.models.TunnelConfig
import com.agentx.admin.models.TunnelProvider
import com.agentx.admin.models.TunnelStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    viewModel: AdminViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showCreateKeyDialog by remember { mutableStateOf(false) }
    var newKeyClientName by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var portInput by remember(state.selectedPort) { mutableStateOf(state.selectedPort.toString()) }
    var isHeroExpanded by remember { mutableStateOf(true) }
    val isCompactHeight = LocalConfiguration.current.screenHeightDp < 580
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val showHeroDetails = state.telemetry.isRunning &&
        isHeroExpanded &&
        !isCompactHeight &&
        !isImeVisible &&
        state.selectedTab != 1

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            viewModel.importModelFromUri(it, context)
        }
    }

    LaunchedEffect(state.notificationMessage) {
        state.notificationMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearNotification()
        }
    }

    val serverUrl = "http://${state.telemetry.ipAddress}:${state.telemetry.port}"
    val globalUrl = state.tunnelConfig.publicUrl?.takeIf { state.tunnelConfig.isEnabled && it.isNotBlank() }

    val infiniteTransition = rememberInfiniteTransition(label = "serverPulse")
    val beaconAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beaconAlpha"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = ServerGlass,
                            border = BorderStroke(1.dp, if (state.telemetry.isRunning) MatrixGreenBright.copy(alpha = beaconAlpha) else ServerBorder),
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Dns,
                                    contentDescription = "Server Hub",
                                    tint = if (state.telemetry.isRunning) MatrixGreenBright else ServerTextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (state.telemetry.isRunning) MatrixGreenBright else RoseError)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("AgentX Serve", fontWeight = FontWeight.Bold, color = ServerTextPrimary)
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = ServerVoid
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = ServerVoid,
        modifier = modifier
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Master Server Banner Card (collapses automatically when typing, in CLI Console, or in Landscape)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isCompactHeight || isImeVisible) 16.dp else 20.dp,
                        vertical = if (showHeroDetails) 10.dp else 6.dp
                    )
                    .animateContentSize(),
                colors = CardDefaults.cardColors(
                    containerColor = if (state.telemetry.isRunning) ServerGlassElevated else ServerSurface
                ),
                border = BorderStroke(
                    1.dp,
                    if (state.telemetry.isRunning) MatrixGreenBright.copy(alpha = beaconAlpha) else ServerBorder
                ),
                shape = RoundedCornerShape(if (showHeroDetails) 22.dp else 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(if (showHeroDetails) 18.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                if (state.telemetry.isRunning) "SERVER ONLINE • ${state.servingMode.label}" else "SERVER STOPPED",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = if (showHeroDetails) 17.sp else 14.sp,
                                color = if (state.telemetry.isRunning) MatrixGreenBright else ServerTextSecondary
                            )
                            if (state.telemetry.isRunning && globalUrl != null && showHeroDetails) {
                                Text(
                                    "🌍 Universal Serving Active (Any Network / 4G / 5G / Wi-Fi)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF67E8F9)
                                )
                            }
                            Text(
                                if (state.telemetry.isRunning) {
                                    if (showHeroDetails) serverUrl else "$serverUrl • ${state.activeLocalModel?.name ?: "No Model"} • ${state.cpuThreads}/${state.totalCpuCores}T"
                                } else {
                                    "Tap Start to host endpoints"
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = if (state.telemetry.isRunning) MatrixGreenBright.copy(alpha = 0.85f) else ServerTextSecondary
                            )
                        }

                        if (state.telemetry.isRunning && !isCompactHeight && !isImeVisible && state.selectedTab != 1) {
                            IconButton(
                                onClick = { isHeroExpanded = !isHeroExpanded },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = if (isHeroExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isHeroExpanded) "Collapse Server Header" else "Expand Server Header",
                                    tint = ServerTextSecondary
                                )
                            }
                        }

                        Button(
                            onClick = { viewModel.toggleServer(!state.telemetry.isRunning, context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.telemetry.isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(
                                horizontal = if (showHeroDetails) 18.dp else 12.dp,
                                vertical = if (showHeroDetails) 10.dp else 6.dp
                            )
                        ) {
                            Icon(
                                if (state.telemetry.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (state.telemetry.isRunning) "Stop" else "Start", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (showHeroDetails) {
                        // SECTION A: Global Public WAN (Universal Serving)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (globalUrl != null) Color(0xFF064E3B).copy(alpha = 0.25f) else ServerGlass,
                            border = BorderStroke(1.dp, if (globalUrl != null) Color(0xFF10B981) else ServerBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("🌐", fontSize = 15.sp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "PUBLIC WAN ROUTE",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            color = if (globalUrl != null) Color(0xFF67E8F9) else ServerTextSecondary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = when (state.tunnelConfig.status) {
                                            TunnelStatus.CONNECTED -> Color(0xFF10B981)
                                            TunnelStatus.STARTING -> Color(0xFFF59E0B)
                                            TunnelStatus.ERROR -> Color(0xFFEF4444)
                                            TunnelStatus.STOPPED -> ServerBorder
                                        }
                                    ) {
                                        Text(
                                            if (state.tunnelConfig.status == TunnelStatus.CONNECTED) "ANY NETWORK" else state.tunnelConfig.status.label,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (globalUrl != null) {
                                    Text(
                                        globalUrl,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = Color(0xFF67E8F9)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { clipboard.setText(AnnotatedString(globalUrl)) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Copy Public WAN", fontSize = 11.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { clipboard.setText(AnnotatedString("$globalUrl/v1/chat/completions")) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Copy /chat WAN", fontSize = 11.sp)
                                        }
                                    }
                                } else if (state.tunnelConfig.status == TunnelStatus.STARTING) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFFF59E0B))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text("Allocating public HTTPS route for cellular & remote access...", fontSize = 12.sp, color = Color(0xFFF59E0B))
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Public route offline (LAN only)", fontSize = 12.sp, color = ServerTextSecondary)
                                        TextButton(onClick = { viewModel.startTunnel(TunnelProvider.PINGGY) }) {
                                            Text("Start Public Route", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MatrixGreenBright)
                                        }
                                    }
                                }
                            }
                        }

                        // SECTION B: Local LAN Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(serverUrl)) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Local LAN", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString("$serverUrl/v1/chat/completions")) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy /chat LAN", fontSize = 11.sp)
                            }
                        }

                        // Web Chat Client Access Button
                        val webClientUrl = globalUrl ?: serverUrl
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(webClientUrl)) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (globalUrl != null) "🌐 Open Web Chat Client ($webClientUrl/) Anywhere"
                                else "🌐 Open Web Chat Client ($serverUrl/) on Local LAN",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Adaptive Thermal & Hardware Status HUD
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MatrixGreenBright.copy(alpha = 0.15f),
                                    border = BorderStroke(1.dp, MatrixGreenBright.copy(alpha = 0.4f)),
                                    modifier = Modifier.weight(1.2f)
                                ) {
                                    Text(
                                        "⚡ ${state.cpuThreads}/${state.totalCpuCores} CPU Cores Active",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MatrixGreenBright,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF10B981).copy(alpha = 0.15f),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        "📡 mDNS Ready",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981),
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(state.thermalSnapshot.status.badgeColorHex).copy(alpha = 0.15f),
                                    border = BorderStroke(1.dp, Color(state.thermalSnapshot.status.badgeColorHex).copy(alpha = 0.5f)),
                                    modifier = Modifier.weight(1.4f)
                                ) {
                                    Text(
                                        "🌡️ ${state.thermalSnapshot.temperatureCelsius}°C • ${state.thermalSnapshot.status.label}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(state.thermalSnapshot.status.badgeColorHex),
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        "🔋 ${state.thermalSnapshot.batteryPct}% ${if (state.thermalSnapshot.isCharging) "⚡" else ""}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tabs Header
            val tabs = listOf("Local Models", "CLI Console", "Tunneling", "Telemetry", "Cloud Gateway", "Clients", "API Keys", "Logs", "Quickstart")
            ScrollableTabRow(
                selectedTabIndex = state.selectedTab,
                containerColor = ServerVoid,
                edgePadding = 20.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = state.selectedTab == index,
                        onClick = { viewModel.selectTab(index) },
                        text = {
                            Text(
                                text = title,
                                color = if (state.selectedTab == index) MatrixGreenBright else ServerTextSecondary,
                                fontWeight = if (state.selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    )
                }
            }

            // Tab Content
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                when (state.selectedTab) {
                    0 -> LocalModelsTab(
                        state = state,
                        onServingModeChange = { viewModel.setServingMode(it) },
                        onLoadModel = { viewModel.loadLocalModel(it) },
                        onUnloadModel = { viewModel.unloadLocalModel() },
                        onPickModelFromStorage = {
                            try {
                                filePickerLauncher.launch(arrayOf("*/*", "application/octet-stream"))
                            } catch (_: Exception) {
                                filePickerLauncher.launch(arrayOf("*/*"))
                            }
                        },
                        onScanStorage = { viewModel.scanDeviceStorage(context) },
                        onRemoveStorageModel = { viewModel.removeStorageModel(it) },
                        onThreadsChange = { viewModel.setCpuThreads(it) },
                        onUpdateEngineOptions = { fa, kvQ8, ctxLen, minP, gpuOn, gpuLayers ->
                            viewModel.updateEngineOptions(fa, kvQ8, ctxLen, minP, gpuOn, gpuLayers)
                        },
                        onRunSelfTest = { viewModel.runLocalModelTest() },
                        onStopSelfTest = { viewModel.stopLocalModelTest() }
                    )
                    1 -> CliConsoleTab(
                        cliHistory = state.cliHistory,
                        isExecuting = state.isCliExecuting,
                        onExecuteCommand = { viewModel.executeCliCommand(it) },
                        onClear = { viewModel.clearCliHistory() },
                        onCopy = { clipboard.setText(AnnotatedString(it)) }
                    )
                    2 -> TunnelingTab(
                        tunnelConfig = state.tunnelConfig,
                        serverPort = state.selectedPort,
                        onStartTunnel = { provider, token, domain -> viewModel.startTunnel(provider, token, domain) },
                        onStopTunnel = { viewModel.stopTunnel() },
                        onTestTunnel = { viewModel.testTunnelConnection() },
                        onCopy = { clipboard.setText(AnnotatedString(it)) }
                    )
                    3 -> TelemetryTab(state = state, portInput = portInput, onPortChange = {
                        portInput = it
                        it.toIntOrNull()?.let { p -> viewModel.setPort(p) }
                    })
                    4 -> CloudGatewayTab(
                        state = state,
                        onKeyChange = { viewModel.setGeminiApiKey(it) },
                        onModelChange = { viewModel.setActiveModel(it) },
                        onTest = { viewModel.testCloudConnection() }
                    )
                    5 -> ClientsTab(
                        clients = state.clients,
                        onToggleBlock = { viewModel.toggleBlockClient(it) }
                    )
                    6 -> ApiKeysTab(
                        apiKeys = state.apiKeys,
                        onCreateClick = { showCreateKeyDialog = true },
                        onRevoke = { viewModel.revokeApiKey(it) },
                        onCopy = { clipboard.setText(AnnotatedString(it)) }
                    )
                    7 -> TrafficLogsTab(logs = state.trafficLogs)
                    8 -> QuickstartTab(
                        serverUrl = serverUrl,
                        tunnelUrl = state.tunnelConfig.publicUrl,
                        activeModelId = state.activeLocalModel?.id ?: "default",
                        apiKeys = state.apiKeys,
                        pairingCode = state.pairingCode,
                        qrBitmap = state.qrBitmap,
                        isPairingPublished = state.isPairingPublished,
                        onRefreshPairingCode = { viewModel.refreshPairingCode() },
                        onPublishPairing = { viewModel.publishPairingCoordinates() },
                        onCopy = { clipboard.setText(AnnotatedString(it)) }
                    )
                }
            }
        }
    }

    if (showCreateKeyDialog) {
        AlertDialog(
            onDismissRequest = { showCreateKeyDialog = false },
            title = { Text("Generate New Client API Key") },
            text = {
                Column {
                    Text("Assign a name to identify this client device or user (e.g. 'ER Tablet', 'Dr. Adams iPad').", style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = newKeyClientName,
                        onValueChange = { newKeyClientName = it },
                        label = { Text("Client Device Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createApiKey(newKeyClientName)
                        newKeyClientName = ""
                        showCreateKeyDialog = false
                    }
                ) {
                    Text("Generate")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateKeyDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun LocalModelsTab(
    state: AdminUiState,
    onServingModeChange: (ServingMode) -> Unit,
    onLoadModel: (String) -> Unit,
    onUnloadModel: () -> Unit,
    onPickModelFromStorage: () -> Unit,
    onScanStorage: () -> Unit,
    onRemoveStorageModel: (String) -> Unit,
    onThreadsChange: (Int) -> Unit,
    onUpdateEngineOptions: (flashAttention: Boolean, kvQuantQ8: Boolean, contextLength: Int, minP: Float, gpuOffload: Boolean, gpuLayers: Int) -> Unit = { _, _, _, _, _, _ -> },
    onRunSelfTest: () -> Unit = {},
    onStopSelfTest: () -> Unit = {}
) {
    val tabContext = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Section 1: Serving Mode Selector Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Serving Architecture",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = when (state.servingMode) {
                            ServingMode.LOCAL_MODEL -> Color(0xFF10B981)
                            ServingMode.CLOUD_GATEWAY -> Color(0xFF3B82F6)
                            ServingMode.HYBRID -> Color(0xFF8B5CF6)
                        }
                    ) {
                        Text(
                            when (state.servingMode) {
                                ServingMode.LOCAL_MODEL -> "100% OFFLINE"
                                ServingMode.CLOUD_GATEWAY -> "CLOUD BACKED"
                                ServingMode.HYBRID -> "HYBRID AUTO"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    state.servingMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ServingMode.values().forEach { mode ->
                        FilterChip(
                            selected = state.servingMode == mode,
                            onClick = { onServingModeChange(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        ServingMode.LOCAL_MODEL -> "Local GGUF (llama.cpp)"
                                        ServingMode.CLOUD_GATEWAY -> "Cloud Gemini"
                                        ServingMode.HYBRID -> "Hybrid Auto"
                                    },
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = if (state.servingMode == mode) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
            }
        }

        // Section 2: Processor & CPU Core Allocation Card (Hardware Acceleration)
        ProcessorPerformanceCard(
            totalCores = state.totalCpuCores,
            allocatedThreads = state.cpuThreads,
            onThreadsChange = onThreadsChange
        )

        // Section 2b: llama.cpp Engine Optimization & Telemetry Card
        EngineOptimizationCard(
            telemetry = state.telemetry,
            onUpdateEngineOptions = onUpdateEngineOptions
        )

        // Section 3: Active Local Model Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            ),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ACTIVE SERVING MODEL", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        Text(
                            state.activeLocalModel?.name ?: "No Local Model Loaded",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = when (state.localModelStatus) {
                            LocalModelStatus.LOADED -> Color(0xFF10B981)
                            LocalModelStatus.GENERATING -> Color(0xFF3B82F6)
                            LocalModelStatus.LOADING -> Color(0xFFF59E0B)
                            LocalModelStatus.NOT_LOADED -> Color(0xFF6B7280)
                        }
                    ) {
                        Text(
                            state.localModelStatus.name,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                state.activeLocalModel?.let { model ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("RAM Footprint", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                Text(if (model.memoryFootprintMb > 0L) "${model.memoryFootprintMb} MB" else "Not measured", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Architecture", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                Text("${model.architecture} ${model.parameterCount}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Quantization", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                Text(model.quantization, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(model.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.isGeneratingTest) {
                            Button(
                                onClick = onStopSelfTest,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) {
                                Text("Stop Benchmark", fontSize = 12.sp)
                            }
                        } else if (state.localModelStatus == LocalModelStatus.LOADED) {
                            OutlinedButton(onClick = onRunSelfTest) {
                                Text("Run Benchmark", fontSize = 12.sp)
                            }
                        }
                        if (state.localModelStatus == LocalModelStatus.LOADED) {
                            OutlinedButton(onClick = onUnloadModel) {
                                Text("Unload From RAM", fontSize = 12.sp)
                            }
                        } else {
                            Button(onClick = { onLoadModel(model.id) }) {
                                Text("Reload Model", fontSize = 12.sp)
                            }
                        }
                    }

                    if (!state.testResponse.isNullOrBlank() || state.isGeneratingTest) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val benchStats = buildString {
                                    append(state.testStatus ?: "IDLE")
                                    if (state.testTtftMs > 0L) append(" • TTFT: ${state.testTtftMs}ms")
                                    if (state.testTokensPerSecond > 0.0) append(" • ${String.format("%.1f", state.testTokensPerSecond)} t/s")
                                    if (state.testTokenCount > 0) append(" • ${state.testTokenCount} tok")
                                }
                                Text(benchStats, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MatrixGreenBright)
                                Text(state.testResponse.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 6)
                            }
                        }
                    }
                }
            }
        }

        // Section 4: Choose Models from Phone Storage
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phone Storage Models (.gguf)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Choose or scan local models saved in your phone storage, Downloads, or SD Card.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            try {
                                tabContext.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        android.net.Uri.parse("package:${tabContext.packageName}")
                                    )
                                )
                            } catch (_: Exception) {}
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Grant All Files Access to Scan Downloads", fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onPickModelFromStorage,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.SdStorage, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Model File", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = onScanStorage,
                        enabled = !state.isScanningStorage,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (state.isScanningStorage) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scanning...", fontSize = 12.sp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan Downloads", fontSize = 12.sp)
                        }
                    }
                }

                if (state.storageModels.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Imported Storage Models (${state.storageModels.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(10.dp))

                    state.storageModels.forEach { model ->
                        val isActive = state.activeLocalModel?.id == model.id && state.localModelStatus == LocalModelStatus.LOADED

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(model.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            "${model.architecture} • ${model.parameterCount} • ${model.quantization} • ${formatFileSize(model.fileSizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        model.filePath?.let { path ->
                                            Text(
                                                path.takeLast(40).let { if (path.length > 40) "...$it" else it },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline,
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isActive) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFF10B981)
                                            ) {
                                                Text(
                                                    "Serving",
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        } else {
                                            Button(
                                                onClick = { onLoadModel(model.id) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text("Load & Serve", fontSize = 12.sp)
                                            }
                                        }
                                        IconButton(onClick = { onRemoveStorageModel(model.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "No custom models selected yet. Tap 'Pick Model File' to select any .gguf or .bin file stored on your phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }

        // Section 5: Curated Models Catalog
        Text("Curated Open-Source Edge Models", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        state.curatedLocalModels.forEach { model ->
            val isActive = state.activeLocalModel?.id == model.id && state.localModelStatus == LocalModelStatus.LOADED

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(model.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${model.architecture} • ${model.parameterCount} • ${model.quantization} • ${if (model.memoryFootprintMb > 0L) "${model.memoryFootprintMb} MB RAM" else "RAM unknown"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        if (isActive) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF10B981)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Serving", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        } else {
                            Button(
                                onClick = { onLoadModel(model.id) },
                                enabled = state.localModelStatus != LocalModelStatus.LOADING
                            ) {
                                Text("Load & Serve", fontSize = 12.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(model.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@Composable
private fun ProcessorPerformanceCard(
    totalCores: Int,
    allocatedThreads: Int,
    onThreadsChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultCores = (totalCores - 1).coerceAtLeast(1)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MatrixGreenBright.copy(alpha = 0.15f),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("⚡", fontSize = 18.sp)
                        }
                    }
                    Column {
                        Text(
                            "Processor & Core Allocation",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 15.sp
                        )
                        Text(
                            "On-device parallel compute speed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        allocatedThreads == totalCores -> Color(0xFFF59E0B)
                        allocatedThreads == defaultCores -> MatrixGreenBright
                        else -> MaterialTheme.colorScheme.primary
                    }
                ) {
                    Text(
                        text = "$allocatedThreads / $totalCores Cores",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Text(
                text = "Controls how many CPU threads drive matrix multiplication (GEMV) in llama.cpp. By default, AgentX Serve allocates 1 less than total cores ($defaultCores cores) to maximize generation speed while leaving 1 core dedicated to OS scheduling, UI, and network I/O.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Allocation:",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (allocatedThreads == defaultCores) MatrixGreenBright.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        ) {
                            Text(
                                "$allocatedThreads Threads (${if (allocatedThreads == defaultCores) "Recommended" else if (allocatedThreads == totalCores) "Overdrive" else "Custom"})",
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                maxLines = 1,
                                color = if (allocatedThreads == defaultCores) MatrixGreenBright else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Slider(
                        value = allocatedThreads.toFloat(),
                        onValueChange = { onThreadsChange(it.roundToInt().coerceIn(1, totalCores)) },
                        valueRange = 1f..totalCores.toFloat(),
                        steps = (totalCores - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = MatrixGreenBright,
                            activeTrackColor = MatrixGreenBright,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("1 Core (Low Power)", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                        Text("$defaultCores Cores (Default)", fontSize = 10.sp, color = MatrixGreenBright, fontWeight = FontWeight.Bold)
                        Text("$totalCores Cores (Max)", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }

            // Quick Preset Selection Chips
            Text(
                "Speed & Power Presets",
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Power Saver (2T)
                FilterChip(
                    selected = allocatedThreads == 2.coerceAtMost(totalCores),
                    onClick = { onThreadsChange(2.coerceAtMost(totalCores)) },
                    label = { Text("Power Saver (2T)", fontSize = 11.sp) },
                    modifier = Modifier.weight(1f)
                )

                // Default / High Speed (N-1 Cores)
                FilterChip(
                    selected = allocatedThreads == defaultCores,
                    onClick = { onThreadsChange(defaultCores) },
                    label = {
                        Text(
                            "High Speed (${defaultCores}T) ★",
                            fontSize = 11.sp,
                            fontWeight = if (allocatedThreads == defaultCores) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    modifier = Modifier.weight(1.3f)
                )

                // Max / Overdrive (Total Cores)
                if (totalCores > defaultCores) {
                    FilterChip(
                        selected = allocatedThreads == totalCores,
                        onClick = { onThreadsChange(totalCores) },
                        label = { Text("Overdrive (${totalCores}T)", fontSize = 11.sp) },
                        modifier = Modifier.weight(1.1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineOptimizationCard(
    telemetry: com.agentx.admin.models.ServerTelemetry,
    onUpdateEngineOptions: (flashAttention: Boolean, kvQuantQ8: Boolean, contextLength: Int, minP: Float, gpuOffload: Boolean, gpuLayers: Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = MatrixGreenBright)
                    Column {
                        Text(
                            "Native LLM Engine Optimization",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 15.sp
                        )
                        Text(
                            telemetry.engineBanner.ifBlank { "llama.cpp ARM64 NEON / KleidiAI" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                if (telemetry.lastTokensPerSec > 0.0 || telemetry.lastKvCacheHitPct > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MatrixGreenBright.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = buildString {
                                if (telemetry.lastTokensPerSec > 0.0) {
                                    append("${String.format("%.1f", telemetry.lastTokensPerSec)} t/s")
                                }
                                if (telemetry.lastKvCacheHitPct > 0) {
                                    if (isNotEmpty()) append(" • ")
                                    append("KV ${telemetry.lastKvCacheHitPct}%")
                                }
                            },
                            color = MatrixGreenBright,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Flash Attention", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("Speeds prompt prefill with automatic F16 fallback", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
                Switch(
                    checked = telemetry.flashAttentionEnabled,
                    onCheckedChange = { fa ->
                        onUpdateEngineOptions(fa, telemetry.kvQuantQ8Enabled, telemetry.contextLength, telemetry.minP, telemetry.gpuOffloadEnabled, telemetry.gpuLayers)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Q8_0 KV Cache Quantization", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("~50% smaller KV memory for larger client context", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
                Switch(
                    checked = telemetry.kvQuantQ8Enabled,
                    onCheckedChange = { kv ->
                        onUpdateEngineOptions(telemetry.flashAttentionEnabled, kv, telemetry.contextLength, telemetry.minP, telemetry.gpuOffloadEnabled, telemetry.gpuLayers)
                    }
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
                        if (telemetry.gpuOffloadSupported) "Offload model layers to Adreno GPU (auto-fallback to CPU)"
                        else "OpenCL GPU unavailable on current runtime",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Switch(
                    checked = telemetry.gpuOffloadEnabled,
                    onCheckedChange = { gpuOn ->
                        onUpdateEngineOptions(telemetry.flashAttentionEnabled, telemetry.kvQuantQ8Enabled, telemetry.contextLength, telemetry.minP, gpuOn, telemetry.gpuLayers)
                    }
                )
            }

            if (telemetry.gpuOffloadEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "GPU Offload Layers (${if (telemetry.gpuLayers < 0) "Auto (All)" else telemetry.gpuLayers.toString()})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(-1 to "Auto", 16 to "16L", 24 to "24L", 32 to "32L").forEach { (layers, label) ->
                            FilterChip(
                                selected = telemetry.gpuLayers == layers,
                                onClick = {
                                    onUpdateEngineOptions(telemetry.flashAttentionEnabled, telemetry.kvQuantQ8Enabled, telemetry.contextLength, telemetry.minP, true, layers)
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Serving Context Window (${telemetry.contextLength} tokens)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(2048, 4096, 6144, 8192).forEach { ctxSize ->
                        FilterChip(
                            selected = telemetry.contextLength == ctxSize,
                            onClick = {
                                onUpdateEngineOptions(telemetry.flashAttentionEnabled, telemetry.kvQuantQ8Enabled, ctxSize, telemetry.minP, telemetry.gpuOffloadEnabled, telemetry.gpuLayers)
                            },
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
                    Text("Default Min-P Sampling Cutoff", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        String.format("%.2f", telemetry.minP),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MatrixGreenBright
                    )
                }
                Slider(
                    value = telemetry.minP,
                    onValueChange = { mp ->
                        onUpdateEngineOptions(telemetry.flashAttentionEnabled, telemetry.kvQuantQ8Enabled, telemetry.contextLength, mp, telemetry.gpuOffloadEnabled, telemetry.gpuLayers)
                    },
                    valueRange = 0f..0.25f,
                    steps = 4,
                    colors = SliderDefaults.colors(
                        thumbColor = MatrixGreenBright,
                        activeTrackColor = MatrixGreenBright
                    )
                )
            }
        }
    }
}

@Composable
private fun CliConsoleTab(
    cliHistory: List<CliEntry>,
    isExecuting: Boolean,
    onExecuteCommand: (String) -> Unit,
    onClear: () -> Unit,
    onCopy: (String) -> Unit
) {
    var cmdInput by remember { mutableStateOf("") }
    val listState = rememberScrollState()

    LaunchedEffect(cliHistory.size, cliHistory.lastOrNull()?.output) {
        listState.animateScrollTo(listState.maxValue)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 8.dp)
            .navigationBarsPadding()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top HUD & Controls
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF10B981).copy(alpha = 0.2f),
                            modifier = Modifier.size(10.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF10B981), CircleShape))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "CLI TEST & DIAGNOSTIC CONSOLE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                val fullLog = cliHistory.joinToString("\n") { (it.command?.let { c -> "> $c\n" } ?: "") + it.output }
                                onCopy(fullLog)
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy Console", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Quick Command Chips (horizontally scrollable so all commands stay reachable)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val quickCommands = listOf("stats", "device", "llm", "bench", "tunnel", "models", "help")
                    quickCommands.forEach { qc ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                            modifier = Modifier.clickable { onExecuteCommand(qc) }
                        ) {
                            Text(
                                qc,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Terminal Display Area
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF0F141C),
            border = BorderStroke(1.dp, Color(0xFF1F2937)),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .verticalScroll(listState),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cliHistory.forEach { entry ->
                    if (!entry.command.isNullOrBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "agentx-serve:~$ ",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981)
                            )
                            Text(
                                entry.command,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF3F4F6)
                            )
                        }
                    }

                    if (entry.output.isNotBlank()) {
                        Text(
                            text = entry.output,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (entry.isError) Color(0xFFEF4444) else Color(0xFF93C5FD),
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }

                if (isExecuting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(12.dp), color = Color(0xFF10B981), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "executing command...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Color(0xFF10B981)
                        )
                    }
                }
            }
        }

        // Command Prompt Input
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF131822),
            border = BorderStroke(1.dp, Color(0xFF374151)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "agentx-serve:~$ ",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF10B981)
                )

                OutlinedTextField(
                    value = cmdInput,
                    onValueChange = { cmdInput = it },
                    placeholder = {
                        Text(
                            "Type 'stats', 'device', 'bench', or 'help'...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = Color(0xFF6B7280)
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFF3F4F6)
                    ),
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(
                    onClick = {
                        if (cmdInput.isNotBlank()) {
                            onExecuteCommand(cmdInput)
                            cmdInput = ""
                        }
                    },
                    enabled = !isExecuting && cmdInput.isNotBlank()
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send Command",
                        tint = if (cmdInput.isNotBlank()) Color(0xFF10B981) else Color(0xFF4B5563)
                    )
                }
            }
        }
    }
}

@Composable
private fun TunnelingTab(
    tunnelConfig: TunnelConfig,
    serverPort: Int,
    onStartTunnel: (TunnelProvider, String, String) -> Unit,
    onStopTunnel: () -> Unit,
    onTestTunnel: () -> Unit,
    onCopy: (String) -> Unit
) {
    var selectedProvider by remember { mutableStateOf(tunnelConfig.provider) }
    var authTokenInput by remember { mutableStateOf(tunnelConfig.authToken) }
    var customDomainInput by remember { mutableStateOf(tunnelConfig.customDomain) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Section 1: Tunnel Status HUD Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (tunnelConfig.isEnabled) Color(0xFF064E3B).copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, if (tunnelConfig.isEnabled) Color(0xFF10B981) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "GLOBAL TUNNEL ROUTING",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (tunnelConfig.isEnabled) Color(0xFF10B981) else MaterialTheme.colorScheme.outline
                        )
                        Text(
                            if (tunnelConfig.isEnabled) "PUBLIC ROUTE ACTIVE" else "TUNNEL INACTIVE",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = when (tunnelConfig.status) {
                            TunnelStatus.CONNECTED -> Color(0xFF10B981)
                            TunnelStatus.STARTING -> Color(0xFFF59E0B)
                            TunnelStatus.ERROR -> Color(0xFFEF4444)
                            TunnelStatus.STOPPED -> MaterialTheme.colorScheme.outline
                        }
                    ) {
                        Text(
                            tunnelConfig.status.label,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (tunnelConfig.isEnabled && tunnelConfig.publicUrl != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF111827),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Public Endpoint URL:", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9CA3AF))
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                tunnelConfig.publicUrl,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF67E8F9)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Local Target: http://127.0.0.1:$serverPort (Forwarded)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = Color(0xFF9CA3AF)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onCopy(tunnelConfig.publicUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy Base URL", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { onCopy("${tunnelConfig.publicUrl}/v1/chat/completions") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy Endpoint", fontSize = 11.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = onTestTunnel,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Public Route Verification")
                    }

                    tunnelConfig.latencyMs?.let { lat ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "⚡ Verified Route Latency: ${lat}ms (Local Gateway HTTP 200 OK)",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Color(0xFF10B981)
                        )
                    }
                } else {
                    Text(
                        "Expose this phone's AI models securely across the web. Client apps, websites, and external users can connect from anywhere without opening router ports.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }

        // Section 2: Tunnel Configuration & Provider
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Tunnel Provider Configuration", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))

                // Provider Selectors
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TunnelProvider.values().forEach { provider ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedProvider == provider) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (selectedProvider == provider) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedProvider = provider }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .background(
                                            if (selectedProvider == provider) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            CircleShape
                                        )
                                        .clip(CircleShape)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(provider.displayName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        when (provider) {
                                            TunnelProvider.CLOUDFLARE -> "Zero-configuration Cloudflare Quick Tunnel (Recommended, No sign-up required)"
                                            TunnelProvider.NGROK -> "Secure ngrok forwarding with authtoken"
                                            TunnelProvider.PINGGY -> "Instant SSH-based HTTPS forwarding via Pinggy.io"
                                            TunnelProvider.CUSTOM_RELAY -> "Self-hosted corporate relay or custom domain reverse proxy"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Inputs
                OutlinedTextField(
                    value = authTokenInput,
                    onValueChange = { authTokenInput = it },
                    label = { Text("Auth Token (Optional for Cloudflare, required for ngrok)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = customDomainInput,
                    onValueChange = { customDomainInput = it },
                    label = { Text("Custom Domain / Subdomain (Optional)") },
                    placeholder = { Text("e.g. my-old-phone-ai or https://ai.mydomain.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (tunnelConfig.isEnabled) {
                        Button(
                            onClick = onStopTunnel,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop Tunnel")
                        }
                    } else {
                        Button(
                            onClick = { onStartTunnel(selectedProvider, authTokenInput, customDomainInput) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Global HTTPS Tunnel")
                        }
                    }
                }
            }
        }

        // Section 3: Old Phone 24/7 Hosting Guide
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("📱 24/7 Old Phone Hosting Setup Guide", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Turn any spare or retired Android phone into a high-performance, private AI micro-server:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Spacer(modifier = Modifier.height(8.dp))

                val steps = listOf(
                    "1. Connect Continuous Power" to "Plug the old phone into a dedicated 5V/2A wall charger to prevent battery depletion during multi-day inference.",
                    "2. Wi-Fi Power Optimization" to "In Android Wi-Fi settings, set 'Keep Wi-Fi on during sleep' to Always, ensuring network sockets stay open.",
                    "3. CPU WakeLock Active" to "AgentX Serve automatically holds a PARTIAL_WAKE_LOCK while running so layer streaming continues when screen is off.",
                    "4. Connect Client Devices" to "Copy the LAN URL (for devices at home) or the Tunnel URL (for devices anywhere in the world) into your client apps."
                )

                steps.forEach { (title, desc) ->
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(title, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes.toDouble() / (1024 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes.toDouble() / (1024 * 1024))
        bytes >= 1024L -> String.format("%.0f KB", bytes.toDouble() / 1024)
        bytes > 0L -> "$bytes B"
        else -> "Storage Model"
    }
}

@Composable
private fun TelemetryTab(
    state: AdminUiState,
    portInput: String,
    onPortChange: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricCard("Requests Served", state.telemetry.requestsServed.toString(), Modifier.weight(1f))
            MetricCard("Tokens Emitted", state.telemetry.tokensEmitted.toString(), Modifier.weight(1f))
            MetricCard("Active Clients", state.clients.size.toString(), Modifier.weight(1f))
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Network Configuration", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                Text("Local IP: ${state.telemetry.ipAddress}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = portInput,
                    onValueChange = onPortChange,
                    label = { Text("Server Port") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    enabled = !state.telemetry.isRunning,
                    modifier = Modifier.fillMaxWidth()
                )
                if (state.telemetry.isRunning) {
                    Text("Stop the server to modify the listening port.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@Composable
private fun CloudGatewayTab(
    state: AdminUiState,
    onKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onTest: () -> Unit
) {
    var showKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Inbuilt Google Gemini Cloud Gateway", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "This phone acts as the AgentX Serve edge gateway. All active clients/users querying this phone will automatically utilize this cloud model without requiring their own API keys.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = state.geminiApiKey,
                    onValueChange = onKeyChange,
                    label = { Text("Gemini API Key") },
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                        }
                    },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text("Cloud Model Tier", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("gemini-2.5-flash", "gemini-2.5-pro").forEach { model ->
                        FilterChip(
                            selected = state.activeModel == model,
                            onClick = { onModelChange(model) },
                            label = { Text(if (model.contains("flash")) "2.5 Flash (Ultra-Fast)" else "2.5 Pro (Deep Reasoning)") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = onTest, enabled = !state.isTestingCloud) {
                        if (state.isTestingCloud) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White)
                        } else {
                            Text("Test Cloud Connection")
                        }
                    }

                    state.cloudConnectionStatus?.let { status ->
                        Text(
                            status,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (status.startsWith("Online")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClientsTab(
    clients: List<ClientSession>,
    onToggleBlock: (String) -> Unit
) {
    if (clients.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No connected clients yet.\nClients will appear here when they send requests.", color = MaterialTheme.colorScheme.outline)
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(clients, key = { it.ipAddress }) { client ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(client.ipAddress, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text("${client.deviceName} • ${client.totalRequests} requests • ${client.totalTokens} tokens", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }

                        Button(
                            onClick = { onToggleBlock(client.ipAddress) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (client.isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(if (client.isBlocked) "Unblock" else "Block", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApiKeysTab(
    apiKeys: List<ApiKeyRecord>,
    onCreateClick: () -> Unit,
    onRevoke: (String) -> Unit,
    onCopy: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Client API Keys (${apiKeys.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Button(onClick = onCreateClick) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("New Key")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(apiKeys, key = { it.key }) { keyRecord ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (keyRecord.isRevoked) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(keyRecord.clientName, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (keyRecord.isRevoked) "REVOKED" else keyRecord.key,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = if (keyRecord.isRevoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }

                        if (!keyRecord.isRevoked) {
                            IconButton(onClick = { onCopy(keyRecord.key) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy")
                            }
                            IconButton(onClick = { onRevoke(keyRecord.key) }) {
                                Icon(Icons.Default.Block, contentDescription = "Revoke", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrafficLogsTab(logs: List<TrafficLog>) {
    if (logs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No traffic recorded yet.", color = MaterialTheme.colorScheme.outline)
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(logs, key = { it.id }) { log ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF1E1E2E),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "${log.method} ${log.path}",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF89B4FA),
                                fontSize = 12.sp
                            )
                            Text(
                                "IP: ${log.clientIp} • ${log.latencyMs}ms • ${log.tokensEmitted} tokens",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFA6ADC8)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (log.statusCode in 200..299) Color(0xFF10B981) else Color(0xFFEF4444)
                        ) {
                            Text(
                                log.statusCode.toString(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickstartTab(
    serverUrl: String,
    tunnelUrl: String? = null,
    activeModelId: String = "default",
    apiKeys: List<ApiKeyRecord>,
    pairingCode: String = "",
    qrBitmap: android.graphics.Bitmap? = null,
    isPairingPublished: Boolean = false,
    onRefreshPairingCode: () -> Unit = {},
    onPublishPairing: () -> Unit = {},
    onCopy: (String) -> Unit = {}
) {
    val activeKey = apiKeys.firstOrNull { !it.isRevoked }?.key ?: "agx_adm_your_key_here"
    val clipboard = LocalClipboardManager.current

    val curlSnippet = """
curl -X POST "$serverUrl/v1/chat/completions" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $activeKey" \
  -d '{
    "messages": [{"role": "user", "content": "Explain how edge AI models stream inference."}],
    "temperature": 0.7
  }'
    """.trimIndent()

    val jsWebSnippet = """
// Connect any Website Chatbot or Web App to this Old Phone!
async function streamChatbot(prompt) {
  const response = await fetch("$serverUrl/v1/chat/completions", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "Authorization": "Bearer $activeKey"
    },
    body: JSON.stringify({
      messages: [{ role: "user", content: prompt }],
      stream: true,
      temperature: 0.7
    })
  });

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    const chunk = decoder.decode(value);
    console.log("Streamed token:", chunk);
  }
}
    """.trimIndent()

    val pythonSnippet = """
from openai import OpenAI

# Connect directly to this old phone over local Wi-Fi / LAN
client = OpenAI(
    base_url="$serverUrl/v1",
    api_key="$activeKey"
)

# Works directly with the on-device llama.cpp native engine
response = client.chat.completions.create(
    model="$activeModelId",
    messages=[{"role": "user", "content": "Explain asynchronous programming in Kotlin."}]
)
print(response.choices[0].message.content)
    """.trimIndent()

    val pythonWanSnippet = tunnelUrl?.let { tun ->
        """
from openai import OpenAI

# Connect to this old phone from ANYWHERE in the world over HTTPS Tunnel!
client = OpenAI(
    base_url="$tun/v1",
    api_key="$activeKey"
)

response = client.chat.completions.create(
    model="$activeModelId",
    messages=[{"role": "user", "content": "Hello from outside my home network!"}]
)
print(response.choices[0].message.content)
        """.trimIndent()
    }

    val agentXConnectSnippet = """
1. Open AgentX on your primary device.
2. Go to Settings -> "Inbuilt Cloud Models & Hybrid Execution".
3. Select "Admin Server Hub" as provider.
4. Set Gateway URL: $serverUrl
5. Set API Key: $activeKey (or leave empty if Auth is disabled)
6. Tap "Test Ping" & "Fetch Models" to select your model!
    """.trimIndent()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Native Cross-Network 6-Digit Pairing & QR Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ServerSurface),
            border = BorderStroke(1.dp, ServerBorder),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MatrixGreenBright.copy(alpha = 0.15f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Devices, contentDescription = null, tint = MatrixGreenBright, modifier = Modifier.size(20.dp))
                            }
                        }
                        Column {
                            Text("AgentX Instant Pairing", style = MaterialTheme.typography.titleMedium, color = ServerTextPrimary)
                            Text("Connect another phone in 1-tap", style = MaterialTheme.typography.bodySmall, color = ServerTextSecondary)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isPairingPublished) MatrixGreenBright.copy(alpha = 0.15f) else ServerGlass,
                        border = BorderStroke(1.dp, if (isPairingPublished) MatrixGreenBright.copy(alpha = 0.3f) else ServerBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(if (isPairingPublished) MatrixGreenBright else ServerTextSecondary, CircleShape)
                            )
                            Text(
                                if (isPairingPublished) "Cloud Active" else "Local Ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPairingPublished) MatrixGreenBright else ServerTextSecondary
                            )
                        }
                    }
                }

                HorizontalDivider(color = ServerBorder.copy(alpha = 0.5f))

                // 6-Digit Pairing Display
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("6-Digit Pairing Code", style = MaterialTheme.typography.labelSmall, color = ServerTextSecondary)
                        val formattedCode = if (pairingCode.length == 6) {
                            "${pairingCode.substring(0, 3)} - ${pairingCode.substring(3)}"
                        } else pairingCode.ifBlank { "------" }
                        Text(
                            text = formattedCode,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            ),
                            color = MatrixGreenBright
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(onClick = onRefreshPairingCode) {
                            Icon(Icons.Default.Refresh, contentDescription = "New Code", tint = ServerTextSecondary)
                        }
                        IconButton(onClick = { onCopy(pairingCode) }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy Code", tint = MatrixGreenBright)
                        }
                    }
                }

                // QR Code Display
                if (qrBitmap != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Ecosystem Pairing QR Code",
                                modifier = Modifier
                                    .size(160.dp)
                                    .padding(8.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "On your other phone: Open AgentX -> Settings -> Pair with AgentX Serve, then enter the 6-digit code or scan the QR code above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ServerTextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPublishPairing,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, MatrixGreenBright.copy(alpha = 0.4f))
                    ) {
                        Text("Sync Rendezvous", color = MatrixGreenBright, style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = { onCopy(serverUrl) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Copy Base URL", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        SnippetCard("Website Chatbot Integration (JavaScript / Fetch)", jsWebSnippet) { clipboard.setText(AnnotatedString(jsWebSnippet)) }
        SnippetCard("AgentX & Android App Setup Guide", agentXConnectSnippet) { clipboard.setText(AnnotatedString(agentXConnectSnippet)) }
        SnippetCard("cURL Example (LAN & Terminal)", curlSnippet) { clipboard.setText(AnnotatedString(curlSnippet)) }
        SnippetCard("Python OpenAI SDK Example", pythonSnippet) { clipboard.setText(AnnotatedString(pythonSnippet)) }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun SnippetCard(title: String, code: String, onCopy: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = onCopy, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy", fontSize = 11.sp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF1E1E2E),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    code,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Color(0xFFCDD6F4),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}
