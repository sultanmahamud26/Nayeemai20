package com.nayeem.aiagent.ai

import com.nayeem.aiagent.model.AgentPlan

/**
 * Common contract every AI backend implements. This is the key extension point:
 * to add a new AI provider in the future, just implement this interface and
 * register it in AIProviderFactory - nothing else in the app needs to change.
 */
interface AIProvider {

    /** Human-readable name, e.g. "Google Gemini" */
    val type: AIProviderType

    /**
     * Sends the user's natural-language command to the AI backend and returns
     * a parsed, validated AgentPlan (list of predefined actions only).
     *
     * @param userCommand the raw text (typed or transcribed from voice)
     * @param installedApps map of appLabel -> packageName for apps on the device,
     *                      given to the AI as context so it can pick correct package names
     * @throws AIProviderException on network/parsing/auth errors
     */
    suspend fun getActionPlan(userCommand: String, installedApps: Map<String, String>): AgentPlan

    /**
     * Makes a minimal, cheap call to verify the given API key is valid.
     * Used by the "Test Connection" button in Settings. Returns not just a
     * pass/fail but a human-readable reason, since providers change their
     * auth behavior over time (e.g. Google's AIza -> AQ. key migration) and
     * a plain boolean hides useful diagnostic info from the user.
     */
    suspend fun testApiKey(apiKey: String): ApiKeyTestResult
}

/**
 * Result of a "Test Connection" check.
 * @param success whether the key worked
 * @param message human-readable (Bangla) explanation shown directly in Settings
 */
data class ApiKeyTestResult(val success: Boolean, val message: String)

class AIProviderException(message: String, cause: Throwable? = null) : Exception(message, cause)
