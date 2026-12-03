package com.agentx.medical.core.inference

import kotlinx.serialization.Serializable

@Serializable
enum class CloudProvider(val displayName: String) {
    GEMINI("Google Gemini Cloud"),
    CUSTOM_GATEWAY("AgentX Admin Hub / Custom Gateway")
}

@Serializable
enum class CloudProviderPreset(
    val displayName: String,
    val provider: CloudProvider,
    val defaultBaseUrl: String,
    val defaultModel: String
) {
    GEMINI("Gemini Cloud", CloudProvider.GEMINI, "https://generativelanguage.googleapis.com", "gemini-2.5-flash"),
    AGENTX_SERVE_LAN("AgentX Serve LAN", CloudProvider.CUSTOM_GATEWAY, "http://192.168.1.100:8080/v1", "medimind-v2-q5_k_m"),
    OPENAI("OpenAI", CloudProvider.CUSTOM_GATEWAY, "https://api.openai.com/v1", "gpt-4o-mini"),
    OPENROUTER_CLAUDE("OpenRouter / Claude", CloudProvider.CUSTOM_GATEWAY, "https://openrouter.ai/api/v1", "anthropic/claude-3.5-sonnet"),
    OLLAMA("Ollama LAN", CloudProvider.CUSTOM_GATEWAY, "http://192.168.1.100:11434/v1", "llama3.2"),
    CUSTOM_GATEWAY("Custom Gateway", CloudProvider.CUSTOM_GATEWAY, "http://192.168.1.100:8080/v1", "custom-model")
}

@Serializable
enum class InferenceMode(val displayName: String, val description: String) {
    LOCAL_ONLY("Local GGUF (Offline)", "Strictly on-device execution. 100% offline HIPAA compliant."),
    CLOUD_ONLY("Cloud Model (Online)", "Direct cloud inference with Google Gemini for maximum clinical accuracy."),
    HYBRID_AUTO("Hybrid Auto-Failover", "Uses high-precision cloud model when online; automatically falls back to local GGUF if offline.")
}

@Serializable
data class CloudModelConfig(
    val provider: CloudProvider = CloudProvider.GEMINI,
    val geminiApiKey: String = "",
    val gatewayApiKey: String = "",
    val apiKey: String = "",
    val modelName: String = "gemini-2.5-flash",
    val customBaseUrl: String = "http://192.168.1.100:8080/v1",
    val inferenceMode: InferenceMode = InferenceMode.LOCAL_ONLY,
    val temperature: Float = 0.7f,
    val maxOutputTokens: Int = 1024,
    val isEnabled: Boolean = false,
    val enableGoogleSearchGrounding: Boolean = false
) {
    fun applyPreset(preset: CloudProviderPreset): CloudModelConfig = copy(
        provider = preset.provider,
        customBaseUrl = preset.defaultBaseUrl,
        modelName = preset.defaultModel
    )

    fun apiKeyFor(provider: CloudProvider = this.provider): String {
        return when (provider) {
            CloudProvider.GEMINI -> geminiApiKey.trim()
            CloudProvider.CUSTOM_GATEWAY -> gatewayApiKey.trim()
        }
    }

    companion object {
        val AVAILABLE_GEMINI_MODELS = listOf(
            "gemini-2.5-flash" to "Gemini 2.5 Flash (Ultra-fast clinical triage & differential)",
            "gemini-2.5-pro" to "Gemini 2.5 Pro (Deep diagnostic reasoning & literature synthesis)",
            "gemini-2.0-flash" to "Gemini 2.0 Flash (Balanced speed & medical comprehension)"
        )
    }
}
