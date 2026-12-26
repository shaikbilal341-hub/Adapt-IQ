package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

@Composable
fun WelcomeScreen(onGetStarted: () -> Unit, onViewPrivacy: () -> Unit, onSettings: () -> Unit) {
    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader("AdaptIQ", "Touch and motion research")
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(com.example.adaptiq.R.drawable.ic_launcher_foreground),
            contentDescription = null, modifier = Modifier.size(100.dp)
        )
        AdaptIQSurfaceCard {
            Text("Take part in a study", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(12.dp))
            Text("Use your research invitation to join a guided set of phone activities. You will see the tasks, their order and the recording rules before you start.", color = TextSecondary)
            Spacer(Modifier.height(20.dp))
            AdaptIQPrimaryButton(text = "Review participation and consent", onClick = onGetStarted)
        }
        AdaptIQOutlinedButton(text = "What data will be collected?", onClick = onViewPrivacy)
        AdaptIQOutlinedButton(text = "Research server settings", onClick = onSettings)
    }
}
