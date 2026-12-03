package com.agentx.core.profile

import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryType
import kotlinx.serialization.Serializable

/**
 * Unified on-device user profile collected during onboarding and editable in Settings.
 * Covers Basic, Professional, and optional Medical details.
 */
@Serializable
data class UserProfile(
    // 1. Basic Details
    val fullName: String = "",
    val preferredName: String = "",
    val ageOrDob: String = "",
    val genderOrPronouns: String = "",
    val primaryLanguage: String = "English",
    val locationOrTimezone: String = "",

    // 2. Professional Details
    val occupationOrRole: String = "",
    val organization: String = "",
    val specialtyOrDomain: String = "",
    val experienceLevel: String = "",
    val preferredResponseTone: String = "Balanced",

    // 3. Medical Details (optional, strictly on-device)
    val bloodType: String = "",
    val allergies: String = "",
    val chronicConditions: String = "",
    val currentMedications: String = "",
    val medicalNotes: String = "",

    // Lifecycle
    val isOnboardingCompleted: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val displayName: String
        get() = preferredName.trim().ifBlank { fullName.trim() }

    /**
     * Converts non-blank profile sections into deterministic [MemoryEntry] records
     * so [com.agentx.core.memory.DefaultLongTermMemoryManager] can personalize prompts.
     */
    fun toMemoryEntries(): List<MemoryEntry> {
        val entries = mutableListOf<MemoryEntry>()

        val basicParts = listOfNotNull(
            displayName.takeIf { it.isNotBlank() }?.let { "Name: $it" },
            ageOrDob.trim().takeIf { it.isNotBlank() }?.let { "Age/DOB: $it" },
            genderOrPronouns.trim().takeIf { it.isNotBlank() }?.let { "Pronouns/Gender: $it" },
            primaryLanguage.trim().takeIf { it.isNotBlank() }?.let { "Language: $it" },
            locationOrTimezone.trim().takeIf { it.isNotBlank() }?.let { "Location/TZ: $it" }
        )
        if (basicParts.isNotEmpty()) {
            entries.add(
                MemoryEntry(
                    id = "profile_basic",
                    type = MemoryType.PROFILE,
                    key = "user_basic_profile",
                    content = "User Basic Profile: ${basicParts.joinToString(", ")}",
                    tags = listOf("profile", "basic"),
                    importance = 0.95f
                )
            )
        }

        val profParts = listOfNotNull(
            occupationOrRole.trim().takeIf { it.isNotBlank() }?.let { "Role: $it" },
            organization.trim().takeIf { it.isNotBlank() }?.let { "Org: $it" },
            specialtyOrDomain.trim().takeIf { it.isNotBlank() }?.let { "Domain/Specialty: $it" },
            experienceLevel.trim().takeIf { it.isNotBlank() }?.let { "Experience: $it" },
            preferredResponseTone.trim().takeIf { it.isNotBlank() }?.let { "Preferred Tone: $it" }
        )
        if (profParts.isNotEmpty()) {
            entries.add(
                MemoryEntry(
                    id = "profile_professional",
                    type = MemoryType.PROFILE,
                    key = "user_professional_profile",
                    content = "User Professional Profile: ${profParts.joinToString(", ")}",
                    tags = listOf("profile", "professional"),
                    importance = 0.95f
                )
            )
        }

        val medParts = listOfNotNull(
            bloodType.trim().takeIf { it.isNotBlank() }?.let { "Blood Type: $it" },
            allergies.trim().takeIf { it.isNotBlank() }?.let { "Allergies: $it" },
            chronicConditions.trim().takeIf { it.isNotBlank() }?.let { "Conditions: $it" },
            currentMedications.trim().takeIf { it.isNotBlank() }?.let { "Medications: $it" },
            medicalNotes.trim().takeIf { it.isNotBlank() }?.let { "Clinical/Health Notes: $it" }
        )
        if (medParts.isNotEmpty()) {
            entries.add(
                MemoryEntry(
                    id = "profile_medical",
                    type = MemoryType.PROFILE,
                    key = "user_medical_profile",
                    content = "User Medical Profile (On-Device): ${medParts.joinToString(", ")}",
                    tags = listOf("profile", "medical"),
                    importance = 0.95f
                )
            )
        }

        return entries
    }
}
