package com.agentx.medical

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.agentx.medical.feature.agents.AgentsViewModel
import com.agentx.medical.feature.chat.ChatViewModel
import com.agentx.medical.feature.models.ModelsViewModel
import com.agentx.medical.feature.settings.SettingsViewModel
import com.agentx.medical.feature.teams.TeamsViewModel
import com.agentx.medical.navigation.AgentXMedicalNavGraph
import com.agentx.medical.ui.theme.AgentXMedicalTheme

class MainActivity : ComponentActivity() {

    private var onResumeStorageRefresh: (() -> Unit)? = null

    override fun onResume() {
        super.onResume()
        onResumeStorageRefresh?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val app = application as AgentXMedicalApplication

        val chatViewModel: ChatViewModel by viewModels {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ChatViewModel(
                        app.conversationRepository,
                        app.agentRepository,
                        app.modelRepository,
                        app.inferenceEngine,
                        app.clinicalSupervisor,
                        app.executionQueue,
                        app.preferencesManager,
                        memoryManager = app.memoryManager,
                        ragEngine = app.ragEngine,
                        mcpRegistry = app.mcpServerRegistry,
                        coreToolRegistry = app.coreToolRegistry
                    ) as T
                }
            }
        }

        val agentsViewModel: AgentsViewModel by viewModels {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AgentsViewModel(app.agentRepository) as T
                }
            }
        }

        val teamsViewModel: TeamsViewModel by viewModels {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return TeamsViewModel(app.agentRepository) as T
                }
            }
        }

        val modelsViewModel: ModelsViewModel by viewModels {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ModelsViewModel(
                        app.modelRepository,
                        app.modelFileManager,
                        app.huggingFaceDownloader,
                        applicationContext,
                        app.inferenceEngine
                    ) as T
                }
            }
        }

        val settingsViewModel: SettingsViewModel by viewModels {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SettingsViewModel(
                        app.toolRepository,
                        app.executionRepository,
                        app.executionQueue,
                        app.hybridInferenceEngine,
                        nsdDiscovery = app.nsdDiscovery,
                        preferencesManager = app.preferencesManager,
                        otaUpdateManager = app.otaUpdateManager,
                        inferenceEngine = app.inferenceEngine,
                        memoryManager = app.memoryManager,
                        mcpRegistry = app.mcpServerRegistry,
                        conversationRepository = app.conversationRepository,
                        ragEngine = app.ragEngine
                    ) as T
                }
            }
        }

        onResumeStorageRefresh = { modelsViewModel.refreshStorageIfPermitted() }

        setContent {
            val settingsState by settingsViewModel.uiState.collectAsState()
            AgentXMedicalTheme(darkTheme = settingsState.darkTheme) {
                AgentXMedicalNavGraph(
                    chatViewModel = chatViewModel,
                    agentsViewModel = agentsViewModel,
                    teamsViewModel = teamsViewModel,
                    modelsViewModel = modelsViewModel,
                    settingsViewModel = settingsViewModel
                )
                var disclosureAccepted by remember {
                    mutableStateOf(com.agentx.medical.ui.components.hasAcceptedPermissionsDisclosure(this@MainActivity))
                }
                com.agentx.medical.ui.components.PermissionsDisclosureDialog(appName = "AgentX Medical") {
                    disclosureAccepted = true
                }
                if (disclosureAccepted && !settingsState.userProfile.isOnboardingCompleted) {
                    com.agentx.medical.ui.components.ProfileOnboardingDialog(
                        initialProfile = settingsState.userProfile,
                        isEditing = false,
                        onDismissOrSkip = {},
                        onSaveProfile = { profile -> settingsViewModel.saveUserProfile(profile) }
                    )
                }
            }
        }
    }
}
