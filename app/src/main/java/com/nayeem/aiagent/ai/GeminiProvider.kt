package com.nayeem.aiagent.ai

import com.nayeem.aiagent.model.AgentPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Google Gemini (Generative Language API) provider.
 *
 * Background: Google has been migrating Gemini API keys from the old
 * "Standard" format (starts with "AIza...", historically authenticated only
 * via a `?key=` query param) to a newer "Auth key" format (starts with
 * "AQ...."). Google's own docs say both should work the same way, but in
 * practice - as of mid/late 2026 - different accounts/projects have seen
 * inconsistent results across (query param vs `x-goog-api-key` header) and
 * (v1 vs v1beta), including a widely-reported
 * "401 ACCESS_TOKEN_TYPE_UNSUPPORTED" error that is on Google's side, not
 * caused by anything wrong in this app or the user's key.
 *
 * To stay usable across whatever Google changes next WITHOUT needing an app
 * update every time, this provider does not hardcode one auth method.
 * Instead it tries a short list of known strategies in order, remembers
 * whichever one actually worked (for the life of the app process), and
 * automatically re-probes the others the moment a previously-working
 * strategy starts failing with an auth-type error.
 *
 * Docs: https://ai.google.dev/api/rest
 */
class GeminiProvider(private val apiKey: String) : AIProvider {

    override val type = AIProviderType.GEMINI

    // "gemini-flash-latest" একটা alias - Google নিজেই এটাকে সবসময়
    // সর্বশেষ স্থিতিশীল Flash model-এর দিকে পয়েন্ট করে রাখে। নির্দিষ্ট
    // ভার্সন নাম (যেমন "gemini-2.5-flash") হার্ডকোড করলে Google যখন সেই
    // ভার্সন বন্ধ করে দেয় তখন 404 error আসে ও app আপডেট লাগে - এই alias
    // ব্যবহার করলে সেটা এড়ানো যায়।
    // দেখুন: https://ai.google.dev/gemini-api/docs/models
    private val model = "gemini-flash-latest"
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private enum class AuthMode { HEADER, QUERY }
    private data class Strategy(val mode: AuthMode, val apiVersion: String)

    private val strategies = listOf(
        Strategy(AuthMode.HEADER, "v1beta"),
        Strategy(AuthMode.QUERY, "v1beta"),
        Strategy(AuthMode.HEADER, "v1"),
        Strategy(AuthMode.QUERY, "v1"),
    )

    override suspend fun getActionPlan(userCommand: String, installedApps: Map<String, String>): AgentPlan =
        withContext(Dispatchers.IO) {
            val bodyJson = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", PromptAndParser.systemPrompt(installedApps))))
                })
                put("contents", JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userCommand)))
                    }
                ))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                    put("responseMimeType", "application/json")
                })
            }.toString()

            val (response, responseBody) = executeWithFallback(bodyJson)
            response.use {
                if (!it.isSuccessful) {
                    throw AIProviderException("Gemini API error (${it.code}): ${responseBody.take(300)}")
                }
                val text = extractText(responseBody)
                PromptAndParser.parse(text)
            }
        }

    override suspend fun testApiKey(apiKey: String): ApiKeyTestResult = withContext(Dispatchers.IO) {
        try {
            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", "ping")))
                    }
                ))
            }.toString()

            val (response, responseBody) = executeWithFallback(bodyJson, keyOverride = apiKey)
            response.use {
                if (it.isSuccessful) {
                    ApiKeyTestResult(true, "✅ Key সঠিক আছে")
                } else {
                    ApiKeyTestResult(false, "❌ Key যাচাই ব্যর্থ (${it.code}): ${friendlyReason(responseBody)}")
                }
            }
        } catch (e: Exception) {
            ApiKeyTestResult(false, "❌ সংযোগ ব্যর্থ হয়েছে: ${e.message ?: "অজানা ত্রুটি"}")
        }
    }

    /**
     * Tries strategies in order - starting with whichever one last worked,
     * if any - and returns the first successful response. If none succeed,
     * returns the last (most informative) failure so the caller can show a
     * real error instead of a generic timeout. Only auth-type failures
     * (401/403) trigger moving on to the next strategy; any other error
     * (bad request, quota exceeded, model not found, etc.) is a real error
     * the user needs to see, so it stops retrying immediately.
     */
    private fun executeWithFallback(bodyJson: String, keyOverride: String? = null): Pair<Response, String> {
        val effectiveKey = keyOverride ?: apiKey
        val ordered = lastWorkingStrategy?.let { working ->
            listOf(working) + strategies.filter { it != working }
        } ?: strategies

        var lastResponse: Response? = null
        var lastBody = ""

        for (strategy in ordered) {
            val request = buildRequest(strategy, effectiveKey, bodyJson)
            val response = try {
                client.newCall(request).execute()
            } catch (e: Exception) {
                continue // network-level failure - try the next strategy
            }
            val respBody = response.body?.string().orEmpty()

            if (response.isSuccessful) {
                lastWorkingStrategy = strategy
                return response to respBody
            }

            lastResponse = response
            lastBody = respBody

            val isAuthTypeFailure = response.code == 401 || response.code == 403
            if (!isAuthTypeFailure) break
        }

        return (lastResponse ?: throw AIProviderException("Gemini-এ সংযোগ করা যায়নি (নেটওয়ার্ক সমস্যা)")) to lastBody
    }

    private fun buildRequest(strategy: Strategy, key: String, bodyJson: String): Request {
        val base = "https://generativelanguage.googleapis.com/${strategy.apiVersion}/models/$model:generateContent"
        val builder = Request.Builder()
            .post(bodyJson.toRequestBody("application/json".toMediaType()))

        return when (strategy.mode) {
            AuthMode.HEADER -> builder.url(base).addHeader("x-goog-api-key", key).build()
            AuthMode.QUERY -> builder.url("$base?key=$key").build()
        }
    }

    private fun friendlyReason(responseBody: String): String {
        return try {
            val err = JSONObject(responseBody).optJSONObject("error")
            val status = err?.optString("status").orEmpty()
            val message = err?.optString("message").orEmpty()
            when {
                status.contains("ACCESS_TOKEN_TYPE_UNSUPPORTED") ->
                    "Google-এর key ফরম্যাট পরিবর্তনজনিত একটি সাময়িক সমস্যা (Google-এর দিক থেকে) - অ্যাপ স্বয়ংক্রিয়ভাবে সব বিকল্প পদ্ধতি চেষ্টা করেছে, কোনোটিই এখনো কাজ করছে না। কিছুক্ষণ পর আবার চেষ্টা করুন।"
                message.isNotBlank() -> message.take(150)
                else -> responseBody.take(150)
            }
        } catch (e: Exception) {
            responseBody.take(150)
        }
    }

    private fun extractText(responseBody: String): String {
        val json = JSONObject(responseBody)
        val candidates = json.optJSONArray("candidates") ?: throw AIProviderException("Gemini থেকে কোনো candidate পাওয়া যায়নি")
        val firstCandidate = candidates.getJSONObject(0)
        val content = firstCandidate.getJSONObject("content")
        val parts = content.getJSONArray("parts")
        return parts.getJSONObject(0).getString("text")
    }

    companion object {
        /**
         * Remembers, for the life of the app process, which (auth mode, API
         * version) combination actually worked last - so normal calls skip
         * straight to it instead of re-probing every time. A failure on the
         * cached strategy automatically triggers re-probing the others (see
         * executeWithFallback), so this self-heals if Google's behavior
         * changes again later, without needing a new app release.
         */
        @Volatile private var lastWorkingStrategy: Strategy? = null
    }
}
