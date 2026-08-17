package com.nayeem.aiagent.ai

/**
 * All AI providers the app supports. Each user picks one (or several, and
 * switches between them) and supplies their own API key for it in Settings.
 */
enum class AIProviderType(val displayName: String) {
    GEMINI("Google Gemini"),
    OPENAI("OpenAI (ChatGPT)"),
    CLAUDE("Anthropic Claude")
}
