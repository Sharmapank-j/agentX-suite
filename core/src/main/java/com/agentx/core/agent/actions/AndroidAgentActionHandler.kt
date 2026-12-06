package com.agentx.core.agent.actions

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Supplies live Android battery, thermal, connectivity, and RAM telemetry for agent functions.
 */
class AndroidTelemetryProvider(private val context: Context) {

    fun snapshot(): DeviceTelemetrySnapshot {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null

        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0
        val chargingSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Fast/Wall"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (status == BatteryManager.BATTERY_STATUS_FULL) "Full" else "Battery (Discharging)"
        }
        val rawTempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempC = if (rawTempTenths != Int.MIN_VALUE && rawTempTenths > -500) rawTempTenths / 10f else null

        val thermalState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            when (pm?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Nominal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light Warmth"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Throttling Risk"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe Thermal Load"
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical Overheat"
                else -> "Nominal"
            }
        } else {
            "Nominal"
        }

        val networkStatus = readNetworkStatus()

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val (totalMb, availMb, lowMem) = if (am != null) {
            am.getMemoryInfo(memInfo)
            Triple(
                memInfo.totalMem / (1024L * 1024L),
                memInfo.availMem / (1024L * 1024L),
                memInfo.lowMemory
            )
        } else {
            Triple(0L, 0L, false)
        }

        return DeviceTelemetrySnapshot(
            batteryPercent = batteryPct,
            isCharging = if (batteryPct != null) isCharging else null,
            chargingSource = chargingSource,
            batteryTempCelsius = tempC,
            thermalState = thermalState,
            networkStatus = networkStatus,
            totalRamMb = totalMb,
            availableRamMb = availMb,
            lowMemoryWarning = lowMem
        )
    }

    private fun readNetworkStatus(): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "Unknown"
            val net = cm.activeNetwork ?: return "Offline (No Active Network)"
            val caps = cm.getNetworkCapabilities(net) ?: return "Offline"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Connected (Wi-Fi)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Connected (Cellular)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Connected (Ethernet)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "Connected (VPN)"
                else -> "Connected"
            }
        } catch (_: Throwable) {
            "Offline"
        }
    }
}

/**
 * Executes real Android OS & in-app agentic actions safely via Intents, ClipboardManager,
 * and [AgentRuntimeHost.screenNavigator].
 */
