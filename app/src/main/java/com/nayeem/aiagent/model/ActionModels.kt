package com.nayeem.aiagent.model

/**
 * The fixed, closed set of actions the AI is allowed to request.
 * The AI can NEVER execute arbitrary code - it can only ever request
 * one of these predefined, safe operations. This is enforced by the
 * parser (ActionParser) which rejects any "type" not in this enum.
 */
enum class ActionType {
    OPEN_APP,
    CLICK,
    TYPE,
    PRESS_ENTER,
    BACK,
    HOME,
    RECENT_APPS,
    SCROLL_UP,
    SCROLL_DOWN,
    LONG_PRESS,
    WAIT
}

/**
 * A single action step. Only the fields relevant to [type] need to be set;
 * the rest are null. This mirrors the structured JSON contract the AI must follow.
 *
 * Fields:
 *  - packageName: for OPEN_APP (Android package id) or appLabel (human app name) if package unknown
 *  - appLabel: human-readable app name, used to resolve packageName when the AI doesn't know it
 *  - target: a text/description used to locate a UI element for CLICK / LONG_PRESS
 *            (matched against text, content-description, or resource-id of on-screen nodes)
 *  - text: literal text to type, for TYPE
 *  - waitMs: duration to wait, for WAIT
 */
data class AgentAction(
    val type: ActionType,
    val packageName: String? = null,
    val appLabel: String? = null,
    val target: String? = null,
    val text: String? = null,
    val waitMs: Long? = null
)

/**
 * Top-level parsed response from the AI: an ordered list of actions to execute,
 * plus an optional flag indicating the AI thinks this requires user confirmation
 * (e.g. sending a message, making a purchase, deleting something).
 */
data class AgentPlan(
    val actions: List<AgentAction>,
    val requiresConfirmation: Boolean = false,
    val summary: String? = null
)

/** Result of executing a single action - used for UI feedback / logging. */
data class ExecutionResult(
    val action: AgentAction,
    val success: Boolean,
    val message: String
)
