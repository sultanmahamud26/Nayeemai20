package com.nayeem.aiagent.executor

import com.nayeem.aiagent.model.AgentPlan
import com.nayeem.aiagent.model.ExecutionResult
import com.nayeem.aiagent.service.NayeemAccessibilityService

sealed class PlanOutcome {
    data class Completed(val results: List<ExecutionResult>) : PlanOutcome()
    object ServiceNotEnabled : PlanOutcome()
    object EmptyPlan : PlanOutcome()
}

/**
 * Runs each action in an AgentPlan in order via the bound AccessibilityService.
 * Stops early if the service isn't enabled/bound. Confirmation for sensitive
 * plans (requiresConfirmation == true) is handled by the caller (UI) BEFORE
 * invoking this executor - this class assumes the plan is already approved.
 */
object ActionExecutor {

    suspend fun run(plan: AgentPlan): PlanOutcome {
        if (plan.actions.isEmpty()) return PlanOutcome.EmptyPlan

        val service = NayeemAccessibilityService.instance
            ?: return PlanOutcome.ServiceNotEnabled

        val results = mutableListOf<ExecutionResult>()
        for (action in plan.actions) {
            val result = service.executeAction(action)
            results.add(result)
            if (!result.success) {
                // Stop the sequence on first failure so we don't cascade
                // errors on top of an unexpected screen state.
                break
            }
        }
        return PlanOutcome.Completed(results)
    }
}
