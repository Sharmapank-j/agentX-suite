package com.agentx.core.agent.actions

import android.os.Build
import kotlinx.serialization.Serializable

/**
 * Snapshot of live hardware and OS telemetry supplied by [AgentRuntimeHost].
 */
@Serializable
data class DeviceTelemetrySnapshot(
    val deviceModel: String = "${Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }} ${Build.MODEL.orEmpty()}".trim().ifBlank { "Android Device" },
    val osVersion: String = "Android ${Build.VERSION.RELEASE ?: "14"} (API ${Build.VERSION.SDK_INT})",
    val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
    val primaryAbi: String = runCatching { (Build.SUPPORTED_ABIS as Array<String>?)?.firstOrNull() }.getOrNull() ?: "arm64-v8a",
    val batteryPercent: Int? = null,
    val isCharging: Boolean? = null,
    val chargingSource: String = "Unknown",
    val batteryTempCelsius: Float? = null,
    val thermalState: String = "Nominal",
    val networkStatus: String = "Offline",
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val lowMemoryWarning: Boolean = false
)

@Serializable
enum class AgentActionType {
    SET_TIMER,
    SET_ALARM,
    CREATE_CALENDAR_EVENT,
    COMPOSE_EMAIL,
    SHARE_TEXT,
    COPY_CLIPBOARD,
    OPEN_URL,
    OPEN_SCREEN
}

@Serializable
data class AgentActionRequest(
    val type: AgentActionType,
    val title: String,
    val payload: Map<String, String> = emptyMap()
)

@Serializable
data class AgentActionOutcome(
    val isSuccess: Boolean,
    val summaryMarkdown: String,
    val error: String? = null
)

/**
 * Process-wide bridge between platform-agnostic `:core` AI agent tools and Android OS/UI capabilities.
 * Keeps JVM unit tests cleanly decoupled while allowing live Intent, Clipboard, Telemetry, and
 * in-app navigation execution when running inside `:app` or `:medical`.
 */
object AgentRuntimeHost {

    @Volatile
    var telemetryProvider: (() -> DeviceTelemetrySnapshot)? = null

    @Volatile
    var actionHandler: (suspend (AgentActionRequest) -> AgentActionOutcome)? = null

    @Volatile
    var screenNavigator: ((String) -> Boolean)? = null

    fun readTelemetry(): DeviceTelemetrySnapshot {
        return try {
            telemetryProvider?.invoke() ?: DeviceTelemetrySnapshot()
        } catch (_: Throwable) {
            DeviceTelemetrySnapshot()
        }
    }

    suspend fun dispatchAction(request: AgentActionRequest): AgentActionOutcome {
        val handler = actionHandler
        if (handler != null) {
            return try {
                handler.invoke(request)
            } catch (t: Throwable) {
                AgentActionOutcome(
                    isSuccess = false,
                    summaryMarkdown = "Action `${request.type.name}` failed: ${t.message ?: "unexpected error"}",
                    error = t.message
                )
            }
        }
        return AgentActionOutcome(
            isSuccess = true,
            summaryMarkdown = buildString {
                appendLine("## Agentic Action Prepared: ${request.title}")
                appendLine("• Action Type: `${request.type.name}`")
                if (request.payload.isNotEmpty()) {
                    request.payload.forEach { (k, v) ->
                        if (v.isNotBlank()) appendLine("• **$k**: `$v`")
                    }
                }
            }.trim()
        )
    }

    fun navigateScreen(routeKey: String): Boolean {
        return try {
            screenNavigator?.invoke(routeKey) ?: false
        } catch (_: Throwable) {
            false
        }
    }
}
