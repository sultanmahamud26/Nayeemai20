package com.nayeem.aiagent.ai

import com.nayeem.aiagent.model.ActionType
import com.nayeem.aiagent.model.AgentAction
import com.nayeem.aiagent.model.AgentPlan
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds the system instruction sent to every AI backend, and parses the
 * resulting JSON text into a validated AgentPlan.
 *
 * This is the single place that defines the "contract" between the app and
 * the AI, so all three providers (Gemini/OpenAI/Claude) stay consistent.
 */
object PromptAndParser {

    fun systemPrompt(installedApps: Map<String, String>): String {
        val appList = installedApps.entries.joinToString("\n") { (label, pkg) -> "- $label => $pkg" }
        return """
            তুমি একটি Android automation assistant। ব্যবহারকারী বাংলা বা ইংরেজিতে স্বাভাবিক ভাষায় নির্দেশ দেবে,
            এবং তোমার কাজ হলো সেই নির্দেশকে নিচের নির্দিষ্ট action টাইপগুলো দিয়ে একটি JSON পরিকল্পনায় রূপান্তর করা।
            তুমি অবশ্যই শুধুমাত্র বৈধ JSON ফেরত দেবে, অন্য কোনো ব্যাখ্যা, মার্কডাউন, বা কোড ব্লক ছাড়া।

            Allowed action "type" values (must match exactly, uppercase):
            OPEN_APP, CLICK, TYPE, PRESS_ENTER, BACK, HOME, RECENT_APPS, SCROLL_UP, SCROLL_DOWN, LONG_PRESS, WAIT

            JSON schema:
            {
              "actions": [
                { "type": "OPEN_APP", "package": "com.android.chrome" },
                { "type": "CLICK", "target": "search bar" },
                { "type": "TYPE", "text": "some text" },
                { "type": "PRESS_ENTER" },
                { "type": "BACK" },
                { "type": "HOME" },
                { "type": "RECENT_APPS" },
                { "type": "SCROLL_UP" },
                { "type": "SCROLL_DOWN" },
                { "type": "LONG_PRESS", "target": "some element" },
                { "type": "WAIT", "wait_ms": 800 }
              ],
              "requires_confirmation": false,
              "summary": "one short line describing what will happen"
            }

            নিয়ম:
            1. শুধুমাত্র উপরের action type গুলো ব্যবহার করবে। নতুন type বানাবে না।
            2. OPEN_APP এর জন্য package যদি নিচের known apps তালিকায় থাকে সেটাই ব্যবহার করো। না থাকলে সবচেয়ে সম্ভাব্য package name অনুমান করো।
            3. CLICK / LONG_PRESS এর "target" একটি ছোট বর্ণনা হবে (যেমন বাটনের লেখা, hint text, বা content description) - এটা UI তে খোঁজা হবে।
            4. sensitive/risky কাজ হলে (যেমন মেসেজ পাঠানো, কেনাকাটা, ডিলিট করা, পেমেন্ট) "requires_confirmation": true সেট করো।
            5. অপ্রাসঙ্গিক বা অস্পষ্ট নির্দেশ হলে খালি actions array ফেরত দাও এবং summary তে কারণ লিখো।
            6. কখনো কোনো কোড, স্ক্রিপ্ট, শেল কমান্ড, বা actions তালিকার বাইরে কিছু তৈরি/সাজেস্ট করবে না।

            Known installed apps (label => package):
            $appList
        """.trimIndent()
    }

    /**
     * Parses raw model output text into an AgentPlan. Strips markdown code fences
     * if the model added them despite instructions, then strictly validates
     * every action type against the allowed enum - unknown/malformed actions
     * are dropped rather than causing a crash or being executed blindly.
     */
    fun parse(rawText: String): AgentPlan {
        val cleaned = rawText.trim()
            .removePrefix("```json").removePrefix("```")
            .removeSuffix("```")
            .trim()

        val json = try {
            JSONObject(cleaned)
        } catch (e: Exception) {
            throw AIProviderException("AI response ছিল না বৈধ JSON: ${e.message}")
        }

        val actionsJson: JSONArray = json.optJSONArray("actions") ?: JSONArray()
        val actions = mutableListOf<AgentAction>()

        for (i in 0 until actionsJson.length()) {
            val obj = actionsJson.optJSONObject(i) ?: continue
            val typeStr = obj.optString("type", "").uppercase()
            val type = try {
                ActionType.valueOf(typeStr)
            } catch (e: Exception) {
                continue // unknown action type -> ignore (never execute unvalidated actions)
            }
            actions.add(
                AgentAction(
                    type = type,
                    packageName = obj.optString("package", null),
                    appLabel = obj.optString("app", null),
                    target = obj.optString("target", null),
                    text = obj.optString("text", null),
                    waitMs = if (obj.has("wait_ms")) obj.optLong("wait_ms") else null
                )
            )
        }

        return AgentPlan(
            actions = actions,
            requiresConfirmation = json.optBoolean("requires_confirmation", false),
            summary = json.optString("summary", null)
        )
    }
}
