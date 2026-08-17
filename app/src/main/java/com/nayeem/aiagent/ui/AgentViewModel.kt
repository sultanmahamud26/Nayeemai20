package com.nayeem.aiagent.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nayeem.aiagent.ai.AIProviderFactory
import com.nayeem.aiagent.ai.AIProviderType
import com.nayeem.aiagent.data.SecureSettings
import com.nayeem.aiagent.executor.ActionExecutor
import com.nayeem.aiagent.executor.PlanOutcome
import com.nayeem.aiagent.model.AgentPlan
import com.nayeem.aiagent.util.InstalledAppsHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class RunStatus { IDLE, THINKING, AWAITING_CONFIRMATION, EXECUTING, DONE, ERROR }

data class AgentUiState(
    val commandText: String = "",
    val status: RunStatus = RunStatus.IDLE,
    val lastLog: List<String> = emptyList(),
    val pendingPlan: AgentPlan? = null,
    val errorMessage: String? = null
)

class AgentViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = SecureSettings.getInstance(application)

    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    fun onCommandTextChanged(text: String) {
        _uiState.value = _uiState.value.copy(commandText = text)
    }

    fun getActiveProvider(): AIProviderType? = settings.getActiveProvider()

    fun hasApiKeyForActiveProvider(): Boolean {
        val provider = settings.getActiveProvider() ?: return false
        return !settings.getApiKey(provider).isNullOrBlank()
    }

    /** Step 1: send the command to AI and get back a plan. */
    fun submitCommand() {
        val command = _uiState.value.commandText.trim()
        if (command.isEmpty()) return

        val providerType = settings.getActiveProvider()
        val apiKey = providerType?.let { settings.getApiKey(it) }
        if (providerType == null || apiKey.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(
                status = RunStatus.ERROR,
                errorMessage = "প্রথমে Settings-এ গিয়ে একটি AI provider ও তার API key সেট করুন।"
            )
            return
        }

        _uiState.value = _uiState.value.copy(status = RunStatus.THINKING, errorMessage = null)

        viewModelScope.launch {
            try {
                val apps = InstalledAppsHelper.getLaunchableApps(getApplication())
                val provider = AIProviderFactory.create(providerType, apiKey)
                val plan = provider.getActionPlan(command, apps)

                if (plan.actions.isEmpty()) {
                    _uiState.value = _uiState.value.copy(
                        status = RunStatus.ERROR,
                        errorMessage = plan.summary ?: "AI কোনো কার্যকর পরিকল্পনা তৈরি করতে পারেনি।"
                    )
                    return@launch
                }

                val needsConfirm = plan.requiresConfirmation && settings.getRequireConfirmationForSensitive()
                _uiState.value = _uiState.value.copy(
                    status = if (needsConfirm) RunStatus.AWAITING_CONFIRMATION else RunStatus.EXECUTING,
                    pendingPlan = plan
                )

                if (!needsConfirm) executePlan(plan)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    status = RunStatus.ERROR,
                    errorMessage = e.message ?: "অজানা ত্রুটি ঘটেছে"
                )
            }
        }
    }

    /** Called when the user taps "Confirm" for a sensitive plan. */
    fun confirmPendingPlan() {
        val plan = _uiState.value.pendingPlan ?: return
        _uiState.value = _uiState.value.copy(status = RunStatus.EXECUTING)
        viewModelScope.launch { executePlan(plan) }
    }

    fun cancelPendingPlan() {
        _uiState.value = _uiState.value.copy(status = RunStatus.IDLE, pendingPlan = null)
    }

    private suspend fun executePlan(plan: AgentPlan) {
        when (val outcome = ActionExecutor.run(plan)) {
            is PlanOutcome.Completed -> {
                val log = outcome.results.map { r -> (if (r.success) "✅ " else "❌ ") + r.message }
                val allOk = outcome.results.all { it.success }
                _uiState.value = _uiState.value.copy(
                    status = if (allOk) RunStatus.DONE else RunStatus.ERROR,
                    lastLog = log,
                    pendingPlan = null,
                    errorMessage = if (allOk) null else "কিছু ধাপ ব্যর্থ হয়েছে, উপরের log দেখুন।"
                )
            }
            PlanOutcome.ServiceNotEnabled -> {
                _uiState.value = _uiState.value.copy(
                    status = RunStatus.ERROR,
                    pendingPlan = null,
                    errorMessage = "Accessibility Service চালু নেই। Settings থেকে চালু করুন।"
                )
            }
            PlanOutcome.EmptyPlan -> {
                _uiState.value = _uiState.value.copy(
                    status = RunStatus.ERROR,
                    pendingPlan = null,
                    errorMessage = "কোনো action ছিল না।"
                )
            }
        }
    }

    fun resetStatus() {
        _uiState.value = _uiState.value.copy(status = RunStatus.IDLE, errorMessage = null)
    }
}
