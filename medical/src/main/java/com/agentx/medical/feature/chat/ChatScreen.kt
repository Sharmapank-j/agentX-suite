package com.agentx.medical.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.agentx.core.inference.util.ReasoningContentParser
import com.agentx.medical.ui.theme.ClinicalAlert
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentx.medical.core.inference.ModelLifecycleState
import com.agentx.medical.domain.models.Conversation
import com.agentx.medical.domain.models.MedicalDidYouKnowInsight
import com.agentx.medical.domain.models.MedicalDidYouKnowRepository
import com.agentx.medical.domain.models.GGUFModel
import com.agentx.medical.domain.models.Message
import com.agentx.medical.domain.models.MessageRole
import com.agentx.medical.domain.models.MessageStatus
import com.agentx.medical.feature.chat.components.MarkdownText
import com.agentx.medical.intelligence.AnswerDepth
import com.agentx.medical.intelligence.ResponseStyle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Slider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class MedicalChatPalette(
    val voidBg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceBorder: Color,
    val tealBright: Color,
    val bioEmerald: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val userBubble: Color,
    val botBubble: Color,
    val thinkSurface: Color,
    val badgeBg: Color,
    val onAccentButton: Color
)

private val DarkMedicalPalette = MedicalChatPalette(
    voidBg = Color(0xFF040A12),
    surface = Color(0xFF081422),
    surfaceElevated = Color(0xFF11243B),
    surfaceBorder = Color(0xFF163252),
    tealBright = Color(0xFF14B8A6),
    bioEmerald = Color(0xFF10B981),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
    userBubble = Color(0xFF063342),
    botBubble = Color(0xFF041924),
    thinkSurface = Color(0xFF021722),
    badgeBg = Color(0xFF042F2E),
    onAccentButton = Color(0xFF040A12)
)

private val LightMedicalPalette = MedicalChatPalette(
    voidBg = Color(0xFFF2F7FA),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEAF2F8),
    surfaceBorder = Color(0xFFCBDCEB),
    tealBright = Color(0xFF0D9488),
    bioEmerald = Color(0xFF059669),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF334155),
    textMuted = Color(0xFF64748B),
    userBubble = Color(0xFFD6F0EE),
    botBubble = Color(0xFFFFFFFF),
    thinkSurface = Color(0xFFF0F9F8),
    badgeBg = Color(0xFFD1FAE5),
    onAccentButton = Color.White
)

private val LocalMedicalPalette = compositionLocalOf { DarkMedicalPalette }

