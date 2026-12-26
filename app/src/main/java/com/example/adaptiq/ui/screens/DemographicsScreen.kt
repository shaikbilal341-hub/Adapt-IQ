package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

@Composable
fun DemographicsScreen(
    onContinue: (Int, String) -> Unit, submitting: Boolean, enrollmentError: String?,
    onSettings: (() -> Unit)?, onPrivacy: () -> Unit, showAgePlan: Boolean = true
) {
    var ageText by rememberSaveable { mutableStateOf("") }
    var gender by rememberSaveable { mutableStateOf("") }
    val age = ageText.toIntOrNull()
    val minor = age != null && age < 18
    var agrees by rememberSaveable(minor) { mutableStateOf(false) }
    var guardian by rememberSaveable(minor) { mutableStateOf(false) }
    val valid = age != null && age in 1..120

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader("Your details", "Set up your activity session.")
        AdaptIQSurfaceCard {
            AdaptIQTextField(ageText, { if (it.length <= 3 && it.all(Char::isDigit)) ageText = it },
                label = "Age in years", placeholder = "Enter your age",
                isError = ageText.isNotEmpty() && !valid, errorMessage = "Enter an age from 1 to 120.",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            if (valid && showAgePlan) {
                Spacer(Modifier.height(8.dp))
                Text(when (age!!) {
                    in 1..2 -> "Ages 1–2 · Large bubble taps with a grown-up"
                    in 3..4 -> "Ages 3–4 · Bubbles, ball rolling and shape matching"
                    in 5..17 -> "Ages 5–17 · Standard child activities"
                    else -> "Ages 18+ · Standard adult activities"
                }, color = TextSecondary)
            }
            Spacer(Modifier.height(16.dp))
            Text("Gender", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Female", "Male", "Non-binary", "Prefer not to say").forEach { option ->
                    FilterChip(selected = gender == option, enabled = !submitting, onClick = { gender = option },
                        modifier = Modifier.heightIn(min = 48.dp), label = { Text(option) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AccentTeal, selectedLabelColor = TextDark))
                }
            }
        }
        AdaptIQSurfaceCard {
            Text("Research consent", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text("During recorded tasks, AdaptIQ saves phone motion and touch responses with your age, gender choice and a study ID. Completed sessions upload to the research team. You can stop at any time.", color = TextSecondary)
            TextButton(onClick = onPrivacy, enabled = !submitting) { Text("Read study and privacy details") }
            ConsentChoice(if (minor) "I agree to take part." else "I consent to take part.", agrees, !submitting) { agrees = it }
            if (minor) ConsentChoice("As parent or guardian, I give permission.", guardian, !submitting) { guardian = it }
        }
        if (enrollmentError != null) Text(enrollmentError, color = StatusError)
        AdaptIQPrimaryButton(if (submitting) "Opening activities…" else "Show activities",
            { if (valid) onContinue(requireNotNull(age), gender) }, modifier = Modifier.fillMaxWidth(),
            enabled = valid && gender.isNotBlank() && agrees && (!minor || guardian) && !submitting)
        if (onSettings != null)
            AdaptIQOutlinedButton("Server settings", onSettings, enabled = !submitting, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ConsentChoice(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = change).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Text(label, color = TextPrimary)
    }
}
