package com.nayeem.aiagent.ai

/**
 * Central place that maps an AIProviderType + API key to a concrete AIProvider
 * implementation. Adding a new provider means: 1) add enum value in
 * AIProviderType, 2) implement AIProvider, 3) add a branch here. Nothing
 * else in the app (UI, service, executor) needs to change.
 */
object AIProviderFactory {
    fun create(type: AIProviderType, apiKey: String): AIProvider = when (type) {
        AIProviderType.GEMINI -> GeminiProvider(apiKey)
        AIProviderType.OPENAI -> OpenAIProvider(apiKey)
        AIProviderType.CLAUDE -> ClaudeProvider(apiKey)
    }
}
