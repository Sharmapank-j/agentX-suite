package com.agentx.feature.chat

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.luminance
import com.agentx.core.inference.util.ReasoningContentParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.agentx.core.inference.CloudModelConfig
import com.agentx.core.inference.CloudProvider
import com.agentx.core.inference.InferenceMode
import com.agentx.core.multimodal.ImageUtils
import com.agentx.core.multimodal.rememberImageBitmapFromPath
import java.io.File
import java.io.FileOutputStream
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentx.core.inference.ModelLifecycleState
import com.agentx.core.inference.ModelStatus
import com.agentx.domain.models.Agent
import com.agentx.domain.models.AgentRole
import com.agentx.domain.models.Conversation
import com.agentx.domain.models.DidYouKnowInsight
import com.agentx.domain.models.DidYouKnowRepository
import com.agentx.domain.models.GGUFModel
import com.agentx.domain.models.Message
import com.agentx.domain.models.MessageRole
import com.agentx.domain.models.MessageStatus
import com.agentx.feature.chat.components.MarkdownText
import com.agentx.ui.theme.AlertRose
import com.agentx.ui.theme.AuroraViolet
import com.agentx.ui.theme.CyberMint
import com.agentx.ui.theme.ElectricCyan
import com.agentx.ui.theme.NeonIndigo
import com.agentx.ui.theme.SpaceDark
import com.agentx.ui.theme.SurfaceBorder
import com.agentx.ui.theme.SurfaceGlass
import com.agentx.ui.theme.SurfaceGlassElevated
import com.agentx.ui.theme.TextMuted
import com.agentx.ui.theme.TextPrimary
import com.agentx.ui.theme.TextSecondary
import com.agentx.ui.theme.VoidDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// Theme-adaptive chat color palette (Cyber-Obsidian Dark + Clean Daylight Light)
// ─────────────────────────────────────────────────────────────────────────────
private data class ChatThemePalette(
    val bg: Color,
    val surface: Color,
    val userBubble: Color,
    val botBubble: Color,
    val inputBg: Color,
    val border: Color,
    val accent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val timestamp: Color,
    val thinkSurface: Color
)

private val DarkChatPalette = ChatThemePalette(
    bg = Color(0xFF0B141A),
    surface = Color(0xFF1F2C34),
    userBubble = Color(0xFF005C4B),
    botBubble = Color(0xFF1F2C34),
    inputBg = Color(0xFF1F2C34),
    border = Color(0xFF2A3942),
    accent = Color(0xFF00A884),
    textPrimary = Color(0xFFE9EDF0),
    textSecondary = Color(0xFF8696A0),
    timestamp = Color(0xFF8696A0),
    thinkSurface = Color(0xFF132029)
)

private val LightChatPalette = ChatThemePalette(
    bg = Color(0xFFF3F6FA),
    surface = Color(0xFFFFFFFF),
    userBubble = Color(0xFFD8F3E8),
    botBubble = Color(0xFFFFFFFF),
    inputBg = Color(0xFFFFFFFF),
    border = Color(0xFFD9E2EC),
    accent = Color(0xFF00876C),
    textPrimary = Color(0xFF102A43),
    textSecondary = Color(0xFF486581),
    timestamp = Color(0xFF627D98),
    thinkSurface = Color(0xFFF0F7F5)
)

private val LocalChatPalette = compositionLocalOf { DarkChatPalette }

