package com.agentx.medical.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agentx.core.profile.UserProfile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileOnboardingDialog(
    initialProfile: UserProfile = UserProfile(),
    isEditing: Boolean = false,
    onDismissOrSkip: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var fullName by remember(initialProfile) { mutableStateOf(initialProfile.fullName) }
    var preferredName by remember(initialProfile) { mutableStateOf(initialProfile.preferredName) }
    var ageOrDob by remember(initialProfile) { mutableStateOf(initialProfile.ageOrDob) }
    var genderOrPronouns by remember(initialProfile) { mutableStateOf(initialProfile.genderOrPronouns) }
    var primaryLanguage by remember(initialProfile) { mutableStateOf(initialProfile.primaryLanguage) }
    var locationOrTimezone by remember(initialProfile) { mutableStateOf(initialProfile.locationOrTimezone) }

    var occupationOrRole by remember(initialProfile) { mutableStateOf(initialProfile.occupationOrRole) }
    var organization by remember(initialProfile) { mutableStateOf(initialProfile.organization) }
    var specialtyOrDomain by remember(initialProfile) { mutableStateOf(initialProfile.specialtyOrDomain) }
    var experienceLevel by remember(initialProfile) { mutableStateOf(initialProfile.experienceLevel) }
    var preferredTone by remember(initialProfile) { mutableStateOf(initialProfile.preferredResponseTone) }

    var bloodType by remember(initialProfile) { mutableStateOf(initialProfile.bloodType) }
    var allergies by remember(initialProfile) { mutableStateOf(initialProfile.allergies) }
    var chronicConditions by remember(initialProfile) { mutableStateOf(initialProfile.chronicConditions) }
    var currentMedications by remember(initialProfile) { mutableStateOf(initialProfile.currentMedications) }
    var medicalNotes by remember(initialProfile) { mutableStateOf(initialProfile.medicalNotes) }

    fun buildCurrentProfile() = initialProfile.copy(
        fullName = fullName.trim(),
        preferredName = preferredName.trim(),
        ageOrDob = ageOrDob.trim(),
        genderOrPronouns = genderOrPronouns.trim(),
        primaryLanguage = primaryLanguage.trim().ifBlank { "English" },
        locationOrTimezone = locationOrTimezone.trim(),
        occupationOrRole = occupationOrRole.trim(),
        organization = organization.trim(),
        specialtyOrDomain = specialtyOrDomain.trim(),
        experienceLevel = experienceLevel.trim(),
        preferredResponseTone = preferredTone.trim().ifBlank { "Clinical" },
        bloodType = bloodType.trim(),
        allergies = allergies.trim(),
        chronicConditions = chronicConditions.trim(),
        currentMedications = currentMedications.trim(),
        medicalNotes = medicalNotes.trim(),
        isOnboardingCompleted = true
    )

    Dialog(
        onDismissRequest = { if (isEditing) onDismissOrSkip() },
        properties = DialogProperties(dismissOnBackPress = isEditing, dismissOnClickOutside = isEditing)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .padding(4.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (step) {
                                0 -> "Step 1 of 3 • Basic Details"
                                1 -> "Step 2 of 3 • Clinical / Professional"
                                else -> "Step 3 of 3 • Medical Context"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "HIPAA-aligned • 100% On-Device Profile",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    TextButton(onClick = {
                        if (isEditing) onDismissOrSkip()
                        else onSaveProfile(initialProfile.copy(isOnboardingCompleted = true))
                    }) {
                        Text(if (isEditing) "Cancel" else "Skip")
                    }
                }

                LinearProgressIndicator(
                    progress = { (step + 1) / 3f },
                    modifier = Modifier.fillMaxWidth()
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (step) {
                        0 -> {
                            OutlinedTextField(
                                value = fullName,
                                onValueChange = { fullName = it },
                                label = { Text("Full Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = preferredName,
                                onValueChange = { preferredName = it },
                                label = { Text("Preferred Name / Title (e.g. Dr. Patel)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = ageOrDob,
                                    onValueChange = { ageOrDob = it },
                                    label = { Text("Age / DOB") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = genderOrPronouns,
                                    onValueChange = { genderOrPronouns = it },
                                    label = { Text("Sex / Pronouns") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = primaryLanguage,
                                    onValueChange = { primaryLanguage = it },
                                    label = { Text("Language") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = locationOrTimezone,
                                    onValueChange = { locationOrTimezone = it },
                                    label = { Text("Region / Timezone") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        1 -> {
                            Text("Clinical / Professional Role", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("Attending", "Resident", "Med Student", "Nurse / NP", "Pharmacist", "Researcher").forEach { preset ->
                                    FilterChip(
                                        selected = occupationOrRole.equals(preset, ignoreCase = true),
                                        onClick = { occupationOrRole = preset },
                                        label = { Text(preset, fontSize = 11.sp) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = occupationOrRole,
                                onValueChange = { occupationOrRole = it },
                                label = { Text("Role / Credentials") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = organization,
                                onValueChange = { organization = it },
                                label = { Text("Hospital / Medical School") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = specialtyOrDomain,
                                onValueChange = { specialtyOrDomain = it },
                                label = { Text("Specialty / Rotation (e.g. Cardiology, ICU)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = experienceLevel,
                                onValueChange = { experienceLevel = it },
                                label = { Text("Training Year / Experience") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("Preferred Response Tone", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Clinical", "Evidence-Based", "Viva / Study", "Concise").forEach { tone ->
                                    FilterChip(
                                        selected = preferredTone == tone,
                                        onClick = { preferredTone = tone },
                                        label = { Text(tone, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }

                        else -> {
                            Text(
                                text = "Optional medical profile or clinical focus context. Stored 100% offline on-device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                            Text("Blood Type (Optional)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("A+", "A-", "B+", "B-", "O+", "O-", "AB+", "AB-").forEach { bt ->
                                    FilterChip(
                                        selected = bloodType == bt,
                                        onClick = { bloodType = if (bloodType == bt) "" else bt },
                                        label = { Text(bt, fontSize = 11.sp) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = allergies,
                                onValueChange = { allergies = it },
                                label = { Text("Allergies / Sensitivities") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = chronicConditions,
                                onValueChange = { chronicConditions = it },
                                label = { Text("Relevant Conditions / History") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = currentMedications,
                                onValueChange = { currentMedications = it },
                                label = { Text("Current Medications") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = medicalNotes,
                                onValueChange = { medicalNotes = it },
                                label = { Text("Clinical Focus / Study Goals") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (step > 0) {
                        OutlinedButton(onClick = { step-- }) { Text("Back") }
                    } else {
                        Spacer(modifier = Modifier)
                    }
                    if (step < 2) {
                        Button(onClick = { step++ }) { Text("Next") }
                    } else {
                        Button(onClick = { onSaveProfile(buildCurrentProfile()) }) {
                            Text(if (isEditing) "Save Profile" else "Complete Setup")
                        }
                    }
                }
            }
        }
    }
}