private val MedicalVoid: Color @Composable get() = LocalMedicalPalette.current.voidBg
private val MedicalSurface: Color @Composable get() = LocalMedicalPalette.current.surface
private val MedicalSurfaceElevated: Color @Composable get() = LocalMedicalPalette.current.surfaceElevated
private val MedicalSurfaceBorder: Color @Composable get() = LocalMedicalPalette.current.surfaceBorder
private val ClinicalTealBright: Color @Composable get() = LocalMedicalPalette.current.tealBright
private val BioEmerald: Color @Composable get() = LocalMedicalPalette.current.bioEmerald
private val ClinicalTextPrimary: Color @Composable get() = LocalMedicalPalette.current.textPrimary
private val ClinicalTextSecondary: Color @Composable get() = LocalMedicalPalette.current.textSecondary
private val ClinicalTextMuted: Color @Composable get() = LocalMedicalPalette.current.textMuted
private val MedicalUserBubble: Color @Composable get() = LocalMedicalPalette.current.userBubble
private val MedicalBotBubble: Color @Composable get() = LocalMedicalPalette.current.botBubble
private val MedicalThinkSurface: Color @Composable get() = LocalMedicalPalette.current.thinkSurface
private val MedicalBadgeBg: Color @Composable get() = LocalMedicalPalette.current.badgeBg
private val MedicalOnAccentButton: Color @Composable get() = LocalMedicalPalette.current.onAccentButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onNavigateToMonitor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val isAtBottom by remember {
        derivedStateOf {
            !listState.canScrollForward
        }
    }
    var autoFollowStream by remember { mutableStateOf(true) }

    LaunchedEffect(listState.isScrollInProgress, isAtBottom) {
        if (listState.isScrollInProgress && !isAtBottom) {
            autoFollowStream = false
        } else if (isAtBottom) {
            autoFollowStream = true
        }
    }

    // Clean scroll reset when switching consultation or starting a new one
    LaunchedEffect(state.currentConversation?.id) {
        autoFollowStream = true
        if (state.messages.isNotEmpty()) {
            val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(state.messages.size - 1)
            listState.scrollToItem(lastIndex, Int.MAX_VALUE)
        } else {
            listState.scrollToItem(0)
        }
    }

    // Auto-scroll on new message added
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            autoFollowStream = true
            val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(state.messages.size - 1)
            listState.animateScrollToItem(lastIndex, Int.MAX_VALUE)
        }
    }

    // Auto-scroll on streaming content updates if user is following the stream
    LaunchedEffect(state.messages.lastOrNull()?.content, state.isStreaming) {
        if (autoFollowStream && state.messages.isNotEmpty()) {
            val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(state.messages.size - 1)
            listState.scrollToItem(lastIndex, Int.MAX_VALUE)
        }
    }

    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var conversationToDeleteId by remember { mutableStateOf<String?>(null) }
    var showModelSwitcherSheet by remember { mutableStateOf(false) }
    var showAgentSwitcherSheet by remember { mutableStateOf(false) }
    var showClinicalToolsSheet by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var folderDialogConvId by remember { mutableStateOf<String?>(null) }
    var folderDialogInput by remember { mutableStateOf("") }
    val medicalContext = androidx.compose.ui.platform.LocalContext.current
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.attachDocument(medicalContext, it) }
    }
    val voiceController = remember(medicalContext) {
        com.agentx.core.voice.VoiceController(
            context = medicalContext,
            onDictationPartial = { partial -> viewModel.onInputTextChanged(partial) },
            onDictationFinal = { spoken -> viewModel.onInputTextChanged(spoken) }
        )
    }
    DisposableEffect(voiceController) {
        onDispose { voiceController.release() }
    }
    val isListeningVoice by voiceController.isListening.collectAsState()
    val speakingMessageId by voiceController.speakingMessageId.collectAsState()
    val voiceLoopState by voiceController.voiceLoopState.collectAsState()
    var spokenCharsInVoiceLoop by remember { mutableStateOf(0) }
    var lastSpokenMsgId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.messages.lastOrNull()?.id, state.messages.lastOrNull()?.content, state.isStreaming, voiceLoopState) {
        if (voiceLoopState == com.agentx.core.voice.VoiceLoopState.IDLE) {
            spokenCharsInVoiceLoop = 0
            lastSpokenMsgId = null
            return@LaunchedEffect
        }
        val lastMsg = state.messages.lastOrNull() ?: return@LaunchedEffect
        if (lastMsg.role == MessageRole.ASSISTANT) {
            if (lastSpokenMsgId != lastMsg.id) {
                lastSpokenMsgId = lastMsg.id
                spokenCharsInVoiceLoop = 0
            }
            val (sentences, nextCursor) = com.agentx.core.voice.VoiceController.extractCompletedSentences(
                lastMsg.content,
                spokenCharsInVoiceLoop
            )
            sentences.forEach { voiceController.speakStreamingChunk(it) }
            spokenCharsInVoiceLoop = nextCursor
            if (!state.isStreaming && lastMsg.content.length > spokenCharsInVoiceLoop) {
                val tail = lastMsg.content.substring(spokenCharsInVoiceLoop).trim()
                if (tail.isNotEmpty()) voiceController.speakStreamingChunk(tail)
                spokenCharsInVoiceLoop = lastMsg.content.length
            }
        }
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) voiceController.startListening()
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    CompositionLocalProvider(
        LocalMedicalPalette provides if (isDark) DarkMedicalPalette else LightMedicalPalette
    ) {
        ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.widthIn(min = 320.dp, max = 360.dp)
            ) {
                Text(
                    text = "Clinical Consultations",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(16.dp)
                )
                Surface(
                    onClick = {
                        viewModel.startNewConversation()
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "New Consultation",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            "New Clinical Consult",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = state.drawerSearchQuery,
                        onValueChange = viewModel::setDrawerSearchQuery,
                        placeholder = { Text("Search consults & notes", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    FilterChip(
                        selected = state.isTemporaryChat,
                        onClick = { viewModel.toggleTemporaryChat() },
                        label = { Text(if (state.isTemporaryChat) "Incognito" else "Temp", fontSize = 11.sp) }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = !state.showArchivedChats && state.selectedFolderFilter == null,
                        onClick = {
                            if (state.showArchivedChats) viewModel.toggleShowArchivedChats()
                            viewModel.setFolderFilter(null)
                        },
                        label = { Text("Active", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = state.showArchivedChats,
                        onClick = { viewModel.toggleShowArchivedChats() },
                        label = { Text("Archived", fontSize = 11.sp) }
                    )
                    state.availableFolders.forEach { folder ->
                        FilterChip(
                            selected = state.selectedFolderFilter == folder,
                            onClick = {
                                viewModel.setFolderFilter(if (state.selectedFolderFilter == folder) null else folder)
                            },
                            label = { Text(folder, fontSize = 11.sp) }
                        )
                    }
                }
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(state.conversations, key = { it.id }) { conv ->
                        val isSelected = conv.id == state.currentConversation?.id
                        var showConvMenu by remember { mutableStateOf(false) }
                        NavigationDrawerItem(
                            label = {
                                Column {
                                    Text(
                                        text = buildString {
                                            if (conv.isPinned) append("📌 ")
                                            append(conv.title)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!conv.folderName.isNullOrBlank()) {
                                        Text(
                                            text = conv.folderName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            },
                            selected = isSelected,
                            onClick = {
                                if (state.isTemporaryChat) viewModel.toggleTemporaryChat()
                                viewModel.selectConversation(conv.id)
                                scope.launch { drawerState.close() }
                            },
                            badge = {
                                Box {
                                    IconButton(
                                        onClick = { showConvMenu = true },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.MoreVert,
                                            contentDescription = "Consult Actions",
                                            tint = MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showConvMenu,
                                        onDismissRequest = { showConvMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (conv.isPinned) "Unpin" else "Pin to Top") },
                                            onClick = {
                                                showConvMenu = false
                                                viewModel.togglePinConversation(conv.id, !conv.isPinned)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Set Folder") },
                                            onClick = {
                                                showConvMenu = false
                                                folderDialogConvId = conv.id
                                                folderDialogInput = conv.folderName.orEmpty()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (conv.isArchived) "Unarchive" else "Archive") },
                                            onClick = {
                                                showConvMenu = false
                                                viewModel.toggleArchiveConversation(conv.id, !conv.isArchived)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                showConvMenu = false
                                                conversationToDeleteId = conv.id
                                                showDeleteConfirmDialog = true
                                            }
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    renameText = state.currentConversation?.title ?: ""
                                    showRenameDialog = true
                                }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "⚕",
                                            fontWeight = FontWeight.Black,
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (state.isTemporaryChat) "Incognito Consult" else (state.currentConversation?.title ?: "New Consult"),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Rename",
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            val activeModelName = state.activeModel?.name
                            val isLocalLoaded = state.activeModel != null && (state.modelStatus.state == ModelLifecycleState.LOADED || state.modelStatus.state == ModelLifecycleState.GENERATING)
                            Text(
                                text = when {
                                    isLocalLoaded && !activeModelName.isNullOrBlank() -> "$activeModelName • Offline GGUF"
                                    !activeModelName.isNullOrBlank() -> "$activeModelName • Ready"
                                    else -> "Clinical Assistant • Ready"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Consultation Drawer")
                        }
                    },
                    actions = {
                        // Quick Action: New Clinical Consult
                        IconButton(
                            onClick = { viewModel.startNewConversation() },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "New Consultation", tint = ClinicalTealBright)
                        }

                        // Clickable Specialist / Persona Pill
                        Surface(
                            onClick = { showAgentSwitcherSheet = true },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Text(
                                text = (state.selectedAgent?.name ?: "Clinician").take(10),
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ClinicalTealBright,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        // Model Pill Badge
                        val isLoadedPill = state.activeModel != null && (state.modelStatus.state == ModelLifecycleState.LOADED || state.modelStatus.state == ModelLifecycleState.GENERATING)
                        Surface(
                            onClick = { showModelSwitcherSheet = true },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isLoadedPill) Color(0xFF10B981) else Color(0xFFFF9800))
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = state.activeModel?.name?.take(10) ?: "No Model",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showTopMenu = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Options")
                            }
                            DropdownMenu(
                                expanded = showTopMenu,
                                onDismissRequest = { showTopMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("New Consult", color = ClinicalTealBright) },
                                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, tint = ClinicalTealBright) },
                                    onClick = {
                                        showTopMenu = false
                                        viewModel.startNewConversation()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Reasoning Monitor") },
                                    leadingIcon = { Icon(Icons.Default.Psychology, contentDescription = null) },
                                    onClick = {
                                        showTopMenu = false
                                        onNavigateToMonitor()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename Consult") },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = {
                                        showTopMenu = false
                                        renameText = state.currentConversation?.title ?: ""
                                        showRenameDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Clinical Calculators (⚕)") },
                                    leadingIcon = { Icon(Icons.Default.Build, contentDescription = null, tint = ClinicalTealBright) },
                                    onClick = {
                                        showTopMenu = false
                                        showClinicalToolsSheet = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share Consult Note") },
                                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = ClinicalTealBright) },
                                    onClick = {
                                        showTopMenu = false
                                        val note = viewModel.exportConsultNoteMarkdown()
                                        if (note.isNotBlank()) {
                                            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                putExtra(android.content.Intent.EXTRA_TEXT, note)
                                                type = "text/plain"
                                            }
                                            medicalContext.startActivity(android.content.Intent.createChooser(sendIntent, "Share Clinical Consult"))
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Switch Model") },
                                    leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null) },
                                    onClick = {
                                        showTopMenu = false
                                        showModelSwitcherSheet = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Clear Messages", color = Color(0xFFFF5252)) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFF5252)) },
                                    onClick = {
                                        showTopMenu = false
                                        viewModel.clearCurrentConversation()
                                    }
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MedicalSurface
                    )
                )
            },
            bottomBar = {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val isWideScreen = maxWidth >= 640.dp
                    Column(
                        modifier = if (isWideScreen) Modifier.widthIn(max = 760.dp) else Modifier.fillMaxWidth()
                    ) {
                        if (state.liveMetrics.isLive || (state.isStreaming && state.liveMetrics.tokensGenerated > 0)) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MedicalSurfaceElevated,
                                border = BorderStroke(1.dp, MedicalSurfaceBorder),
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (state.liveMetrics.tokensGenerated == 0) Color(0xFFF59E0B) else BioEmerald
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val hudLabel = if (state.liveMetrics.tokensGenerated == 0) {
                                        state.liveMetrics.phaseLabel.ifBlank { "Evaluating context..." }
                                    } else {
                                        buildString {
                                            append("⚡ ${String.format("%.1f", state.liveMetrics.tokensPerSecond)} t/s • ${state.liveMetrics.tokensGenerated} tok")
                                            if (state.liveMetrics.kvCacheHitPercent > 0) {
                                                append(" • KV ${state.liveMetrics.kvCacheHitPercent}%")
                                            }
                                            append(" • ${String.format("%.1f", state.liveMetrics.elapsedSeconds)}s")
                                        }
                                    }
                                    Text(
                                        text = hudLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ClinicalTextPrimary
                                    )
                                    if (state.liveMetrics.memoryUsageMb > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            "• ${state.liveMetrics.memoryUsageMb} MB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ClinicalTealBright
                                        )
                                    }
                                }
                            }
                        }
                        ChatInputBar(
                            text = state.inputText,
                            onTextChanged = viewModel::onInputTextChanged,
                            onSend = viewModel::sendMessage,
                            onStop = viewModel::stopGeneration,
                            isStreaming = state.isStreaming,
                            activeModelName = state.activeModel?.name ?: "No Model",
                            currentStyle = state.currentResponseStyle,
                            currentDepth = state.currentAnswerDepth,
                            onStyleSelected = viewModel::updateCurrentConversationStyle,
                            onDepthSelected = viewModel::updateCurrentConversationDepth,
                            onOpenTools = { showClinicalToolsSheet = true },
                            attachedDocuments = state.attachedDocuments,
                            onPickDocument = {
                                documentPickerLauncher.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "text/plain",
                                        "text/markdown",
                                        "text/csv",
                                        "text/html",
                                        "*/*"
                                    )
                                )
                            },
                            publicLitEnabled = state.publicLiteratureSearchEnabled,
                            isLocalOnlyMode = state.isLocalOnlyMode,
                            onTogglePublicLit = viewModel::togglePublicLiteratureSearch,
                            onStartVoiceMode = {
                                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                    medicalContext,
                                    android.Manifest.permission.RECORD_AUDIO
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    voiceController.startVoiceConversationLoop { spoken ->
                                        viewModel.sendPrompt(spoken)
                                    }
                                } else {
                                    audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            onRemoveDocument = viewModel::removeAttachedDocument,
                            isListeningVoice = isListeningVoice,
                            onToggleVoiceInput = {
                                if (isListeningVoice) {
                                    voiceController.stopListening()
                                } else {
                                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                        medicalContext,
                                        android.Manifest.permission.RECORD_AUDIO
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (granted) voiceController.startListening()
                                    else audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        )
                    }
                }
            },
            contentWindowInsets = WindowInsets(0),
            containerColor = MedicalVoid,
            modifier = modifier
        ) { paddingValues ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.TopCenter
            ) {
                val isWideScreen = maxWidth >= 640.dp
                val contentModifier = if (isWideScreen) {
                    Modifier.widthIn(max = 760.dp).fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                }

                Column(
                    modifier = contentModifier,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (state.messages.isEmpty()) {
                        EmptyMedicalChatPlaceholder(
                            activeModel = state.activeModel,
                            modelStatus = state.modelStatus,
                            currentStyle = state.currentResponseStyle,
                            currentDepth = state.currentAnswerDepth,
                            onQuickPrompt = { prompt -> viewModel.sendPrompt(prompt) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = if (isWideScreen) 32.dp else 16.dp, vertical = 12.dp)
                        )
                    } else {
                        // Roomy, Calm Message Thread with Smart Auto-Scroll
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = if (isWideScreen) 24.dp else 14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(vertical = 14.dp),
                            reverseLayout = false
                        ) {
                            items(state.messages) { message ->
                                ChatMessageItem(
                                    message = message,
                                    onRegenerate = { viewModel.regenerateResponse(message.id) },
                                    onEdit = { viewModel.editMessageInComposer(message.content) },
                                    onDelete = { viewModel.deleteMessage(message.id) },
                                    isStreamingActive = state.isStreaming,
                                    isSpeaking = speakingMessageId == message.id,
                                    onToggleSpeak = { voiceController.toggleSpeak(message.id, message.content) }
                                )
                            }
                            if (state.isStreaming) {
                                item {
                                    StreamingIndicator(agentName = state.streamingAgentName ?: "AgentX")
                                }
                            }
                        }
                    }
                }

                // Floating Smart Auto-Scroll Pill for Clinical Consults
                AnimatedVisibility(
                    visible = !isAtBottom && state.messages.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                ) {
                    Surface(
                        onClick = {
                            autoFollowStream = true
                            scope.launch {
                                val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(state.messages.size - 1)
                                listState.animateScrollToItem(lastIndex, Int.MAX_VALUE)
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = MedicalSurfaceElevated,
                        border = androidx.compose.foundation.BorderStroke(1.dp, ClinicalTealBright.copy(alpha = 0.6f)),
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Scroll to bottom",
                                tint = ClinicalTealBright,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (state.isStreaming) "⚕️ Streaming Insights ▾" else "Scroll to latest ▾",
                                style = MaterialTheme.typography.labelSmall,
                                color = ClinicalTealBright,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    if (voiceLoopState != com.agentx.core.voice.VoiceLoopState.IDLE) {
        AlertDialog(
            onDismissRequest = { voiceController.stopVoiceConversationLoop() },
            title = {
                Text(
                    text = when (voiceLoopState) {
                        com.agentx.core.voice.VoiceLoopState.LISTENING -> "Listening..."
                        com.agentx.core.voice.VoiceLoopState.THINKING -> "Thinking..."
                        com.agentx.core.voice.VoiceLoopState.SPEAKING -> "Speaking..."
                        else -> "Voice Mode"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text("Hands-free clinical voice loop active. Tap Interrupt to speak or End Voice to exit.")
            },
            confirmButton = {
                Button(onClick = { voiceController.bargeInToListen() }) {
                    Text("Interrupt / Speak")
                }
            },
            dismissButton = {
                TextButton(onClick = { voiceController.stopVoiceConversationLoop() }) {
                    Text("End Voice", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    // Rename Dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Consultation") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Consultation Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.currentConversation?.let {
                            viewModel.renameConversation(it.id, renameText)
                        }
                        showRenameDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Delete Consultation?") },
            text = { Text("This will permanently remove this consultation history and all specialist notes from on-device storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        conversationToDeleteId?.let { viewModel.deleteConversation(it) }
                        showDeleteConfirmDialog = false
                        conversationToDeleteId = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Specialist / Persona Switcher Sheet
    if (showAgentSwitcherSheet) {
        ModalBottomSheet(onDismissRequest = { showAgentSwitcherSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Switch Clinical Specialist",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                state.availableAgents.forEach { agent ->
                    val selected = agent.id == state.selectedAgent?.id
                    Surface(
                        onClick = {
                            viewModel.onAgentSelected(agent)
                            showAgentSwitcherSheet = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = agent.name,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                            )
                            Text(
                                text = agent.role.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (folderDialogConvId != null) {
        AlertDialog(
            onDismissRequest = { folderDialogConvId = null },
            title = { Text("Assign Consult Folder") },
            text = {
                OutlinedTextField(
                    value = folderDialogInput,
                    onValueChange = { folderDialogInput = it },
                    placeholder = { Text("e.g., Cardiology, ICU, Cases") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    folderDialogConvId?.let { viewModel.setConversationFolder(it, folderDialogInput) }
                    folderDialogConvId = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { folderDialogConvId = null }) { Text("Cancel") }
            }
        )
    }

    // Model Switcher Bottom Sheet
    if (showModelSwitcherSheet) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { showModelSwitcherSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Select Active Clinical Model",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Select which local model powers clinical consultations. High-capacity layer streaming ensures fast, memory-safe execution.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (state.allModels.isEmpty()) {
                    Text(
                        text = "No GGUF models imported yet. Go to the Models tab to download or import clinical models.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(state.allModels) { model ->
                            val isSelected = model.id == state.activeModel?.id
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable {
                                        viewModel.switchActiveModel(model.id)
                                        showModelSwitcherSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = model.name,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = "${model.quantization} • ${model.architecture} • Context: ${model.contextLength}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = "Active",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Bedside Clinical Tools Bottom Sheet (<2 ms deterministic calculators + citations)
    if (showClinicalToolsSheet) {
        ClinicalToolsBottomSheet(
            onDismiss = { showClinicalToolsSheet = false },
            onRunTool = { title, toolId, argsJson ->
                viewModel.runClinicalToolDirect(title, toolId, argsJson)
                showClinicalToolsSheet = false
            },
            onSendSlashHelp = {
                viewModel.sendPrompt("/help")
                showClinicalToolsSheet = false
            }
        )
    }
    }
}

@Composable
fun ActiveModelStatusBanner(
    modelStatus: com.agentx.medical.core.inference.ModelStatus,
    activeModel: GGUFModel?,
    onSwitchModelClick: () -> Unit,
    onLoadClick: () -> Unit = {},
    onUnloadClick: () -> Unit = {}
) {
    val isLoaded = modelStatus.state == ModelLifecycleState.LOADED || modelStatus.state == ModelLifecycleState.GENERATING
    val memoryMb = modelStatus.memoryUsageBytes / (1024 * 1024)

    Surface(
        color = if (isLoaded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (isLoaded) Color(0xFF10B981) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSwitchModelClick() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isLoaded) Color(0xFF10B981) else Color(0xFFFF9800))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (isLoaded) {
                            "${activeModel?.name ?: "llama.cpp Engine"} • ${memoryMb} MB RAM"
                        } else {
                            "${activeModel?.name ?: "Local GGUF"} • Not in RAM"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isLoaded) {
                            "${activeModel?.threads ?: 4} Threads • ${activeModel?.contextLength ?: 2048} Context Tokens"
                        } else {
                            "Ready for On-Demand Offline Inference"
                        },
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLoaded) {
                    TextButton(
                        onClick = onUnloadClick,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Unload", fontSize = 11.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                } else {
                    TextButton(
                        onClick = onLoadClick,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Load", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Switch ▾",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onSwitchModelClick() }
                )
            }
        }
    }
}

@Composable
fun ChatMessageItem(
    message: Message,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit = {},
    onDelete: () -> Unit,
    isStreamingActive: Boolean,
    isSpeaking: Boolean = false,
    onToggleSpeak: () -> Unit = {}
) {
    val isUser = message.role == MessageRole.USER
    val clipboardManager = LocalClipboardManager.current
    var isCopied by remember { mutableStateOf(false) }

    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2000)
            isCopied = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        // Clinical Sender Badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            if (isUser) {
                Text(
                    text = "Clinician",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ClinicalTealBright
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ClinicalTealBright)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(ClinicalTealBright, BioEmerald))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("⚕", fontSize = 11.sp, color = MedicalVoid, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "AgentX Medical",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ClinicalTealBright
                )
                if (message.tokenCount > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MedicalBadgeBg,
                        border = BorderStroke(1.dp, ClinicalTealBright.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = "⚡ ${message.tokenCount} tokens",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ClinicalTealBright,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // Clinical Message Bubble with Serene, Roomy Geometry
        Surface(
            shape = RoundedCornerShape(
                topStart = if (isUser) 20.dp else 4.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = if (isUser) 4.dp else 20.dp
            ),
            color = if (isUser) MedicalUserBubble else MedicalBotBubble,
            border = BorderStroke(
                1.dp,
                if (isUser) ClinicalTealBright.copy(alpha = 0.45f) else MedicalSurfaceBorder
            ),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.94f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (isUser) {
                    Text(
                        text = message.content,
                        color = ClinicalTextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 23.sp
                    )
                } else {
                    Column {
                        val parsed = remember(message.content, message.status) {
                            ReasoningContentParser.parse(
                                rawContent = message.content,
                                isStreamingMessage = message.status == MessageStatus.STREAMING
                            )
                        }

                        if (!parsed.thinkingText.isNullOrBlank()) {
                            ClinicalReasoningCard(
                                thinkingText = parsed.thinkingText!!,
                                isStreaming = parsed.isThinkingInProgress
                            )
                        }

                        if (parsed.mainContent.isNotBlank()) {
                            MarkdownText(
                                markdown = parsed.mainContent,
                                textColor = ClinicalTextPrimary
                            )
                        } else if (message.status == MessageStatus.STREAMING && !parsed.isThinkingInProgress) {
                            StreamingIndicator("Assistant")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Inline Discreet Footer Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isUser) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(message.content))
                                    isCopied = true
                                },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = "Copy text",
                                    tint = if (isCopied) BioEmerald else ClinicalTextMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            if (!isStreamingActive && message.content.isNotBlank()) {
                                Spacer(modifier = Modifier.width(2.dp))
                                IconButton(
                                    onClick = onToggleSpeak,
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = if (isSpeaking) "Stop reading" else "Read aloud",
                                        tint = if (isSpeaking) ClinicalAlert else ClinicalTextMuted,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            if (!isStreamingActive) {
                                Spacer(modifier = Modifier.width(2.dp))
                                IconButton(
                                    onClick = onRegenerate,
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Regenerate",
                                        tint = ClinicalTextMuted,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(2.dp))
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = ClinicalTextMuted.copy(alpha = 0.6f),
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.size(18.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit in composer",
                                tint = ClinicalTextMuted.copy(alpha = 0.7f),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(message.content))
                                isCopied = true
                            },
                            modifier = Modifier.size(18.dp)
                        ) {
                            Icon(
                                imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = "Copy text",
                                tint = if (isCopied) BioEmerald else ClinicalTextMuted.copy(alpha = 0.6f),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }

                    if (isCopied) {
                        Text(
                            text = "Copied",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = BioEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ClinicalReasoningCard(
    thinkingText: String,
    isStreaming: Boolean
) {
    var isExpanded by remember { mutableStateOf(isStreaming) }

    LaunchedEffect(isStreaming) {
        if (isStreaming) isExpanded = true
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MedicalThinkSurface,
        border = BorderStroke(1.dp, ClinicalTealBright.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clickable { isExpanded = !isExpanded }
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(ClinicalTealBright.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🧠", fontSize = 11.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isStreaming) "Clinical Diagnostic Reasoning..." else "Clinical Diagnostic Reasoning",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ClinicalTealBright,
                    modifier = Modifier.weight(1f)
                )
                if (isStreaming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                        color = ClinicalTealBright
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = ClinicalTealBright.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = thinkingText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = ClinicalTextSecondary
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun StreamingIndicator(agentName: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MedicalBadgeBg,
        border = BorderStroke(1.dp, ClinicalTealBright.copy(alpha = 0.4f)),
        modifier = Modifier.padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = ClinicalTealBright
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "$agentName is evaluating clinical literature...",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = ClinicalTealBright
            )
        }
    }
}

@Composable
fun ChatInputBar(
    text: String,
    onTextChanged: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    isStreaming: Boolean,
    activeModelName: String = "Offline AI",
    currentStyle: ResponseStyle = ResponseStyle.DEFAULT,
    currentDepth: AnswerDepth = AnswerDepth.DEFAULT,
    onStyleSelected: (ResponseStyle) -> Unit = {},
    onDepthSelected: (AnswerDepth) -> Unit = {},
    onOpenTools: () -> Unit = {},
    attachedDocuments: List<Pair<String, String>> = emptyList(),
    onPickDocument: () -> Unit = {},
    onRemoveDocument: (String) -> Unit = {},
    isListeningVoice: Boolean = false,
    onToggleVoiceInput: () -> Unit = {},
    publicLitEnabled: Boolean = false,
    isLocalOnlyMode: Boolean = true,
    onTogglePublicLit: () -> Unit = {},
    onStartVoiceMode: () -> Unit = {}
) {
    var showStyleDialog by remember { mutableStateOf(false) }
    var showDepthDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!isLocalOnlyMode) {
                FilterChip(
                    selected = publicLitEnabled,
                    onClick = onTogglePublicLit,
                    label = { Text("Public Literature (Non-PHI)", fontSize = 11.sp) }
                )
            }
            FilterChip(
                selected = false,
                onClick = onStartVoiceMode,
                label = { Text("Voice Mode", fontSize = 11.sp) }
            )
        }
        AnimatedVisibility(visible = attachedDocuments.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp)
            ) {
                attachedDocuments.forEach { (docId, docName) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MedicalSurfaceElevated,
                        border = BorderStroke(1.dp, ClinicalTealBright.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Description,
                                contentDescription = null,
                                tint = ClinicalTealBright,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = docName,
                                style = MaterialTheme.typography.labelSmall,
                                color = ClinicalTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 150.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = { onRemoveDocument(docId) },
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove document",
                                    tint = ClinicalAlert,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        // Clinical Intelligence Control Bar: Response Style, Answer Depth & Bedside Tools
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Style Selector Pill
            Surface(
                onClick = { showStyleDialog = true },
                shape = RoundedCornerShape(16.dp),
                color = MedicalSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(1.dp, MedicalSurfaceBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🎓 ${currentStyle.title}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ClinicalTealBright,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Change Style",
                        tint = ClinicalTealBright.copy(alpha = 0.7f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            // Depth Selector Pill
            Surface(
                onClick = { showDepthDialog = true },
                shape = RoundedCornerShape(16.dp),
                color = MedicalSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(1.dp, MedicalSurfaceBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📊 ${currentDepth.title}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = BioEmerald,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Change Depth",
                        tint = BioEmerald.copy(alpha = 0.7f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Bedside Clinical Tools Quick Pill (<2ms deterministic calculators & safety)
            Surface(
                onClick = onOpenTools,
                shape = RoundedCornerShape(16.dp),
                color = MedicalBadgeBg,
                border = BorderStroke(1.dp, ClinicalTealBright.copy(alpha = 0.45f))
            ) {
                Text(
                    text = "⚕ Tools",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ClinicalTealBright,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // Input Surface & Text Field
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MedicalSurfaceElevated,
            border = BorderStroke(1.dp, MedicalSurfaceBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MedicalBadgeBg,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text(
                        text = "⚕ ${activeModelName.take(11)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClinicalTealBright,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }

                IconButton(
                    onClick = onPickDocument,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = "Attach Reference PDF or Note",
                        tint = if (attachedDocuments.isNotEmpty()) ClinicalTealBright else ClinicalTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChanged,
                    placeholder = {
                        Text(
                            "Consult with AgentX Medical...",
                            color = ClinicalTextMuted,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    shape = RoundedCornerShape(20.dp),
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = ClinicalTextPrimary,
                        unfocusedTextColor = ClinicalTextPrimary,
                        cursorColor = ClinicalTealBright
                    )
                )

                IconButton(
                    onClick = onToggleVoiceInput,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isListeningVoice) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isListeningVoice) "Stop dictation" else "Voice input",
                        tint = if (isListeningVoice) ClinicalAlert else ClinicalTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (isStreaming) {
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(ClinicalAlert)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Stop Generation",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    IconButton(
                        onClick = onSend,
                        enabled = text.isNotBlank(),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (text.isNotBlank()) Brush.linearGradient(listOf(ClinicalTealBright, BioEmerald))
                                else Brush.linearGradient(listOf(MedicalSurfaceBorder, MedicalSurfaceBorder))
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (text.isNotBlank()) MedicalVoid else ClinicalTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    // Response Style Picker Dialog
    if (showStyleDialog) {
        AlertDialog(
            onDismissRequest = { showStyleDialog = false },
            title = {
                Text(
                    "Select Response Style",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ClinicalTextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResponseStyle.entries.forEach { style ->
                        val isSelected = style == currentStyle
                        Surface(
                            onClick = {
                                onStyleSelected(style)
                                showStyleDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MedicalUserBubble else MedicalSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) ClinicalTealBright else MedicalSurfaceBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = style.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) ClinicalTealBright else ClinicalTextPrimary
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = ClinicalTealBright,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = style.shortDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ClinicalTextSecondary,
                                    fontSize = 11.5.sp
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Audience: ${style.targetAudience}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClinicalTextMuted,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStyleDialog = false }) {
                    Text("Close", color = ClinicalTealBright)
                }
            },
            containerColor = MedicalSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    // Answer Depth Picker Dialog
    if (showDepthDialog) {
        AlertDialog(
            onDismissRequest = { showDepthDialog = false },
            title = {
                Text(
                    "Select Answer Depth",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ClinicalTextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnswerDepth.entries.forEach { depth ->
                        val isSelected = depth == currentDepth
                        Surface(
                            onClick = {
                                onDepthSelected(depth)
                                showDepthDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MedicalBadgeBg else MedicalSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) BioEmerald else MedicalSurfaceBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = depth.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) BioEmerald else ClinicalTextPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MedicalUserBubble
                                    ) {
                                        Text(
                                            text = "${depth.tokenBudget} tokens",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = ClinicalTealBright,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = BioEmerald,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = depth.shortDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ClinicalTextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDepthDialog = false }) {
                    Text("Close", color = ClinicalTealBright)
                }
            },
            containerColor = MedicalSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Futuristic Clinical-Obsidian Empty State
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun EmptyMedicalChatPlaceholder(
    activeModel: com.agentx.medical.domain.models.GGUFModel?,
    modelStatus: com.agentx.medical.core.inference.ModelStatus,
    currentStyle: ResponseStyle = ResponseStyle.DEFAULT,
    currentDepth: AnswerDepth = AnswerDepth.DEFAULT,
    onQuickPrompt: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "medicalPulse")
    val auraAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "medAuraAlpha"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Glowing Hero Orbital Caduceus
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                ClinicalTealBright.copy(alpha = auraAlpha),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(ClinicalTealBright, BioEmerald))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "⚕",
                    fontSize = 32.sp,
                    color = MedicalOnAccentButton,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            "AgentX Medical",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = ClinicalTextPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "Evidence-Based Clinical Decision Support",
            style = MaterialTheme.typography.bodyMedium,
            color = ClinicalTextSecondary
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Medimind Status Badge
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MedicalBadgeBg,
            border = BorderStroke(1.dp, ClinicalTealBright.copy(alpha = 0.4f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (modelStatus.state == ModelLifecycleState.LOADED) BioEmerald else ClinicalAlert)
                )
                Spacer(modifier = Modifier.width(6.dp))
                val activeName = activeModel?.name?.take(24) ?: "No GGUF Selected"
                val activeQuant = activeModel?.quantization ?: "GGUF"
                val activeStateLabel = when (modelStatus.state) {
                    ModelLifecycleState.LOADED -> "Engine Loaded"
                    ModelLifecycleState.LOADING -> "Loading..."
                    ModelLifecycleState.GENERATING -> "Generating"
                    else -> "Ready On-Demand"
                }
                Text(
                    text = "$activeName • $activeQuant • $activeStateLabel",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ClinicalTealBright,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Active Preference Badges
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MedicalSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(1.dp, MedicalSurfaceBorder)
            ) {
                Text(
                    "🎓 ${currentStyle.title}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClinicalTextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MedicalSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(1.dp, MedicalSurfaceBorder)
            ) {
                Text(
                    "📊 ${currentDepth.title} (${currentDepth.tokenBudget}t)",
                    style = MaterialTheme.typography.labelSmall,
                    color = BioEmerald,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Open Spacious Clinical Suggestion Cards (Core Clinical Benchmarks)
        Column(
            modifier = Modifier.fillMaxWidth(0.94f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val suggestions = listOf(
                "🫁 Acute COPD Exacerbation Management" to "Detail the comprehensive stepped management of acute exacerbation of COPD with respiratory acidosis, including oxygen titration, bronchodilators, systemic steroids, antibiotics, and indications for non-invasive ventilation (NIV).",
                "🩸 Diabetic Ketoacidosis (DKA) Protocol" to "Provide the acute resuscitation protocol for adult diabetic ketoacidosis (DKA): fluid resuscitation regimen, fixed-rate IV insulin infusion titration, potassium replacement thresholds, and criteria for resolution.",
                "🩺 Acute Kidney Injury (AKI) Workup & Staging" to "Outline the KDIGO staging criteria, diagnostic workup, and acute management of Acute Kidney Injury with hyperkalemia.",
                "👶 Postpartum Haemorrhage (PPH) Algorithm" to "Detail the emergency resuscitation and 4T stepwise pharmacological (oxytocin, ergometrine, carboprost, misoprostol) and mechanical management of primary postpartum haemorrhage.",
                "🔪 Acute Appendicitis Clinical Workup" to "Explain the Alvarado scoring system, differential diagnosis by age/sex, and surgical workup for suspected acute appendicitis.",
                "💊 ACE Inhibitors: Mechanisms & Adverse Effects" to "Explain the mechanism of action, hemodynamic renal effects, clinical indications, adverse effects (dry cough, angioedema), and contraindications of ACE inhibitors."
            )
            suggestions.forEach { (label, prompt) ->
                Surface(
                    onClick = { onQuickPrompt(prompt) },
                    shape = RoundedCornerShape(12.dp),
                    color = MedicalSurfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MedicalSurfaceBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ClinicalTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = ClinicalTealBright.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClinicalToolsBottomSheet(
    onDismiss: () -> Unit,
    onRunTool: (title: String, toolId: String, argumentsJson: String) -> Unit,
    onSendSlashHelp: () -> Unit
) {
    var selectedTab by remember { mutableStateOf("egfr") }
    var field1 by remember { mutableStateOf("65") }
    var field2 by remember { mutableStateOf("M") }
    var field3 by remember { mutableStateOf("1.4") }
    var field4 by remember { mutableStateOf("72") }

    // CURB-65 Criteria booleans
    var curbConfusion by remember { mutableStateOf(false) }
    var curbBun by remember { mutableStateOf(false) }
    var curbRr by remember { mutableStateOf(false) }
    var curbBp by remember { mutableStateOf(false) }
    var curbAge65 by remember { mutableStateOf(true) }

    // CHA2DS2-VASc booleans
    var chadChf by remember { mutableStateOf(false) }
    var chadHtn by remember { mutableStateOf(true) }
    var chadDm by remember { mutableStateOf(false) }
    var chadStroke by remember { mutableStateOf(false) }
    var chadVasc by remember { mutableStateOf(false) }

    // HAS-BLED booleans
    var hbHtn by remember { mutableStateOf(true) }
    var hbRenal by remember { mutableStateOf(false) }
    var hbLiver by remember { mutableStateOf(false) }
    var hbStroke by remember { mutableStateOf(false) }
    var hbBleed by remember { mutableStateOf(false) }
    var hbInr by remember { mutableStateOf(false) }
    var hbElderly by remember { mutableStateOf(true) }
    var hbDrugs by remember { mutableStateOf(false) }
    var hbAlcohol by remember { mutableStateOf(false) }

    // Wells DVT booleans
    var wdCancer by remember { mutableStateOf(false) }
    var wdParalysis by remember { mutableStateOf(false) }
    var wdBedridden by remember { mutableStateOf(false) }
    var wdTender by remember { mutableStateOf(true) }
    var wdSwollenLeg by remember { mutableStateOf(true) }
    var wdCalf by remember { mutableStateOf(false) }
    var wdEdema by remember { mutableStateOf(false) }
    var wdVeins by remember { mutableStateOf(false) }
    var wdPriorDvt by remember { mutableStateOf(false) }
    var wdAltDiag by remember { mutableStateOf(false) }

    // Wells PE booleans
    var wpDvt by remember { mutableStateOf(false) }
    var wpPeLikely by remember { mutableStateOf(true) }
    var wpHr by remember { mutableStateOf(true) }
    var wpImmob by remember { mutableStateOf(false) }
    var wpPriorVte by remember { mutableStateOf(false) }
    var wpHemoptysis by remember { mutableStateOf(false) }
    var wpMalignancy by remember { mutableStateOf(false) }

    // APGAR 0..2 scores
    var apgarApp by remember { mutableStateOf(2) }
    var apgarPulse by remember { mutableStateOf(2) }
    var apgarGrimace by remember { mutableStateOf(2) }
    var apgarActivity by remember { mutableStateOf(2) }
    var apgarResp by remember { mutableStateOf(2) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MedicalSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⚕", fontSize = 20.sp, color = ClinicalTealBright)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Evidence-Cited Bedside Clinical Tools",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ClinicalTextPrimary
                    )
                    Text(
                        "Deterministic (<2 ms) with literature references • Type /help in chat for all slash commands",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClinicalTextSecondary
                    )
                }
                TextButton(onClick = onSendSlashHelp) {
                    Text("/help", color = ClinicalTealBright, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                val tabs = listOf(
                    "egfr" to "eGFR",
                    "cg" to "CrCl",
                    "qtc" to "QTc",
                    "gap" to "Anion Gap",
                    "corr_na" to "Corr Na",
                    "corr_ca" to "Corr Ca",
                    "osmolality" to "Osmolality",
                    "bmi_bsa" to "BMI / BSA",
                    "curb65" to "CURB-65",
                    "cha2ds2vasc" to "CHA2DS2-VASc",
                    "has_bled" to "HAS-BLED",
                    "wells_dvt" to "Wells DVT",
                    "wells_pe" to "Wells PE",
                    "apgar" to "APGAR",
                    "drug" to "Drug Check"
                )
                tabs.forEach { (id, label) ->
                    val isSel = selectedTab == id
                    FilterChip(
                        selected = isSel,
                        onClick = {
                            selectedTab = id
                            when (id) {
                                "egfr" -> { field1 = "65"; field2 = "M"; field3 = "1.4" }
                                "cg" -> { field1 = "70"; field2 = "M"; field3 = "1.3"; field4 = "75" }
                                "qtc" -> { field1 = "440"; field2 = "78" }
                                "gap" -> { field1 = "140"; field2 = "100"; field3 = "18"; field4 = "3.5" }
                                "corr_na" -> { field1 = "128"; field2 = "450" }
                                "corr_ca" -> { field1 = "7.8"; field2 = "2.4" }
                                "osmolality" -> { field1 = "140"; field2 = "120"; field3 = "18"; field4 = "" }
                                "bmi_bsa" -> { field1 = "175"; field2 = "72" }
                                "cha2ds2vasc" -> { field1 = "72"; field2 = "F" }
                                "drug" -> { field1 = "warfarin, aspirin" }
                            }
                        },
                        label = {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            when (selectedTab) {
                "egfr" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Age") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Sex (M/F)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field3, onValueChange = { field3 = it }, label = { Text("Cr (mg/dL)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "cg" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Age") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Sex") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field4, onValueChange = { field4 = it }, label = { Text("Wt (kg)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field3, onValueChange = { field3 = it }, label = { Text("Cr") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "qtc" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("QT (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("HR (bpm)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "gap" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Na") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Cl") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field3, onValueChange = { field3 = it }, label = { Text("HCO3") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field4, onValueChange = { field4 = it }, label = { Text("Alb") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "corr_na" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Measured Na (mEq/L)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Glucose (mg/dL)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "corr_ca" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Total Ca (mg/dL)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Albumin (g/dL)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "osmolality" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Na") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Gluc") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field3, onValueChange = { field3 = it }, label = { Text("BUN") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field4, onValueChange = { field4 = it }, label = { Text("Meas") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "bmi_bsa" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Height (cm)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Weight (kg)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                "curb65" -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(selected = curbConfusion, onClick = { curbConfusion = !curbConfusion }, label = { Text("Confusion") })
                        FilterChip(selected = curbBun, onClick = { curbBun = !curbBun }, label = { Text("BUN >19") })
                        FilterChip(selected = curbRr, onClick = { curbRr = !curbRr }, label = { Text("RR >=30") })
                        FilterChip(selected = curbBp, onClick = { curbBp = !curbBp }, label = { Text("Low BP") })
                        FilterChip(selected = curbAge65, onClick = { curbAge65 = !curbAge65 }, label = { Text("Age >=65") })
                    }
                }
                "cha2ds2vasc" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = field1, onValueChange = { field1 = it }, label = { Text("Age (yrs)") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = field2, onValueChange = { field2 = it }, label = { Text("Sex (M/F)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = chadChf, onClick = { chadChf = !chadChf }, label = { Text("CHF") })
                            FilterChip(selected = chadHtn, onClick = { chadHtn = !chadHtn }, label = { Text("HTN") })
                            FilterChip(selected = chadDm, onClick = { chadDm = !chadDm }, label = { Text("Diabetes") })
                            FilterChip(selected = chadStroke, onClick = { chadStroke = !chadStroke }, label = { Text("Stroke/TIA") })
                            FilterChip(selected = chadVasc, onClick = { chadVasc = !chadVasc }, label = { Text("Vasc Dis") })
                        }
                    }
                }
                "has_bled" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = hbHtn, onClick = { hbHtn = !hbHtn }, label = { Text("HTN >160") })
                            FilterChip(selected = hbRenal, onClick = { hbRenal = !hbRenal }, label = { Text("Renal Dis") })
                            FilterChip(selected = hbLiver, onClick = { hbLiver = !hbLiver }, label = { Text("Liver Dis") })
                            FilterChip(selected = hbStroke, onClick = { hbStroke = !hbStroke }, label = { Text("Stroke") })
                            FilterChip(selected = hbBleed, onClick = { hbBleed = !hbBleed }, label = { Text("Prior Bleed") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = hbInr, onClick = { hbInr = !hbInr }, label = { Text("Labile INR") })
                            FilterChip(selected = hbElderly, onClick = { hbElderly = !hbElderly }, label = { Text("Age >65") })
                            FilterChip(selected = hbDrugs, onClick = { hbDrugs = !hbDrugs }, label = { Text("NSAID/Antiplt") })
                            FilterChip(selected = hbAlcohol, onClick = { hbAlcohol = !hbAlcohol }, label = { Text("Alcohol") })
                        }
                    }
                }
                "wells_dvt" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = wdCancer, onClick = { wdCancer = !wdCancer }, label = { Text("Active Cancer") })
                            FilterChip(selected = wdParalysis, onClick = { wdParalysis = !wdParalysis }, label = { Text("Paralysis/Cast") })
                            FilterChip(selected = wdBedridden, onClick = { wdBedridden = !wdBedridden }, label = { Text("Bedridden/Surg") })
                            FilterChip(selected = wdTender, onClick = { wdTender = !wdTender }, label = { Text("Deep Tender") })
                            FilterChip(selected = wdSwollenLeg, onClick = { wdSwollenLeg = !wdSwollenLeg }, label = { Text("Entire Leg") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = wdCalf, onClick = { wdCalf = !wdCalf }, label = { Text("Calf >3cm") })
                            FilterChip(selected = wdEdema, onClick = { wdEdema = !wdEdema }, label = { Text("Pitting Edema") })
                            FilterChip(selected = wdVeins, onClick = { wdVeins = !wdVeins }, label = { Text("Collat Veins") })
                            FilterChip(selected = wdPriorDvt, onClick = { wdPriorDvt = !wdPriorDvt }, label = { Text("Prior DVT") })
                            FilterChip(selected = wdAltDiag, onClick = { wdAltDiag = !wdAltDiag }, label = { Text("Alt Diag Likely (-2)") })
                        }
                    }
                }
                "wells_pe" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = wpDvt, onClick = { wpDvt = !wpDvt }, label = { Text("DVT Signs (+3)") })
                            FilterChip(selected = wpPeLikely, onClick = { wpPeLikely = !wpPeLikely }, label = { Text("PE #1 Likely (+3)") })
                            FilterChip(selected = wpHr, onClick = { wpHr = !wpHr }, label = { Text("HR >100 (+1.5)") })
                            FilterChip(selected = wpImmob, onClick = { wpImmob = !wpImmob }, label = { Text("Immob/Surg (+1.5)") })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(selected = wpPriorVte, onClick = { wpPriorVte = !wpPriorVte }, label = { Text("Prior VTE (+1.5)") })
                            FilterChip(selected = wpHemoptysis, onClick = { wpHemoptysis = !wpHemoptysis }, label = { Text("Hemoptysis (+1)") })
                            FilterChip(selected = wpMalignancy, onClick = { wpMalignancy = !wpMalignancy }, label = { Text("Malignancy (+1)") })
                        }
                    }
                }
                "apgar" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val criteria = listOf(
                            Triple("Appearance", apgarApp) { v: Int -> apgarApp = v },
                            Triple("Pulse", apgarPulse) { v: Int -> apgarPulse = v },
                            Triple("Grimace", apgarGrimace) { v: Int -> apgarGrimace = v },
                            Triple("Activity", apgarActivity) { v: Int -> apgarActivity = v },
                            Triple("Respiration", apgarResp) { v: Int -> apgarResp = v }
                        )
                        criteria.forEach { (label, current, onSelect) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = ClinicalTextSecondary, modifier = Modifier.weight(1f))
                                listOf(0, 1, 2).forEach { score ->
                                    FilterChip(selected = current == score, onClick = { onSelect(score) }, label = { Text("$score") })
                                }
                            }
                        }
                    }
                }
                "drug" -> {
                    OutlinedTextField(
                        value = field1,
                        onValueChange = { field1 = it },
                        label = { Text("Comma-separated Medications") },
                        placeholder = { Text("warfarin, aspirin, omeprazole") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Surface(
                onClick = {
                    when (selectedTab) {
                        "egfr" -> {
                            val a = field1.toIntOrNull() ?: 65
                            val s = field2.trim().ifBlank { "M" }
                            val c = field3.toDoubleOrNull() ?: 1.0
                            onRunTool("CKD-EPI eGFR", "tool_clinical_calc", """{"calculation":"egfr","age":$a,"sex":"$s","creatinine_mg_dl":$c}""")
                        }
                        "cg" -> {
                            val a = field1.toIntOrNull() ?: 70
                            val s = field2.trim().ifBlank { "M" }
                            val w = field4.toDoubleOrNull() ?: 70.0
                            val c = field3.toDoubleOrNull() ?: 1.0
                            onRunTool("Cockcroft-Gault CrCl", "tool_clinical_calc", """{"calculation":"cockcroft_gault","age":$a,"sex":"$s","weight_kg":$w,"creatinine_mg_dl":$c}""")
                        }
                        "qtc" -> {
                            val qt = field1.toDoubleOrNull() ?: 420.0
                            val hr = field2.toIntOrNull() ?: 80
                            onRunTool("QTc Interval", "tool_clinical_calc", """{"calculation":"qtc","qt_ms":$qt,"heart_rate":$hr}""")
                        }
                        "gap" -> {
                            val na = field1.toDoubleOrNull() ?: 140.0
                            val cl = field2.toDoubleOrNull() ?: 100.0
                            val hco3 = field3.toDoubleOrNull() ?: 24.0
                            val alb = field4.toDoubleOrNull() ?: 4.0
                            onRunTool("Anion Gap", "tool_clinical_calc", """{"calculation":"anion_gap","sodium":$na,"chloride":$cl,"bicarbonate":$hco3,"albumin":$alb}""")
                        }
                        "corr_na" -> {
                            val na = field1.toDoubleOrNull() ?: 128.0
                            val gluc = field2.toDoubleOrNull() ?: 450.0
                            onRunTool("Corrected Sodium", "tool_clinical_calc", """{"calculation":"corrected_sodium","sodium":$na,"glucose":$gluc}""")
                        }
                        "corr_ca" -> {
                            val ca = field1.toDoubleOrNull() ?: 7.8
                            val alb = field2.toDoubleOrNull() ?: 2.4
                            onRunTool("Corrected Calcium", "tool_clinical_calc", """{"calculation":"corrected_calcium","calcium":$ca,"albumin":$alb}""")
                        }
                        "osmolality" -> {
                            val na = field1.toDoubleOrNull() ?: 140.0
                            val gluc = field2.toDoubleOrNull() ?: 100.0
                            val bun = field3.toDoubleOrNull() ?: 15.0
                            val meas = field4.toDoubleOrNull()
                            val measField = if (meas != null) ""","measured_osm":$meas""" else ""
                            onRunTool("Serum Osmolality", "tool_clinical_calc", """{"calculation":"osmolality","sodium":$na,"glucose":$gluc,"bun":$bun$measField}""")
                        }
                        "bmi_bsa" -> {
                            val ht = field1.toDoubleOrNull() ?: 175.0
                            val wt = field2.toDoubleOrNull() ?: 72.0
                            onRunTool("BMI / BSA", "tool_clinical_calc", """{"calculation":"bmi_bsa","height_cm":$ht,"weight_kg":$wt}""")
                        }
                        "curb65" -> {
                            onRunTool("CURB-65 Pneumonia Score", "tool_clinical_calc", """{"calculation":"curb65","confusion":$curbConfusion,"elevated_bun":$curbBun,"high_rr":$curbRr,"low_bp":$curbBp,"age_over_65":$curbAge65}""")
                        }
                        "cha2ds2vasc" -> {
                            val age = field1.toIntOrNull() ?: 72
                            val sex = field2.trim().ifBlank { "F" }
                            onRunTool("CHA2DS2-VASc Score", "tool_clinical_calc", """{"calculation":"cha2ds2vasc","chf":$chadChf,"hypertension":$chadHtn,"age":$age,"diabetes":$chadDm,"stroke_history":$chadStroke,"vascular_disease":$chadVasc,"sex":"$sex"}""")
                        }
                        "has_bled" -> {
                            onRunTool("HAS-BLED Bleeding Score", "tool_clinical_calc", """{"calculation":"has_bled","hypertension":$hbHtn,"abnormal_renal":$hbRenal,"abnormal_liver":$hbLiver,"stroke_history":$hbStroke,"prior_bleed":$hbBleed,"labile_inr":$hbInr,"age_over_65":$hbElderly,"drugs_nsaid":$hbDrugs,"alcohol_excess":$hbAlcohol}""")
                        }
                        "wells_dvt" -> {
                            onRunTool("Wells DVT Criteria", "tool_clinical_calc", """{"calculation":"wells_dvt","active_cancer":$wdCancer,"paralysis":$wdParalysis,"bedridden":$wdBedridden,"tenderness":$wdTender,"swollen_leg":$wdSwollenLeg,"calf_swelling":$wdCalf,"pitting_edema":$wdEdema,"collateral_veins":$wdVeins,"prior_dvt":$wdPriorDvt,"alternative_diagnosis":$wdAltDiag}""")
                        }
                        "wells_pe" -> {
                            onRunTool("Wells PE Criteria", "tool_clinical_calc", """{"calculation":"wells_pe","dvt_signs":$wpDvt,"pe_most_likely":$wpPeLikely,"tachycardia":$wpHr,"surgery_immobilization":$wpImmob,"prior_vte":$wpPriorVte,"hemoptysis":$wpHemoptysis,"malignancy":$wpMalignancy}""")
                        }
                        "apgar" -> {
                            onRunTool("APGAR Neonatal Score", "tool_clinical_calc", """{"calculation":"apgar","appearance":$apgarApp,"pulse":$apgarPulse,"grimace":$apgarGrimace,"activity":$apgarActivity,"respiration":$apgarResp}""")
                        }
                        "drug" -> {
                            val arr = field1.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
                                .joinToString(",") { org.json.JSONObject.quote(it) }
                            onRunTool("Drug Safety Check", "tool_drug_safety", """{"drugs":[$arr]}""")
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                color = ClinicalTealBright,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (selectedTab == "drug") "Check Drug Interactions & Warnings" else "Calculate & Insert Cited Report",
                    fontWeight = FontWeight.Bold,
                    color = MedicalOnAccentButton,
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
