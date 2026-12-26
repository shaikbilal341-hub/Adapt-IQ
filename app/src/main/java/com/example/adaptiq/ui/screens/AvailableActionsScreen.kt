package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*

@Composable
fun AvailableActionsScreen(
    isSessionActive: Boolean,
    serverAddress: String,
    pendingSyncCount: Int,
    connectivity: String,
    onChangeAddress: (String) -> Unit,
    onViewPrivacy: () -> Unit,
    onTriggerSync: () -> Unit,
    onTestConnectivity: () -> Unit,
    onResetSession: () -> Unit,
    onBack: () -> Unit,
    invitation: String? = null, onInvitationChange: (String) -> Unit = {}
) {
    var address by remember(serverAddress) { mutableStateOf(serverAddress.takeUnless { it == "https://research.example.invalid/" }.orEmpty()) }
    var confirm by remember { mutableStateOf(false) }
    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader("Study settings", "Research server and participant controls")
        AdaptIQSurfaceCard {
            Text("Research server", style = MaterialTheme.typography.titleLarge)
            Text("Use the HTTPS address supplied by your researcher. Saved sessions switch only after the server verifies their credentials.")
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(address, { address = it }, label = { Text("Server address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            AdaptIQOutlinedButton(text = "Save and verify server", onClick = { onChangeAddress(address) })
            Text(connectivity)
            AdaptIQOutlinedButton(text = "Check connection", onClick = onTestConnectivity)
        }
        if (invitation == null) {
            AdaptIQSurfaceCard {
                Text("Transfers awaiting upload: $pendingSyncCount")
                AdaptIQOutlinedButton(text = "Retry uploads", onClick = onTriggerSync)
            }
            AdaptIQOutlinedButton(text = if (isSessionActive) "Leave this session" else "Switch participant", onClick = { confirm = true })
        }
        AdaptIQOutlinedButton(text = "Study and privacy information", onClick = onViewPrivacy)
        if (invitation != null) {
            var expanded by remember { mutableStateOf(invitation.isNotBlank()) }
            TextButton(onClick = { expanded = !expanded }) { Text("Researcher setup for a private study") }
            if (expanded) OutlinedTextField(invitation, onInvitationChange, singleLine = true,
                label = { Text("Private invitation (optional)") }, modifier = Modifier.fillMaxWidth())
        }
        AdaptIQPrimaryButton(text = "Back", onClick = onBack)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Switch participant?") },
        text = { Text("This closes the current participant workspace. An unfinished session will be interrupted. Existing research files are retained.") },
        confirmButton = { TextButton(onClick = { confirm = false; onResetSession() }) { Text("Switch") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}
