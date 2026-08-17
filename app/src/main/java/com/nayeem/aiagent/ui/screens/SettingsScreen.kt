package com.nayeem.aiagent.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nayeem.aiagent.ai.AIProviderFactory
import com.nayeem.aiagent.ai.AIProviderType
import com.nayeem.aiagent.ai.ApiKeyTestResult
import com.nayeem.aiagent.data.SecureSettings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { SecureSettings.getInstance(context) }
    val scope = rememberCoroutineScope()

    var selectedProvider by remember { mutableStateOf(settings.getActiveProvider() ?: AIProviderType.GEMINI) }
    var apiKeyInput by remember(selectedProvider) {
        mutableStateOf(settings.getApiKey(selectedProvider) ?: "")
    }
    var showKey by remember { mutableStateOf(false) }
    var testStatus by remember(selectedProvider) { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmSensitive by remember { mutableStateOf(settings.getRequireConfirmationForSensitive()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("AI Provider বেছে নিন", style = MaterialTheme.typography.titleMedium)
            Text(
                "আপনি যেকোনো একটি (বা একাধিক, প্রয়োজনে সুইচ করুন) provider বেছে নিয়ে নিজের API key দিয়ে ব্যবহার করতে পারবেন।",
                style = MaterialTheme.typography.bodySmall
            )

            AIProviderType.entries.forEach { provider ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RadioButton(
                        selected = selectedProvider == provider,
                        onClick = { selectedProvider = provider; testStatus = null }
                    )
                    Column(Modifier.padding(start = 4.dp)) {
                        Text(provider.displayName, style = MaterialTheme.typography.bodyLarge)
                        val hasKey = !settings.getApiKey(provider).isNullOrBlank()
                        Text(
                            if (hasKey) "✅ Key সেট করা আছে" else "কোনো key সেট করা নেই",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            HorizontalDivider()

            Text("${selectedProvider.displayName} API Key", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it; testStatus = null },
                label = { Text("API Key") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showKey = !showKey }) {
                        Text(if (showKey) "Hide" else "Show")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    settings.saveApiKey(selectedProvider, apiKeyInput.trim())
                    settings.setActiveProvider(selectedProvider)
                    testStatus = "সেভ হয়েছে ও সক্রিয় করা হয়েছে ✅"
                }) { Text("Save & Use") }

                OutlinedButton(
                    enabled = apiKeyInput.isNotBlank() && !testing,
                    onClick = {
                        testing = true
                        testStatus = "পরীক্ষা করা হচ্ছে..."
                        scope.launch {
                            val provider = AIProviderFactory.create(selectedProvider, apiKeyInput.trim())
                            val result = try {
                                provider.testApiKey(apiKeyInput.trim())
                            } catch (e: Exception) {
                                ApiKeyTestResult(false, "❌ সংযোগ ব্যর্থ হয়েছে: ${e.message ?: "অজানা ত্রুটি"}")
                            }
                            testStatus = result.message
                            testing = false
                        }
                    }
                ) { Text("Test Connection") }
            }

            testStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }

            OutlinedButton(onClick = {
                settings.clearApiKey(selectedProvider)
                apiKeyInput = ""
                testStatus = "Key মুছে ফেলা হয়েছে"
            }) { Text("Remove this key") }

            HorizontalDivider()

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Sensitive action-এ confirmation চাই", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "মেসেজ পাঠানো, কেনাকাটা, ডিলিটের মতো কাজে চালানোর আগে জিজ্ঞেস করবে",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Switch(
                    checked = confirmSensitive,
                    onCheckedChange = {
                        confirmSensitive = it
                        settings.setRequireConfirmationForSensitive(it)
                    }
                )
            }

            HorizontalDivider()

            Text("Accessibility Permission", style = MaterialTheme.typography.titleMedium)
            Text(
                "অ্যাপটি কাজ করার জন্য Accessibility Service চালু থাকা আবশ্যক।",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text("Accessibility Settings খুলুন") }

            Spacer(Modifier.height(24.dp))
        }
    }
}