class AndroidAgentActionHandler(
    private val context: Context,
    private val isRemoteActionAllowed: () -> Boolean = { true }
) {
    suspend fun handle(request: AgentActionRequest): AgentActionOutcome {
        return when (request.type) {
            AgentActionType.SET_TIMER -> handleSetTimer(request)
            AgentActionType.SET_ALARM -> handleSetAlarm(request)
            AgentActionType.CREATE_CALENDAR_EVENT -> handleCalendarEvent(request)
            AgentActionType.COMPOSE_EMAIL -> handleComposeEmail(request)
            AgentActionType.SHARE_TEXT -> handleShareText(request)
            AgentActionType.COPY_CLIPBOARD -> handleCopyClipboard(request)
            AgentActionType.OPEN_URL -> handleOpenUrl(request)
            AgentActionType.OPEN_SCREEN -> handleOpenScreen(request)
        }
    }

    private suspend fun handleSetTimer(request: AgentActionRequest): AgentActionOutcome {
        val seconds = request.payload["seconds"]?.toIntOrNull()?.coerceIn(1, 86400) ?: 60
        val label = request.payload["label"].orEmpty().ifBlank { "AgentX Timer" }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            intent = intent,
            successTitle = "Timer Action Executed",
            details = listOf("Duration: **$seconds s**", "Label: `$label`")
        )
    }

    private suspend fun handleSetAlarm(request: AgentActionRequest): AgentActionOutcome {
        val hour = request.payload["hour"]?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = request.payload["minute"]?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val label = request.payload["label"].orEmpty().ifBlank { "AgentX Alarm" }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formattedTime = String.format("%02d:%02d", hour, minute)
        return launchIntent(
            intent = intent,
            successTitle = "Alarm Action Executed",
            details = listOf("Time: **$formattedTime**", "Label: `$label`")
        )
    }

    private suspend fun handleCalendarEvent(request: AgentActionRequest): AgentActionOutcome {
        val title = request.payload["title"].orEmpty().ifBlank { "AgentX Scheduled Event" }
        val desc = request.payload["description"].orEmpty()
        val loc = request.payload["location"].orEmpty()
        val durationMin = request.payload["duration_minutes"]?.toLongOrNull()?.coerceIn(5L, 720L) ?: 30L
        val beginMs = request.payload["start_epoch_ms"]?.toLongOrNull() ?: (System.currentTimeMillis() + 3_600_000L)
        val endMs = beginMs + durationMin * 60_000L

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            if (desc.isNotBlank()) putExtra(CalendarContract.Events.DESCRIPTION, desc)
            if (loc.isNotBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, loc)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            intent = intent,
            successTitle = "Calendar Event Composer Opened",
            details = listOf("Title: **$title**", "Duration: **$durationMin min**")
        )
    }

    private suspend fun handleComposeEmail(request: AgentActionRequest): AgentActionOutcome {
        val to = request.payload["to"].orEmpty().trim()
        val subject = request.payload["subject"].orEmpty().trim()
        val body = request.payload["body"].orEmpty()
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(to)}")
            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            intent = intent,
            successTitle = "Email Draft Opened",
            details = listOfNotNull(
                to.takeIf { it.isNotBlank() }?.let { "Recipient: `$it`" },
                subject.takeIf { it.isNotBlank() }?.let { "Subject: **$it**" }
            )
        )
    }

    private suspend fun handleShareText(request: AgentActionRequest): AgentActionOutcome {
        val text = request.payload["text"].orEmpty()
        if (text.isBlank()) {
            return AgentActionOutcome(false, "Cannot share empty text.", "Missing text")
        }
        val title = request.payload["title"].orEmpty().ifBlank { "Share via AgentX" }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            intent = chooser,
            successTitle = "Share Sheet Opened",
            details = listOf("Title: **$title**", "Characters: **${text.length}**")
        )
    }

    private suspend fun handleCopyClipboard(request: AgentActionRequest): AgentActionOutcome {
        val text = request.payload["text"].orEmpty()
        if (text.isBlank()) {
            return AgentActionOutcome(false, "Cannot copy empty text to clipboard.", "Missing text")
        }
        val label = request.payload["label"].orEmpty().ifBlank { "AgentX Output" }
        return withContext(Dispatchers.Main) {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(label, text))
            }.fold(
                onSuccess = {
                    AgentActionOutcome(
                        isSuccess = true,
                        summaryMarkdown = "## Copied to Clipboard\n• Label: `$label`\n• Characters copied: **${text.length}**"
                    )
                },
                onFailure = { err ->
                    AgentActionOutcome(false, "Clipboard copy failed: ${err.message}", err.message)
                }
            )
        }
    }

    private suspend fun handleOpenUrl(request: AgentActionRequest): AgentActionOutcome {
        if (!isRemoteActionAllowed()) {
            return AgentActionOutcome(
                isSuccess = false,
                summaryMarkdown = "Blocked: External URL opening is restricted in `LOCAL_ONLY` offline HIPAA mode.",
                error = "Blocked by LOCAL_ONLY privacy mode"
            )
        }
        val url = request.payload["url"].orEmpty().trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return AgentActionOutcome(false, "Only http:// or https:// URLs are supported (`$url`).", "Invalid URL scheme")
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            intent = intent,
            successTitle = "Opened Link",
            details = listOf("URL: $url")
        )
    }

    private suspend fun handleOpenScreen(request: AgentActionRequest): AgentActionOutcome {
        val screen = request.payload["screen"].orEmpty().lowercase().trim()
        val navigated = withContext(Dispatchers.Main) {
            AgentRuntimeHost.navigateScreen(screen)
        }
        return if (navigated) {
            AgentActionOutcome(
                isSuccess = true,
                summaryMarkdown = "## App Navigation Action\n• Navigated to **$screen** screen inside AgentX."
            )
        } else {
            AgentActionOutcome(
                isSuccess = false,
                summaryMarkdown = "Navigation target `$screen` is not currently bound.",
                error = "Navigator unavailable"
            )
        }
    }

    private suspend fun launchIntent(
        intent: Intent,
        successTitle: String,
        details: List<String>
    ): AgentActionOutcome = withContext(Dispatchers.Main) {
        val pm = context.packageManager
        val resolved = intent.resolveActivity(pm)
        if (resolved == null) {
            return@withContext AgentActionOutcome(
                isSuccess = false,
                summaryMarkdown = "No compatible Android app found on device for `$successTitle`.",
                error = "No activity handler found"
            )
        }
        runCatching {
            context.startActivity(intent)
        }.fold(
            onSuccess = {
                AgentActionOutcome(
                    isSuccess = true,
                    summaryMarkdown = buildString {
                        appendLine("## $successTitle")
                        details.forEach { appendLine("• $it") }
                    }.trim()
                )
            },
            onFailure = { err ->
                AgentActionOutcome(false, "Could not launch action: ${err.message}", err.message)
            }
        )
    }
}
