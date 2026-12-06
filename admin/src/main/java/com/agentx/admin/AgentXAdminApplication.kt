package com.agentx.admin

import android.app.Application
import android.content.ComponentCallbacks2
import com.agentx.admin.models.LocalModelStatus
import com.agentx.admin.server.AgentXAdminServer
import com.agentx.admin.server.AgentXNsdHelper
import com.agentx.admin.server.ClientManager
import com.agentx.admin.server.CloudGeminiGateway
import com.agentx.admin.server.LocalModelServerEngine
import com.agentx.admin.server.LocalTlsManager
import com.agentx.admin.server.ThermalBatteryManager
import com.agentx.admin.server.TunnelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AgentXAdminApplication : Application() {

    lateinit var clientManager: ClientManager
        private set

    lateinit var cloudGateway: CloudGeminiGateway
        private set

    lateinit var localEngine: LocalModelServerEngine
        private set

    lateinit var thermalManager: ThermalBatteryManager
        private set

    lateinit var tlsManager: LocalTlsManager
        private set

    lateinit var tunnelManager: TunnelManager
        private set

    lateinit var pairingManager: com.agentx.admin.server.PairingManager
        private set

    lateinit var otaRegistry: com.agentx.core.ota.OtaComponentRegistry
        private set

    lateinit var otaUpdateManager: com.agentx.core.ota.OtaUpdateManager
        private set

    lateinit var nsdHelper: AgentXNsdHelper
        private set

    lateinit var database: com.agentx.admin.data.local.AdminDatabase
        private set

    lateinit var server: AgentXAdminServer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val otaDir = java.io.File(filesDir, "ota_components")
        otaRegistry = com.agentx.core.ota.OtaComponentRegistry(otaDir)
        otaUpdateManager = com.agentx.core.ota.OtaUpdateManager(
            registry = otaRegistry,
            currentAppVersionCode = 100
        )

        database = com.agentx.admin.data.local.AdminDatabase.getInstance(this)
        thermalManager = ThermalBatteryManager(this)
        tlsManager = LocalTlsManager(this)
        tunnelManager = TunnelManager(this)
        nsdHelper = AgentXNsdHelper(this)
        clientManager = ClientManager(database)
        cloudGateway = CloudGeminiGateway()
        localEngine = LocalModelServerEngine(thermalManager)
        server = AgentXAdminServer(clientManager, cloudGateway, localEngine, thermalManager, tlsManager, tunnelManager, otaRegistry)
        pairingManager = com.agentx.admin.server.PairingManager(this, server, localEngine, tunnelManager)

        // Scan and register on-device GGUF metadata on startup; defer heavy weight load until inference or explicit load.
        appScope.launch {
            try {
                localEngine.scanStorageForModels(this@AgentXAdminApplication)
            } catch (_: Exception) {}
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Avoid evicting while actively serving LAN/tunnel requests unless the system hits RUNNING_CRITICAL/BACKGROUND+.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND || level == 15) {
            unloadIdleServerModel()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        unloadIdleServerModel()
    }

    private fun unloadIdleServerModel() {
        if (!::localEngine.isInitialized) return
        if (localEngine.status == LocalModelStatus.LOADED && !localEngine.activeModel.isServing) {
            appScope.launch {
                try {
                    if (localEngine.status == LocalModelStatus.LOADED && !localEngine.activeModel.isServing) {
                        localEngine.unloadModel()
                    }
                } catch (_: Throwable) {}
            }
        }
    }
}
