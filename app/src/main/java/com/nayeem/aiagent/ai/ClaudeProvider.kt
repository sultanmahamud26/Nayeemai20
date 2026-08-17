package com.nayeem.aiagent.ai

import com.nayeem.aiagent.model.AgentPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Anthropic Claude provider, using the Messages API.
 * Docs: https://docs.claude.com/en/api/messages
 */
class ClaudeProvider(private val apiKey: String) : AIProvider {

    override val type = AIProviderType.CLAUDE

    private val model = "claude-haiku-4-5-20251001"
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun getActionPlan(userCommand: String, installedApps: Map<String, String>): AgentPlan =
        withContext(Dispatchers.IO) {
            val url = "https://api.anthropic.com/v1/messages"

            val body = JSONObject().apply {
                put("model", model)
                put("max_tokens", 1024)
                put("system", PromptAndParser.systemPrompt(installedApps))
                put("messages", JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", userCommand)
                    }
                ))
            }

            val request = Request.Builder()
                .url(url)
                .addHeader("x-api-key", apiKey)
                .addHeader("anthropic-version", "2023-06-01")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw AIProviderException("Claude API error (${response.code}): ${responseBody.take(300)}")
                }
                val json = JSONObject(responseBody)
                val text = json.getJSONArray("content").getJSONObject(0).getString("text")
                PromptAndParser.parse(text)
            }
        }

    override suspend fun testApiKey(apiKey: String): ApiKeyTestResult = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply {
                put("model", model)
                put("max_tokens", 8)
                put("messages", JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "ping")
                    }
                ))
            }
            val request = Request.Builder()
                .url("https://api.anthropic.com/v1/messages")
                .addHeader("x-api-key", apiKey)
                .addHeader("anthropic-version", "2023-06-01")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    ApiKeyTestResult(true, "✅ Key সঠিক আছে")
                } else {
                    ApiKeyTestResult(false, "❌ Key যাচাই ব্যর্থ (${response.code}): ${respBody.take(150)}")
                }
            }
        } catch (e: Exception) {
            ApiKeyTestResult(false, "❌ সংযোগ ব্যর্থ হয়েছে: ${e.message ?: "অজানা ত্রুটি"}")
        }
    }
}
