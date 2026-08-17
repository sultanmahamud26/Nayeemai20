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
 * OpenAI Chat Completions provider, using a small/cheap model with
 * JSON-mode response formatting.
 * Docs: https://platform.openai.com/docs/api-reference/chat
 */
class OpenAIProvider(private val apiKey: String) : AIProvider {

    override val type = AIProviderType.OPENAI

    private val model = "gpt-4o-mini"
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun getActionPlan(userCommand: String, installedApps: Map<String, String>): AgentPlan =
        withContext(Dispatchers.IO) {
            val url = "https://api.openai.com/v1/chat/completions"

            val body = JSONObject().apply {
                put("model", model)
                put("temperature", 0.2)
                put("response_format", JSONObject().put("type", "json_object"))
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", PromptAndParser.systemPrompt(installedApps))
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userCommand)
                    })
                })
            }

            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $apiKey")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw AIProviderException("OpenAI API error (${response.code}): ${responseBody.take(300)}")
                }
                val json = JSONObject(responseBody)
                val text = json.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                PromptAndParser.parse(text)
            }
        }

    override suspend fun testApiKey(apiKey: String): ApiKeyTestResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://api.openai.com/v1/models")
                .addHeader("Authorization", "Bearer $apiKey")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    ApiKeyTestResult(true, "✅ Key সঠিক আছে")
                } else {
                    ApiKeyTestResult(false, "❌ Key যাচাই ব্যর্থ (${response.code}): ${body.take(150)}")
                }
            }
        } catch (e: Exception) {
            ApiKeyTestResult(false, "❌ সংযোগ ব্যর্থ হয়েছে: ${e.message ?: "অজানা ত্রুটি"}")
        }
    }
}
