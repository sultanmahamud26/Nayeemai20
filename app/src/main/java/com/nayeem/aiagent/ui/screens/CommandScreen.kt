package com.nayeem.aiagent.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nayeem.aiagent.service.NayeemAccessibilityService
import com.nayeem.aiagent.ui.AgentViewModel
import com.nayeem.aiagent.ui.RunStatus
import com.nayeem.aiagent.voice.VoiceInputHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandScreen(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val viewModel: AgentViewModel = viewModel()
    val state by viewModel.uiState.collectAsState()

    val voiceHelper = remember { VoiceInputHelper(context) }
    var isListening by remember { mutableStateOf(false) }
    var voiceError by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isListening = true
            voiceHelper.startListening(
                onResult = { text ->
                    isListening = false
                    viewModel.onCommandTextChanged(text)
                },
                onError = { err -> isListening = false; voiceError = err }
            )
        } else {
            voiceError = "মাইক্রোফোন অনুমতি ছাড়া voice command দেওয়া যাবে না"
        }
    }

    val serviceEnabled = NayeemAccessibilityService.instance != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("NayeemAi Agent") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!serviceEnabled) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Accessibility Service বন্ধ আছে", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "কাজ করতে হলে Settings থেকে NayeemAi Agent-এর Accessibility permission চালু করুন।",
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = onOpenSettings) { Text("Settings-এ যান") }
                    }
                }
            }

            OutlinedTextField(
                value = state.commandText,
                onValueChange = viewModel::onCommandTextChanged,
                label = { Text("নির্দেশ লিখুন (বাংলা/English)") },
                placeholder = { Text("যেমন: Chrome খুলে YouTube সার্চ করো") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            voiceError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        voiceError = null
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            isListening = true
                            voiceHelper.startListening(
                                onResult = { text -> isListening = false; viewModel.onCommandTextChanged(text) },
                                onError = { err -> isListening = false; voiceError = err }
                            )
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = !isListening
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isListening) "শুনছি..." else "Voice")
                }

                Button(
                    onClick = { viewModel.submitCommand() },
                    enabled = state.commandText.isNotBlank() &&
                        state.status != RunStatus.THINKING && state.status != RunStatus.EXECUTING
                ) {
                    Icon(Icons.Default.Send, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("চালাও")
                }
            }

            when (state.status) {
                RunStatus.THINKING -> StatusRow("AI পরিকল্পনা তৈরি করছে...")
                RunStatus.EXECUTING -> StatusRow("Action execute হচ্ছে...")
                RunStatus.DONE -> Text("✅ সম্পন্ন হয়েছে", color = MaterialTheme.colorScheme.primary)
                RunStatus.ERROR -> state.errorMessage?.let {
                    Text("❌ $it", color = MaterialTheme.colorScheme.error)
                }
                else -> {}
            }

            if (state.status == RunStatus.AWAITING_CONFIRMATION && state.pendingPlan != null) {
                AlertDialog(
                    onDismissRequest = { viewModel.cancelPendingPlan() },
                    title = { Text("নিশ্চিত করুন") },
                    text = {
                        Text(
                            state.pendingPlan?.summary
                                ?: "এই কাজটি sensitive হতে পারে। আপনি কি চালিয়ে যেতে চান?"
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { viewModel.confirmPendingPlan() }) { Text("হ্যাঁ, চালাও") }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.cancelPendingPlan() }) { Text("বাতিল") }
                    }
                )
            }

            if (state.lastLog.isNotEmpty()) {
                Text("Log:", style = MaterialTheme.typography.titleSmall)
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(state.lastLog) { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(text: String) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
