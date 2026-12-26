package com.example.adaptiq.admin.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import retrofit2.Response
import com.google.gson.JsonObject

@Composable
fun ConsolePage(title: String, back: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (back != null) TextButton(onClick = back) { Text("‹  Back") }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                content()
            }
        }
    }
}

@Composable
fun ConsolePanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
fun Field(label: String, value: String, change: (String) -> Unit, single: Boolean = true) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = single)
}

fun Response<*>.ensureSuccess() {
    if (isSuccessful) return
    val reason = runCatching {
        com.google.gson.JsonParser().parse(errorBody()?.string().orEmpty()).asJsonObject["error"]
            ?.takeIf { it.isJsonPrimitive }?.asString
    }.getOrNull()
    error(reason ?: "Request failed (HTTP ${code()}).")
}

fun JsonObject.string(key: String): String = get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()

@Composable
fun Choices(label: String, options: List<String>, current: String, choose: (String) -> Unit) {
    val expanded = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded.value = true }) { Text("$label · ${current.ifBlank { "All" }}") }
        DropdownMenu(expanded.value, onDismissRequest = { expanded.value = false }) {
            options.forEach { value ->
                DropdownMenuItem(text = { Text(value.ifBlank { "All" }) }, onClick = { choose(value); expanded.value = false })
            }
        }
    }
}