private val WA_BG: Color @Composable get() = LocalChatPalette.current.bg
private val WA_SURFACE: Color @Composable get() = LocalChatPalette.current.surface
private val WA_USER_BUBBLE: Color @Composable get() = LocalChatPalette.current.userBubble
private val WA_BOT_BUBBLE: Color @Composable get() = LocalChatPalette.current.botBubble
private val WA_INPUT_BG: Color @Composable get() = LocalChatPalette.current.inputBg
private val WA_BORDER: Color @Composable get() = LocalChatPalette.current.border
private val WA_ACCENT: Color @Composable get() = LocalChatPalette.current.accent
private val WA_TEXT_PRIMARY: Color @Composable get() = LocalChatPalette.current.textPrimary
private val WA_TEXT_SECONDARY: Color @Composable get() = LocalChatPalette.current.textSecondary
private val WA_TIMESTAMP: Color @Composable get() = LocalChatPalette.current.timestamp
private val WA_THINK_SURFACE: Color @Composable get() = LocalChatPalette.current.thinkSurface

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onNavigateToMonitor: () -> Unit,
    onNavigateToAgents: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isImeVisible = WindowInsets.isImeVisible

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

    val context = LocalContext.current

    // Clean scroll reset when switching conversation or starting a new one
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

    // Auto-scroll after keyboard animation settles (300ms delay) when IME becomes visible
    LaunchedEffect(isImeVisible) {
        if (isImeVisible && state.messages.isNotEmpty() && autoFollowStream) {
            delay(300)
            val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(state.messages.size - 1)
            listState.scrollToItem(lastIndex, Int.MAX_VALUE)
        }
    }

    // Auto-scroll and tactile pulse on streaming content updates
    LaunchedEffect(state.messages.lastOrNull()?.content, state.isStreaming) {
        if (state.isStreaming) {
            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                context,
                com.agentx.core.device.HapticFeedbackType.STREAMING_TOKEN
            )
        }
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
    var showQuickToolsSheet by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var folderDialogConvId by remember { mutableStateOf<String?>(null) }
    var folderDialogInput by remember { mutableStateOf("") }
    var showGeminiKeyDialog by remember { mutableStateOf(false) }
    var geminiKeyInput by remember(state.cloudConfig.geminiApiKey) { mutableStateOf(state.cloudConfig.geminiApiKey) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            scope.launch {
                try {
                    val localPath = ImageUtils.persistImageToStorage(context, it)
                    val mimeType = context.contentResolver.getType(it) ?: "image/jpeg"
                    viewModel.attachImage(localPath, mimeType)
                    com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                        context,
                        com.agentx.core.device.HapticFeedbackType.SUCCESS
                    )
                } catch (_: Exception) {}
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        bitmap?.let {
            scope.launch {
                try {
                    val attachmentsDir = File(context.filesDir, "attachments").apply { if (!exists()) mkdirs() }
                    val photoFile = File(attachmentsDir, "camera_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(photoFile).use { out ->
                        it.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                    viewModel.attachImage(photoFile.absolutePath, "image/jpeg")
                    com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                        context,
                        com.agentx.core.device.HapticFeedbackType.SUCCESS
                    )
                } catch (_: Exception) {}
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            viewModel.attachDocument(context, it)
            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                context,
                com.agentx.core.device.HapticFeedbackType.SUCCESS
            )
        }
    }

    val voiceController = remember(context) {
        com.agentx.core.voice.VoiceController(
            context = context,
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
        LocalChatPalette provides if (isDark) DarkChatPalette else LightChatPalette
    ) {
        // ── WhatsApp-style Drawer ─────────────────────────────────────────────
        ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.widthIn(min = 320.dp, max = 360.dp)
            ) {
                // Drawer Header — green gradient avatar + app name
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f), MaterialTheme.colorScheme.surfaceVariant)))
                        .padding(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, Color(0xFF007A63)))),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "X",
                                fontWeight = FontWeight.Black,
                                fontSize = 22.sp,
                                color = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "AgentX Workspace",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Autonomous Multi-Agent AI",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // New Chat Button — WhatsApp green
                Surface(
                    onClick = {
                        viewModel.startNewConversation()
                        scope.launch { drawerState.close() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "New Conversation",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            "New Conversation",
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            fontSize = 14.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Search + Temporary Chat Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = state.drawerSearchQuery,
                        onValueChange = viewModel::setDrawerSearchQuery,
                        placeholder = { Text("Search chats & messages", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    FilterChip(
                        selected = state.isTemporaryChat,
                        onClick = { viewModel.toggleTemporaryChat() },
                        label = { Text(if (state.isTemporaryChat) "Incognito" else "Temp", fontSize = 11.sp) }
                    )
                }

                // Folder / Archive Filter Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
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

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))

                Text(
                    text = if (state.showArchivedChats) "Archived Sessions" else "Recent Sessions",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 4.dp)
                )

                // Conversation List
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
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (!conv.folderName.isNullOrBlank()) {
                                        Text(
                                            text = conv.folderName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                            contentDescription = "Session Actions",
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                            text = { Text("Delete", color = AlertRose) },
                                            onClick = {
                                                showConvMenu = false
                                                conversationToDeleteId = conv.id
                                                showDeleteConfirmDialog = true
                                            }
                                        )
                                    }
                                }
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                unselectedContainerColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .heightIn(min = 56.dp)
                        )
                    }
                }

                // Drawer Bottom — Agents, Profile & Settings + active model status row
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                NavigationDrawerItem(
                    icon = {
                        Icon(
                            Icons.Default.Psychology,
                            contentDescription = "Agents",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    label = { Text("Agents & Teams", fontWeight = FontWeight.Medium) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onNavigateToAgents()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    icon = {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = "Profile",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    label = { Text("Profile", fontWeight = FontWeight.Medium) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onNavigateToProfile()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    icon = {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    label = {
                        Column {
                            Text("Settings", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Models, runtime & privacy",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onNavigateToSettings()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (state.activeModel != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = state.activeModel?.name ?: "No model loaded",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (state.activeModel != null) "Active" else "Idle",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.activeModel != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                ConversationTopBar(
                    conversationTitle = if (state.isTemporaryChat) "Incognito Chat" else (state.currentConversation?.title ?: "New chat"),
                    activeAgentName = state.selectedAgent?.name ?: "Assistant",
                    activeModel = state.activeModel,
                    gatewayHealth = state.gatewayHealth,
                    cloudConfig = state.cloudConfig,
                    inferenceMode = state.inferenceMode,
                    onTitleClick = {
                        renameText = state.currentConversation?.title ?: ""
                        showRenameDialog = true
                    },
                    onAgentBadgeClick = { showAgentSwitcherSheet = true },
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onNewChatClick = { viewModel.startNewConversation() },
                    onNavigateToMonitor = onNavigateToMonitor,
                    onRenameClick = {
                        renameText = state.currentConversation?.title ?: ""
                        showRenameDialog = true
                    },
                    onSwitchModelClick = { showModelSwitcherSheet = true },
                    onQuickToolsClick = { showQuickToolsSheet = true },
                    onExportTranscriptClick = {
                        val markdown = viewModel.exportConversationMarkdown()
                        if (markdown.isNotBlank()) {
                            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                putExtra(android.content.Intent.EXTRA_TEXT, markdown)
                                type = "text/plain"
                            }
                            context.startActivity(android.content.Intent.createChooser(sendIntent, "Share Conversation"))
                        }
                    },
                    onClearMessagesClick = { viewModel.clearCurrentConversation() }
                )
            },
            bottomBar = {
                // FIX 1: imePadding here on the bottom bar drives keyboard avoidance
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val isWideScreen = maxWidth >= 640.dp
                    Column(
                        modifier = if (isWideScreen) Modifier.widthIn(max = 760.dp) else Modifier.fillMaxWidth()
                    ) {
                        // Live Inference Streaming Metrics Bar
                        if (state.liveMetrics.isLive || (state.isStreaming && state.liveMetrics.tokensGenerated > 0)) {
                            LiveMetricsHud(metrics = state.liveMetrics)
                        }

                        // WhatsApp-style Input Bar
                        ChatInputBar(
                            text = state.inputText,
                            onTextChanged = viewModel::onInputTextChanged,
                            onSend = viewModel::sendMessage,
                            onStop = viewModel::stopGeneration,
                            isStreaming = state.isStreaming,
                            isMultimodalCapable = state.isMultimodalCapable,
                            activeModelName = when (state.inferenceMode) {
                                InferenceMode.CLOUD_ONLY -> "Cloud: ${state.cloudConfig.modelName}"
                                InferenceMode.HYBRID_AUTO -> "Hybrid: ${state.cloudConfig.modelName}"
                                InferenceMode.LOCAL_ONLY -> state.activeModel?.name ?: state.activeModel?.quantization ?: "Local GGUF (llama.cpp)"
                            },
                            attachedImagePath = state.attachedImagePath,
                            onRemoveAttachment = viewModel::removeAttachment,
                            attachedDocuments = state.attachedDocuments,
                            onRemoveDocument = viewModel::removeAttachedDocument,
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
                            webSearchEnabled = state.webSearchEnabled,
                            onToggleWebSearch = viewModel::toggleWebSearch,
                            autoToolsEnabled = state.autoToolsEnabled,
                            onToggleAutoTools = viewModel::toggleAutoTools,
                            onStartVoiceMode = {
                                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                    context,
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
                            onPickGallery = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onCaptureCamera = {
                                cameraLauncher.launch(null)
                            },
                            onShowModelSwitcher = { showModelSwitcherSheet = true },
                            onShowQuickTools = { showQuickToolsSheet = true },
                            isListeningVoice = isListeningVoice,
                            onToggleVoiceInput = {
                                if (isListeningVoice) {
                                    voiceController.stopListening()
                                } else {
                                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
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
            // FIX 1: contentWindowInsets = WindowInsets(0) prevents double-padding
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = modifier
        ) { paddingValues ->
            // Scaffold bottomBar already includes imePadding; padding(paddingValues) aligns content perfectly
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.TopCenter
            ) {
                val screenWidth = maxWidth
                // FIX 5: Adaptive layout breakpoints
                val (horizontalPadding, contentMaxWidth) = when {
                    screenWidth < 360.dp -> Pair(12.dp, screenWidth)
                    screenWidth in 360.dp..600.dp -> Pair(8.dp, screenWidth)
                    screenWidth in 600.dp..840.dp -> Pair(72.dp, screenWidth)
                    else -> Pair(0.dp, 680.dp)
                }

                val contentModifier = if (screenWidth > 840.dp) {
                    Modifier.widthIn(max = contentMaxWidth).fillMaxHeight()
                } else if (screenWidth in 600.dp..840.dp) {
                    Modifier.padding(horizontal = horizontalPadding).fillMaxSize()
                } else {
                    Modifier.fillMaxSize()
                }

                Column(
                    modifier = contentModifier,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (state.messages.isEmpty()) {
                        EmptyChatPlaceholder(
                            activeModel = state.activeModel,
                            inferenceMode = state.inferenceMode,
                            cloudConfig = state.cloudConfig,
                            isMultimodalCapable = state.isMultimodalCapable,
                            onSwitchModelClick = { showModelSwitcherSheet = true },
                            onPickImage = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onCaptureCamera = {
                                cameraLauncher.launch(null)
                            },
                            onQuickPrompt = { prompt ->
                                viewModel.sendPrompt(prompt)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(
                                    horizontal = if (screenWidth >= 600.dp) 32.dp else 16.dp,
                                    vertical = 24.dp
                                )
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = if (screenWidth >= 600.dp) 24.dp else horizontalPadding),
                            contentPadding = PaddingValues(
                                top = 16.dp,
                                bottom = 16.dp,
                                start = if (screenWidth < 360.dp) 4.dp else 8.dp,
                                end = if (screenWidth < 360.dp) 4.dp else 8.dp
                            ),
                            reverseLayout = false
                        ) {
                            val messages = state.messages
                            items(messages.size, key = { idx -> messages[idx].id }) { index ->
                                val message = messages[index]
                                val prevMessage = if (index > 0) messages[index - 1] else null
                                val isSameRoleAsPrev = prevMessage?.role == message.role
                                // Smart grouping: same-role = 3dp, role-change = 10dp
                                val spacingAbove = if (isSameRoleAsPrev) 3.dp else 10.dp
                                if (index > 0) Spacer(modifier = Modifier.height(spacingAbove))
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
                                    Spacer(modifier = Modifier.height(10.dp))
                                    StreamingIndicator(agentName = state.streamingAgentName ?: "AgentX")
                                }
                            }
                        }
                    }
                }

                // Floating Smart Auto-Scroll Pill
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
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Scroll to bottom",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (state.isStreaming) "⚡ Live Tokens ▾" else "Scroll to latest ▾",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    // Rename Conversation Dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = {
                Text("Rename Conversation", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Conversation Title", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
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
                    Text("Save", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("Delete Conversation?", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },
            text = { Text("This will permanently remove this conversation and its multi-agent telemetry from on-device storage.", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                TextButton(
                    onClick = {
                        conversationToDeleteId?.let { viewModel.deleteConversation(it) }
                        showDeleteConfirmDialog = false
                        conversationToDeleteId = null
                    }
                ) {
                    Text("Delete", color = AlertRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Model Switcher Bottom Sheet
    if (showModelSwitcherSheet) {
        ModelSwitcherBottomSheet(
            state = state,
            onDismiss = { showModelSwitcherSheet = false },
            onSelectLocalModel = { modelId -> viewModel.switchActiveModel(modelId) },
            onSetInferenceMode = { mode -> viewModel.setInferenceMode(mode) },
            onUpdateCloudConfig = { config -> viewModel.updateCloudConfig(config) }
        )
    }

    // Agent / Persona Switcher Sheet
    if (showAgentSwitcherSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAgentSwitcherSheet = false },
            containerColor = WA_SURFACE
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Switch Persona / Specialist",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WA_TEXT_PRIMARY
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
                        color = if (selected) WA_ACCENT.copy(alpha = 0.16f) else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = agent.name,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (selected) WA_ACCENT else WA_TEXT_PRIMARY
                            )
                            Text(
                                text = agent.role.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = WA_TEXT_SECONDARY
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
            containerColor = WA_SURFACE,
            title = { Text("Assign Folder", color = WA_TEXT_PRIMARY) },
            text = {
                OutlinedTextField(
                    value = folderDialogInput,
                    onValueChange = { folderDialogInput = it },
                    placeholder = { Text("e.g., Work, Research, Personal") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    folderDialogConvId?.let { viewModel.setConversationFolder(it, folderDialogInput) }
                    folderDialogConvId = null
                }) { Text("Save", color = WA_ACCENT) }
            },
            dismissButton = {
                TextButton(onClick = { folderDialogConvId = null }) { Text("Cancel") }
            }
        )
    }

    // Quick Instant Agent Toolkit Sheet (Tools, Functions & Agentic Actions)
    if (showQuickToolsSheet) {
        QuickToolsBottomSheet(
            onDismiss = { showQuickToolsSheet = false },
            onRunTool = { toolId, args ->
                viewModel.runDeterministicTool(toolId, args)
                showQuickToolsSheet = false
            },
            onExecuteAction = { actionType, title, payload ->
                viewModel.executeBuiltInAction(actionType, title, payload)
                showQuickToolsSheet = false
            },
            onSendSlashHelp = {
                viewModel.sendPrompt("/help")
                showQuickToolsSheet = false
            }
        )
    }

    if (voiceLoopState != com.agentx.core.voice.VoiceLoopState.IDLE) {
        AlertDialog(
            onDismissRequest = { voiceController.stopVoiceConversationLoop() },
            containerColor = WA_SURFACE,
            title = {
                Text(
                    text = when (voiceLoopState) {
                        com.agentx.core.voice.VoiceLoopState.LISTENING -> "Listening..."
                        com.agentx.core.voice.VoiceLoopState.THINKING -> "Thinking..."
                        com.agentx.core.voice.VoiceLoopState.SPEAKING -> "Speaking..."
                        else -> "Voice Mode"
                    },
                    color = WA_ACCENT,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (voiceLoopState == com.agentx.core.voice.VoiceLoopState.SPEAKING) {
                        "Tap Interrupt to speak immediately, or End Voice to exit hands-free mode."
                    } else {
                        "Hands-free voice loop active. Speak naturally."
                    },
                    color = WA_TEXT_PRIMARY
                )
            },
            confirmButton = {
                Button(onClick = { voiceController.bargeInToListen() }) {
                    Text("Interrupt / Speak")
                }
            },
            dismissButton = {
                TextButton(onClick = { voiceController.stopVoiceConversationLoop() }) {
                    Text("End Voice", color = AlertRose)
                }
            }
        )
    }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// WhatsApp-style Top App Bar
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationTopBar(
    conversationTitle: String,
    activeAgentName: String = "Assistant",
    activeModel: GGUFModel?,
    gatewayHealth: com.agentx.core.network.GatewayHeartbeatMonitor.GatewayHealthState? = null,
    cloudConfig: CloudModelConfig? = null,
    inferenceMode: InferenceMode,
    onTitleClick: () -> Unit,
    onAgentBadgeClick: () -> Unit = {},
    onMenuClick: () -> Unit,
    onNewChatClick: () -> Unit = {},
    onNavigateToMonitor: () -> Unit,
    onRenameClick: () -> Unit,
    onSwitchModelClick: () -> Unit,
    onQuickToolsClick: () -> Unit = {},
    onExportTranscriptClick: () -> Unit = {},
    onClearMessagesClick: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    val isCustomGw = inferenceMode != InferenceMode.LOCAL_ONLY && cloudConfig?.provider == CloudProvider.CUSTOM_GATEWAY
    val gwStatus = gatewayHealth?.status
    val statusLabel = when {
        isCustomGw && gwStatus == com.agentx.core.network.GatewayHeartbeatMonitor.ConnectionStatus.CONNECTED -> {
            val lat = gatewayHealth?.latencyMs?.let { " • ${it}ms" } ?: ""
            "Connected$lat"
        }
        isCustomGw && gwStatus == com.agentx.core.network.GatewayHeartbeatMonitor.ConnectionStatus.CONNECTING -> "Reconnecting..."
        isCustomGw && gwStatus == com.agentx.core.network.GatewayHeartbeatMonitor.ConnectionStatus.DEGRADED -> "High Latency • ${gatewayHealth?.latencyMs}ms"
        isCustomGw && gwStatus == com.agentx.core.network.GatewayHeartbeatMonitor.ConnectionStatus.OFFLINE -> "Offline (Local Mode)"
        inferenceMode == InferenceMode.CLOUD_ONLY -> cloudConfig?.modelName ?: "Cloud model"
        inferenceMode == InferenceMode.HYBRID_AUTO -> "Hybrid workspace"
        else -> activeModel?.name ?: "Local workspace"
    }

    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTitleClick() }
            ) {
                // Avatar circle
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = conversationTitle,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onMenuClick) {
                Icon(Icons.Default.Menu, contentDescription = "Menu", tint = MaterialTheme.colorScheme.onSurface)
            }
        },
        actions = {
            // Functional New Chat Quick Action with dedicated 40dp touch target
            IconButton(
                onClick = onNewChatClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Conversation", tint = MaterialTheme.colorScheme.primary)
            }

            // Clickable Persona / Specialist Pill
            Surface(
                onClick = onAgentBadgeClick,
                shape = RoundedCornerShape(10.dp),
                color = WA_BORDER,
                modifier = Modifier.padding(horizontal = 2.dp)
            ) {
                Text(
                    text = activeAgentName.take(10),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WA_ACCENT,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }

            // Compact Model Pill Badge
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = MaterialTheme.colorScheme.onSurface)
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    DropdownMenuItem(
                        text = { Text("New Conversation", color = MaterialTheme.colorScheme.primary) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = {
                            showMenu = false
                            onNewChatClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Execution Monitor", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Default.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = {
                            showMenu = false
                            onNavigateToMonitor()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename Conversation", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = {
                            showMenu = false
                            onRenameClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Instant Tools", color = MaterialTheme.colorScheme.primary) },
                        leadingIcon = { Icon(Icons.Default.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = {
                            showMenu = false
                            onQuickToolsClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share Transcript", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = {
                            showMenu = false
                            onExportTranscriptClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Switch Model", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = {
                            showMenu = false
                            onSwitchModelClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Clear Messages", color = AlertRose) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = AlertRose) },
                        onClick = {
                            showMenu = false
                            onClearMessagesClick()
                        }
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    )
}

// Legacy alias kept for any external callers
// Live Metrics Streaming HUD
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun LiveMetricsHud(metrics: LiveInferenceMetrics) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (metrics.tokensGenerated == 0) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary)
            )
            Spacer(modifier = Modifier.width(6.dp))
            val labelText = if (metrics.tokensGenerated == 0) {
                metrics.phaseLabel.ifBlank { "Evaluating prompt..." }
            } else {
                buildString {
                    append("⚡ ${String.format("%.1f", metrics.tokensPerSecond)} t/s • ${metrics.tokensGenerated} tok")
                    if (metrics.kvCacheHitPercent > 0) {
                        append(" • KV ${metrics.kvCacheHitPercent}%")
                    }
                    append(" • ${String.format("%.1f", metrics.elapsedSeconds)}s")
                }
            }
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (metrics.memoryUsageMb > 0) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    "• ${metrics.memoryUsageMb} MB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Active Model Status Banner
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun ActiveModelStatusBanner(
    modelStatus: ModelStatus,
    activeModel: GGUFModel?,
    onSwitchModelClick: () -> Unit,
    onLoadClick: () -> Unit = {},
    onUnloadClick: () -> Unit = {}
) {
    val isLoaded = modelStatus.state == ModelLifecycleState.LOADED || modelStatus.state == ModelLifecycleState.GENERATING
    val memoryMb = modelStatus.memoryUsageBytes / (1024 * 1024)

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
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
                        .background(if (isLoaded) MaterialTheme.colorScheme.primary else Color(0xFFFF9800))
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
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isLoaded) {
                            "${activeModel?.threads ?: 4} Threads • ${activeModel?.contextLength ?: 2048} Context Tokens"
                        } else {
                            "Ready for On-Demand Offline Inference"
                        },
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLoaded) {
                    TextButton(
                        onClick = onUnloadClick,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Unload", fontSize = 11.sp, color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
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

// ─────────────────────────────────────────────────────────────────────────────
// WhatsApp-inspired Empty State (spacious & calm)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
private fun EmptyChatPlaceholder(
    activeModel: GGUFModel?,
    inferenceMode: InferenceMode = InferenceMode.LOCAL_ONLY,
    cloudConfig: CloudModelConfig = CloudModelConfig(),
    isMultimodalCapable: Boolean = false,
    onSwitchModelClick: () -> Unit,
    onPickImage: () -> Unit = {},
    onCaptureCamera: () -> Unit = {},
    onQuickPrompt: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Spacer(modifier = Modifier.height(28.dp))
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF252A54), Color(0xFF354886))))
        ) {
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                val center = androidx.compose.ui.geometry.Offset(size.width * 1.06f, size.height * 0.15f)
                for (ring in 1..7) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.14f),
                        radius = size.minDimension * ring * 0.17f,
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                    )
                }
            }
            Column(
                Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "What are you working on?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Surface(
                    onClick = onSwitchModelClick,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.24f)
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text(when (inferenceMode) {
                            InferenceMode.LOCAL_ONLY -> activeModel?.name ?: "Choose a model"
                            InferenceMode.CLOUD_ONLY -> "Cloud · ${cloudConfig.modelName}"
                            InferenceMode.HYBRID_AUTO -> "Hybrid · ${cloudConfig.modelName}"
                        }, color = Color.White, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        val starters = listOf(
            "Think through a decision" to "Help me compare my options. Start by asking what decision I’m facing.",
            "Shape a first draft" to "Help me draft something. Ask who it’s for and what I want them to take away.",
            "Learn something new" to "Teach me a topic through examples. Ask what I want to learn and what I already know."
        )
        val icons = listOf(Icons.Default.Psychology, Icons.Default.Edit, Icons.Default.AutoAwesome)
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(colors.surfaceVariant)
        ) {
            starters.forEachIndexed { index, (title, prompt) ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onQuickPrompt(prompt) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(icons[index], contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Text(title, modifier = Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodyLarge)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
                if (index < starters.lastIndex) {
                    androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(start = 48.dp), color = colors.outlineVariant)
                }
            }
        }
        if (isMultimodalCapable) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPickImage) { Text("Add a photo", color = MaterialTheme.colorScheme.onSurface) }
                TextButton(onClick = onCaptureCamera) { Text("Use camera", color = MaterialTheme.colorScheme.onSurface) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// WhatsApp-style Chat Message Item
// ─────────────────────────────────────────────────────────────────────────────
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
    val context = LocalContext.current
    var isCopied by remember { mutableStateOf(false) }

    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2000)
            isCopied = false
        }
    }

    // Format timestamp — show time from message or current time
    val timestamp = remember(message.id) {
        val sdf = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        try {
            if (message.timestamp > 0) sdf.format(java.util.Date(message.timestamp))
            else sdf.format(java.util.Date())
        } catch (_: Exception) {
            sdf.format(java.util.Date())
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        // Multimodal Attached Image Display
        if (!message.attachmentUri.isNullOrBlank()) {
            val imgBitmap = rememberImageBitmapFromPath(message.attachmentUri)
            if (imgBitmap != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth(if (isUser) 0.85f else 0.90f)
                        .padding(bottom = 4.dp)
                ) {
                    Column {
                        Image(
                            bitmap = imgBitmap,
                            contentDescription = "Attached Multimodal Media",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                        )
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "Multimodal Vision Input",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // WhatsApp-style Message Bubble — roomy, sleek, zero vertical clutter
        Surface(
            shape = RoundedCornerShape(
                topStart = if (isUser) 18.dp else 4.dp,
                topEnd = if (isUser) 4.dp else 18.dp,
                bottomStart = 18.dp,
                bottomEnd = 18.dp
            ),
            color = if (isUser) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            modifier = Modifier.fillMaxWidth(if (isUser) 0.85f else 1f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                // Message content
                if (isUser) {
                    Text(
                        text = message.content,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp
                    )
                } else {
                    val parsed = remember(message.content, message.status) {
                        ReasoningContentParser.parse(
                            rawContent = message.content,
                            isStreamingMessage = message.status == MessageStatus.STREAMING
                        )
                    }
                    if (!parsed.thinkingText.isNullOrBlank()) {
                        ReasoningTraceCard(
                            thinkingText = parsed.thinkingText!!,
                            isStreaming = parsed.isThinkingInProgress
                        )
                    }
                    if (parsed.mainContent.isNotBlank()) {
                        MarkdownText(
                            markdown = parsed.mainContent,
                            textColor = MaterialTheme.colorScheme.onSurface
                        )
                    } else if (message.status == MessageStatus.STREAMING && !parsed.isThinkingInProgress && parsed.thinkingText.isNullOrBlank()) {
                        StreamingIndicator(agentName = message.senderName.ifBlank { "Assistant" })
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Timestamp & Context Actions Footer Row (inside bubble, WhatsApp style)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Assistant footer: token stats & quick discrete actions
                    if (!isUser) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (message.tokenCount > 0) {
                                val statsText = buildString {
                                    append("⚡ ${message.tokenCount} tok")
                                    message.tokensPerSecond?.takeIf { it > 0 }?.let {
                                        append(" • %.1f t/s".format(it))
                                    }
                                    message.ttftMs?.takeIf { it > 0 }?.let { ttft ->
                                        append(" • ${String.format("%.1f", ttft / 1000.0)}s TTFT")
                                    }
                                }
                                Text(
                                    text = statsText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            // Discreet Copy icon
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(message.content))
                                    isCopied = true
                                    com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                        context,
                                        com.agentx.core.device.HapticFeedbackType.LIGHT_TICK
                                    )
                                },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = "Copy text",
                                    tint = if (isCopied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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
                                        tint = if (isSpeaking) AlertRose else WA_TIMESTAMP.copy(alpha = 0.7f),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }

                            // Discreet Regenerate icon
                            if (!isStreamingActive) {
                                Spacer(modifier = Modifier.width(2.dp))
                                IconButton(
                                    onClick = onRegenerate,
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Regenerate",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }

                            // Discreet Delete icon
                            Spacer(modifier = Modifier.width(2.dp))
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }

                    // Timestamp and delivery checks
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isUser) {
                            // User message quick edit-and-reuse & copy
                            IconButton(
                                onClick = onEdit,
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit in composer",
                                    tint = WA_TIMESTAMP.copy(alpha = 0.65f),
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(message.content))
                                    isCopied = true
                                    com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                        context,
                                        com.agentx.core.device.HapticFeedbackType.LIGHT_TICK
                                    )
                                },
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(
                                    imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = "Copy text",
                                    tint = if (isCopied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }

                        Text(
                            text = timestamp,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Double-tick for user messages
                        if (isUser) {
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "✓✓",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasoningTraceCard(
    thinkingText: String,
    isStreaming: Boolean
) {
    var isExpanded by remember { mutableStateOf(isStreaming) }
    LaunchedEffect(isStreaming) {
        if (isStreaming) isExpanded = true
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = WA_THINK_SURFACE,
        border = BorderStroke(1.dp, WA_ACCENT.copy(alpha = 0.28f)),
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
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = null,
                    tint = WA_ACCENT,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isStreaming) "Reasoning Trace..." else "Reasoning Trace",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = WA_ACCENT,
                    modifier = Modifier.weight(1f)
                )
                if (isStreaming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                        color = WA_ACCENT
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = WA_TEXT_SECONDARY,
                    modifier = Modifier.size(16.dp)
                )
            }
            AnimatedVisibility(visible = isExpanded) {
                Text(
                    text = thinkingText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = WA_TEXT_SECONDARY
                    ),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Streaming Indicator with Pulsing Cursor
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun StreamingIndicator(agentName: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha),
        modifier = Modifier.padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "$agentName is generating response...",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// WhatsApp-style Input Bar
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun ChatInputBar(
    text: String,
    onTextChanged: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    isStreaming: Boolean,
    isMultimodalCapable: Boolean = false,
    activeModelName: String = "llama.cpp",
    attachedImagePath: String? = null,
    onRemoveAttachment: () -> Unit = {},
    attachedDocuments: List<Pair<String, String>> = emptyList(),
    onRemoveDocument: (String) -> Unit = {},
    onPickDocument: () -> Unit = {},
    onPickGallery: () -> Unit = {},
    onCaptureCamera: () -> Unit = {},
    onShowModelSwitcher: () -> Unit = {},
    onShowQuickTools: () -> Unit = {},
    isListeningVoice: Boolean = false,
    onToggleVoiceInput: () -> Unit = {},
    webSearchEnabled: Boolean = false,
    onToggleWebSearch: () -> Unit = {},
    autoToolsEnabled: Boolean = false,
    onToggleAutoTools: () -> Unit = {},
    onStartVoiceMode: () -> Unit = {}
) {
    var showAttachmentMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Subtle separator line


            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = webSearchEnabled,
                        onClick = onToggleWebSearch,
                        modifier = Modifier.height(30.dp),
                        label = { Text("Web Search", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = autoToolsEnabled,
                        onClick = onToggleAutoTools,
                        modifier = Modifier.height(30.dp),
                        label = { Text("Agent Mode", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = onStartVoiceMode,
                        modifier = Modifier.height(30.dp),
                        label = { Text("Voice Mode", fontSize = 11.sp) }
                    )
                }

                // Attached RAG Knowledge Documents Pills
                AnimatedVisibility(
                    visible = attachedDocuments.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        items(attachedDocuments, key = { it.first }) { (docId, docName) ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = WA_SURFACE,
                                border = BorderStroke(1.dp, WA_ACCENT.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Description,
                                        contentDescription = null,
                                        tint = WA_ACCENT,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = docName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WA_TEXT_PRIMARY,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 160.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    IconButton(
                                        onClick = { onRemoveDocument(docId) },
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove document",
                                            tint = AlertRose,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Attached Media Preview Capsule
                AnimatedVisibility(
                    visible = isMultimodalCapable && attachedImagePath != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    if (attachedImagePath != null) {
                        val bitmap = rememberImageBitmapFromPath(attachedImagePath)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap,
                                        contentDescription = "Attached thumbnail",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Image,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Attached image",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = File(attachedImagePath).name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                            context,
                                            com.agentx.core.device.HapticFeedbackType.LIGHT_TICK
                                        )
                                        onRemoveAttachment()
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove attachment",
                                        tint = AlertRose,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Main WhatsApp-style pill input row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    // Pill text field container
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Quick Deterministic Tools icon (calc, json, time, storage, /help)
                            IconButton(
                                onClick = onShowQuickTools,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = "Instant Tools",
                                    tint = WA_ACCENT,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Attachment icon (paperclip) on left — always mapped to attachments
                            Box {
                                IconButton(
                                    onClick = { showAttachmentMenu = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = if (attachedImagePath != null) Icons.Default.Image else Icons.Default.AttachFile,
                                        contentDescription = "Attach document or media",
                                        tint = if (attachedImagePath != null || attachedDocuments.isNotEmpty()) MaterialTheme.colorScheme.primary
                                               else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showAttachmentMenu,
                                    onDismissRequest = { showAttachmentMenu = false },
                                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Document (PDF / TXT / MD / CSV)", color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                        onClick = {
                                            showAttachmentMenu = false
                                            onPickDocument()
                                        }
                                    )
                                    if (isMultimodalCapable) {
                                        DropdownMenuItem(
                                            text = { Text("Photo Library / Gallery", color = MaterialTheme.colorScheme.onSurface) },
                                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                            onClick = {
                                                showAttachmentMenu = false
                                                onPickGallery()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Take Camera Photo", color = MaterialTheme.colorScheme.onSurface) },
                                            leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                            onClick = {
                                                showAttachmentMenu = false
                                                onCaptureCamera()
                                            }
                                        )
                                    }
                                }
                            }

                            // Text input — center, expands naturally
                            OutlinedTextField(
                                value = text,
                                onValueChange = onTextChanged,
                                placeholder = {
                                    Text(
                                        text = when {
                                            attachedImagePath != null -> "Ask about this image..."
                                            isMultimodalCapable -> "Message or add a photo"
                                            else -> "Message AgentX"
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 2.dp),
                                shape = RoundedCornerShape(20.dp),
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    cursorColor = MaterialTheme.colorScheme.primary
                                )
                            )

                            IconButton(
                                onClick = onToggleVoiceInput,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (isListeningVoice) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = if (isListeningVoice) "Stop dictation" else "Voice input",
                                    tint = if (isListeningVoice) AlertRose else WA_TEXT_SECONDARY,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Circular send/stop button (MaterialTheme.colorScheme.primary green, 48dp)
                    val canSend = text.isNotBlank() || (isMultimodalCapable && attachedImagePath != null)

                    if (isStreaming) {
                        IconButton(
                            onClick = {
                                com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                    context,
                                    com.agentx.core.device.HapticFeedbackType.WARNING
                                )
                                onStop()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(AlertRose)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop Generation",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                    context,
                                    com.agentx.core.device.HapticFeedbackType.CLICK
                                )
                                onSend()
                            },
                            enabled = canSend,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Futuristic Model & Multimodal Provider Hub Bottom Sheet
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSwitcherBottomSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onSelectLocalModel: (String) -> Unit,
    onSetInferenceMode: (InferenceMode) -> Unit,
    onUpdateCloudConfig: (CloudModelConfig) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember {
        mutableStateOf(
            when {
                state.inferenceMode == InferenceMode.HYBRID_AUTO -> "hybrid"
                state.inferenceMode == InferenceMode.CLOUD_ONLY && state.cloudConfig.provider == CloudProvider.CUSTOM_GATEWAY -> "gateway"
                state.inferenceMode == InferenceMode.CLOUD_ONLY -> "gemini"
                else -> "local"
            }
        )
    }

    var geminiKeyInput by remember(state.cloudConfig.geminiApiKey) {
        mutableStateOf(state.cloudConfig.geminiApiKey)
    }
    var geminiModelSelected by remember(state.cloudConfig.modelName) {
        mutableStateOf(if (state.cloudConfig.modelName.startsWith("gemini-2.")) state.cloudConfig.modelName else "gemini-2.5-flash")
    }
    var showGeminiKey by remember { mutableStateOf(false) }

    var gatewayUrlInput by remember(state.cloudConfig.customBaseUrl) {
        mutableStateOf(state.cloudConfig.customBaseUrl)
    }
    var gatewayModelInput by remember(state.cloudConfig.modelName) {
        mutableStateOf(if (!state.cloudConfig.modelName.startsWith("gemini")) state.cloudConfig.modelName else "llama-3-8b")
    }
    var gatewayKeyInput by remember(state.cloudConfig.gatewayApiKey) {
        mutableStateOf(state.cloudConfig.gatewayApiKey)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SpaceDark,
        scrimColor = Color.Black.copy(alpha = 0.65f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(ElectricCyan, NeonIndigo))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = null,
                        tint = VoidDark,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Inference & Provider Hub",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Switch between offline GGUF, Gemini Multimodal & LAN Gateway",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Mode Tabs (Horizontal Scroll)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    ProviderTabChip(
                        title = "Local GGUF",
                        subtitle = "Offline llama.cpp",
                        isSelected = selectedTab == "local",
                        onClick = {
                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                context,
                                com.agentx.core.device.HapticFeedbackType.LIGHT_TICK
                            )
                            selectedTab = "local"
                        }
                    )
                }
                item {
                    ProviderTabChip(
                        title = "Gemini Cloud",
                        subtitle = "Multimodal Vision",
                        isSelected = selectedTab == "gemini",
                        onClick = {
                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                context,
                                com.agentx.core.device.HapticFeedbackType.LIGHT_TICK
                            )
                            selectedTab = "gemini"
                        }
                    )
                }
                item {
                    ProviderTabChip(
                        title = "Hybrid Auto",
                        subtitle = "Failover to Edge",
                        isSelected = selectedTab == "hybrid",
                        onClick = {
                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                context,
                                com.agentx.core.device.HapticFeedbackType.LIGHT_TICK
                            )
                            selectedTab = "hybrid"
                        }
                    )
                }
                item {
                    ProviderTabChip(
                        title = "LAN Gateway",
                        subtitle = "Server Gateway",
                        isSelected = selectedTab == "gateway",
                        onClick = {
                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                context,
                                com.agentx.core.device.HapticFeedbackType.LIGHT_TICK
                            )
                            selectedTab = "gateway"
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = SurfaceBorder)
            Spacer(modifier = Modifier.height(16.dp))

            // Tab Panels
            when (selectedTab) {
                "local" -> {
                    Text(
                        text = "Select Local GGUF Model",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Executes 100% privately on device CPU/NPU without internet connection.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    if (state.allModels.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AlertRose.copy(alpha = 0.1f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AlertRose.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        ) {
                            Text(
                                text = "No local models imported yet. Go to the Models tab to download or import GGUF models.",
                                color = AlertRose,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                        ) {
                            items(state.allModels, key = { it.id }) { model ->
                                val isSelected = state.inferenceMode == InferenceMode.LOCAL_ONLY && model.id == state.activeModel?.id
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) Color(0xFF0E2A47) else SurfaceGlass,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (isSelected) ElectricCyan else SurfaceBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable {
                                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                                context,
                                                com.agentx.core.device.HapticFeedbackType.SUCCESS
                                            )
                                            onSetInferenceMode(InferenceMode.LOCAL_ONLY)
                                            onSelectLocalModel(model.id)
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = model.name,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (isSelected) ElectricCyan else TextPrimary
                                            )
                                            Text(
                                                text = "${model.quantization} • ${model.architecture} • Context: ${model.contextLength}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = "Active",
                                                tint = ElectricCyan
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                "gemini" -> {
                    Text(
                        text = "Google Gemini Multimodal Vision",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "State-of-the-art vision reasoning, document OCR, chart analysis & coding.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    // Model selection
                    Text(
                        text = "Choose Multimodal Model:",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    CloudModelConfig.AVAILABLE_GEMINI_MODELS.forEach { (modelId, desc) ->
                        val isChosen = geminiModelSelected == modelId
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isChosen) Color(0xFF0C2742) else SurfaceGlass,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isChosen) ElectricCyan else SurfaceBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable { geminiModelSelected = modelId }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isChosen) Icons.Default.Check else Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (isChosen) ElectricCyan else TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = modelId,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isChosen) ElectricCyan else TextPrimary
                                    )
                                    Text(
                                        text = desc,
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // API Key Field
                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = { geminiKeyInput = it },
                        label = { Text("Gemini API Key (AI Studio)", color = TextMuted) },
                        placeholder = { Text("AIzaSy...", color = TextMuted) },
                        singleLine = true,
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    imageVector = if (showGeminiKey) Icons.Default.Close else Icons.Default.Check,
                                    contentDescription = "Toggle key display",
                                    tint = TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SurfaceBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Activate Button
                    Surface(
                        onClick = {
                            val updated = state.cloudConfig.copy(
                                provider = CloudProvider.GEMINI,
                                geminiApiKey = geminiKeyInput.trim(),
                                apiKey = geminiKeyInput.trim(),
                                modelName = geminiModelSelected,
                                isEnabled = true
                            )
                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                context,
                                com.agentx.core.device.HapticFeedbackType.SUCCESS
                            )
                            onUpdateCloudConfig(updated)
                            onSetInferenceMode(InferenceMode.CLOUD_ONLY)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricCyan,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = VoidDark, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Activate Gemini Multimodal",
                                fontWeight = FontWeight.Bold,
                                color = VoidDark,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                "hybrid" -> {
                    Text(
                        text = "Hybrid Auto-Failover Engine",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Combines cloud reasoning power with 100% offline edge privacy. When an internet connection is available, queries utilize Gemini Multimodal. If connectivity drops or latency spikes, AgentX automatically fails over to your local GGUF model without interrupting your conversation.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Surface(
                        onClick = {
                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                context,
                                com.agentx.core.device.HapticFeedbackType.SUCCESS
                            )
                            onSetInferenceMode(InferenceMode.HYBRID_AUTO)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = CyberMint,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = VoidDark, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Activate Hybrid Auto-Failover",
                                fontWeight = FontWeight.Bold,
                                color = VoidDark,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                "gateway" -> {
                    Text(
                        text = "AgentX LAN Server / OpenAI Gateway",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Connect to your local workstation, desktop LLM server (vLLM, Ollama, llama.cpp server, AgentX Serve).",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    OutlinedTextField(
                        value = gatewayUrlInput,
                        onValueChange = { gatewayUrlInput = it },
                        label = { Text("Gateway Base URL", color = TextMuted) },
                        placeholder = { Text("http://192.168.1.100:8080/v1", color = TextMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SurfaceBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = gatewayModelInput,
                        onValueChange = { gatewayModelInput = it },
                        label = { Text("Model Identifier", color = TextMuted) },
                        placeholder = { Text("llama-3-8b-instruct", color = TextMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SurfaceBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = gatewayKeyInput,
                        onValueChange = { gatewayKeyInput = it },
                        label = { Text("Bearer Token / API Key (Optional)", color = TextMuted) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SurfaceBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Surface(
                        onClick = {
                            val updated = state.cloudConfig.copy(
                                provider = CloudProvider.CUSTOM_GATEWAY,
                                customBaseUrl = gatewayUrlInput.trim(),
                                modelName = gatewayModelInput.trim(),
                                gatewayApiKey = gatewayKeyInput.trim(),
                                apiKey = gatewayKeyInput.trim(),
                                isEnabled = true
                            )
                            com.agentx.core.device.HapticFeedbackHelper.performHaptic(
                                context,
                                com.agentx.core.device.HapticFeedbackType.SUCCESS
                            )
                            onUpdateCloudConfig(updated)
                            onSetInferenceMode(InferenceMode.CLOUD_ONLY)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = NeonIndigo,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Connect to LAN Gateway",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun ProviderTabChip(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) Color(0xFF0F2E4F) else SurfaceGlass,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isSelected) ElectricCyan else SurfaceBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = if (isSelected) ElectricCyan else TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = TextSecondary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickToolsBottomSheet(
    onDismiss: () -> Unit,
    onRunTool: (toolId: String, argumentsJson: String) -> Unit,
    onExecuteAction: (type: com.agentx.core.agent.actions.AgentActionType, title: String, payload: Map<String, String>) -> Unit = { _, _, _ -> },
    onSendSlashHelp: () -> Unit
) {
    var selectedTool by remember { mutableStateOf("tool_math_calc") }
    var exprInput by remember { mutableStateOf("") }
    var jsonInput by remember { mutableStateOf("") }
    var convValue by remember { mutableStateOf("70") }
    var convFrom by remember { mutableStateOf("kg") }
    var convTo by remember { mutableStateOf("lb") }
    var memoryInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = WA_SURFACE
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = WA_ACCENT)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Built-In AI Agent Toolkit", fontWeight = FontWeight.Bold, color = WA_TEXT_PRIMARY, style = MaterialTheme.typography.titleMedium)
                    Text("Tools, Functions & Agentic Actions • Also trigger naturally in chat", color = WA_TEXT_SECONDARY, style = MaterialTheme.typography.labelSmall)
                }
            }

            Text("System & Memory Functions", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = WA_TEXT_SECONDARY)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val fnPresets = listOf(
                    "🔋 Telemetry" to { onRunTool("tool_device_status", "{}") },
                    "🧠 Recall Memory" to { onRunTool("recall_memory", """{"query":""}""") },
                    "📚 RAG Docs" to { onRunTool("rag_search", """{"query":""}""") },
                    "🕒 Date & Time" to { onRunTool("tool_datetime", "{}") },
                    "💾 Storage" to { onRunTool("tool_free_storage", "{}") },
                    "📊 RAM Status" to { onRunTool("tool_memory_status", "{}") },
                    "❓ Catalog" to onSendSlashHelp
                )
                items(fnPresets.size) { idx ->
                    val (label, action) = fnPresets[idx]
                    Surface(
                        onClick = action,
                        shape = RoundedCornerShape(12.dp),
                        color = WA_BG
                    ) {
                        Text(
                            label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WA_ACCENT,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Text("Android Agentic Actions", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = WA_TEXT_SECONDARY)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val actionPresets = listOf(
                    "⏱ Timer (5m)" to {
                        onExecuteAction(
                            com.agentx.core.agent.actions.AgentActionType.SET_TIMER,
                            "Set 5-minute countdown timer",
                            mapOf("seconds" to "300", "label" to "AgentX Timer")
                        )
                    },
                    "⏰ Alarm (07:00)" to {
                        onExecuteAction(
                            com.agentx.core.agent.actions.AgentActionType.SET_ALARM,
                            "Set alarm for 07:00 AM",
                            mapOf("hour" to "7", "minute" to "0", "label" to "AgentX Alarm")
                        )
                    },
                    "📅 Calendar Event" to {
                        onExecuteAction(
                            com.agentx.core.agent.actions.AgentActionType.CREATE_CALENDAR_EVENT,
                            "Schedule Calendar Event",
                            mapOf("title" to "AgentX Scheduled Review")
                        )
                    },
                    "✉️ Compose Email" to {
                        onExecuteAction(
                            com.agentx.core.agent.actions.AgentActionType.COMPOSE_EMAIL,
                            "Compose Email Draft",
                            mapOf("subject" to "AgentX Summary")
                        )
                    },
                    "⚙️ Settings / RAG" to {
                        onExecuteAction(
                            com.agentx.core.agent.actions.AgentActionType.OPEN_SCREEN,
                            "Open Settings & RAG Connections",
                            mapOf("screen" to "settings")
                        )
                    }
                )
                items(actionPresets.size) { idx ->
                    val (label, action) = actionPresets[idx]
                    Surface(
                        onClick = action,
                        shape = RoundedCornerShape(12.dp),
                        color = WA_BG,
                        border = BorderStroke(1.dp, WA_ACCENT.copy(alpha = 0.3f))
                    ) {
                        Text(
                            label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WA_TEXT_PRIMARY,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "tool_math_calc" to "Calculator",
                    "tool_unit_convert" to "Units",
                    "save_memory" to "Save Memory",
                    "tool_json_validator" to "JSON"
                ).forEach { (id, title) ->
                    val active = selectedTool == id
                    Surface(
                        onClick = { selectedTool = id },
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) WA_ACCENT.copy(alpha = 0.2f) else WA_BG
                    ) {
                        Text(
                            title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (active) WA_ACCENT else WA_TEXT_SECONDARY,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp)
                        )
                    }
                }
            }

            when (selectedTool) {
                "tool_math_calc" -> {
                    OutlinedTextField(
                        value = exprInput,
                        onValueChange = { exprInput = it },
                        label = { Text("Expression (e.g. 15 * (4 + 6) / 2)", color = WA_TEXT_SECONDARY) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        onClick = {
                            if (exprInput.isNotBlank()) {
                                val encoded = org.json.JSONObject.quote(exprInput)
                                onRunTool("tool_math_calc", """{"expression":$encoded}""")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = WA_ACCENT,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Calculate Deterministically",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp)
                        )
                    }
                }
                "tool_unit_convert" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = convValue, onValueChange = { convValue = it }, label = { Text("Value") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = convFrom, onValueChange = { convFrom = it }, label = { Text("From") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = convTo, onValueChange = { convTo = it }, label = { Text("To") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Surface(
                        onClick = {
                            val v = convValue.toDoubleOrNull()
                            if (v != null && convFrom.isNotBlank() && convTo.isNotBlank()) {
                                val f = org.json.JSONObject.quote(convFrom)
                                val t = org.json.JSONObject.quote(convTo)
                                onRunTool("tool_unit_convert", """{"value":$v,"from":$f,"to":$t}""")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = WA_ACCENT,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Convert Units",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp)
                        )
                    }
                }
                "save_memory" -> {
                    OutlinedTextField(
                        value = memoryInput,
                        onValueChange = { memoryInput = it },
                        label = { Text("Fact or preference to remember", color = WA_TEXT_SECONDARY) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        onClick = {
                            if (memoryInput.isNotBlank()) {
                                val encoded = org.json.JSONObject.quote(memoryInput)
                                onRunTool("save_memory", """{"fact":$encoded,"tier":"RECENT"}""")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = WA_ACCENT,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Save to Persistent Memory",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp)
                        )
                    }
                }
                else -> {
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        label = { Text("Paste JSON string to validate", color = WA_TEXT_SECONDARY) },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        onClick = {
                            if (jsonInput.isNotBlank()) {
                                val encoded = org.json.JSONObject.quote(jsonInput)
                                onRunTool("tool_json_validator", """{"json_content":$encoded}""")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = WA_ACCENT,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Validate JSON Structure",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
